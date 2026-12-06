package com.barsentinel.domain.settings

/**
 * Builds the "Export my data" JSON (spec §11, screen 14). Pure Kotlin:
 * the builder takes plain data — the Settings ViewModel maps the Room
 * rows onto these types — and escapes strings itself, so it is unit
 * tested in the sandbox without Android. No org.json: that is Android-only
 * and cannot run in the sandbox tests.
 *
 * What is exported: envelopes, timeline events, incident reports,
 * evidence metadata and trusted contacts, plus the app's own settings.
 * What is never exported: file bytes (evidence carries the file
 * reference and its SHA-256 hash only), passwords, or any credential.
 * Nothing here leaves the phone on its own — the screen writes the file
 * to the app's cache and shares it only when the advocate taps Share.
 */

/** One envelope row, as exported. */
data class ExportEnvelope(
    val id: String,
    val version: Int,
    val status: String,
    val type: String,
    val venueCategory: String,
    val areaLabel: String,
    val startEpochMillis: Long,
    val expectedEndEpochMillis: Long,
    val intervalMinutes: Int,
    val graceMinutes: Int,
    val tier: String,
    val rulesetVersion: String,
    val createdAtEpochMillis: Long
)

/** One timeline event, as exported — hashes included, payload as recorded. */
data class ExportTimelineEvent(
    val envelopeId: String,
    val sequence: Long,
    val type: String,
    val timestampEpochMillis: Long,
    val canonicalPayload: String,
    val previousHash: String,
    val eventHash: String
)

/** One incident report, as exported. Local-only, never submitted. */
data class ExportIncident(
    val envelopeId: String,
    val category: String,
    val narrative: String,
    val outcome: String?,
    val evidenceIdsCsv: String
)

/** One evidence item: file reference and hash only, never the file itself. */
data class ExportEvidence(
    val id: String,
    val envelopeId: String,
    val type: String,
    val fileReference: String,
    val sha256: String,
    val capturedAtEpochMillis: Long,
    val accessLogReference: String?
)

/** One trusted contact, as exported. */
data class ExportContact(
    val id: String,
    val name: String,
    val phone: String,
    val relationshipLabel: String
)

/** The advocate's own settings, as exported. */
data class ExportSettings(
    val language: String,
    val defaultIntervalMinutes: Int,
    val sosWindowSeconds: Int,
    val ownPhone: String
)

object ExportBuilder {

    const val FORMAT_VERSION = 1

