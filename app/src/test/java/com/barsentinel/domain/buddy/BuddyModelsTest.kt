package com.barsentinel.domain.buddy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Buddy domain tests: phone normalisation, proposal transitions and the
 * missed-check-in rule. Pure Kotlin — the Firestore layer only stores
 * what these rules allow.
 */
class BuddyModelsTest {

    // PhoneNormalization

    @Test
    fun bangladeshiMobileBecomesPlus880() {
        assertEquals("+8801712345678", PhoneNormalization.normalize("01712345678"))
    }

    @Test
    fun bangladeshiMobileWithSpacesAndDashesNormalises() {
        assertEquals("+8801712345678", PhoneNormalization.normalize("0171-234 5678"))
    }

    @Test
    fun alreadyNormalisedBangladeshiNumberIsUnchanged() {
        assertEquals("+8801712345678", PhoneNormalization.normalize("+8801712345678"))
    }

    @Test
    fun bangladeshiNumberWithCountryCodeWithoutPlusNormalises() {
        assertEquals("+8801712345678", PhoneNormalization.normalize("8801712345678"))
    }

    @Test
    fun numberWithBracketsNormalises() {
        assertEquals("+8801712345678", PhoneNormalization.normalize("(0171) 2345678"))
    }

    @Test
    fun nonBangladeshiNumberKeepsItsPlusAndDigits() {
        assertEquals("+14155552671", PhoneNormalization.normalize("+1 (415) 555-2671"))
    }

    @Test
    fun emptyNumberStaysEmpty() {
        assertEquals("", PhoneNormalization.normalize(""))
    }

    @Test
    fun lettersAreDropped() {
        assertEquals("+8801712345678", PhoneNormalization.normalize("0171abc2345678"))
    }

    // ProposalTransitions

    @Test
    fun pendingCanBeAccepted() {
        assertTrue(ProposalTransitions.canAccept(ProposalStatus.PENDING))
    }

    @Test
    fun acceptedCannotBeAcceptedAgain() {
        assertFalse(ProposalTransitions.canAccept(ProposalStatus.ACCEPTED))
    }

    @Test
    fun declinedCannotBeAccepted() {
        assertFalse(ProposalTransitions.canAccept(ProposalStatus.DECLINED))
    }

    @Test
    fun pendingCanBeDeclined() {
        assertTrue(ProposalTransitions.canDecline(ProposalStatus.PENDING))
    }

    @Test
    fun acceptedCannotBeDeclined() {
        assertFalse(ProposalTransitions.canDecline(ProposalStatus.ACCEPTED))
    }

    @Test
    fun declinedCannotBeDeclinedAgain() {
        assertFalse(ProposalTransitions.canDecline(ProposalStatus.DECLINED))
    }

    @Test
    fun pendingIsNotDecided() {
        assertFalse(ProposalTransitions.isDecided(ProposalStatus.PENDING))
    }

    @Test
    fun acceptedIsDecided() {
        assertTrue(ProposalTransitions.isDecided(ProposalStatus.ACCEPTED))
    }

    @Test
    fun declinedIsDecided() {
        assertTrue(ProposalTransitions.isDecided(ProposalStatus.DECLINED))
    }

    // MissedCheckIn

    private fun liveMirror(nextDue: Long?): EnvelopeMirror = EnvelopeMirror(
        envelopeId = "env-1",
        advocateUid = "advocate-1",
        buddyUid = "buddy-1",
        status = "LIVE",
        lastCheckInAtEpochMillis = 1_000L,
        nextCheckInDueEpochMillis = nextDue,
        sosAtEpochMillis = null,
        sosCategory = null,
        lastKnownLat = null,
        lastKnownLng = null,
        updatedAtEpochMillis = 1_000L
    )

    @Test
    fun missedWhenPastDuePlusGrace() {
        val mirror = liveMirror(nextDue = 10_000L)
        assertTrue(MissedCheckIn.isMissed(mirror, 10_000L + 5 * 60_000L + 1L, 5))
    }

