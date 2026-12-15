package com.barsentinel.domain.sos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Offline SMS queue tests (audit gap #10). Pure Kotlin, no Android —
 * the queue rules take the current time as a parameter, so every
 * transition is driven exactly.
 */
class SmsOutboxTest {

    private val t0 = 1_700_000_000_000L

    private fun queued(
        id: String = "row-1",
        attempts: Int = 0,
        nextRetryAt: Long? = t0
    ): QueuedSms {
        return QueuedSms(
            id = id,
            envelopeId = "env-1",
            recipientPhone = "+8801712345678",
            body = "BarSentinel SOS: Samin needs help.",
            attempts = attempts,
            state = SmsOutbox.STATE_QUEUED,
            nextRetryAtEpochMillis = nextRetryAt
        )
    }

    @Test
    fun enqueueOnFailureStartsQueuedWithZeroAttemptsAndDueNow() {
        val entry = SmsOutbox.enqueue(
            id = "row-1",
            envelopeId = "env-1",
            recipientPhone = "+8801712345678",
            body = "BarSentinel SOS: Samin needs help.",
            nowEpochMillis = t0
        )
        assertEquals(SmsOutbox.STATE_QUEUED, entry.state)
        assertEquals(0, entry.attempts)
        assertEquals(t0, entry.nextRetryAtEpochMillis)
        assertTrue(SmsOutbox.dueForRetry(listOf(entry), t0).contains(entry))
    }

    @Test
    fun retryOrderIsOldestFirst() {
        val newest = queued(id = "newest", nextRetryAt = t0 + 60_000L)
        val oldest = queued(id = "oldest", nextRetryAt = t0 - 60_000L)
        val middle = queued(id = "middle", nextRetryAt = t0)
        val due = SmsOutbox.dueForRetry(listOf(newest, oldest, middle), t0 + 60_000L)
        assertEquals(listOf("oldest", "middle", "newest"), due.map { it.id })
    }

    @Test
    fun rowsNotYetDueAreNotRetried() {
        val notYet = queued(nextRetryAt = t0 + 60_000L)
        assertTrue(SmsOutbox.dueForRetry(listOf(notYet), t0).isEmpty())
        assertEquals(1, SmsOutbox.dueForRetry(listOf(notYet), t0 + 60_000L).size)
    }

    @Test
    fun onlyQueuedRowsAreDue() {
        val sent = queued(id = "sent").copy(state = SmsOutbox.STATE_SENT)
        val failed = queued(id = "failed").copy(state = SmsOutbox.STATE_FAILED)
        val delivered = queued(id = "delivered").copy(state = SmsOutbox.STATE_DELIVERED)
        val waiting = queued(id = "waiting")
        val due = SmsOutbox.dueForRetry(listOf(sent, failed, delivered, waiting), t0)
        assertEquals(listOf("waiting"), due.map { it.id })
    }

    @Test
    fun attemptsAreCountedAndRetryIsPushedOut() {
        val afterFirst = SmsOutbox.recordAttempt(queued(), sent = false, nowEpochMillis = t0)
        assertEquals(1, afterFirst.attempts)
        assertEquals(SmsOutbox.STATE_QUEUED, afterFirst.state)
        assertTrue(afterFirst.nextRetryAtEpochMillis!! > t0)
        val afterSecond = SmsOutbox.recordAttempt(afterFirst, sent = false, nowEpochMillis = t0)
        assertEquals(2, afterSecond.attempts)
        assertEquals(SmsOutbox.STATE_QUEUED, afterSecond.state)
        // Backoff grows: the second retry is due later than the first.
        assertTrue(afterSecond.nextRetryAtEpochMillis!! > afterFirst.nextRetryAtEpochMillis!!)
    }

    @Test
    fun failedAfterMaxAttempts() {
        var entry = queued()
        repeat(SmsOutbox.MAX_ATTEMPTS - 1) { attempt ->
            entry = SmsOutbox.recordAttempt(entry, sent = false, nowEpochMillis = t0 + attempt)
            assertEquals(SmsOutbox.STATE_QUEUED, entry.state)
            assertEquals(attempt + 1, entry.attempts)
        }
        entry = SmsOutbox.recordAttempt(entry, sent = false, nowEpochMillis = t0)
        assertEquals(SmsOutbox.MAX_ATTEMPTS, entry.attempts)
        assertEquals(SmsOutbox.STATE_FAILED, entry.state)
        assertEquals(null, entry.nextRetryAtEpochMillis)
        // A failed row is never due for another retry.
        assertTrue(SmsOutbox.dueForRetry(listOf(entry), t0 + 1_000_000L).isEmpty())
    }

    @Test
    fun maxAttemptsIsFive() {
        assertEquals(5, SmsOutbox.MAX_ATTEMPTS)
    }

    @Test
    fun successfulAttemptMarksSentWithNoFurtherRetry() {
        val sent = SmsOutbox.recordAttempt(queued(attempts = 2), sent = true, nowEpochMillis = t0)
        assertEquals(SmsOutbox.STATE_SENT, sent.state)
        assertEquals(2, sent.attempts)
        assertEquals(null, sent.nextRetryAtEpochMillis)
        assertTrue(SmsOutbox.dueForRetry(listOf(sent), t0).isEmpty())
    }

    @Test
    fun queuedIsNeverReportedAsSent() {
        assertFalse(SmsOutbox.isShownAsSent(SmsOutbox.STATE_QUEUED))
        assertFalse(SmsOutbox.isShownAsSent(SmsOutbox.STATE_FAILED))
        assertTrue(SmsOutbox.isShownAsSent(SmsOutbox.STATE_SENT))
        assertTrue(SmsOutbox.isShownAsSent(SmsOutbox.STATE_DELIVERED))
    }

    @Test
    fun queuedEntrySurvivesFailedAttemptsWithoutEverReadingAsSent() {
        var entry = queued()
        repeat(SmsOutbox.MAX_ATTEMPTS - 1) {
            entry = SmsOutbox.recordAttempt(entry, sent = false, nowEpochMillis = t0)
            assertFalse(SmsOutbox.isShownAsSent(entry.state))
        }
        assertEquals(SmsOutbox.STATE_QUEUED, entry.state)
    }

    @Test
    fun claimMovesToSendingAndExpiredLeaseIsDue() {
        val claimed = SmsOutbox.claim(queued(), t0)!!
        assertEquals(SmsOutbox.STATE_SENDING, claimed.state)
        assertFalse(SmsOutbox.isShownAsSent(claimed.state))
        assertTrue(SmsOutbox.dueForRetry(listOf(claimed), t0).isEmpty())
        assertEquals(
            1,
            SmsOutbox.dueForRetry(
                listOf(claimed), t0 + SmsOutbox.CLAIM_LEASE_MILLIS
            ).size
        )
    }

    @Test
    fun latestBatchOnly() {
        val old = queued(id = "sos-1000-a")
        val new = queued(id = "sos-2000-b")
        assertEquals(listOf(new), SmsOutbox.latestBatch(listOf(old, new)))
        assertEquals(2000L, SmsOutbox.batchMillisFromId(new.id))
    }

    @Test
    fun cancelQueuedOnlyCancelsQueuedRows() {
        val cancelled = SmsOutbox.cancelQueued(queued())
        assertEquals(SmsOutbox.STATE_CANCELLED, cancelled.state)
        assertEquals(null, cancelled.nextRetryAtEpochMillis)
        assertFalse(SmsOutbox.isShownAsSent(cancelled.state))
        assertTrue(SmsOutbox.isTerminal(cancelled.state))
        assertTrue(SmsOutbox.dueForRetry(listOf(cancelled), t0 + 3_600_000L).isEmpty())
        // SENDING may already be with the radio: not cancelled here.
        val sending = queued().copy(state = SmsOutbox.STATE_SENDING)
        assertEquals(SmsOutbox.STATE_SENDING, SmsOutbox.cancelQueued(sending).state)
        val sent = queued().copy(state = SmsOutbox.STATE_SENT)
        assertEquals(SmsOutbox.STATE_SENT, SmsOutbox.cancelQueued(sent).state)
    }

    @Test
    fun deferForPermissionDoesNotBurnAttempts() {
        val entry = queued(attempts = 4)
        val deferred = SmsOutbox.deferForPermission(entry, t0)
        assertEquals(4, deferred.attempts)
        assertEquals(SmsOutbox.STATE_QUEUED, deferred.state)
        assertEquals(t0 + SmsOutbox.PERMISSION_DEFER_MILLIS, deferred.nextRetryAtEpochMillis)
        // Repeated defers still never reach MAX_ATTEMPTS/FAILED.
        val again = SmsOutbox.deferForPermission(deferred, t0 + 60_000L)
        assertEquals(4, again.attempts)
        assertEquals(SmsOutbox.STATE_QUEUED, again.state)
    }
}
