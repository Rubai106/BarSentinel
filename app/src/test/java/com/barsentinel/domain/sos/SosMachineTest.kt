package com.barsentinel.domain.sos

import com.barsentinel.domain.timeline.TimelineChain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SOS state machine tests. Pure Kotlin, no Android — the machine takes
 * the current time as a parameter, so every transition is driven exactly.
 */
class SosMachineTest {

    private val t0 = 1_700_000_000_000L

    @Test
    fun startsIdleAndHoldMovesToHolding() {
        val machine = SosMachine()
        assertEquals(SosPhase.IDLE, machine.phase)
        assertTrue(machine.startHold(t0))
        assertEquals(SosPhase.HOLDING, machine.phase)
    }

    @Test
    fun startHoldOnlyFromIdle() {
        val machine = SosMachine()
        assertTrue(machine.startHold(t0))
        assertFalse(machine.startHold(t0 + 100L))
        assertEquals(SosPhase.HOLDING, machine.phase)
    }

    @Test
    fun holdCompletesOnlyAfterThreeSeconds() {
        val machine = SosMachine()
        machine.startHold(t0)
        assertFalse(machine.holdComplete(t0 + 2_999L))
        assertFalse(machine.completeHold(t0 + 2_999L))
        assertEquals(SosPhase.HOLDING, machine.phase)
        assertTrue(machine.holdComplete(t0 + 3_000L))
        assertTrue(machine.completeHold(t0 + 3_000L))
        assertEquals(SosPhase.AUTHENTICATING, machine.phase)
    }

    @Test
    fun holdProgressRunsZeroToOne() {
        val machine = SosMachine()
        assertEquals(0f, machine.holdProgress(t0), 0.001f)
        machine.startHold(t0)
        assertEquals(0f, machine.holdProgress(t0), 0.001f)
        assertEquals(0.5f, machine.holdProgress(t0 + 1_500L), 0.001f)
        assertEquals(1f, machine.holdProgress(t0 + 3_000L), 0.001f)
        assertEquals(1f, machine.holdProgress(t0 + 9_000L), 0.001f)
    }

    @Test
    fun releasingEarlyAbortsTheHold() {
        val machine = SosMachine()
        machine.startHold(t0)
        assertTrue(machine.releaseHold())
        assertEquals(SosPhase.IDLE, machine.phase)
        assertEquals(0f, machine.holdProgress(t0 + 1_000L), 0.001f)
        // A fresh hold can start after the aborted one.
        assertTrue(machine.startHold(t0 + 2_000L))
    }

    @Test
    fun authSucceededArmsOnlyFromAuthenticating() {
        val machine = SosMachine()
        assertFalse(machine.authSucceeded(t0))
        machine.startHold(t0)
        machine.completeHold(t0 + 3_000L)
        assertTrue(machine.authSucceeded(t0 + 3_100L))
        assertEquals(SosPhase.ARMED, machine.phase)
    }

    @Test
    fun authFailedReturnsToIdle() {
        val machine = SosMachine()
        machine.startHold(t0)
        machine.completeHold(t0 + 3_000L)
        assertTrue(machine.authFailed())
        assertEquals(SosPhase.IDLE, machine.phase)
        assertTrue(machine.startHold(t0 + 4_000L))
    }

    @Test
    fun cancelDuringWindowCancelsAndNothingCanSend() {
        val machine = SosMachine()
        machine.startHold(t0)
        machine.completeHold(t0 + 3_000L)
        machine.authSucceeded(t0 + 3_100L)
        assertTrue(machine.cancel())
        assertEquals(SosPhase.CANCELLED, machine.phase)
        assertFalse(machine.markSent())
        assertFalse(machine.windowExpired(t0 + 100_000L))
    }

    @Test
    fun cancelOnlyFromArmed() {
        val machine = SosMachine()
        assertFalse(machine.cancel())
        machine.startHold(t0)
        assertFalse(machine.cancel())
    }

    @Test
    fun sendOnlyFromArmedAfterAuthSucceeded() {
        val machine = SosMachine()
        // Never armed: no path to SENT.
        assertFalse(machine.markSent())
        machine.startHold(t0)
        assertFalse(machine.markSent())
        machine.completeHold(t0 + 3_000L)
        // Authenticated but not yet armed: still no send.
        assertFalse(machine.markSent())
        machine.authSucceeded(t0 + 3_100L)
        assertTrue(machine.markSent())
        assertEquals(SosPhase.SENT, machine.phase)
    }

    @Test
    fun cancelWindowCountsDownFromSettingsAndThenExpires() {
        val machine = SosMachine(windowSeconds = 5)
        machine.startHold(t0)
        machine.completeHold(t0 + 3_000L)
        machine.authSucceeded(t0 + 3_100L)
        assertEquals(5_000L, machine.cancelWindowRemainingMillis(t0 + 3_100L))
        assertEquals(2_000L, machine.cancelWindowRemainingMillis(t0 + 6_100L))
        assertFalse(machine.windowExpired(t0 + 8_099L))
        assertTrue(machine.windowExpired(t0 + 8_100L))
        assertEquals(0L, machine.cancelWindowRemainingMillis(t0 + 9_000L))
    }

    @Test
    fun customWindowLengthIsHonoured() {
        val machine = SosMachine(windowSeconds = 10)
        machine.startHold(t0)
        machine.completeHold(t0 + 3_000L)
        machine.authSucceeded(t0 + 3_100L)
        assertFalse(machine.windowExpired(t0 + 8_100L))
        assertTrue(machine.windowExpired(t0 + 13_100L))
    }

