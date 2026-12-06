package com.barsentinel.domain.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportBuilderTest {

    private fun emptySettings(): ExportSettings {
        return ExportSettings(
            language = "en",
            defaultIntervalMinutes = 30,
            sosWindowSeconds = 5,
            ownPhone = ""
        )
    }

    private fun buildEmpty(): String {
        return ExportBuilder.build(
            exportedAtEpochMillis = 1_700_000_000_000L,
            settings = emptySettings(),
            contacts = emptyList(),
            envelopes = emptyList(),
            timelineEvents = emptyList(),
            evidence = emptyList(),
            incidents = emptyList()
        )
    }

    @Test
    fun emptyExportHasEverySection() {
        val json = buildEmpty()
        assertTrue(json.contains("\"app\":\"BarSentinel\""))
        assertTrue(json.contains("\"formatVersion\":1"))
        assertTrue(json.contains("\"exportedAtEpochMillis\":1700000000000"))
        assertTrue(json.contains("\"contacts\":[]"))
        assertTrue(json.contains("\"envelopes\":[]"))
        assertTrue(json.contains("\"timelineEvents\":[]"))
        assertTrue(json.contains("\"evidence\":[]"))
        assertTrue(json.contains("\"incidents\":[]"))
    }

    @Test
    fun escaperHandlesQuotesBackslashAndNewline() {
        val escaped = ExportBuilder.jsonString("say \"hi\"\nback\\slash")
        assertEquals("\"say \\\"hi\\\"\\nback\\\\slash\"", escaped)
    }

    @Test
    fun escaperHandlesControlCharacters() {
        val escaped = ExportBuilder.jsonString("a\u0001b\tc")
        assertEquals("\"a\\u0001b\\tc\"", escaped)
    }

    @Test
    fun banglaTextPassesThroughUnescaped() {
        val escaped = ExportBuilder.jsonString("আয়েশা")
        assertEquals("\"আয়েশা\"", escaped)
    }

    @Test
    fun nullableFieldsBecomeJsonNull() {
        assertEquals("null", ExportBuilder.jsonValue(null))
        assertEquals("\"x\"", ExportBuilder.jsonValue("x"))
    }

    @Test
    fun envelopeAndEvidenceExportCarriesMetadataOnly() {
        val json = ExportBuilder.build(
            exportedAtEpochMillis = 1_700_000_000_000L,
            settings = emptySettings(),
            contacts = listOf(
                ExportContact("c1", "Ayesha", "+8801712345678", "Friend")
            ),
            envelopes = listOf(
                ExportEnvelope(
                    id = "env-1",
                    version = 1,
                    status = "DRAFT",
                    type = "CLIENT_MEETING",
                    venueCategory = "KNOWN_VENUE",
                    areaLabel = "Dhanmondi",
                    startEpochMillis = 1_700_000_000_000L,
                    expectedEndEpochMillis = 1_700_003_600_000L,
                    intervalMinutes = 30,
                    graceMinutes = 10,
                    tier = "STANDARD",
                    rulesetVersion = "1.0.1",
                    createdAtEpochMillis = 1_700_000_000_000L
                )
            ),
            timelineEvents = listOf(
                ExportTimelineEvent(
                    envelopeId = "env-1",
                    sequence = 1L,
                    type = "DRAFT_CREATED",
                    timestampEpochMillis = 1_700_000_000_000L,
                    canonicalPayload = "draft created",
                    previousHash = "GENESIS",
                    eventHash = "abc123"
                )
            ),
            evidence = listOf(
                ExportEvidence(
                    id = "ev-1",
                    envelopeId = "env-1",
                    type = "PHOTO",
                    fileReference = "evidence/ev-1.jpg",
                    sha256 = "deadbeef",
                    capturedAtEpochMillis = 1_700_000_000_000L,
                    accessLogReference = null
                )
            ),
            incidents = listOf(
                ExportIncident(
                    envelopeId = "env-1",
                    category = "Threat",
                    narrative = "Felt unsafe.",
                    outcome = null,
                    evidenceIdsCsv = "ev-1"
                )
            )
        )
        assertTrue(json.contains("\"id\":\"env-1\""))
        assertTrue(json.contains("\"fileReference\":\"evidence/ev-1.jpg\""))
        assertTrue(json.contains("\"sha256\":\"deadbeef\""))
        assertTrue(json.contains("\"accessLogReference\":null"))
        assertTrue(json.contains("\"outcome\":null"))
        assertTrue(json.contains("\"name\":\"Ayesha\""))
        assertTrue(json.contains("\"eventHash\":\"abc123\""))
        // No file bytes and no credential ever appears in an export.
        assertFalse(json.contains("fileBytes"))
        assertFalse(json.contains("password"))
        assertFalse(json.contains("credential"))
    }

    @Test
    fun buildIsDeterministic() {
        assertEquals(buildEmpty(), buildEmpty())
    }
}
