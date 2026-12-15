package com.barsentinel.domain.sos

import com.barsentinel.domain.buddy.PhoneNormalization
import com.barsentinel.domain.envelope.EnvelopeLifecycle

/**
 * Pure rules shared by Home, Watch me, Broadcast and the SOS screen
 * (Fix Pass A). One definition of "valid recipient", readiness,
 * timer extension and stale-SOS expiry, so the pill, the tiles, the
 * broadcast count and the SOS screen can never disagree about who
 * would actually be texted or whether SOS is ready.
 */
object SosHomeRules {

    /**
     * Valid SOS/broadcast recipients: normalised numbers with 10-15
     * digits only, de-duplicated, and never the advocate's own number
     * (texting yourself is not an alert). Blocked contacts (blank,
     * too short/long, own number, duplicate) are excluded here and
     * surfaced as blocked in the UI instead of counted.
     */
    fun validRecipients(
        recipients: List<SosRecipient>,
        ownPhone: String?
    ): List<SosRecipient> {
        val ownNormalized = ownPhone
            ?.let { PhoneNormalization.normalize(it) }
            ?.takeIf { it.isNotBlank() }
        val seen = mutableSetOf<String>()
        return recipients.mapNotNull { recipient ->
            val normalized = PhoneNormalization.normalize(recipient.phoneNormalized)
            val digits = normalized.filter { it.isDigit() }
            if (digits.length !in 10..15) return@mapNotNull null
            if (normalized == ownNormalized) return@mapNotNull null
            if (!seen.add(normalized)) return@mapNotNull null
            SosRecipient(name = recipient.name, phoneNormalized = normalized)
        }
    }

    /** True when this one contact would be texted (not blocked). */
    fun isValidRecipient(phone: String, ownPhone: String?): Boolean =
        validRecipients(listOf(SosRecipient("", phone)), ownPhone).isNotEmpty()

    enum class Readiness {
        /** Valid recipients + SMS permission + device lock: SOS can fire. */
        READY,
        NO_RECIPIENTS,
        SMS_OFF,
        NO_LOCK,
        /** Still checking (contacts/permissions not loaded yet). */
        CHECKING
    }

    /**
     * Real SOS readiness for the Protected pill/caption. "Protected"
     * is claimed only when an SOS could actually fire right now:
     * at least one valid recipient, SEND_SMS granted and a device
     * lock for the auth gate. Null inputs mean "not checked yet".
     */
    fun readiness(
        validRecipientCount: Int?,
        smsGranted: Boolean?,
        lockReady: Boolean?
    ): Readiness = when {
        validRecipientCount == null || smsGranted == null || lockReady == null ->
            Readiness.CHECKING
        validRecipientCount <= 0 -> Readiness.NO_RECIPIENTS
        !smsGranted -> Readiness.SMS_OFF
        !lockReady -> Readiness.NO_LOCK
        else -> Readiness.READY
    }

    /**
     * Check-in extension: from max(now, current end), so checking in
     * after the end (inside grace) extends from now instead of
     * landing still in the past, and checking in early never shortens
     * the timer.
     */
    fun extendedEndMillis(
        nowEpochMillis: Long,
        currentEndEpochMillis: Long,
        intervalMinutes: Int
    ): Long = maxOf(nowEpochMillis, currentEndEpochMillis) +
        intervalMinutes.coerceAtLeast(1) * 60_000L

    /** Whole minutes left, rounded up: 30 seconds left is 1, never 0. */
    fun minutesLeftCeil(nowEpochMillis: Long, endEpochMillis: Long): Int {
        val remaining = endEpochMillis - nowEpochMillis
        if (remaining <= 0L) return 0
        return ((remaining + 59_999L) / 60_000L).toInt()
    }

    /** True once the timer end has passed (grace may still allow check-in). */
    fun isOverdue(nowEpochMillis: Long, endEpochMillis: Long): Boolean =
        nowEpochMillis > endEpochMillis

    /**
     * A stale ESCALATING envelope: past its session end + grace. It
     * must expire instead of bricking Watch me / Home forever. The
     * SOS-session envelope is 2h with no grace; an escalated Watch-me
     * timer keeps its grace.
     */
    fun isStaleEscalating(
        status: String,
        expectedEndEpochMillis: Long,
        graceMinutes: Int,
        nowEpochMillis: Long
    ): Boolean = status == EnvelopeLifecycle.ESCALATING &&
        nowEpochMillis > expectedEndEpochMillis +
        graceMinutes.coerceAtLeast(0) * 60_000L

    /** LIVE past end+grace, or ESCALATING past session end+grace: expirable. */
    fun isExpirable(
        status: String,
        expectedEndEpochMillis: Long,
        graceMinutes: Int,
        nowEpochMillis: Long
    ): Boolean =
        EnvelopeLifecycle.isPastEndAndGrace(
            status, expectedEndEpochMillis, graceMinutes, nowEpochMillis
        ) || isStaleEscalating(
            status, expectedEndEpochMillis, graceMinutes, nowEpochMillis
        )

    enum class BroadcastOutcome { ALL_SENT, PARTIAL, NONE_SENT, NO_RECIPIENTS }

    fun broadcastOutcome(sent: Int, total: Int): BroadcastOutcome = when {
        total <= 0 -> BroadcastOutcome.NO_RECIPIENTS
        sent >= total -> BroadcastOutcome.ALL_SENT
        sent > 0 -> BroadcastOutcome.PARTIAL
        else -> BroadcastOutcome.NONE_SENT
    }

    enum class WatchDeadlineAction {
        /** Still LIVE and the deadline has arrived: SMS the circle. */
        ALERT_CIRCLE,
        /** End moved (check-in) or not due yet: wait for the new end. */
        WAIT,
        /** Closed/escalated/expired/gone: nothing to alert. */
        DONE,
        /** Already alerted for this exact end time. */
        ALREADY_ALERTED
    }

    /**
     * What the local Watch-me deadline worker should do when it
     * fires. Alerting is once per exact end time; an extension moves
     * the end, so the old firing waits and the rescheduled firing
     * owns the new deadline.
     */
    fun watchDeadlineAction(
        status: String?,
        expectedEndEpochMillis: Long?,
        scheduledEndEpochMillis: Long,
        lastAlertedEndEpochMillis: Long?,
        nowEpochMillis: Long
    ): WatchDeadlineAction {
        if (status != EnvelopeLifecycle.LIVE || expectedEndEpochMillis == null) {
            return WatchDeadlineAction.DONE
        }
        if (expectedEndEpochMillis != scheduledEndEpochMillis) {
            return WatchDeadlineAction.WAIT
        }
        if (nowEpochMillis < expectedEndEpochMillis) return WatchDeadlineAction.WAIT
        if (lastAlertedEndEpochMillis == expectedEndEpochMillis) {
            return WatchDeadlineAction.ALREADY_ALERTED
        }
        return WatchDeadlineAction.ALERT_CIRCLE
    }

    /**
     * Mirror-push guard: a LIVE status write whose mirror read timed
     * out must abort — the unread mirror may be ESCALATING, and a
     * blind LIVE merge would overwrite the SOS. Clear/close writes
     * are safe blind (field deletes only), and a brand-new envelope
     * cannot have a mirror yet.
     */
    fun mirrorPushAllowed(
        status: String,
        mirrorReadTimedOut: Boolean,
        isNewEnvelope: Boolean
    ): Boolean {
        if (!mirrorReadTimedOut || isNewEnvelope) return true
        return status != EnvelopeLifecycle.LIVE
    }
}
