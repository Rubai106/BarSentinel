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
        assertFalse(json.contains("isPractice"))
    }

    @Test
    fun buildIsDeterministic() {
        assertEquals(buildEmpty(), buildEmpty())
    }

    @Test
    fun extendedSectionsAndSosModeExport() {
        val json = ExportBuilder.build(
            exportedAtEpochMillis = 1L,
            settings = ExportSettings(
                "en", 30, 5, "017", sosConfirmationMode = "tap",
                discoverable = true, discoverableShowPhone = true
            ),
            contacts = emptyList(),
            envelopes = emptyList(),
            timelineEvents = emptyList(),
            evidence = emptyList(),
            incidents = emptyList(),
            venueNotes = listOf(
                ExportVenueNote(
                    "v1", "Court", "Old Dhaka", "Gate", null, "ENVELOPE", "e1", 1L, 2L,
                    latitude = 23.8103, longitude = 90.4125
                ),
                ExportVenueNote("v2", "Chamber", "Motijheel", "", null, "NONE", null, 3L, 4L)
            ),
            compilerInputs = listOf(
                ExportCompilerInput("e1", 1, "COURT_HEARING", "KNOWN_VENUE", false, 60, "ALONE", null, "OWN_TRANSPORT", "GOOD")
            ),
            precautions = listOf(
                ExportPrecaution("e1", 1, "R-01", "RECOMMENDED", "Act", "Why", "DISMISSED", "Already handled")
            ),
            profile = ExportProfile("u1", "Rahim", "r@example.com", "017", "en", "", "", "2018", "", 1L),
            checkIns = listOf(ExportCheckIn("e1", 5L, "APP", "SENT")),
            acceptances = listOf(ExportAcceptance("e1", 1, "buddy-1", "ACCEPTED", 6L))
        )
        assertTrue(json.contains("\"sosConfirmationMode\":\"tap\""))
        assertTrue(json.contains("\"venueNotes\""))
        assertTrue(json.contains("\"compilerInputs\""))
        assertTrue(json.contains("\"state\":\"DISMISSED\""))
        assertTrue(json.contains("\"profile\""))
        assertTrue(json.contains("\"checkIns\""))
        assertTrue(json.contains("\"acceptances\""))
        assertTrue(json.contains("\"latitude\":23.8103"))
        assertTrue(json.contains("\"longitude\":90.4125"))
        assertTrue(json.contains("\"latitude\":null"))
        assertTrue(json.contains("\"longitude\":null"))
        assertTrue(json.contains("\"discoverable\":true"))
        assertTrue(json.contains("\"discoverableShowPhone\":true"))
    }
    @Test
    fun shakeSettingsAreExported() {
        val json = ExportBuilder.build(
            exportedAtEpochMillis = 1L,
            settings = ExportSettings(
                "en", 30, 5, "",
                shakeSosEnabled = true, shakeSosSensitivity = 12.5f
            ),
            contacts = emptyList(),
            envelopes = emptyList(),
            timelineEvents = emptyList(),
            evidence = emptyList(),
            incidents = listOf(
                ExportIncident("unfiled-abc", "Other", "narrative", null, "")
            )
        )
        assertTrue(json.contains("\"shakeSosEnabled\":true"))
        assertTrue(json.contains("\"shakeSosSensitivity\":12.5"))
        // Unfiled reports export like any other report.
        assertTrue(json.contains("\"envelopeId\":\"unfiled-abc\""))
    }
}
