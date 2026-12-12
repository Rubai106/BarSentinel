package com.barsentinel.domain.incident

/**
 * Printable content for the incident PDF export (job-list #34). Pure
 * Kotlin — no Android imports — so the section rules run in plain unit
 * tests exactly as the renderer uses them.
 *
 * Only stored fields may appear: the record's category, the labelled
 * lines of its stored narrative, its outcome, and the file references
 * of its attached evidence items. Nothing is invented: a blank
 * optional field is shown with the "not recorded" marker the UI
 * supplies, and a section with nothing to show is left out rather
 * than filled in. The document is labelled, in its source note, as
 * generated from the stored record only.
 */

/** One stored incident record, as the PDF prints it. */
data class IncidentPdfRecord(
    val envelopeId: String,
    /** Display label for the stored category (the UI localises it). */
    val categoryLabel: String,
    /** Envelope line for the header, already composed by the UI ("" when unknown). */
    val envelopeLine: String,
    /** The stored narrative, written by [buildNarrative]. */
    val narrative: String,
    /** Follow-up needs as stored; null or blank means none were recorded. */
    val outcome: String?,
    /** File references of the attached evidence items, in record order. */
    val evidenceFileReferences: List<String>
)

/** Localised strings the PDF prints; every key lives in strings_pdf.xml. */
data class IncidentPdfLabels(
    val title: String,
    val sourceNote: String,
    val detailsHeading: String,
    val categoryLabel: String,
    val timeLabel: String,
    val locationLabel: String,
    val impactLabel: String,
    val whatHappenedLabel: String,
    val followUpHeading: String,
    val evidenceHeading: String,
    /** Marker printed for a blank optional field, e.g. "Not recorded". */
    val notRecorded: String,
    /** Line printed when no evidence is attached. */
    val noneAttached: String
)

/** One labelled line in a section; an empty label means a bare line. */
data class IncidentPdfLine(val label: String, val value: String)

/** One headed block of lines in the document. */
data class IncidentPdfSection(val heading: String, val lines: List<IncidentPdfLine>)

/** The whole document, in print order. */
data class IncidentPdfContent(
    val title: String,
    val sourceNote: String,
    val envelopeLine: String,
    val sections: List<IncidentPdfSection>
)

/** Every printable string in the document, in order. */
fun IncidentPdfContent.allText(): String = buildString {
    appendLine(title)
    appendLine(sourceNote)
    appendLine(envelopeLine)
    sections.forEach { section ->
        appendLine(section.heading)
        section.lines.forEach { line ->
            if (line.label.isBlank()) appendLine(line.value) else appendLine("${line.label}: ${line.value}")
        }
    }
}

object IncidentPdfContentBuilder {


    fun build(record: IncidentPdfRecord, labels: IncidentPdfLabels): IncidentPdfContent {
        val fields = parseNarrative(record.narrative)
        val details = listOf(
            IncidentPdfLine(labels.categoryLabel, record.categoryLabel),
            IncidentPdfLine(labels.timeLabel, fields[IncidentNarrativeKeys.TIME].orEmpty()),
            IncidentPdfLine(labels.locationLabel, fields[IncidentNarrativeKeys.LOCATION].orEmpty()),
            IncidentPdfLine(labels.impactLabel, fields[IncidentNarrativeKeys.IMPACT].orEmpty()),
            IncidentPdfLine(labels.whatHappenedLabel, fields[IncidentNarrativeKeys.DESCRIPTION].orEmpty())
        ).map { line ->
            if (line.value.isBlank()) line.copy(value = labels.notRecorded) else line
        }
        val sections = mutableListOf(IncidentPdfSection(labels.detailsHeading, details))
        // The outcome is the stored follow-up; the narrative line is the
        // same value, used only if the stored outcome is missing.
        val followUp = record.outcome?.takeIf { it.isNotBlank() }
            ?: fields[IncidentNarrativeKeys.FOLLOW_UP].orEmpty()
        if (followUp.isNotBlank()) {
            sections += IncidentPdfSection(
                labels.followUpHeading,
                listOf(IncidentPdfLine("", followUp))
            )
        }
        val evidenceLines = if (record.evidenceFileReferences.isEmpty()) {
            listOf(IncidentPdfLine("", labels.noneAttached))
        } else {
            record.evidenceFileReferences.map { IncidentPdfLine("", it) }
        }
        sections += IncidentPdfSection(labels.evidenceHeading, evidenceLines)
        return IncidentPdfContent(
            title = labels.title,
            sourceNote = labels.sourceNote,
            envelopeLine = record.envelopeLine,
            sections = sections
        )
    }

    /** JSON narratives parse exactly; legacy labelled text keeps its continuation lines. */
    private fun parseNarrative(narrative: String): Map<String, String> =
        parseNarrativeFields(narrative)
}
