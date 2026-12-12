package com.barsentinel.domain.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProfileValidationTest {

    @Test
    fun displayNameIsRequired() {
        assertEquals(ProfileValidationError.NAME_MISSING, ProfileValidation.validateDisplayName(""))
        assertEquals(ProfileValidationError.NAME_MISSING, ProfileValidation.validateDisplayName("   "))
    }

    @Test
    fun displayNameTooLongIsRejected() {
        assertEquals(
            ProfileValidationError.NAME_TOO_LONG,
            ProfileValidation.validateDisplayName("A".repeat(101))
        )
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
        assertEquals(
            ProfileValidationError.PHONE_TOO_SHORT,
            ProfileValidation.validatePhone("1234567")
        )
    }

    @Test
    fun longPhoneIsRejected() {
        assertEquals(
            ProfileValidationError.PHONE_TOO_LONG,
            ProfileValidation.validatePhone("1234567890123456")
        )
    }

    @Test
    fun validPhonesPass() {
        assertNull(ProfileValidation.validatePhone("01712345678"))
        assertNull(ProfileValidation.validatePhone("+8801712345678"))
        assertNull(ProfileValidation.validatePhone("0171-234 5678"))
    }

    @Test
    fun phoneWithLettersOrStraySymbolsIsInvalid() {
        assertEquals(
            ProfileValidationError.PHONE_INVALID,
            ProfileValidation.validatePhone("01712abc678")
        )
        assertEquals(
            ProfileValidationError.PHONE_INVALID,
            ProfileValidation.validatePhone("01712#45678")
        )
        // A plus anywhere but the front, or twice, is not a phone number.
        assertEquals(
            ProfileValidationError.PHONE_INVALID,
            ProfileValidation.validatePhone("880+1712345678")
        )
        assertEquals(
            ProfileValidationError.PHONE_INVALID,
            ProfileValidation.validatePhone("++8801712345678")
        )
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
        assertEquals(
            ProfileValidationError.YEAR_NOT_FOUR_DIGITS,
            ProfileValidation.validateEnrolmentYear("99")
        )
        assertEquals(
            ProfileValidationError.YEAR_NOT_FOUR_DIGITS,
            ProfileValidation.validateEnrolmentYear("abcd")
        )
        assertEquals(
            ProfileValidationError.YEAR_NOT_FOUR_DIGITS,
            ProfileValidation.validateEnrolmentYear("20185")
        )
    }

    @Test
    fun enrolmentYearMustBeInRange() {
        assertEquals(
            ProfileValidationError.YEAR_OUT_OF_RANGE,
            ProfileValidation.validateEnrolmentYear("1949")
        )
        assertEquals(
            ProfileValidationError.YEAR_OUT_OF_RANGE,
            ProfileValidation.validateEnrolmentYear((java.time.Year.now().value + 1).toString())
        )
    }

    @Test
    fun enrolmentYearBoundsPass() {
        assertNull(ProfileValidation.validateEnrolmentYear("1950"))
        assertNull(ProfileValidation.validateEnrolmentYear(java.time.Year.now().value.toString()))
        assertNull(ProfileValidation.validateEnrolmentYear("2018"))
    }

    @Test
    fun freeTextIsUnrestrictedWithinLength() {
        assertNull(ProfileValidation.validateFreeText("Dhaka Bar Association", ProfileTextField.CHAMBER))
        assertNull(ProfileValidation.validateFreeText("Criminal, family, land", ProfileTextField.PRACTICE_AREAS))
    }

    @Test
    fun freeTextTooLongIsRejected() {
        assertEquals(
            ProfileValidationError.CHAMBER_TOO_LONG,
            ProfileValidation.validateFreeText("A".repeat(201), ProfileTextField.CHAMBER)
        )
        assertEquals(
            ProfileValidationError.PRACTICE_AREAS_TOO_LONG,
            ProfileValidation.validateFreeText("A".repeat(201), ProfileTextField.PRACTICE_AREAS)
        )
    }

    @Test
    fun wholeFormReturnsFirstProblemInOrder() {
        assertEquals(
            ProfileValidationError.NAME_MISSING,
            ProfileValidation.validateProfile("", "123", "", "", "99")
        )
        assertEquals(
            ProfileValidationError.PHONE_TOO_SHORT,
            ProfileValidation.validateProfile("Ayesha", "123", "", "", "99")
        )
        assertEquals(
            ProfileValidationError.YEAR_NOT_FOUR_DIGITS,
            ProfileValidation.validateProfile("Ayesha", "01712345678", "", "", "99")
        )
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
}
