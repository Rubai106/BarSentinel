package com.barsentinel.domain.incident

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Incident report rules (spec §13). Pure Kotlin, no Room: validation
 * and the narrative builder run here exactly as the form screen uses
 * them.
 */
class IncidentReportTest {

    private fun form(
        type: String = "Threat",
        timeText: String = "Yesterday evening, around 9pm",
        location: String = "Bar area, Dhaka",
        impact: String = "Left early",
        description: String = "A man blocked the exit and shouted at me.",
        followUp: String = "Talk it through with my buddy.",
        evidenceIds: List<String> = listOf("ev-1", "ev-2")
    ) = IncidentForm(type, timeText, location, impact, description, followUp, evidenceIds)

    @Test
    fun validationFailsWhenTypeIsBlank() {
        val errors = validate(form(type = "   "))
        assertTrue(errors.isNotEmpty())
    }

    @Test
    fun validationFailsWhenTimeIsBlank() {
        val errors = validate(form(timeText = ""))
        assertTrue(errors.isNotEmpty())
    }

    @Test
    fun validationPassesWithTypeAndTime() {
        assertTrue(validate(form()).isEmpty())
    }

    @Test
    fun buildNarrativeContainsEveryFieldValueVerbatim() {
        val input = form()
        val narrative = buildNarrative(input)
        // The five labelled lines. Type is not a narrative line: it is
        // stored as the record's category.
        assertTrue(narrative.contains(input.timeText))
        assertTrue(narrative.contains(input.location))
        assertTrue(narrative.contains(input.impact))
        assertTrue(narrative.contains(input.description))
        assertTrue(narrative.contains(input.followUp))
        assertTrue(narrative.contains("Time: ${input.timeText}"))
        assertTrue(narrative.contains("What happened: ${input.description}"))
    }

    @Test
    fun evidenceIdsSurviveCsvRoundTrip() {
        val ids = listOf("ev-1", "ev-2", "ev-3")
        val csv = evidenceIdsToCsv(ids)
        assertEquals("ev-1,ev-2,ev-3", csv)
        assertEquals(ids, evidenceIdsFromCsv(csv))
    }

    @Test
    fun evidenceIdsFromCsvIsEmptyForBlankCsv() {
        assertEquals(emptyList<String>(), evidenceIdsFromCsv(""))
    }
}
