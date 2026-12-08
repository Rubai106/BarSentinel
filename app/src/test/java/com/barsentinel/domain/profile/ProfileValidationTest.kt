package com.barsentinel.domain.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileValidationTest {

    @Test
    fun displayNameIsRequired() {
        val error = ProfileValidation.validateDisplayName("")
        assertTrue(error != null && error.contains("name"))
        val blankError = ProfileValidation.validateDisplayName("   ")
        assertTrue(blankError != null && blankError.contains("name"))
    }

    @Test
    fun displayNameTooLongIsRejected() {
        val error = ProfileValidation.validateDisplayName("A".repeat(101))
        assertTrue(error != null && error.contains("too long"))
    }

    @Test
    fun displayNameAtLimitPasses() {
        assertNull(ProfileValidation.validateDisplayName("A".repeat(100)))
    }

    @Test
    fun blankPhoneIsAllowed() {
        assertNull(ProfileValidation.validatePhone(""))
        assertNull(ProfileValidation.validatePhone("   "))
    }

    @Test
    fun shortPhoneIsRejected() {
        val error = ProfileValidation.validatePhone("1234567")
        assertTrue(error != null && error.contains("too short"))
    }

    @Test
    fun longPhoneIsRejected() {
        val error = ProfileValidation.validatePhone("1234567890123456")
        assertTrue(error != null && error.contains("too long"))
    }

    @Test
    fun validPhonesPass() {
        assertNull(ProfileValidation.validatePhone("01712345678"))
        assertNull(ProfileValidation.validatePhone("+8801712345678"))
        assertNull(ProfileValidation.validatePhone("0171-234 5678"))
    }

    @Test
    fun eightDigitPhoneIsTheMinimum() {
        assertNull(ProfileValidation.validatePhone("12345678"))
    }

    @Test
    fun fifteenDigitPhoneIsTheMaximum() {
        assertNull(ProfileValidation.validatePhone("+123456789012345"))
    }

    @Test
    fun blankEnrolmentYearIsAllowed() {
        assertNull(ProfileValidation.validateEnrolmentYear(""))
        assertNull(ProfileValidation.validateEnrolmentYear("   "))
    }

    @Test
    fun enrolmentYearMustBeFourDigits() {
        val short = ProfileValidation.validateEnrolmentYear("99")
        assertTrue(short != null && short.contains("four digits"))
        val letters = ProfileValidation.validateEnrolmentYear("abcd")
        assertTrue(letters != null && letters.contains("four digits"))
        val five = ProfileValidation.validateEnrolmentYear("20185")
        assertTrue(five != null && five.contains("four digits"))
    }

    @Test
    fun enrolmentYearMustBeInRange() {
        val early = ProfileValidation.validateEnrolmentYear("1949")
        assertTrue(early != null && early.contains("1950"))
        val future = ProfileValidation.validateEnrolmentYear("2027")
        assertTrue(future != null && future.contains("2026"))
    }

    @Test
    fun enrolmentYearBoundsPass() {
        assertNull(ProfileValidation.validateEnrolmentYear("1950"))
        assertNull(ProfileValidation.validateEnrolmentYear("2026"))
        assertNull(ProfileValidation.validateEnrolmentYear("2018"))
    }

    @Test
    fun freeTextIsUnrestrictedWithinLength() {
        assertNull(ProfileValidation.validateFreeText("Dhaka Bar Association", "chamber"))
        assertNull(ProfileValidation.validateFreeText("Criminal, family, land", "practice areas"))
    }

    @Test
    fun freeTextTooLongIsRejected() {
        val error = ProfileValidation.validateFreeText("A".repeat(201), "chamber")
        assertTrue(error != null && error.contains("too long"))
    }

    @Test
    fun wholeFormReturnsFirstProblemInOrder() {
        val nameFirst = ProfileValidation.validateProfile("", "123", "", "", "99")
        assertTrue(nameFirst != null && nameFirst.contains("name"))
        val phoneSecond = ProfileValidation.validateProfile("Ayesha", "123", "", "", "99")
        assertTrue(phoneSecond != null && phoneSecond.contains("too short"))
        val yearLast = ProfileValidation.validateProfile("Ayesha", "01712345678", "", "", "99")
        assertTrue(yearLast != null && yearLast.contains("four digits"))
    }

    @Test
    fun validFormPasses() {
        assertNull(
            ProfileValidation.validateProfile(
                "Ayesha Rahman",
                "+8801712345678",
                "Dhaka Bar Association",
                "Criminal, family",
                "2018"
            )
        )
        assertNull(ProfileValidation.validateProfile("Ayesha Rahman", "", "", "", ""))
    }

    @Test
    fun phoneIsNormalised() {
        assertEquals("+8801712345678", ProfileValidation.normalizedPhone("+880 1712-345678"))
        assertEquals("01712345678", ProfileValidation.normalizedPhone("0171 234 5678"))
        assertEquals("", ProfileValidation.normalizedPhone("   "))
    }
}