    @Test
    fun notMissedWithinGrace() {
        val mirror = liveMirror(nextDue = 10_000L)
        assertFalse(MissedCheckIn.isMissed(mirror, 10_000L + 5 * 60_000L - 1L, 5))
    }

    @Test
    fun notMissedExactlyAtDuePlusGrace() {
        val mirror = liveMirror(nextDue = 10_000L)
        assertFalse(MissedCheckIn.isMissed(mirror, 10_000L + 5 * 60_000L, 5))
    }

    @Test
    fun notMissedBeforeDue() {
        val mirror = liveMirror(nextDue = 100_000L)
        assertFalse(MissedCheckIn.isMissed(mirror, 50_000L, 5))
    }

    @Test
    fun notMissedWhenNoDueSet() {
        val mirror = liveMirror(nextDue = null)
        assertFalse(MissedCheckIn.isMissed(mirror, 1_000_000L, 5))
    }

    @Test
    fun notMissedWhenClosed() {
        val mirror = liveMirror(nextDue = 10_000L).copy(status = "CLOSED_SAFE")
        assertFalse(MissedCheckIn.isMissed(mirror, 1_000_000L, 5))
    }

    @Test
    fun notMissedWhenEscalating() {
        val mirror = liveMirror(nextDue = 10_000L).copy(status = "ESCALATING")
        assertFalse(MissedCheckIn.isMissed(mirror, 1_000_000L, 5))
    }

    @Test
    fun zeroGraceMissesRightAfterDue() {
        val mirror = liveMirror(nextDue = 10_000L)
        assertTrue(MissedCheckIn.isMissed(mirror, 10_001L, 0))
    }

    @Test
    fun graceComesFromProposalThenMirror() {
        val mirror = liveMirror(nextDue = 10_000L).copy(graceMinutes = 7)
        assertEquals(7, MissedCheckIn.graceFor(null, mirror))
        assertEquals(DEFAULT_GRACE_MINUTES, MissedCheckIn.graceFor(null, liveMirror(1L)))
    }

    @Test
    fun staleSosAtDoesNotPresentAsActiveSos() {
        val closed = liveMirror(nextDue = null).copy(
            status = "CLOSED_SAFE", sosAtEpochMillis = 123L
        )
        assertFalse(SosPresentation.isActiveSos(closed))
        assertFalse(SosPresentation.shouldShowSosLocation(closed))
        val escalating = closed.copy(status = "ESCALATING")
        assertTrue(SosPresentation.isActiveSos(escalating))
    }

    @Test
    fun proposalPayloadClampsToRulesCaps() {
        val proposal = Proposal(
            id = "p1", envelopeId = "e1", version = 1,
            advocateUid = "u1", advocateName = "N".repeat(250),
            buddyPhone = "+8801712345678",
            envelopeType = "T".repeat(80), areaLabel = "A".repeat(600),
            startEpochMillis = 1L, expectedEndEpochMillis = 2L,
            intervalMinutes = 99_999, graceMinutes = -5,
            tier = "H".repeat(80), createdAtEpochMillis = 1L
        )
        val clamped = ProposalPayloadCaps.clamped(proposal)
        assertEquals(200, clamped.advocateName.length)
        assertEquals(50, clamped.envelopeType.length)
        assertEquals(500, clamped.areaLabel.length)
        assertEquals(10_080, clamped.intervalMinutes)
        assertEquals(0, clamped.graceMinutes)
        assertEquals(50, clamped.tier.length)
        // Under-cap values and a null grace pass through untouched.
        val ok = proposal.copy(
            advocateName = "Advocate", envelopeType = "COURT_HEARING",
            areaLabel = "CMM Court", intervalMinutes = 0,
            graceMinutes = null, tier = "HIGH"
        )
        val clampedOk = ProposalPayloadCaps.clamped(ok)
        assertEquals("Advocate", clampedOk.advocateName)
        assertEquals(1, clampedOk.intervalMinutes)
        assertEquals(null, clampedOk.graceMinutes)
    }

    @Test
    fun missedEpisodeKeyUsesNextDue() {
        assertEquals(
            "env-1:10000",
            MissedCheckIn.episodeKey("env-1", liveMirror(nextDue = 10_000L))
        )
    }
}
