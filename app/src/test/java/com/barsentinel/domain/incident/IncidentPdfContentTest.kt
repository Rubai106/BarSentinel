package com.barsentinel.domain.incident

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Incident PDF content (job-list #34). Pure Kotlin: the printable
 * sections are built from the stored record only — nothing is
 * invented, and the document is labelled only as generated from the
 * stored record.
 */
class IncidentPdfContentTest {

    private val labels = IncidentPdfLabels(
        title = "Incident report",
        sourceNote = "Generated from the stored record on this phone. Not submitted anywhere.",
        detailsHeading = "Details",
        categoryLabel = "Type",
        timeLabel = "Time",
        locationLabel = "Broad location",
        impactLabel = "Impact",
        whatHappenedLabel = "What happened",
        followUpHeading = "Follow-up",
        evidenceHeading = "Attached evidence",
        notRecorded = "Not recorded",
        noneAttached = "None attached."
    )

    private fun record(
        narrative: String = "Time: Yesterday evening, around 9pm\n" +
            "Broad location: Bar area, Dhaka\n" +
            "Impact: Left early\n" +
            "What happened: A man blocked the exit and shouted at me.\n" +
            "Follow-up needs: Talk it through with my buddy.",
        outcome: String? = "Talk it through with my buddy.",
        evidenceFileReferences: List<String> = listOf("photo-1.jpg", "note-1.txt")
    ) = IncidentPdfRecord(
        envelopeId = "env-1",
        categoryLabel = "Threat",
        envelopeLine = "Check-in · Bar area, Dhaka",
        narrative = narrative,
        outcome = outcome,
        evidenceFileReferences = evidenceFileReferences
    )

    @Test
    fun allExpectedSectionsPresent() {
        val content = IncidentPdfContentBuilder.build(record(), labels)
        assertEquals("Incident report", content.title)
        assertEquals("Check-in · Bar area, Dhaka", content.envelopeLine)
        val headings = content.sections.map { it.heading }
        assertEquals(listOf("Details", "Follow-up", "Attached evidence"), headings)

        val details = content.sections[0].lines
        assertEquals(
            listOf("Type", "Time", "Broad location", "Impact", "What happened"),
            details.map { it.label }
        )
        assertEquals("Threat", details[0].value)
        assertEquals("Yesterday evening, around 9pm", details[1].value)
        assertEquals("Bar area, Dhaka", details[2].value)
        assertEquals("Left early", details[3].value)
        assertEquals("A man blocked the exit and shouted at me.", details[4].value)

        assertEquals(
            listOf("Talk it through with my buddy."),
            content.sections[1].lines.map { it.value }
        )
        assertEquals(
            listOf("photo-1.jpg", "note-1.txt"),
            content.sections[2].lines.map { it.value }
        )
    }

    @Test
    fun noAiWordingAnywhereInOutput() {
        val content = IncidentPdfContentBuilder.build(record(), labels)
        val text = content.allText()
        // The two-letter word on its own, in any case — not a substring
        // of an ordinary word such as "Details" or "Attached".
        assertFalse(text.contains(Regex("(?i)\\bAI\\b")))
        assertFalse(text.contains("AI-generated"))
        assertFalse(text.contains("AI generated"))
        assertTrue(text.contains("Generated from the stored record"))
    }

    @Test
    fun missingOptionalFieldsDoNotCrashAndInventNothing() {
        val content = IncidentPdfContentBuilder.build(
            record(
                narrative = "Time: Yesterday\nBroad location: \nImpact: \nWhat happened: \nFollow-up needs: ",
                outcome = null,
                evidenceFileReferences = emptyList()
            ),
            labels
        )
        val details = content.sections[0].lines
        assertEquals("Yesterday", details[1].value)
        // Blank optional fields get the honest marker, never a made-up value.
        assertEquals("Not recorded", details[2].value)
        assertEquals("Not recorded", details[3].value)
        assertEquals("Not recorded", details[4].value)
        // No follow-up was stored, so there is no follow-up section at all.
        assertEquals(listOf("Details", "Attached evidence"), content.sections.map { it.heading })
        assertEquals(listOf("None attached."), content.sections[1].lines.map { it.value })
    }

    @Test
    fun emptyNarrativeStillBuilds() {
        val content = IncidentPdfContentBuilder.build(
            record(narrative = "", outcome = null, evidenceFileReferences = emptyList()),
            labels
        )
        assertEquals(listOf("Details", "Attached evidence"), content.sections.map { it.heading })
        assertTrue(content.sections[0].lines.all { it.value == "Threat" || it.value == "Not recorded" })
    }

    @Test
    fun onlyStoredFieldsAppear() {
        val input = record()
        val content = IncidentPdfContentBuilder.build(input, labels)
        val allowed = setOf(
            "Threat", "Yesterday evening, around 9pm", "Bar area, Dhaka",
            "Left early", "A man blocked the exit and shouted at me.",
            "Talk it through with my buddy.", "photo-1.jpg", "note-1.txt",
            "Not recorded", "None attached."
        )
        content.sections.forEach { section ->
            section.lines.forEach { line ->
                assertTrue("Unexpected value: ${line.value}", line.value in allowed)
            }
        }
    }

    @Test
    fun followUpFallsBackToNarrativeLineWhenOutcomeMissing() {
        val content = IncidentPdfContentBuilder.build(record(outcome = null), labels)
        assertEquals(listOf("Details", "Follow-up", "Attached evidence"), content.sections.map { it.heading })
        assertEquals(
            listOf("Talk it through with my buddy."),
            content.sections[1].lines.map { it.value }
        )
    }
}
