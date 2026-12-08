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
    fun defaultIsHold() {
        assertEquals("hold", SosConfirmationMode.DEFAULT)
        assertEquals(SosConfirmationMode.HOLD, SosConfirmationMode.DEFAULT)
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
    fun unknownOrMissingValuesFallBackToHold() {
        assertEquals("hold", SosConfirmationMode.normalize(null))
        assertEquals("hold", SosConfirmationMode.normalize(""))
        assertEquals("hold", SosConfirmationMode.normalize("HOLD"))
        assertEquals("hold", SosConfirmationMode.normalize("tap "))
        assertEquals("hold", SosConfirmationMode.normalize("press"))
        assertFalse(SosConfirmationMode.isTap(null))
    }
}
