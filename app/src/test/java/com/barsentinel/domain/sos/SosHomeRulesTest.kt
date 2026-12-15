package com.barsentinel.domain.sos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fix Pass A shared Home/Watch/Broadcast/SOS rules. Pure Kotlin. */
class SosHomeRulesTest {

    private val t0 = 1_700_000_000_000L

    @Test
    fun validRecipientsExcludeBlockedOwnAndDuplicates() {
        val recipients = listOf(
            SosRecipient("A", "01712345678"),
            SosRecipient("A again", "+8801712345678"),
            SosRecipient("Own", "01812345678"),
            SosRecipient("Short", "12345"),
            SosRecipient("Blank", ""),
            SosRecipient("B", "+8801912345678")
        )
        val valid = SosHomeRules.validRecipients(recipients, ownPhone = "01812345678")
        assertEquals(listOf("A", "B"), valid.map { it.name })
        assertEquals("+8801712345678", valid[0].phoneNormalized)
    }

    @Test
    fun readinessNeedsRecipientsSmsAndLock() {
        assertEquals(
            SosHomeRules.Readiness.READY,
            SosHomeRules.readiness(2, smsGranted = true, lockReady = true)
        )
        assertEquals(
            SosHomeRules.Readiness.NO_RECIPIENTS,
            SosHomeRules.readiness(0, smsGranted = true, lockReady = true)
        )
        assertEquals(
            SosHomeRules.Readiness.SMS_OFF,
            SosHomeRules.readiness(2, smsGranted = false, lockReady = true)
        )
        assertEquals(
            SosHomeRules.Readiness.NO_LOCK,
            SosHomeRules.readiness(2, smsGranted = true, lockReady = false)
        )
        assertEquals(
            SosHomeRules.Readiness.CHECKING,
            SosHomeRules.readiness(null, smsGranted = true, lockReady = true)
        )
        assertEquals(
            SosHomeRules.Readiness.CHECKING,
            SosHomeRules.readiness(2, smsGranted = null, lockReady = true)
        )
    }

    @Test
    fun checkInExtendsFromMaxOfNowAndEnd() {
        // Early check-in: extends from the current end, never shortens.
        assertEquals(
            t0 + 90 * 60_000L,
            SosHomeRules.extendedEndMillis(t0, t0 + 30 * 60_000L, 60)
        )
        // Overdue check-in (inside grace): extends from now.
        assertEquals(
            t0 + 60 * 60_000L,
            SosHomeRules.extendedEndMillis(t0, t0 - 5 * 60_000L, 60)
        )
    }

    @Test
    fun minutesLeftRoundsUpAndOverdueIsExplicit() {
        assertEquals(1, SosHomeRules.minutesLeftCeil(t0, t0 + 30_000L))
        assertEquals(2, SosHomeRules.minutesLeftCeil(t0, t0 + 61_000L))
        assertEquals(0, SosHomeRules.minutesLeftCeil(t0, t0 - 1L))
        assertTrue(SosHomeRules.isOverdue(t0, t0 - 1L))
        assertFalse(SosHomeRules.isOverdue(t0, t0 + 1L))
    }

    @Test
    fun staleEscalatingExpiresPastSessionEndPlusGrace() {
        val end = t0 + 2 * 60 * 60_000L
        assertFalse(SosHomeRules.isStaleEscalating("ESCALATING", end, 0, end))
        assertTrue(SosHomeRules.isStaleEscalating("ESCALATING", end, 0, end + 1L))
        assertFalse(
            SosHomeRules.isStaleEscalating("ESCALATING", end, 10, end + 5 * 60_000L)
        )
        assertFalse(SosHomeRules.isStaleEscalating("LIVE", end, 0, end + 1L))
        assertTrue(SosHomeRules.isExpirable("LIVE", end, 10, end + 11 * 60_000L))
        assertTrue(SosHomeRules.isExpirable("ESCALATING", end, 0, end + 1L))
        assertFalse(SosHomeRules.isExpirable("CLOSED_SOS", end, 0, end + 1L))
    }

    @Test
    fun broadcastOutcomeBySentCount() {
        assertEquals(
            SosHomeRules.BroadcastOutcome.ALL_SENT,
            SosHomeRules.broadcastOutcome(3, 3)
        )
        assertEquals(
            SosHomeRules.BroadcastOutcome.PARTIAL,
            SosHomeRules.broadcastOutcome(1, 3)
        )
        assertEquals(
            SosHomeRules.BroadcastOutcome.NONE_SENT,
            SosHomeRules.broadcastOutcome(0, 3)
        )
        assertEquals(
            SosHomeRules.BroadcastOutcome.NO_RECIPIENTS,
            SosHomeRules.broadcastOutcome(0, 0)
        )
    }

    @Test
    fun watchDeadlineAlertsOncePerExactEnd() {
        val end = t0 + 60 * 60_000L
        assertEquals(
            SosHomeRules.WatchDeadlineAction.ALERT_CIRCLE,
            SosHomeRules.watchDeadlineAction("LIVE", end, end, null, end)
        )
        assertEquals(
            SosHomeRules.WatchDeadlineAction.ALREADY_ALERTED,
            SosHomeRules.watchDeadlineAction("LIVE", end, end, end, end + 60_000L)
        )
        // Extended: the old firing waits for the new end.
        assertEquals(
            SosHomeRules.WatchDeadlineAction.WAIT,
            SosHomeRules.watchDeadlineAction(
                "LIVE", end + 60 * 60_000L, end, null, end
            )
        )
        assertEquals(
            SosHomeRules.WatchDeadlineAction.WAIT,
            SosHomeRules.watchDeadlineAction("LIVE", end, end, null, end - 1L)
        )
        assertEquals(
            SosHomeRules.WatchDeadlineAction.DONE,
            SosHomeRules.watchDeadlineAction("CLOSED_SAFE", end, end, null, end)
        )
        assertEquals(
            SosHomeRules.WatchDeadlineAction.DONE,
            SosHomeRules.watchDeadlineAction("ESCALATING", end, end, null, end)
        )
        assertEquals(
            SosHomeRules.WatchDeadlineAction.DONE,
            SosHomeRules.watchDeadlineAction(null, null, end, null, end)
        )
    }

    @Test
    fun liveMirrorPushAbortsOnReadTimeout() {
        assertFalse(
            SosHomeRules.mirrorPushAllowed(
                "LIVE", mirrorReadTimedOut = true, isNewEnvelope = false
            )
        )
        assertTrue(
            SosHomeRules.mirrorPushAllowed(
                "LIVE", mirrorReadTimedOut = true, isNewEnvelope = true
            )
        )
        assertTrue(
            SosHomeRules.mirrorPushAllowed(
                "LIVE", mirrorReadTimedOut = false, isNewEnvelope = false
            )
        )
        // Clear/close writes are field deletes: safe blind.
        assertTrue(
            SosHomeRules.mirrorPushAllowed(
                "CLOSED_SAFE", mirrorReadTimedOut = true, isNewEnvelope = false
            )
        )
        assertTrue(
            SosHomeRules.mirrorPushAllowed(
                "EXPIRED", mirrorReadTimedOut = true, isNewEnvelope = false
            )
        )
    }
}
