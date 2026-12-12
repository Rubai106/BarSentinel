package com.barsentinel.domain.settings

import com.barsentinel.domain.compiler.Company
import com.barsentinel.domain.compiler.CompilerInput
import com.barsentinel.domain.compiler.Connectivity
import com.barsentinel.domain.compiler.Counterparty
import com.barsentinel.domain.compiler.EngagementCompiler
import com.barsentinel.domain.compiler.EngagementType
import com.barsentinel.domain.compiler.Travel
import com.barsentinel.domain.compiler.VenueFamiliarity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

/**
 * The check-in default threaded into the compiler. These live in this
 * file because the task's file set allows only the two new settings
 * test files; they cover EngagementCompiler.compile(input, base) only.
 */
class EngagementCompilerBaseIntervalTest {

    private fun plainInput(finishesAfterDark: Boolean = false, counterparty: Counterparty? = null): CompilerInput {
        return CompilerInput(
            engagementType = EngagementType.CLIENT_MEETING,
            venueFamiliarity = VenueFamiliarity.KNOWN_VENUE,
            finishesAfterDark = finishesAfterDark,
            durationMinutes = 60,
            company = Company.WITH_COLLEAGUE,
            counterparty = counterparty,
            travel = Travel.OWN_TRANSPORT,
            connectivity = Connectivity.GOOD
        )
    }

    @Test
    fun noRuleKeepsTheAdvocatesDefault() {
        val result = EngagementCompiler.compile(plainInput(), 60)
        assertEquals(60, result.intervalMinutes)
        assertTrue(result.conflictNotes.isEmpty())
    }

    @Test
    fun defaultCallStillStartsFromThirty() {
        val result = EngagementCompiler.compile(plainInput())
        assertEquals(30, result.intervalMinutes)
    }

    @Test
    fun ruleShortensALongerDefault() {
        val result = EngagementCompiler.compile(plainInput(finishesAfterDark = true), 60)
        assertEquals(20, result.intervalMinutes)
        assertEquals(1, result.conflictNotes.size)
        val note = result.conflictNotes.single()
        assertEquals("R-02", note.winnerRuleId)
        assertEquals(20, note.intervalMinutes)
        assertEquals(60, note.baseIntervalMinutes)
        assertTrue(note.overriddenRuleIds.isEmpty())
    }

    @Test
    fun ruleCannotLengthenAStricterDefault() {
        // R-02 would set 20 minutes; the advocate chose 15, which stays.
        val result = EngagementCompiler.compile(plainInput(finishesAfterDark = true), 15)
        assertEquals(15, result.intervalMinutes)
        assertTrue(result.conflictNotes.isEmpty())
    }

    @Test
    fun strictestRuleStillWinsUnderALongerDefault() {
        val result = EngagementCompiler.compile(
            plainInput(finishesAfterDark = true, counterparty = Counterparty.PREVIOUSLY_DIFFICULT),
            45
        )
        assertEquals(15, result.intervalMinutes)
        assertEquals("R-05", result.conflictNotes.single().winnerRuleId)
    }

    @Test
    fun baseIntervalIsClampedToTheOfferedRange() {
        assertEquals(5, EngagementCompiler.compile(plainInput(), 3).intervalMinutes)
        assertEquals(120, EngagementCompiler.compile(plainInput(), 300).intervalMinutes)
    }
}
