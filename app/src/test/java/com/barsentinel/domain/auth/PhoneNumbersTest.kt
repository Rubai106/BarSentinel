package com.barsentinel.domain.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phone number normalization for Firebase phone auth (Milestone 2). */
class PhoneNumbersTest {

    @Test
    fun bangladeshiMobileWithoutCountryCodeNormalizes() {
        assertEquals("+8801712345678", PhoneNumbers.normalizeToE164("01712345678"))
    }

    @Test
    fun bangladeshiMobileWithCountryCodeNormalizes() {
        assertEquals("+8801712345678", PhoneNumbers.normalizeToE164("8801712345678"))
        assertEquals("+8801712345678", PhoneNumbers.normalizeToE164("+8801712345678"))
    }

    @Test
    fun spacesAndDashesAreIgnored() {
        assertEquals("+8801712345678", PhoneNumbers.normalizeToE164("01712 345678"))
        assertEquals("+8801712345678", PhoneNumbers.normalizeToE164("01712-345678"))
        assertEquals("+8801712345678", PhoneNumbers.normalizeToE164(" 01712345678 "))
    }

    @Test
    fun otherValidE164NumbersPassThrough() {
        assertEquals("+14155550132", PhoneNumbers.normalizeToE164("+14155550132"))
        assertEquals("+442071234567", PhoneNumbers.normalizeToE164("+442071234567"))
    }

    @Test
    fun unusableInputReturnsNull() {
        assertNull(PhoneNumbers.normalizeToE164(""))
        assertNull(PhoneNumbers.normalizeToE164("123"))
        assertNull(PhoneNumbers.normalizeToE164("01"))
        assertNull(PhoneNumbers.normalizeToE164("not a number"))
        assertNull(PhoneNumbers.normalizeToE164("0171234567"))
    }

    @Test
    fun isValidE164AcceptsWellFormedNumbersOnly() {
        assertTrue(PhoneNumbers.isValidE164("+8801712345678"))
        assertTrue(PhoneNumbers.isValidE164("+14155550132"))
        assertFalse(PhoneNumbers.isValidE164("01712345678"))
        assertFalse(PhoneNumbers.isValidE164("+880123"))
        assertFalse(PhoneNumbers.isValidE164(""))
    }

    @Test
    fun isBangladeshiMobileMatchesBangladeshiMobilesOnly() {
        assertTrue(PhoneNumbers.isBangladeshiMobile("+8801712345678"))
        assertTrue(PhoneNumbers.isBangladeshiMobile("+8801912345678"))
        assertFalse(PhoneNumbers.isBangladeshiMobile("+8801212345678"))
        assertFalse(PhoneNumbers.isBangladeshiMobile("+14155550132"))
    }
}
