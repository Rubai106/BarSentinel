package com.barsentinel.domain.qr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QrCardPayloadTest {

    private fun fullCard(): QrCard = QrCard(
        name = "Advocate Rahim Uddin",
        phone = "+8801712345678",
        chamber = "Dhaka Bar Association",
        practiceAreas = "criminal, family",
        enrolmentYear = "2018"
    )

    @Test
    fun encodeHasVCardStructureAndMarker() {
        val text = QrCardPayload.encode(fullCard())
        assertTrue(text.startsWith("BEGIN:VCARD\r\n"))
        assertTrue(text.contains("VERSION:3.0"))
        assertTrue(text.contains("FN:Advocate Rahim Uddin"))
        assertTrue(text.contains("TEL;TYPE=CELL:+8801712345678"))
        assertTrue(text.contains("ORG:Dhaka Bar Association"))
        assertTrue(text.contains("X-BARSENTINEL-CARD:1"))
        assertTrue(text.trimEnd().endsWith("END:VCARD"))
    }

    @Test
    fun roundTripFullCard() {
        assertEquals(fullCard(), QrCardPayload.parse(QrCardPayload.encode(fullCard())))
    }

    @Test
    fun roundTripMinimalCardOmitsOptionalLines() {
        val card = QrCard(name = "Rahim Uddin", phone = "01712345678")
        val text = QrCardPayload.encode(card)
        assertFalse(text.contains("ORG:"))
        assertFalse(text.contains("NOTE:"))
        assertEquals(card, QrCardPayload.parse(text))
    }

    @Test
    fun roundTripAreasOnlyAndYearOnly() {
        val areasOnly = QrCard(
            name = "Rahim Uddin",
            phone = "01712345678",
            practiceAreas = "land"
        )
        assertEquals(areasOnly, QrCardPayload.parse(QrCardPayload.encode(areasOnly)))

        val yearOnly = QrCard(
            name = "Rahim Uddin",
            phone = "01712345678",
            enrolmentYear = "2020"
        )
        assertEquals(yearOnly, QrCardPayload.parse(QrCardPayload.encode(yearOnly)))
    }

    @Test
    fun escapingRoundTripsSpecialCharacters() {
        val card = QrCard(
            name = "Rahim, Jr.; Advocate\\Senior",
            phone = "+8801712345678",
            chamber = "Chamber 4; Annex, Dhaka\nSecond line",
            practiceAreas = "criminal, family; land",
            enrolmentYear = "2018"
        )
        val text = QrCardPayload.encode(card)
        // The raw separators must not appear unescaped inside values.
        assertTrue(text.contains("FN:Rahim\\, Jr.\\; Advocate\\\\Senior"))
        assertEquals(card, QrCardPayload.parse(text))
    }

    @Test
    fun parseAcceptsForeignVCardWithoutMarker() {
        val text = """
            BEGIN:VCARD
            VERSION:3.0
            FN:Karim Ahmed
            TEL;TYPE=CELL:+8801812345678
            ORG:Chattogram Bar
            NOTE:Met at court
            END:VCARD
        """.trimIndent()
        val card = QrCardPayload.parse(text)
        assertEquals("Karim Ahmed", card?.name)
        assertEquals("+8801812345678", card?.phone)
        assertEquals("Chattogram Bar", card?.chamber)
        // A free-text note is not practice areas and is not mislabelled.
        assertEquals("", card?.practiceAreas)
        assertEquals("", card?.enrolmentYear)
    }

    @Test
    fun parseHandlesLfAndCrlf() {
        val crlf = QrCardPayload.encode(fullCard())
        assertEquals(fullCard(), QrCardPayload.parse(crlf))
        assertEquals(fullCard(), QrCardPayload.parse(crlf.replace("\r\n", "\n")))
    }

    @Test
    fun parseHandlesTelParamsGroupAndTelUri() {
        val text = "BEGIN:VCARD\r\n" +
            "FN:Karim Ahmed\r\n" +
            "item1.TEL;TYPE=CELL;TYPE=VOICE:tel:+8801812345678\r\n" +
            "END:VCARD\r\n"
        assertEquals("+8801812345678", QrCardPayload.parse(text)?.phone)
    }

    @Test
    fun parseIsCaseInsensitiveForPropertyNames() {
        val text = "begin:vcard\nfn:Karim Ahmed\ntel:01712345678\nend:vcard\n"
        val card = QrCardPayload.parse(text)
        assertEquals("Karim Ahmed", card?.name)
        assertEquals("01712345678", card?.phone)
    }

    @Test
    fun parseRejectsNonVCard() {
        assertNull(QrCardPayload.parse("https://example.com/profile"))
        assertNull(QrCardPayload.parse("Rahim Uddin 01712345678"))
        assertNull(QrCardPayload.parse(""))
        // FN/TEL lines without the vCard wrapper are not a card.
        assertNull(QrCardPayload.parse("FN:Rahim Uddin\nTEL:01712345678"))
    }

    @Test
    fun parseRejectsMissingOrBlankNameOrPhone() {
        assertNull(
            QrCardPayload.parse("BEGIN:VCARD\nTEL:01712345678\nEND:VCARD")
        )
        assertNull(
            QrCardPayload.parse("BEGIN:VCARD\nFN:Rahim Uddin\nEND:VCARD")
        )
        assertNull(
            QrCardPayload.parse("BEGIN:VCARD\nFN:\nTEL:01712345678\nEND:VCARD")
        )
        assertNull(
            QrCardPayload.parse("BEGIN:VCARD\nFN:Rahim Uddin\nTEL:  \nEND:VCARD")
        )
    }

    @Test
    fun parseRejectsTruncatedCardWithoutEnd() {
        assertNull(QrCardPayload.parse("BEGIN:VCARD\nFN:Rahim Uddin\nTEL:01712345678\n"))
    }

    @Test
    fun parseRejectsNonPhoneTel() {
        assertNull(QrCardPayload.parse("BEGIN:VCARD\nFN:Rahim\nTEL:call-me-maybe\nEND:VCARD"))
        assertNull(QrCardPayload.parse("BEGIN:VCARD\nFN:Rahim\nTEL:123\nEND:VCARD"))
        assertNull(QrCardPayload.parse("BEGIN:VCARD\nFN:Rahim\nTEL:+880171234567890123\nEND:VCARD"))
    }

    @Test
    fun parseUnfoldsFoldedLines() {
        val text = "BEGIN:VCARD\r\nFN:Advocate Rahim\r\n Uddin\r\n" +
            "TEL:+8801712\r\n\t345678\r\nEND:VCARD\r\n"
        val card = QrCardPayload.parse(text)
        assertEquals("Advocate RahimUddin", card?.name)
        assertEquals("+8801712345678", card?.phone)
    }
}
