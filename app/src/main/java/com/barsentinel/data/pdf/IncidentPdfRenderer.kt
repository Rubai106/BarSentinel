package com.barsentinel.data.pdf

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.barsentinel.domain.incident.IncidentPdfContent
import java.io.File
import java.io.FileOutputStream

/**
 * Thin on-device PDF renderer for the incident export (job-list #34).
 * Uses android.graphics.pdf.PdfDocument only — no new dependency.
 * The content comes from [IncidentPdfContentBuilder]; this file only
 * lays the given lines out on A4 pages and writes the file. The PDF
 * is written to the app's cache dir and shared through FileProvider;
 * nothing here leaves the phone on its own.
 */
object IncidentPdfRenderer {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 48f
    private const val TITLE_SIZE = 20f
    private const val HEADING_SIZE = 14f
    private const val BODY_SIZE = 12f
    private const val NOTE_SIZE = 11f
    private const val SECTION_GAP = 18f
    private const val LINE_GAP = 6f

    /** File name for one record; the envelope id is sanitised for the file system. */
    fun fileNameFor(envelopeId: String): String {
        val safe = envelopeId.map { ch ->
            if (ch.isLetterOrDigit() || ch == '-' || ch == '_') ch else '_'
        }.joinToString("")
        return "incident-report-$safe.pdf"
    }

    /** Renders [content] into [outputFile] and returns it. */
    fun render(content: IncidentPdfContent, outputFile: File): File {
        val document = PdfDocument()
        try {
            val pager = Pager(document)
            val titlePaint = paint(TITLE_SIZE, bold = true)
            val headingPaint = paint(HEADING_SIZE, bold = true)
            val bodyPaint = paint(BODY_SIZE, bold = false)
            val notePaint = paint(NOTE_SIZE, bold = false, italic = true)
            val labelPaint = paint(BODY_SIZE, bold = true)

            pager.drawWrapped(content.title, titlePaint, extraGapAfter = 4f)
            pager.drawWrapped(content.sourceNote, notePaint, extraGapAfter = 4f)
            if (content.envelopeLine.isNotBlank()) {
                pager.drawWrapped(content.envelopeLine, bodyPaint, extraGapAfter = 4f)
            }
            content.sections.forEach { section ->
                pager.drawSectionHeading(section.heading, headingPaint, bodyPaint)
                section.lines.forEach { line ->
                    if (line.label.isBlank()) {
                        pager.drawWrapped(line.value, bodyPaint, extraGapAfter = 0f)
                    } else {
                        pager.drawLabelledLine(line.label, line.value, labelPaint, bodyPaint)
                    }
                }
            }
            pager.finish()
            FileOutputStream(outputFile).use { document.writeTo(it) }
        } finally {
            document.close()
        }
        return outputFile
    }

    private fun paint(size: Float, bold: Boolean, italic: Boolean = false): Paint {
        val style = when {
            bold && italic -> Typeface.BOLD_ITALIC
            bold -> Typeface.BOLD
            italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        return Paint().apply {
            textSize = size
            typeface = Typeface.create(Typeface.DEFAULT, style)
            isAntiAlias = true
        }
    }

    /** Draws lines across pages, starting a new page when the next line would overflow. */
    private class Pager(private val document: PdfDocument) {
        private var pageNumber = 0
        private var page: PdfDocument.Page = newPage()
        private var y = MARGIN

        private fun newPage(): PdfDocument.Page {
            pageNumber += 1
            return document.startPage(
                PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            )
        }

        private fun lineHeight(paint: Paint): Float =
            -paint.fontMetrics.top + paint.fontMetrics.bottom + LINE_GAP

        /** Makes room for [needed] points of height, moving to a fresh page if needed. */
        private fun ensureSpace(needed: Float) {
            if (y + needed > PAGE_HEIGHT - MARGIN) {
                document.finishPage(page)
                page = newPage()
                y = MARGIN
            }
        }

        fun gap(points: Float) {
            ensureSpace(points)
            y += points
        }

        /**
         * Section heading with orphan control: the heading never sits
         * alone at a page bottom — room for the gap, the heading and
         * at least one body line is reserved together.
         */
        fun drawSectionHeading(text: String, headingPaint: Paint, bodyPaint: Paint) {
            val headingLines = wrap(text, headingPaint, PAGE_WIDTH - MARGIN * 2)
            ensureSpace(
                SECTION_GAP + headingLines.size * lineHeight(headingPaint) +
                    4f + lineHeight(bodyPaint)
            )
            y += SECTION_GAP
            drawWrapped(text, headingPaint, extraGapAfter = 4f)
        }

        fun drawWrapped(text: String, paint: Paint, extraGapAfter: Float) {
            // Paginate line by line: reserving space for the whole
            // block pushed long content past the page bottom and
            // dropped it; each line now moves to a fresh page itself.
            val lines = wrap(text, paint, PAGE_WIDTH - MARGIN * 2)
            lines.forEach { line ->
                ensureSpace(lineHeight(paint))
                page.canvas.drawText(line, MARGIN, y - paint.fontMetrics.top, paint)
                y += lineHeight(paint)
            }
            if (extraGapAfter > 0f) y += extraGapAfter
        }

        /** Draws "Label: value" with the label bold; the value wraps under the label. */
        fun drawLabelledLine(label: String, value: String, labelPaint: Paint, valuePaint: Paint) {
            val prefix = "$label: "
            val prefixWidth = labelPaint.measureText(prefix)
            val valueWidth = PAGE_WIDTH - MARGIN * 2 - prefixWidth
            val valueLines = wrap(value, valuePaint, valueWidth)
            valueLines.forEachIndexed { index, line ->
                ensureSpace(lineHeight(valuePaint))
                if (index == 0) {
                    page.canvas.drawText(prefix, MARGIN, y - labelPaint.fontMetrics.top, labelPaint)
                    page.canvas.drawText(line, MARGIN + prefixWidth, y - valuePaint.fontMetrics.top, valuePaint)
                } else {
                    page.canvas.drawText(line, MARGIN + prefixWidth, y - valuePaint.fontMetrics.top, valuePaint)
                }
                y += lineHeight(valuePaint)
            }
        }

        fun finish() {
            document.finishPage(page)
        }
    }

    /** Splits [text] into lines that fit [maxWidth] when drawn with [paint]. */
    private fun wrap(text: String, paint: Paint, maxWidth: Float): List<String> {
        val lines = mutableListOf<String>()
        text.split("\n").forEach { paragraph ->
            if (paragraph.isEmpty()) {
                // Blank lines are content: preserve them.
                lines += ""
                return@forEach
            }
            var current = ""
            paragraph.split(" ").forEach { word ->
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (paint.measureText(candidate) <= maxWidth) {
                    current = candidate
                } else {
                    if (current.isNotEmpty()) lines += current
                    current = if (paint.measureText(word) <= maxWidth) word else {
                        // One very long word: hard-split it so it never overflows.
                        var rest = word
                        val pieces = mutableListOf<String>()
                        while (paint.measureText(rest) > maxWidth && rest.length > 1) {
                            var cut = rest.length
                            while (cut > 1 && paint.measureText(rest.substring(0, cut)) > maxWidth) cut--
                            pieces += rest.substring(0, cut)
                            rest = rest.substring(cut)
                        }
                        if (rest.isNotEmpty()) pieces += rest
                        lines += pieces.dropLast(1)
                        pieces.last()
                    }
                }
            }
            if (current.isNotEmpty()) lines += current
        }
        return lines.ifEmpty { listOf("") }
    }
}
