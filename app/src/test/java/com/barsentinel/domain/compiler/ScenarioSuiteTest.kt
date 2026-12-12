package com.barsentinel.domain.compiler

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Gate G1 at unit-test level. The cases live in [ScenarioSuite] (main
 * source) and run here and in CI only — there is no in-app scenario
 * tester. This test asserts the suite passes 33/33 against the
 * shipped ruleset, plus the engine properties the suite alone does
 * not cover.
 */
class ScenarioSuiteTest {

    @Test
    fun suiteHas33Cases() {
        assertEquals(28, ScenarioSuite.compileCases.size)
        assertEquals(5, ScenarioSuite.invalidationCases.size)
        assertEquals(33, ScenarioSuite.totalCases)
    }

    @Test
    fun all33CasesPass() {
        val outcomes = ScenarioSuite.runAll()
        val failures = outcomes.filter { !it.passed }
        assertTrue(
            "Failing cases: ${failures.joinToString { "${it.id} (${it.detail})" }}",
            failures.isEmpty()
        )
    }

    @Test
    fun conflictingIntervalsResolveToStrictestWithVisibleNote() {
        val input = CompilerInput(
            engagementType = EngagementType.CLIENT_MEETING,
            venueFamiliarity = VenueFamiliarity.KNOWN_VENUE,
            finishesAfterDark = true,
            durationMinutes = 60,
            company = Company.WITH_COLLEAGUE,
            counterparty = Counterparty.PREVIOUSLY_DIFFICULT,
            travel = Travel.OWN_TRANSPORT,
            connectivity = Connectivity.POOR
        )
        val result = EngagementCompiler.compile(input)
        assertEquals(15, result.intervalMinutes)
        assertEquals(1, result.conflictNotes.size)
        val note = result.conflictNotes.single()
        assertEquals("R-05", note.winnerRuleId)
        assertEquals(15, note.intervalMinutes)
        assertEquals(20, note.overriddenIntervalMinutes)
        assertEquals(listOf("R-02", "R-08"), note.overriddenRuleIds)
    }

    @Test
    fun compilationIsDeterministic() {
        val input = CompilerInput(
            engagementType = EngagementType.HOME_VISIT,
            venueFamiliarity = VenueFamiliarity.FIRST_VISIT,
            finishesAfterDark = true,
            durationMinutes = 60,
            company = Company.ALONE,
            counterparty = Counterparty.FIRST_CONTACT,
            travel = Travel.OWN_TRANSPORT,
            connectivity = Connectivity.GOOD
        )
        assertEquals(EngagementCompiler.compile(input), EngagementCompiler.compile(input))
    }

    @Test
    fun r09StandardDefaultsSuppressedWhenRequiredRuleFires() {
        // Hearing at a known venue normally yields R-09 (standard
        // defaults, buddy optional). A Required rule on the same plan
        // (here R-05, previously difficult counterparty) suppresses
        // it: "standard defaults" next to a Required precaution would
        // contradict it.
        val hearing = CompilerInput(
            engagementType = EngagementType.COURT_HEARING,
            venueFamiliarity = VenueFamiliarity.KNOWN_VENUE,
            finishesAfterDark = false,
            durationMinutes = 60,
            company = Company.WITH_COLLEAGUE,
            counterparty = Counterparty.KNOWN,
            travel = Travel.OWN_TRANSPORT,
            connectivity = Connectivity.GOOD
        )
        assertTrue(
            EngagementCompiler.compile(hearing).precautions
                .any { it.ruleId == "R-09" }
        )
        val withRequired = EngagementCompiler.compile(
            hearing.copy(counterparty = Counterparty.PREVIOUSLY_DIFFICULT)
        )
        assertTrue(withRequired.precautions.any { it.ruleId == "R-05" })
        assertTrue(withRequired.precautions.none { it.ruleId == "R-09" })
    }

    @Test
    fun unansweredCounterpartyIsAValidInput() {
        val input = CompilerInput(
            engagementType = EngagementType.CLIENT_MEETING,
            venueFamiliarity = VenueFamiliarity.KNOWN_VENUE,
            finishesAfterDark = false,
            durationMinutes = 60,
            company = Company.WITH_COLLEAGUE,
            counterparty = null,
            travel = Travel.OWN_TRANSPORT,
            connectivity = Connectivity.GOOD
        )
        val result = EngagementCompiler.compile(input)
        assertTrue(result.precautions.none { it.ruleId == "R-04" || it.ruleId == "R-05" })
    }
}
