package com.barsentinel.domain.compiler

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Invalidation behaviour (spec §7). The 5 suite cases run through
 * [ScenarioSuite]; the buddy-change rule (R-12) and the no-change case are
 * covered here as additional unit tests, plus direct tests that a tier
 * change and an interval change are each material on their own.
 */
class InvalidationTest {

    @Test
    fun suiteInvalidationCasesPass() {
        val outcomes = ScenarioSuite.invalidationCases.map { ScenarioSuite.runInvalidationCase(it) }
        val failures = outcomes.filter { !it.passed }
        assertTrue(
            "Failing cases: ${failures.joinToString { "${it.id} (${it.detail})" }}",
            failures.isEmpty()
        )
    }

    @Test
    fun buddyChangeFiresR12AndVoidsAcceptance() {
        val original = CompilerInput(
            engagementType = EngagementType.HOME_VISIT,
            venueFamiliarity = VenueFamiliarity.OTHER_PREMISES,
            finishesAfterDark = false,
            durationMinutes = 60,
            company = Company.ALONE,
            counterparty = Counterparty.KNOWN,
            travel = Travel.OWN_TRANSPORT,
            connectivity = Connectivity.GOOD
        )
        val diff = Invalidation.diff(
            original,
            original,
            EngagementCompiler.compile(original),
            buddyChanged = true
        )
        assertEquals(listOf("buddy"), diff.changedFields)
        assertEquals(listOf("R-12"), diff.newlyRequired.map { it.ruleId })
        assertTrue(diff.isMaterial)
        assertTrue(diff.reacceptanceRequired)
    }

    @Test
    fun noChangeProducesAnEmptyImmaterialDiff() {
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
        val diff = Invalidation.diff(
            original,
            original,
            EngagementCompiler.compile(original),
            buddyChanged = false
        )
        assertTrue(diff.changedFields.isEmpty())
        assertTrue(diff.invalidated.isEmpty())
        assertTrue(diff.newlyRequired.isEmpty())
        assertFalse(diff.tierChanged)
        assertFalse(diff.intervalChanged)
        assertFalse(diff.isMaterial)
        assertFalse(diff.reacceptanceRequired)
    }

    @Test
    fun intervalChangeAloneIsMaterial() {
        val original = CompilerInput(
            engagementType = EngagementType.CLIENT_MEETING,
            venueFamiliarity = VenueFamiliarity.KNOWN_VENUE,
            finishesAfterDark = false,
            durationMinutes = 60,
            company = Company.WITH_COLLEAGUE,
            counterparty = Counterparty.KNOWN,
            travel = Travel.OWN_TRANSPORT,
            connectivity = Connectivity.POOR
        )
        val changed = original.copy(connectivity = Connectivity.GOOD)
        val diff = Invalidation.diff(
            original,
            changed,
            EngagementCompiler.compile(original),
            buddyChanged = false
        )
        assertEquals(listOf("R-08"), diff.invalidated.map { it.ruleId })
        assertFalse(diff.tierChanged)
        assertTrue(diff.intervalChanged)
        assertTrue(diff.isMaterial)
        assertTrue(diff.reacceptanceRequired)
    }

    @Test
    fun tierChangeAloneIsMaterial() {
        val original = CompilerInput(
            engagementType = EngagementType.CLIENT_MEETING,
            venueFamiliarity = VenueFamiliarity.FIRST_VISIT,
            finishesAfterDark = false,
            durationMinutes = 60,
            company = Company.ALONE,
            counterparty = Counterparty.FIRST_CONTACT,
            travel = Travel.OWN_TRANSPORT,
            connectivity = Connectivity.GOOD
        )
        val changed = original.copy(venueFamiliarity = VenueFamiliarity.OTHER_PREMISES)
        val diff = Invalidation.diff(
            original,
            changed,
            EngagementCompiler.compile(original),
            buddyChanged = false
        )
        assertTrue(diff.tierChanged)
        assertFalse(diff.intervalChanged)
        assertTrue(diff.isMaterial)
        assertTrue(diff.reacceptanceRequired)
    }

    @Test
    fun firstVisitAloneFirstContactDoesNotEscalate() {
        val input = CompilerInput(
            engagementType = EngagementType.CLIENT_MEETING,
            venueFamiliarity = VenueFamiliarity.FIRST_VISIT,
            finishesAfterDark = false,
            durationMinutes = 60,
            company = Company.ALONE,
            counterparty = Counterparty.FIRST_CONTACT,
            travel = Travel.OWN_TRANSPORT,
            connectivity = Connectivity.GOOD
        )
        val result = EngagementCompiler.compile(input)
        assertEquals(RiskTier.STANDARD, result.tier)
        assertTrue(result.precautions.any { it.ruleId == "R-04" })
    }
}
