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
        val error = SettingsValidation.validateOwnPhone("123")
        assertTrue(error != null && error.contains("too short"))
    }

    @Test
    fun longOwnPhoneIsRejectedInPlainWords() {
        val error = SettingsValidation.validateOwnPhone("1234567890123456")
        assertTrue(error != null && error.contains("too long"))
    }

    @Test
    fun validBangladeshiOwnPhonePasses() {
        assertNull(SettingsValidation.validateOwnPhone("01712345678"))
        assertNull(SettingsValidation.validateOwnPhone("+8801712345678"))
    }

    @Test
    fun contactNeedsAName() {
        val error = SettingsValidation.validateContact("", "01712345678")
        assertTrue(error != null && error.contains("name"))
    }

    @Test
    fun contactNeedsAPhone() {
        val error = SettingsValidation.validateContact("Ayesha", "")
        assertTrue(error != null && error.contains("phone number"))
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
        assertTrue(result.conflictNotes.single().contains("R-02"))
        assertTrue(result.conflictNotes.single().contains("60-minute default"))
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
        assertTrue(result.conflictNotes.single().contains("R-05"))
    }

    @Test
    fun baseIntervalIsClampedToTheOfferedRange() {
        assertEquals(5, EngagementCompiler.compile(plainInput(), 3).intervalMinutes)
        assertEquals(120, EngagementCompiler.compile(plainInput(), 300).intervalMinutes)
    }
}
