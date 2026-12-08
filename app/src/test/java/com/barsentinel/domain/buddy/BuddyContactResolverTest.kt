package com.barsentinel.domain.buddy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Buddy contact resolver tests: a Call / Message button is enabled only
 * when its own real number exists, and the resolver never hands back a
 * number nobody typed. Pure Kotlin — no Android, no Firestore.
 */
class BuddyContactResolverTest {

    @Test
    fun bothNumbersPresent_bothButtonsEnabledWithThoseNumbers() {
        val result = BuddyContactResolver.resolve("+8801712345678", "+8801812345678")
        assertTrue(result.canCall)
        assertTrue(result.canMessage)
        assertEquals("+8801712345678", result.callPhone)
        assertEquals("+8801812345678", result.messagePhone)
    }

    @Test
    fun advocateNumberMissing_callDisabledMessageStillEnabled() {
        val result = BuddyContactResolver.resolve(null, "+8801812345678")
        assertFalse(result.canCall)
        assertNull(result.callPhone)
        assertTrue(result.canMessage)
        assertEquals("+8801812345678", result.messagePhone)
    }

    @Test
    fun trustedNumberMissing_messageDisabledCallStillEnabled() {
        val result = BuddyContactResolver.resolve("+8801712345678", null)
        assertTrue(result.canCall)
        assertEquals("+8801712345678", result.callPhone)
        assertFalse(result.canMessage)
        assertNull(result.messagePhone)
    }

    @Test
    fun bothNumbersMissing_bothButtonsDisabled() {
        val result = BuddyContactResolver.resolve(null, null)
        assertFalse(result.canCall)
        assertFalse(result.canMessage)
        assertNull(result.callPhone)
        assertNull(result.messagePhone)
    }

    @Test
    fun blankAdvocatePhone_countsAsMissing() {
        val result = BuddyContactResolver.resolve("   ", "+8801812345678")
        assertFalse(result.canCall)
        assertNull(result.callPhone)
        assertTrue(result.canMessage)
    }

    @Test
    fun blankTrustedPhone_countsAsMissing() {
        val result = BuddyContactResolver.resolve("+8801712345678", "")
        assertTrue(result.canCall)
        assertFalse(result.canMessage)
        assertNull(result.messagePhone)
    }

    @Test
    fun resolverNeverInventsANumber_outputsAreExactlyTheInputs() {
        val advocate = "+8801712345678"
        val trusted = "+8801812345678"
        val result = BuddyContactResolver.resolve(advocate, trusted)
        // The only numbers the resolver may ever return are the ones it was given.
        assertTrue(result.callPhone == advocate)
        assertTrue(result.messagePhone == trusted)
        val missing = BuddyContactResolver.resolve(null, null)
        assertNull(missing.callPhone)
        assertNull(missing.messagePhone)
    }

    @Test
    fun numbersArePassedThroughUnchanged_notNormalisedOrReformatted() {
        val result = BuddyContactResolver.resolve("0171 234-5678", "0181 234 5678")
        assertEquals("0171 234-5678", result.callPhone)
        assertEquals("0181 234 5678", result.messagePhone)
    }
}
