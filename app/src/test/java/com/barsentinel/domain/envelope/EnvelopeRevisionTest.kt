package com.barsentinel.domain.envelope

import com.barsentinel.domain.compiler.Company
import com.barsentinel.domain.compiler.CompilerInput
import com.barsentinel.domain.compiler.Connectivity
import com.barsentinel.domain.compiler.Counterparty
import com.barsentinel.domain.compiler.EngagementCompiler
import com.barsentinel.domain.compiler.EngagementType
import com.barsentinel.domain.compiler.Invalidation
import com.barsentinel.domain.compiler.RiskTier
import com.barsentinel.domain.compiler.Travel
import com.barsentinel.domain.compiler.VenueFamiliarity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Envelope revision (Feature 2). Pins [nextVersion]: the version
 * increments by one, the status is PROPOSED, the schedule, area,
 * buddy and owner carry over, and the compiled fields come from the
 * new compile. Plus a check that the existing invalidation engine
 * treats a company→alone change as material (R-11).
 */
class EnvelopeRevisionTest {

    private fun previousVersion(): EnvelopeVersionData = EnvelopeVersionData(
        id = "env-1",
        ownerId = "owner-1",
        version = 2,
        status = "LIVE",
        type = "COURT_HEARING",
        venueCategory = "KNOWN_VENUE",
        areaLabel = "Court area",
        startEpochMillis = 1_700_000_000_000L,
        expectedEndEpochMillis = 1_700_000_360_000L,
        intervalMinutes = 30,
        graceMinutes = 10,
        tier = "STANDARD",
        rulesetVersion = "1.0.1",
        buddyId = "buddy-1",
        secondContactId = "contact-2",
        createdAtEpochMillis = 1_699_999_000_000L
    )

    private fun revisedInput(): CompilerInput = CompilerInput(
        engagementType = EngagementType.HOME_VISIT,
        venueFamiliarity = VenueFamiliarity.OTHER_PREMISES,
        finishesAfterDark = true,
        durationMinutes = 90,
        company = Company.ALONE,
        counterparty = Counterparty.FIRST_CONTACT,
        travel = Travel.OWN_TRANSPORT,
        connectivity = Connectivity.GOOD
    )

    @Test
    fun versionIncrementsByOneAndStatusIsProposed() {
        val input = revisedInput()
        val next = nextVersion(previousVersion(), input, EngagementCompiler.compile(input), now = 1_700_001_000_000L)
        assertEquals(3, next.version)
        assertEquals("PROPOSED", next.status)
    }

    @Test
    fun scheduleBuddyAndOwnerCarryOver() {
        val previous = previousVersion()
        val input = revisedInput()
        val next = nextVersion(previous, input, EngagementCompiler.compile(input), now = 1_700_001_000_000L)
        assertEquals(previous.id, next.id)
        assertEquals(previous.ownerId, next.ownerId)
        assertEquals(previous.startEpochMillis, next.startEpochMillis)
        assertEquals(previous.expectedEndEpochMillis, next.expectedEndEpochMillis)
        assertEquals(previous.graceMinutes, next.graceMinutes)
        assertEquals(previous.areaLabel, next.areaLabel)
        assertEquals(previous.buddyId, next.buddyId)
        assertEquals(previous.secondContactId, next.secondContactId)
        assertEquals(1_700_001_000_000L, next.createdAtEpochMillis)
    }

    @Test
    fun compiledFieldsComeFromTheNewCompile() {
        val input = revisedInput()
        val result = EngagementCompiler.compile(input)
        val next = nextVersion(previousVersion(), input, result, now = 1_700_001_000_000L)
        assertEquals("HOME_VISIT", next.type)
        assertEquals("OTHER_PREMISES", next.venueCategory)
        assertEquals(result.tier.name, next.tier)
        assertEquals(RiskTier.HIGH.name, next.tier)
        assertEquals(result.intervalMinutes, next.intervalMinutes)
        assertEquals(20, next.intervalMinutes)
        assertEquals(result.rulesetVersion, next.rulesetVersion)
        assertEquals(EngagementCompiler.RULESET_VERSION, next.rulesetVersion)
    }

    @Test
    fun companyChangeToAloneIsMaterial() {
        val original = CompilerInput(
            engagementType = EngagementType.COURT_HEARING,
            venueFamiliarity = VenueFamiliarity.KNOWN_VENUE,
            finishesAfterDark = false,
            durationMinutes = 60,
            company = Company.WITH_COLLEAGUE,
            counterparty = Counterparty.KNOWN,
            travel = Travel.OWN_TRANSPORT,
            connectivity = Connectivity.GOOD
        )
        val changed = original.copy(company = Company.ALONE)
        val diff = Invalidation.diff(
            original,
            changed,
            EngagementCompiler.compile(original),
            buddyChanged = false
        )
        assertEquals(listOf("company"), diff.changedFields)
        assertTrue(diff.newlyRequired.any { it.ruleId == "R-11" })
        assertTrue(diff.isMaterial)
        assertTrue(diff.reacceptanceRequired)
    }
}