    @Test
    fun resetAllowsAFreshSosAfterSentOrCancelled() {
        val sent = SosMachine()
        sent.startHold(t0)
        sent.completeHold(t0 + 3_000L)
        sent.authSucceeded(t0 + 3_100L)
        sent.markSent()
        assertTrue(sent.reset())
        assertEquals(SosPhase.IDLE, sent.phase)

        val cancelled = SosMachine()
        cancelled.startHold(t0)
        cancelled.completeHold(t0 + 3_000L)
        cancelled.authSucceeded(t0 + 3_100L)
        cancelled.cancel()
        assertTrue(cancelled.reset())
        assertEquals(SosPhase.IDLE, cancelled.phase)
        assertFalse(cancelled.reset())
    }

    @Test
    fun tapFromIdleReachesAuthenticating() {
        val machine = SosMachine()
        assertTrue(machine.tapToAuthenticate(t0))
        assertEquals(SosPhase.AUTHENTICATING, machine.phase)
    }

    @Test
    fun tapOnlyFromIdle() {
        val machine = SosMachine()
        machine.startHold(t0)
        assertFalse(machine.tapToAuthenticate(t0 + 100L))
        assertEquals(SosPhase.HOLDING, machine.phase)
        machine.completeHold(t0 + 3_000L)
        assertFalse(machine.tapToAuthenticate(t0 + 3_100L))
        assertEquals(SosPhase.AUTHENTICATING, machine.phase)
        machine.authSucceeded(t0 + 3_200L)
        assertFalse(machine.tapToAuthenticate(t0 + 3_300L))
        assertEquals(SosPhase.ARMED, machine.phase)
        machine.cancel()
        assertFalse(machine.tapToAuthenticate(t0 + 3_400L))
        assertEquals(SosPhase.CANCELLED, machine.phase)
    }

    @Test
    fun tapThenAuthArmsAndSendsExactlyLikeTheHoldPath() {
        val machine = SosMachine()
        assertTrue(machine.tapToAuthenticate(t0))
        // A tap alone cannot send: auth must still succeed first.
        assertFalse(machine.markSent())
        assertTrue(machine.authSucceeded(t0 + 100L))
        assertEquals(SosPhase.ARMED, machine.phase)
        assertEquals(5_000L, machine.cancelWindowRemainingMillis(t0 + 100L))
        assertTrue(machine.windowExpired(t0 + 5_100L))
        assertTrue(machine.markSent())
        assertEquals(SosPhase.SENT, machine.phase)
        assertTrue(machine.reset())
        assertEquals(SosPhase.IDLE, machine.phase)
    }

    @Test
    fun tapThenCancelDuringWindowSendsAndRecordsNothing() {
        val machine = SosMachine()
        machine.tapToAuthenticate(t0)
        machine.authSucceeded(t0 + 100L)
        assertTrue(machine.cancel())
        assertEquals(SosPhase.CANCELLED, machine.phase)
        assertFalse(machine.markSent())
        assertFalse(machine.windowExpired(t0 + 100_000L))
    }

    @Test
    fun tapThenAuthFailedReturnsToIdle() {
        val machine = SosMachine()
        machine.tapToAuthenticate(t0)
        assertTrue(machine.authFailed())
        assertEquals(SosPhase.IDLE, machine.phase)
        assertTrue(machine.tapToAuthenticate(t0 + 1_000L))
    }

    @Test
    fun sosTimelineEventTypeFollowsTheExistingPattern() {
        assertEquals("SOS", TimelineChain.SOS)
    }

    @Test
    fun recipientsBuddyFirstThenTrustedDeduplicatedByNormalisedNumber() {
        val recipients = resolveSosRecipients(
            buddyName = "Rahim",
            buddyPhone = "01712345678",
            trustedContacts = listOf(
                SosRecipient("Rahim Again", "01712345678"),
                SosRecipient("Karim", "+8801912345678"),
                SosRecipient("No Number", "")
            )
        )
        assertEquals(2, recipients.size)
        assertEquals("Rahim", recipients[0].name)
        assertEquals("+8801712345678", recipients[0].phoneNormalized)
        assertEquals("Karim", recipients[1].name)
        assertEquals("+8801912345678", recipients[1].phoneNormalized)
    }

    @Test
    fun recipientsEmptyWithoutBuddyOrContacts() {
        val recipients = resolveSosRecipients(null, null, emptyList())
        assertTrue(recipients.isEmpty())
    }

    @Test
    fun sosMessageCarriesNameCategoryAndMapsLink() {
        val message = buildSosMessage(
            advocateName = "Samin",
            category = "Unsafe",
            timeEpochMillis = t0,
            location = SosLocation(23.8103, 90.4125)
        )
        assertTrue(message.startsWith("BarSentinel SOS: Samin needs help. Unsafe. "))
        assertTrue(message.contains("https://maps.google.com/?q=23.8103,90.4125"))
        assertTrue(message.endsWith("Automated alert; delivery not guaranteed."))
    }

    @Test
    fun sosMessageStatesLocationUnavailableWhenNoFix() {
        val message = buildSosMessage(
            advocateName = "Samin",
            category = "Medical",
            timeEpochMillis = t0,
            location = null
        )
        assertTrue(message.contains("Location: unavailable."))
        assertTrue(message.contains("Medical."))
        assertTrue(message.endsWith("Automated alert; delivery not guaranteed."))
    }
}
