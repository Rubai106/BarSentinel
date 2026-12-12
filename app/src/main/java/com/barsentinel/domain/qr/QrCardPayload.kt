package com.barsentinel.domain.qr

/**
 * The advocate identity card carried in a QR code: a plain vCard 3.0, so
 * any phone camera or contacts app can read it too. Every field is
 * self-declared — exactly what the advocate typed into their profile,
 * checked against no register. Pure Kotlin, no Android.
 */
data class QrCard(
    val name: String,
    val phone: String,
    val chamber: String = "",
    val practiceAreas: String = "",
    val enrolmentYear: String = ""
)

object QrCardPayload {

    /** Marks a card this app made. Parsing does not require it (see [parse]). */
    private const val MARKER = "X-BARSENTINEL-CARD:1"

    // Bounds for scanned text: a card is a name, a phone and a few
    // short lines. Anything bigger is not a card this app will read,
    // however it is labelled — extra fields included.
    private const val MAX_TEXT_LENGTH = 4096
    private const val MAX_LINES = 64
    private const val MAX_LINE_LENGTH = 1024
    private const val MAX_NAME_LENGTH = 100
    private const val MAX_PHONE_LENGTH = 20
    private const val MAX_FIELD_LENGTH = 200
    private const val MAX_YEAR_LENGTH = 10

    private const val AREAS_PREFIX = "Practice areas: "
    private const val ENROLLED_PREFIX = "Enrolled: "

    /** The card as vCard 3.0 text, CRLF line endings as the format asks. */
    fun encode(card: QrCard): String {
        val lines = mutableListOf(
            "BEGIN:VCARD",
            "VERSION:3.0",
            "FN:${escape(card.name.trim())}",
            "TEL;TYPE=CELL:${escape(card.phone.trim())}"
        )
        if (card.chamber.isNotBlank()) {
            lines.add("ORG:${escape(card.chamber.trim())}")
        }
        val noteLines = mutableListOf<String>()
        if (card.practiceAreas.isNotBlank()) {
            noteLines.add(AREAS_PREFIX + card.practiceAreas.trim())
        }
        if (card.enrolmentYear.isNotBlank()) {
            noteLines.add(ENROLLED_PREFIX + card.enrolmentYear.trim())
        }
        if (noteLines.isNotEmpty()) {
            lines.add("NOTE:${escape(noteLines.joinToString("\n"))}")
        }
        lines.add(MARKER)
        lines.add("END:VCARD")
        return lines.joinToString("\r\n") + "\r\n"
    }

    /**
     * Reads a card back. One complete vCard (BEGIN:VCARD first,
     * END:VCARD last, nothing outside them) with a name (FN) and a
     * phone-like TEL is accepted, within strict size bounds — the
     * BarSentinel marker is not required, so a vCard QR made by another
     * app still scans in as a contact. A card missing END:VCARD is
     * truncated and rejected, as is a TEL with letters or too few/many
     * digits. Folded lines (a line starting with a space or tab, per
     * RFC 6350 §3.2) are unfolded before parsing.
     */
    fun parse(text: String): QrCard? {
        if (text.length > MAX_TEXT_LENGTH) return null
        var sawBegin = false
        var sawEnd = false
        var name = ""
        var phone = ""
        var chamber = ""
        var practiceAreas = ""
        var enrolmentYear = ""

        // Unfold first: a continuation line starts with one space/tab
        // that is not part of the value (RFC 6350 \u00a73.2).
        val unfolded = text.split(Regex("\\r\\n|\\r|\\n"))
            .fold(mutableListOf<String>()) { acc, line ->
                if ((line.startsWith(" ") || line.startsWith("\t")) && acc.isNotEmpty()) {
                    acc[acc.lastIndex] = acc.last() + line.substring(1)
                } else acc += line
                acc
            }
        if (unfolded.size > MAX_LINES) return null
        for (rawLine in unfolded) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.length > MAX_LINE_LENGTH) return null
            // One card, in order: BEGIN:VCARD first, END:VCARD last,
            // nothing outside them and no second card inside.
            if (sawEnd) return null
            val colon = line.indexOf(':')
            if (colon <= 0) {
                if (!sawBegin) return null
                continue
            }
            // Property name, dropping any group prefix ("item1.TEL") and
            // parameters ("TEL;TYPE=CELL").
            val property = line.substring(0, colon)
                .substringAfterLast('.')
                .substringBefore(';')
                .trim()
                .uppercase()
            val value = unescape(line.substring(colon + 1)).trim()
            if (!sawBegin && property != "BEGIN") return null
            when (property) {
                "BEGIN" -> {
                    if (sawBegin || !value.equals("VCARD", ignoreCase = true)) return null
                    sawBegin = true
                }
                "END" -> {
                    if (!value.equals("VCARD", ignoreCase = true)) return null
                    sawEnd = true
                }
                "FN" -> if (name.isEmpty()) name = value
                "TEL" -> if (phone.isEmpty()) {
                    phone = value.removePrefix("tel:").removePrefix("TEL:").trim()
                }
                "ORG" -> if (chamber.isEmpty()) chamber = value
                "NOTE" -> {
                    // Only our own labelled lines are read back; a free-text
                    // note from another app is not practice areas, so it is
                    // left out rather than mislabelled.
                    for (noteLine in value.lines()) {
                        val trimmed = noteLine.trim()
                        when {
                            trimmed.startsWith(AREAS_PREFIX) && practiceAreas.isEmpty() ->
                                practiceAreas = trimmed.removePrefix(AREAS_PREFIX).trim()
                            trimmed.startsWith(ENROLLED_PREFIX) && enrolmentYear.isEmpty() ->
                                enrolmentYear = trimmed.removePrefix(ENROLLED_PREFIX).trim()
                        }
                    }
                }
            }
        }

        if (!sawBegin || !sawEnd || name.isBlank() || !isPhoneLike(phone)) return null
        if (name.length > MAX_NAME_LENGTH || phone.length > MAX_PHONE_LENGTH ||
            chamber.length > MAX_FIELD_LENGTH ||
            practiceAreas.length > MAX_FIELD_LENGTH ||
            enrolmentYear.length > MAX_YEAR_LENGTH
        ) {
            return null
        }
        return QrCard(
            name = name,
            phone = phone,
            chamber = chamber,
            practiceAreas = practiceAreas,
            enrolmentYear = enrolmentYear
        )
    }

    /** Digits with an optional leading +, separators allowed; 7–15 digits. */
    private fun isPhoneLike(phone: String): Boolean {
        val trimmed = phone.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isLetter() }) return false
        if (!trimmed.all { it.isDigit() || it in "+()-. " }) return false
        if (trimmed.count { it == '+' } > 1) return false
        if ('+' in trimmed && !trimmed.startsWith("+")) return false
        return trimmed.count { it.isDigit() } in 7..15
    }

    /** vCard value escaping: backslash first, then newline, comma, semicolon. */
    private fun escape(value: String): String =
        value
            .replace("\\", "\\\\")
            .replace("\r\n", "\\n")
            .replace("\n", "\\n")
            .replace("\r", "\\n")
            .replace(",", "\\,")
            .replace(";", "\\;")

    private fun unescape(value: String): String {
        val out = StringBuilder(value.length)
        var index = 0
        while (index < value.length) {
            val char = value[index]
            if (char == '\\' && index + 1 < value.length) {
                when (val next = value[index + 1]) {
                    'n', 'N' -> out.append('\n')
                    else -> out.append(next)
                }
                index += 2
            } else {
                out.append(char)
                index += 1
            }
        }
        return out.toString()
    }
}
