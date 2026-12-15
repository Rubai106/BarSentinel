package com.barsentinel.domain.incident

/**
 * Guided incident report (spec §13). Pure Kotlin — no Android or Room
 * imports — so the validation and narrative rules run in plain unit
 * tests exactly as the form screen uses them.
 *
 * Storage mapping (into [com.barsentinel.data.local.IncidentRecordEntity]):
 * - category       = incident type ([IncidentForm.type])
 * - narrative      = JSON-encoded fields from [buildNarrative]
 * - outcome        = follow-up needs ([IncidentForm.followUp]); blank means none
 * - evidenceIdsCsv = attached evidence ids joined with commas
 *                     ([evidenceIdsToCsv]); empty when nothing is attached.
 * One record per envelope: the envelope id is the record's primary key,
 * so saving again replaces the earlier report for that envelope. A
 * report written without any plan uses an [UnfiledIncident] id in the
 * same primary-key slot, so no schema change is needed: owner-scoped
 * reads, export and delete already key off ownerId.
 *
 * The narrative used to be labelled plain-text lines ("Time: …"). That
 * lost every line after the first of a multi-line field on re-read, so
 * new records store one JSON object; [parseNarrativeFields] still
 * reads the legacy labelled format (joining continuation lines back
 * onto the field they belong to) so old records open intact.
 */
data class IncidentForm(
    val type: String,
    val timeText: String,
    val location: String,
    val impact: String,
    val description: String,
    val followUp: String,
    val evidenceIds: List<String>
)

/** Why an incident report cannot be saved yet. The screen maps each code to a string resource. */
enum class IncidentError {
    TYPE_REQUIRED,
    TIME_REQUIRED,
    DESCRIPTION_REQUIRED,
    ENVELOPE_NOT_FOUND,
    EVIDENCE_NOT_ON_ENVELOPE
}

/** Validation problems as codes, empty when the form can be saved. */
fun validate(form: IncidentForm): List<IncidentError> {
    val errors = mutableListOf<IncidentError>()
    if (form.type.isBlank()) errors += IncidentError.TYPE_REQUIRED
    if (form.timeText.isBlank()) errors += IncidentError.TIME_REQUIRED
    if (form.description.isBlank()) errors += IncidentError.DESCRIPTION_REQUIRED
    return errors
}

/** Field keys inside the stored JSON narrative. */
object IncidentNarrativeKeys {
    const val TIME = "time"
    const val LOCATION = "location"
    const val IMPACT = "impact"
    const val DESCRIPTION = "description"
    const val FOLLOW_UP = "followUp"
}

/**
 * The stored narrative: one JSON object with every field verbatim —
 * newlines, quotes and Bangla text survive exactly. Hand-rolled
 * escaper, no org.json (Android-only, unusable in sandbox tests).
 */
fun buildNarrative(form: IncidentForm): String = buildString {
    append('{')
    appendJsonField(IncidentNarrativeKeys.TIME, form.timeText); append(',')
    appendJsonField(IncidentNarrativeKeys.LOCATION, form.location); append(',')
    appendJsonField(IncidentNarrativeKeys.IMPACT, form.impact); append(',')
    appendJsonField(IncidentNarrativeKeys.DESCRIPTION, form.description); append(',')
    appendJsonField(IncidentNarrativeKeys.FOLLOW_UP, form.followUp)
    append('}')
}

private fun StringBuilder.appendJsonField(key: String, value: String) {
    append('"').append(key).append("\":")
    appendJsonString(value)
}

private fun StringBuilder.appendJsonString(value: String) {
    append('"')
    for (ch in value) {
        when (ch) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            '\b' -> append("\\b")
            '\u000C' -> append("\\f")
            else -> if (ch.code < 0x20) append("\\u%04x".format(ch.code)) else append(ch)
        }
    }
    append('"')
}

/**
 * Reads a stored narrative back to its fields, keyed by
 * [IncidentNarrativeKeys]. JSON records parse exactly; legacy
 * labelled-text records parse by label, with unlabelled continuation
 * lines rejoined to the previous field so multi-line values written
 * before the JSON change are not truncated.
 */