    fun build(
        exportedAtEpochMillis: Long,
        settings: ExportSettings,
        contacts: List<ExportContact>,
        envelopes: List<ExportEnvelope>,
        timelineEvents: List<ExportTimelineEvent>,
        evidence: List<ExportEvidence>,
        incidents: List<ExportIncident>
    ): String {
        val out = StringBuilder()
        out.append("{")
        out.append("\"app\":\"BarSentinel\",")
        out.append("\"formatVersion\":").append(FORMAT_VERSION).append(",")
        out.append("\"exportedAtEpochMillis\":").append(exportedAtEpochMillis).append(",")
        out.append("\"settings\":{")
        out.append("\"language\":").append(jsonString(settings.language)).append(",")
        out.append("\"defaultIntervalMinutes\":").append(settings.defaultIntervalMinutes).append(",")
        out.append("\"sosWindowSeconds\":").append(settings.sosWindowSeconds).append(",")
        out.append("\"ownPhone\":").append(jsonString(settings.ownPhone))
        out.append("},")
        out.append("\"contacts\":[")
        contacts.forEachIndexed { index, contact ->
            if (index > 0) out.append(",")
            out.append("{")
            out.append("\"id\":").append(jsonString(contact.id)).append(",")
            out.append("\"name\":").append(jsonString(contact.name)).append(",")
            out.append("\"phone\":").append(jsonString(contact.phone)).append(",")
            out.append("\"relationshipLabel\":").append(jsonString(contact.relationshipLabel))
            out.append("}")
        }
        out.append("],")
        out.append("\"envelopes\":[")
        envelopes.forEachIndexed { index, envelope ->
            if (index > 0) out.append(",")
            out.append("{")
            out.append("\"id\":").append(jsonString(envelope.id)).append(",")
            out.append("\"version\":").append(envelope.version).append(",")
            out.append("\"status\":").append(jsonString(envelope.status)).append(",")
            out.append("\"type\":").append(jsonString(envelope.type)).append(",")
            out.append("\"venueCategory\":").append(jsonString(envelope.venueCategory)).append(",")
            out.append("\"areaLabel\":").append(jsonString(envelope.areaLabel)).append(",")
            out.append("\"startEpochMillis\":").append(envelope.startEpochMillis).append(",")
            out.append("\"expectedEndEpochMillis\":").append(envelope.expectedEndEpochMillis).append(",")
            out.append("\"intervalMinutes\":").append(envelope.intervalMinutes).append(",")
            out.append("\"graceMinutes\":").append(envelope.graceMinutes).append(",")
            out.append("\"tier\":").append(jsonString(envelope.tier)).append(",")
            out.append("\"rulesetVersion\":").append(jsonString(envelope.rulesetVersion)).append(",")
            out.append("\"createdAtEpochMillis\":").append(envelope.createdAtEpochMillis)
            out.append("}")
        }
        out.append("],")
        out.append("\"timelineEvents\":[")
        timelineEvents.forEachIndexed { index, event ->
            if (index > 0) out.append(",")
            out.append("{")
            out.append("\"envelopeId\":").append(jsonString(event.envelopeId)).append(",")
            out.append("\"sequence\":").append(event.sequence).append(",")
            out.append("\"type\":").append(jsonString(event.type)).append(",")
            out.append("\"timestampEpochMillis\":").append(event.timestampEpochMillis).append(",")
            out.append("\"canonicalPayload\":").append(jsonString(event.canonicalPayload)).append(",")
            out.append("\"previousHash\":").append(jsonString(event.previousHash)).append(",")
            out.append("\"eventHash\":").append(jsonString(event.eventHash))
            out.append("}")
        }
        out.append("],")
        out.append("\"evidence\":[")
        evidence.forEachIndexed { index, item ->
            if (index > 0) out.append(",")
            out.append("{")
            out.append("\"id\":").append(jsonString(item.id)).append(",")
            out.append("\"envelopeId\":").append(jsonString(item.envelopeId)).append(",")
            out.append("\"type\":").append(jsonString(item.type)).append(",")
            out.append("\"fileReference\":").append(jsonString(item.fileReference)).append(",")
            out.append("\"sha256\":").append(jsonString(item.sha256)).append(",")
            out.append("\"capturedAtEpochMillis\":").append(item.capturedAtEpochMillis).append(",")
            out.append("\"accessLogReference\":").append(jsonValue(item.accessLogReference))
            out.append("}")
        }
        out.append("],")
        out.append("\"incidents\":[")
        incidents.forEachIndexed { index, incident ->
            if (index > 0) out.append(",")
            out.append("{")
            out.append("\"envelopeId\":").append(jsonString(incident.envelopeId)).append(",")
            out.append("\"category\":").append(jsonString(incident.category)).append(",")
            out.append("\"narrative\":").append(jsonString(incident.narrative)).append(",")
            out.append("\"outcome\":").append(jsonValue(incident.outcome)).append(",")
            out.append("\"evidenceIdsCsv\":").append(jsonString(incident.evidenceIdsCsv))
            out.append("}")
        }
        out.append("]")
        out.append("}")
        return out.toString()
    }

    /** A nullable string as JSON: null stays null, anything else is quoted and escaped. */
    fun jsonValue(value: String?): String = if (value == null) "null" else jsonString(value)

    /** One string as JSON, with its own escaper — no org.json dependency. */
    fun jsonString(value: String): String {
        val out = StringBuilder(value.length + 2)
        out.append('"')
        value.forEach { ch ->
            when (ch) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                '\b' -> out.append("\\b")
                '' -> out.append("\\f")
                else -> {
                    if (ch.code < 0x20) {
                        out.append("\\u%04x".format(ch.code))
                    } else {
                        out.append(ch)
                    }
                }
            }
        }
        out.append('"')
        return out.toString()
    }
}
