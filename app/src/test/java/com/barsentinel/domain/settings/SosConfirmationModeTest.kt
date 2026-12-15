package com.barsentinel.domain.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SOS confirmation mode tests. Pure Kotlin, no Android: the mode value
 * is normalised here and only persisted by SettingsStore.
 */
class SosConfirmationModeTest {

    @Test
    fun defaultIsTap() {
        assertEquals("tap", SosConfirmationMode.DEFAULT)
        assertEquals(SosConfirmationMode.TAP, SosConfirmationMode.DEFAULT)
    }

    @Test
    fun tapIsKeptAsTap() {
        assertEquals("tap", SosConfirmationMode.normalize("tap"))
        assertTrue(SosConfirmationMode.isTap("tap"))
        assertFalse(SosConfirmationMode.isTap("hold"))
    }

    @Test
    fun holdIsKeptAsHold() {
        assertEquals("hold", SosConfirmationMode.normalize("hold"))
        assertFalse(SosConfirmationMode.isTap("hold"))
    }

    @Test
    fun unknownOrMissingValuesFallBackToTap() {
        assertEquals("tap", SosConfirmationMode.normalize(null))
        assertEquals("tap", SosConfirmationMode.normalize(""))
        assertEquals("tap", SosConfirmationMode.normalize("HOLD"))
        assertEquals("tap", SosConfirmationMode.normalize("tap "))
        assertEquals("tap", SosConfirmationMode.normalize("press"))
        assertTrue(SosConfirmationMode.isTap(null))
    }
}