fun parseNarrativeFields(narrative: String): Map<String, String> {
    val trimmed = narrative.trim()
    if (trimmed.startsWith("{")) {
        parseJsonFields(trimmed)?.let { return it }
    }
    return parseLegacyNarrative(narrative)
}

/** Minimal JSON-object-of-strings parser; null when the text is not that shape. */
private fun parseJsonFields(text: String): Map<String, String>? {
    var i = 0
    fun skipWs() { while (i < text.length && text[i].isWhitespace()) i++ }
    fun parseString(): String? {
        skipWs()
        if (i >= text.length || text[i] != '"') return null
        i++
        val out = StringBuilder()
        while (i < text.length) {
            val ch = text[i]
            when {
                ch == '"' -> { i++; return out.toString() }
                ch == '\\' -> {
                    if (i + 1 >= text.length) return null
                    when (val esc = text[i + 1]) {
                        '"' -> out.append('"')
                        '\\' -> out.append('\\')
                        '/' -> out.append('/')
                        'n' -> out.append('\n')
                        'r' -> out.append('\r')
                        't' -> out.append('\t')
                        'b' -> out.append('\b')
                        'f' -> out.append('\u000C')
                        'u' -> {
                            if (i + 5 >= text.length) return null
                            val code = text.substring(i + 2, i + 6).toIntOrNull(16) ?: return null
                            out.append(code.toChar())
                            i += 4
                        }
                        else -> return null
                    }
                    i += 2
                }
                else -> { out.append(ch); i++ }
            }
        }
        return null
    }
    skipWs()
    if (i >= text.length || text[i] != '{') return null
    i++
    val fields = mutableMapOf<String, String>()
    skipWs()
    if (i < text.length && text[i] == '}') return fields
    while (true) {
        val key = parseString() ?: return null
        skipWs()
        if (i >= text.length || text[i] != ':') return null
        i++
        val value = parseString() ?: return null
        fields[key] = value
        skipWs()
        if (i >= text.length) return null
        when (text[i]) {
            ',' -> i++
            '}' -> return fields
            else -> return null
        }
    }
}

/** Legacy "Label: value" lines; continuation lines rejoin the previous field. */
private fun parseLegacyNarrative(narrative: String): Map<String, String> {
    val labelToKey = listOf(
        "Time" to IncidentNarrativeKeys.TIME,
        "Broad location" to IncidentNarrativeKeys.LOCATION,
        "Impact" to IncidentNarrativeKeys.IMPACT,
        "What happened" to IncidentNarrativeKeys.DESCRIPTION,
        "Follow-up needs" to IncidentNarrativeKeys.FOLLOW_UP
    )
    val fields = mutableMapOf<String, String>()
    var currentKey: String? = null
    for (line in narrative.lines()) {
        val match = labelToKey.firstOrNull { (label, _) -> line.startsWith("$label: ") }
        if (match != null) {
            currentKey = match.second
            fields[match.second] = line.removePrefix("${match.first}: ")
        } else if (currentKey != null) {
            fields[currentKey] = fields.getValue(currentKey) + "\n" + line
        }
    }
    return fields
}

/** Attached evidence ids as the single stored string. */
fun evidenceIdsToCsv(ids: List<String>): String = ids.joinToString(",")

/** The stored string back to ids; empty or blank means nothing attached. */
fun evidenceIdsFromCsv(csv: String): List<String> =
    if (csv.isBlank()) emptyList() else csv.split(",").filter { it.isNotEmpty() }


/**
 * A report not filed under any plan/timer. The id is a fresh
 * `unfiled-<uuid>` in the record's envelopeId primary-key slot: it can
 * never collide with a real envelope id (those are bare UUIDs), needs
 * no migration, and is route- and filename-safe (no colon or slash).
 */
object UnfiledIncident {
    const val PREFIX = "unfiled-"

    fun newId(uuid: String): String = PREFIX + uuid

    fun isUnfiled(id: String): Boolean =
        id.startsWith(PREFIX) && id.length > PREFIX.length
}
