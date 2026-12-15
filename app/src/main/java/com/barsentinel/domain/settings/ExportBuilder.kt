package com.barsentinel.domain.settings

/**
 * Builds the "Export my data" JSON (spec §11, screen 14). Pure Kotlin:
 * the builder takes plain data — the Settings ViewModel maps the Room
 * rows onto these types — and escapes strings itself, so it is unit
 * tested in the sandbox without Android. No org.json: that is Android-only
 * and cannot run in the sandbox tests.
 *
 * What is exported: every envelope version, timeline events, incident
 * reports, evidence metadata, trusted contacts, venue notes, compiler
 * inputs and precautions (with dismissals), check-ins, acceptances,
 * the profile, plus the app's own settings (including the SOS
 * confirmation mode and shake-to-SOS on/off + sensitivity).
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
    val createdAtEpochMillis: Long,
    val ownerId: String = "",
    val buddyId: String? = null,
    val secondContactId: String? = null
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
    val ownPhone: String,
    val sosConfirmationMode: String = "",
    /** Nearby-advocates discoverability for this account. */
    val discoverable: Boolean = false,
    /** Whether the discoverability listing shows the phone number. */
    val discoverableShowPhone: Boolean = false,
    /** Shake-to-SOS opt-in as stored on this phone. */
    val shakeSosEnabled: Boolean = false,
    /** Shake-to-SOS sensitivity threshold as stored on this phone. */
    val shakeSosSensitivity: Float = 0f
)

/** One venue note, as exported. */
data class ExportVenueNote(
    val id: String, val name: String, val area: String, val notes: String,
    val lastVisitedEpochMillis: Long?, val linkKind: String, val linkedId: String?,
    val createdAtEpochMillis: Long, val updatedAtEpochMillis: Long,
    /** Saved map pin, when the advocate dropped one; null otherwise. */
    val latitude: Double? = null,
    val longitude: Double? = null
)

/** Compiler answers stored for one envelope version. */
data class ExportCompilerInput(
    val envelopeId: String, val envelopeVersion: Int, val engagementType: String,
    val venueFamiliarity: String, val finishesAfterDark: Boolean, val durationMinutes: Int,
    val company: String, val counterparty: String?, val travel: String, val connectivity: String
)

/**
 * One precaution for one envelope version, dismissal state included.
 * [ruleId] is the canonical identity — display wording is mapped from
 * it in the advocate's language. [action]/[triggerText] are legacy
 * stored text; they are exported as stored, never invented.
 */
data class ExportPrecaution(
    val envelopeId: String, val envelopeVersion: Int, val ruleId: String, val level: String,
    val action: String, val triggerText: String, val state: String, val stateReason: String?
)

/** The advocate profile, as exported. Photo is a local path only, never bytes. */
data class ExportProfile(
    val id: String, val displayName: String, val email: String, val phone: String,
    val language: String, val chamber: String, val practiceAreas: String,
    val enrolmentYear: String, val photoPath: String, val createdAtEpochMillis: Long
)

/** One recorded check-in. */
data class ExportCheckIn(
    val envelopeId: String, val timestampEpochMillis: Long, val source: String,
    val deliveryState: String
)

