package com.barsentinel.domain.incident

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        // Stored as JSON now; every field round-trips exactly.
        val fields = parseNarrativeFields(narrative)
        assertEquals(input.timeText, fields[IncidentNarrativeKeys.TIME])
        assertEquals(input.description, fields[IncidentNarrativeKeys.DESCRIPTION])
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

    @Test
    fun validationRequiresDescriptionWithCode() {
        assertEquals(
            listOf(IncidentError.DESCRIPTION_REQUIRED),
            validate(form(description = "  "))
        )
        assertEquals(
            listOf(IncidentError.TYPE_REQUIRED),
            validate(form(type = ""))
        )
    }

    @Test
    fun multilineFieldsSurviveJsonRoundTrip() {
        val input = form(
            description = "First line.\nSecond line with \"quotes\" and Time: a label.\nThird.",
            followUp = "Call buddy.\nThen chamber."
        )
        val fields = parseNarrativeFields(buildNarrative(input))
        assertEquals(input.description, fields[IncidentNarrativeKeys.DESCRIPTION])
        assertEquals(input.followUp, fields[IncidentNarrativeKeys.FOLLOW_UP])
    }

    @Test
    fun legacyLabelledNarrativeKeepsContinuationLines() {
        val legacy = "Time: Yesterday 9pm\nBroad location: Court area\n" +
            "Impact: Left early\nWhat happened: Line one.\nLine two.\n" +
            "Follow-up needs: None"
        val fields = parseNarrativeFields(legacy)
        assertEquals("Yesterday 9pm", fields[IncidentNarrativeKeys.TIME])
        assertEquals("Line one.\nLine two.", fields[IncidentNarrativeKeys.DESCRIPTION])
        assertEquals("None", fields[IncidentNarrativeKeys.FOLLOW_UP])
    }
    @Test
    fun unfiledIdsAreDistinctFromEnvelopeIds() {
        val id = UnfiledIncident.newId("123e4567-e89b-12d3-a456-426614174000")
        assertEquals("unfiled-123e4567-e89b-12d3-a456-426614174000", id)
        assertTrue(UnfiledIncident.isUnfiled(id))
        // A bare envelope UUID, the empty string and the bare prefix
        // are not unfiled reports.
        assertFalse(UnfiledIncident.isUnfiled("123e4567-e89b-12d3-a456-426614174000"))
        assertFalse(UnfiledIncident.isUnfiled(""))
        assertFalse(UnfiledIncident.isUnfiled(UnfiledIncident.PREFIX))
        // Route- and filename-safe: no colon, slash or comma.
        assertFalse(id.any { it == ':' || it == '/' || it == ',' })
    }
}
