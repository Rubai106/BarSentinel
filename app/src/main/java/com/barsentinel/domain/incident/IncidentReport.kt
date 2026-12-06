package com.barsentinel.domain.incident

/**
 * Guided incident report (spec §13). Pure Kotlin — no Android or Room
 * imports — so the validation and narrative rules run in plain unit
 * tests exactly as the form screen uses them.
 *
 * Storage mapping (into [com.barsentinel.data.local.IncidentRecordEntity]):
 * - category       = incident type ([IncidentForm.type])
 * - narrative      = the structured text from [buildNarrative]
 * - outcome        = follow-up needs ([IncidentForm.followUp]); blank means none
 * - evidenceIdsCsv = attached evidence ids joined with commas
 *                     ([evidenceIdsToCsv]); empty when nothing is attached.
 * One record per envelope: the envelope id is the record's primary key,
 * so saving again replaces the earlier report for that envelope.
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

/** Plain-language problems with the form, empty when it can be saved. */
fun validate(form: IncidentForm): List<String> {
    val errors = mutableListOf<String>()
    if (form.type.isBlank()) {
        errors += "Choose what kind of incident this was."
    }
    if (form.timeText.isBlank()) {
        errors += "Add when it happened."
    }
    return errors
}

/**
 * Structured text for the record, one labelled line per field. Every
 * field value is kept verbatim — nothing is trimmed, reworded or
 * dropped — so the stored narrative is exactly what was entered.
 */
fun buildNarrative(form: IncidentForm): String = listOf(
    "Time: ${form.timeText}",
    "Broad location: ${form.location}",
    "Impact: ${form.impact}",
    "What happened: ${form.description}",
    "Follow-up needs: ${form.followUp}"
).joinToString("\n")

/** Attached evidence ids as the single stored string. */
fun evidenceIdsToCsv(ids: List<String>): String = ids.joinToString(",")

/** The stored string back to ids; empty or blank means nothing attached. */
fun evidenceIdsFromCsv(csv: String): List<String> =
    if (csv.isBlank()) emptyList() else csv.split(",").filter { it.isNotEmpty() }
