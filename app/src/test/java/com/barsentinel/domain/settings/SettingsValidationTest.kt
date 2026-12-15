package com.barsentinel.domain.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsValidationTest {

    @Test
    fun blankOwnPhoneIsAllowed() {
        assertNull(SettingsValidation.validateOwnPhone(""))
        assertNull(SettingsValidation.validateOwnPhone("   "))
    }

    @Test
    fun shortOwnPhoneIsRejectedInPlainWords() {
        assertEquals(
            SettingsValidationError.PHONE_TOO_SHORT,
            SettingsValidation.validateOwnPhone("123")
        )
    }

    @Test
    fun longOwnPhoneIsRejectedInPlainWords() {
        assertEquals(
            SettingsValidationError.PHONE_TOO_LONG,
            SettingsValidation.validateOwnPhone("1234567890123456")
        )
    }

    @Test
    fun phoneWithLettersIsRejectedNotStripped() {
        assertEquals(
            SettingsValidationError.PHONE_HAS_LETTERS,
            SettingsValidation.validateOwnPhone("01712abc678")
        )
        assertEquals(
            SettingsValidationError.PHONE_HAS_LETTERS,
            SettingsValidation.validateContact("Ayesha", "call-me-01712345678")
        )
    }

    @Test
    fun validBangladeshiOwnPhonePasses() {
        assertNull(SettingsValidation.validateOwnPhone("01712345678"))
        assertNull(SettingsValidation.validateOwnPhone("+8801712345678"))
    }

    @Test
    fun contactNeedsAName() {
        assertEquals(
            SettingsValidationError.CONTACT_NAME_MISSING,
            SettingsValidation.validateContact("", "01712345678")
        )
    }

    @Test
    fun contactNeedsAPhone() {
        assertEquals(
            SettingsValidationError.PHONE_MISSING,
            SettingsValidation.validateContact("Ayesha", "")
        )
    }

    @Test
    fun validContactPasses() {
        assertNull(SettingsValidation.validateContact("Ayesha", "01712345678"))
    }

    @Test
    fun phoneIsNormalisedToBangladeshForm() {
        assertEquals("+8801712345678", SettingsValidation.normalizedPhone("01712345678"))
        assertEquals("+8801712345678", SettingsValidation.normalizedPhone("(017) 123-45678"))
        assertEquals("+8801712345678", SettingsValidation.normalizedPhone("+8801712345678"))
    }
}