/** One buddy acceptance/decline for one exact envelope version. */
data class ExportAcceptance(
    val envelopeId: String, val envelopeVersion: Int, val buddyId: String,
    val decision: String, val timestampEpochMillis: Long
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
        incidents: List<ExportIncident>,
        venueNotes: List<ExportVenueNote> = emptyList(),
        compilerInputs: List<ExportCompilerInput> = emptyList(),
        precautions: List<ExportPrecaution> = emptyList(),
        profile: ExportProfile? = null,
        checkIns: List<ExportCheckIn> = emptyList(),
        acceptances: List<ExportAcceptance> = emptyList()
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
        out.append("\"ownPhone\":").append(jsonString(settings.ownPhone)).append(",")
        out.append("\"sosConfirmationMode\":").append(jsonString(settings.sosConfirmationMode)).append(",")
        out.append("\"discoverable\":").append(settings.discoverable).append(",")
        out.append("\"discoverableShowPhone\":").append(settings.discoverableShowPhone).append(",")
        out.append("\"shakeSosEnabled\":").append(settings.shakeSosEnabled).append(",")
        out.append("\"shakeSosSensitivity\":").append(settings.shakeSosSensitivity)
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
            out.append("\"createdAtEpochMillis\":").append(envelope.createdAtEpochMillis).append(",")
            out.append("\"ownerId\":").append(jsonString(envelope.ownerId)).append(",")
            out.append("\"buddyId\":").append(jsonValue(envelope.buddyId)).append(",")
            out.append("\"secondContactId\":").append(jsonValue(envelope.secondContactId))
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
        out.append("],")
        out.append("\"venueNotes\":[")
        venueNotes.forEachIndexed { index, note ->
            if (index > 0) out.append(",")
            out.append("{")
            out.append("\"id\":").append(jsonString(note.id)).append(",")
            out.append("\"name\":").append(jsonString(note.name)).append(",")
            out.append("\"area\":").append(jsonString(note.area)).append(",")
            out.append("\"notes\":").append(jsonString(note.notes)).append(",")
            out.append("\"lastVisitedEpochMillis\":").append(note.lastVisitedEpochMillis?.toString() ?: "null").append(",")
            out.append("\"linkKind\":").append(jsonString(note.linkKind)).append(",")
            out.append("\"linkedId\":").append(jsonValue(note.linkedId)).append(",")
            out.append("\"createdAtEpochMillis\":").append(note.createdAtEpochMillis).append(",")
            out.append("\"updatedAtEpochMillis\":").append(note.updatedAtEpochMillis).append(",")
            out.append("\"latitude\":").append(note.latitude?.toString() ?: "null").append(",")
            out.append("\"longitude\":").append(note.longitude?.toString() ?: "null")
            out.append("}")
        }
        out.append("],")
        out.append("\"compilerInputs\":[")
        compilerInputs.forEachIndexed { index, input ->
            if (index > 0) out.append(",")
            out.append("{")
            out.append("\"envelopeId\":").append(jsonString(input.envelopeId)).append(",")
            out.append("\"envelopeVersion\":").append(input.envelopeVersion).append(",")
            out.append("\"engagementType\":").append(jsonString(input.engagementType)).append(",")
            out.append("\"venueFamiliarity\":").append(jsonString(input.venueFamiliarity)).append(",")
            out.append("\"finishesAfterDark\":").append(input.finishesAfterDark).append(",")
            out.append("\"durationMinutes\":").append(input.durationMinutes).append(",")
            out.append("\"company\":").append(jsonString(input.company)).append(",")
            out.append("\"counterparty\":").append(jsonValue(input.counterparty)).append(",")
            out.append("\"travel\":").append(jsonString(input.travel)).append(",")
            out.append("\"connectivity\":").append(jsonString(input.connectivity))
            out.append("}")
        }
        out.append("],")
        out.append("\"precautions\":[")
        precautions.forEachIndexed { index, precaution ->
            if (index > 0) out.append(",")
            out.append("{")
            out.append("\"envelopeId\":").append(jsonString(precaution.envelopeId)).append(",")
            out.append("\"envelopeVersion\":").append(precaution.envelopeVersion).append(",")
            out.append("\"ruleId\":").append(jsonString(precaution.ruleId)).append(",")
            out.append("\"level\":").append(jsonString(precaution.level)).append(",")
            out.append("\"action\":").append(jsonString(precaution.action)).append(",")
            out.append("\"triggerText\":").append(jsonString(precaution.triggerText)).append(",")
            out.append("\"state\":").append(jsonString(precaution.state)).append(",")
            out.append("\"stateReason\":").append(jsonValue(precaution.stateReason))
            out.append("}")
        }
        out.append("],")
        out.append("\"profile\":")
        if (profile == null) {
            out.append("null")
        } else {
            out.append("{")
            out.append("\"id\":").append(jsonString(profile.id)).append(",")
            out.append("\"displayName\":").append(jsonString(profile.displayName)).append(",")
            out.append("\"email\":").append(jsonString(profile.email)).append(",")
            out.append("\"phone\":").append(jsonString(profile.phone)).append(",")
            out.append("\"language\":").append(jsonString(profile.language)).append(",")
            out.append("\"chamber\":").append(jsonString(profile.chamber)).append(",")
            out.append("\"practiceAreas\":").append(jsonString(profile.practiceAreas)).append(",")
            out.append("\"enrolmentYear\":").append(jsonString(profile.enrolmentYear)).append(",")
            out.append("\"photoPath\":").append(jsonString(profile.photoPath)).append(",")
            out.append("\"createdAtEpochMillis\":").append(profile.createdAtEpochMillis)
            out.append("}")
        }
        out.append(",")
        out.append("\"checkIns\":[")
        checkIns.forEachIndexed { index, checkIn ->
            if (index > 0) out.append(",")
            out.append("{")
            out.append("\"envelopeId\":").append(jsonString(checkIn.envelopeId)).append(",")
            out.append("\"timestampEpochMillis\":").append(checkIn.timestampEpochMillis).append(",")
            out.append("\"source\":").append(jsonString(checkIn.source)).append(",")
            out.append("\"deliveryState\":").append(jsonString(checkIn.deliveryState))
            out.append("}")
        }
        out.append("],")
        out.append("\"acceptances\":[")
        acceptances.forEachIndexed { index, acceptance ->
            if (index > 0) out.append(",")
            out.append("{")
            out.append("\"envelopeId\":").append(jsonString(acceptance.envelopeId)).append(",")
            out.append("\"envelopeVersion\":").append(acceptance.envelopeVersion).append(",")
            out.append("\"buddyId\":").append(jsonString(acceptance.buddyId)).append(",")
            out.append("\"decision\":").append(jsonString(acceptance.decision)).append(",")
            out.append("\"timestampEpochMillis\":").append(acceptance.timestampEpochMillis)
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
