package com.barsentinel.domain.sos

/**
 * Offline SMS queue (audit gap #10). Pure Kotlin — no Android imports —
 * so the queue rules run as plain unit tests, the same way SosMachine
 * does.
 *
 * The rule that matters most: a queued message is NEVER shown as sent.
 * Only SENT or DELIVERED counts as sent; QUEUED and FAILED do not.
 * The screen and the timeline both read state through [isShownAsSent],
 * so a message sitting in the outbox can never be mistaken for one
 * that reached a phone.
 *
 * Flow: [SosSender] claims one row per recipient (SENDING, with a
 * lease) before dispatch, whatever the connectivity — SMS needs
 * cellular only, not internet. A failed or timed-out send requeues
 * the row with backoff; [SmsRetryWorker] drains due rows on a timer
 * (no signal/connectivity trigger), oldest first, and marks a row
 * FAILED after [MAX_ATTEMPTS] attempts instead of retrying forever.
 */
object SmsOutbox {

    /** Outbox kind for SOS texts (matches the `kind` column). */
    const val KIND_SOS_SMS = "SOS_SMS"

    /**
     * Attempts before a row is marked FAILED. Five: enough to ride out
     * a dead zone or a restart, short enough that a permanently
     * undeliverable number stops being retried and is shown as failed.
     */
    const val MAX_ATTEMPTS = 5

    const val STATE_QUEUED = "QUEUED"
    /** Claimed by a sender before dispatch; never shown as sent. Lease in nextRetryAt. */
    const val STATE_SENDING = "SENDING"
    const val STATE_SENT = "SENT"
    const val STATE_DELIVERED = "DELIVERED"
    const val STATE_FAILED = "FAILED"
    /** Cancelled before dispatch (SOS ended): never sent, never retried. */
    const val STATE_CANCELLED = "CANCELLED"

    /** Backoff between retries: 1 minute, doubling each attempt, capped at 1 hour. */
    fun nextRetryAtMillis(nowEpochMillis: Long, attempts: Int): Long {
        val shift = (attempts - 1).coerceIn(0, 6)
        val delayMillis = 60_000L shl shift
        return nowEpochMillis + delayMillis.coerceAtMost(3_600_000L)
    }

    /**
     * True only for SENT or DELIVERED. QUEUED is never shown as sent —
     * a message waiting for signal is "queued", full stop — and neither
     * is FAILED.
     */
    fun isShownAsSent(state: String): Boolean =
        state == STATE_SENT || state == STATE_DELIVERED

    /**
     * Rows due for a retry right now, oldest first: QUEUED rows whose
     * retry time has arrived (or was never set), ordered by retry time
     * ascending so the longest-waiting message goes first.
     */
    fun dueForRetry(entries: List<QueuedSms>, nowEpochMillis: Long): List<QueuedSms> {
        return entries
            .filter { entry ->
                (entry.state == STATE_QUEUED || entry.state == STATE_SENDING) &&
                    (entry.nextRetryAtEpochMillis == null ||
                        entry.nextRetryAtEpochMillis <= nowEpochMillis)
            }
            .sortedBy { entry -> entry.nextRetryAtEpochMillis ?: Long.MIN_VALUE }
    }

    /** Claim before dispatch so two drains cannot send the same row. */
    fun claim(entry: QueuedSms, nowEpochMillis: Long): QueuedSms? =
        if (entry.state == STATE_QUEUED || entry.state == STATE_SENDING) {
            entry.copy(state = STATE_SENDING, nextRetryAtEpochMillis = nowEpochMillis + CLAIM_LEASE_MILLIS)
        } else null

    const val CLAIM_LEASE_MILLIS = 120_000L

    /** Batch timestamp encoded in row ids ("sos-<millis>-<uuid>"); legacy rows are batch 0. */
    fun batchMillisFromId(id: String): Long {
        val parts = id.split("-")
        return if (parts.size >= 3 && parts[0] == "sos") parts[1].toLongOrNull() ?: 0L else 0L
    }

    fun batchIdPrefix(batchMillis: Long): String = "sos-$batchMillis-"

    /** Only the latest SOS batch is displayed; older batches are history/pruned. */
    fun latestBatch(entries: List<QueuedSms>): List<QueuedSms> {
        if (entries.isEmpty()) return entries
        val latest = entries.maxOf { batchMillisFromId(it.id) }
        return if (latest == 0L) entries else entries.filter { batchMillisFromId(it.id) == latest }
    }

    fun isTerminal(state: String): Boolean =
        state == STATE_SENT || state == STATE_DELIVERED ||
            state == STATE_FAILED || state == STATE_CANCELLED

    /**
     * Ending the SOS cancels its still-queued texts: a QUEUED row
     * becomes CANCELLED (never dispatched, never shown as sent).
     * SENDING rows are left alone here — the radio may already have
     * them; the retry worker re-checks the envelope status before
     * any redispatch. Terminal rows are untouched.
     */
    fun cancelQueued(entry: QueuedSms): QueuedSms =
        if (entry.state == STATE_QUEUED) {
            entry.copy(state = STATE_CANCELLED, nextRetryAtEpochMillis = null)
        } else {
            entry
        }

    /**
     * SEND_SMS permission is off: defer without burning an attempt.
     * The row stays QUEUED with its attempt count intact and the
     * next drain pushed out, so re-granting permission later still
     * gets the full retry budget.
     */
    fun deferForPermission(entry: QueuedSms, nowEpochMillis: Long): QueuedSms =
        if (entry.state == STATE_QUEUED || entry.state == STATE_SENDING) {
            entry.copy(
                state = STATE_QUEUED,
                nextRetryAtEpochMillis = nowEpochMillis + PERMISSION_DEFER_MILLIS
            )
        } else {
            entry
        }

    /** How long a permission-blocked drain waits before re-checking. */
    const val PERMISSION_DEFER_MILLIS = 15 * 60_000L

    /**
     * The base row [SosSender] feeds to [recordAttempt]/[recordTimeout]
     * after a failed dispatch (and tests build rows with): QUEUED,
     * zero attempts, due at [nowEpochMillis]. The retry worker is
     * timer-scheduled, so a requeued row is retried when its backoff
     * expires, not when signal returns.
     */
    fun enqueue(
        id: String,
        envelopeId: String,
        recipientPhone: String,
        body: String,
        nowEpochMillis: Long
    ): QueuedSms {
        return QueuedSms(
            id = id,
            envelopeId = envelopeId,
            recipientPhone = recipientPhone,
            body = body,
            attempts = 0,
            state = STATE_QUEUED,
            nextRetryAtEpochMillis = nowEpochMillis
        )
    }

    /**
     * A sentIntent timeout: the radio never answered, so the text may
     * still go out. It must not be requeued for immediate resend (that
     * would defeat the claim lease and can duplicate a slow-delivered
     * SOS). The attempt counts, but the next retry is no earlier than
     * both the normal backoff and the claim-lease expiry.
     */
    fun recordTimeout(
        entry: QueuedSms,
        nowEpochMillis: Long,
        leaseExpiresAtEpochMillis: Long
    ): QueuedSms {
        val attempts = entry.attempts + 1
        return if (attempts >= MAX_ATTEMPTS) {
            entry.copy(attempts = attempts, state = STATE_FAILED, nextRetryAtEpochMillis = null)
        } else {
            entry.copy(
                attempts = attempts,
                state = STATE_QUEUED,
                nextRetryAtEpochMillis = maxOf(
                    nextRetryAtMillis(nowEpochMillis, attempts),
                    leaseExpiresAtEpochMillis
                )
            )
        }
    }

    /**
     * Applies one send attempt's outcome to a queued row. A success
     * marks it SENT with no further retry. A failure counts the attempt:
     * at [MAX_ATTEMPTS] the row becomes FAILED (shown as failed, never
     * retried again); before that it stays QUEUED with the next retry
     * pushed out by the backoff.
     */
    fun recordAttempt(entry: QueuedSms, sent: Boolean, nowEpochMillis: Long): QueuedSms {
        if (sent) {
            return entry.copy(state = STATE_SENT, nextRetryAtEpochMillis = null)
        }
        val attempts = entry.attempts + 1
        return if (attempts >= MAX_ATTEMPTS) {
            entry.copy(
                attempts = attempts,
                state = STATE_FAILED,
                nextRetryAtEpochMillis = null
            )
        } else {
            entry.copy(
                attempts = attempts,
                state = STATE_QUEUED,
                nextRetryAtEpochMillis = nextRetryAtMillis(nowEpochMillis, attempts)
            )
        }
    }
}

/**
 * One queued SMS, mirroring [com.barsentinel.data.local.OutboxMessageEntity]
 * without the Room dependency so the queue rules stay unit-testable.
 */
data class QueuedSms(
    val id: String,
    val envelopeId: String,
    val recipientPhone: String,
    val body: String,
    val attempts: Int = 0,
    val state: String = SmsOutbox.STATE_QUEUED,
    val nextRetryAtEpochMillis: Long? = null
)
