package com.barsentinel.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Direct-call decision tests. Pure Kotlin, no Android: the permission
 * state goes in, the tap's action comes out. The tap must never be a
 * dead end — every non-granted state either asks in context or opens
 * the dialler with the number filled in.
 */
class CallHelpTest {

    @Test
    fun grantedCallsDirectly() {
        assertEquals(
            CallAction.CALL_DIRECTLY,
            callAction(granted = true, requestedBefore = false, shouldShowRationale = false)
        )
        assertEquals(
            CallAction.CALL_DIRECTLY,
            callAction(granted = true, requestedBefore = true, shouldShowRationale = true)
        )
        assertEquals(
            CallAction.CALL_DIRECTLY,
            callAction(granted = true, requestedBefore = true, shouldShowRationale = false)
        )
    }

    @Test
    fun neverAskedRequestsPermission() {
        // shouldShowRationale is also false before the first ask; the
        // requestedBefore flag is what keeps this from reading as a
        // permanent denial.
        assertEquals(
            CallAction.REQUEST_PERMISSION,
            callAction(granted = false, requestedBefore = false, shouldShowRationale = false)
        )
    }

    @Test
    fun deniedOnceButAskableRequestsAgain() {
        assertEquals(
            CallAction.REQUEST_PERMISSION,
            callAction(granted = false, requestedBefore = true, shouldShowRationale = true)
        )
    }

    @Test
    fun permanentlyDeniedOpensDialler() {
        assertEquals(
            CallAction.OPEN_DIALLER,
            callAction(granted = false, requestedBefore = true, shouldShowRationale = false)
        )
    }

    @Test
    fun directoryNumbersPassThroughUnchanged() {
        assertEquals("999", sanitisedCallNumber("999"))
        assertEquals("109", sanitisedCallNumber("109"))
        assertEquals("1098", sanitisedCallNumber("1098"))
        assertEquals("16699", sanitisedCallNumber("16699"))
    }

    @Test
    fun humanFormattingIsStripped() {
        assertEquals("+8801712345678", sanitisedCallNumber(" +880 1712-345 678 "))
        assertEquals("01712345678", sanitisedCallNumber("(01712) 345.678"))
    }

    @Test
    fun strayPlusSignsAreDropped() {
        assertEquals("8801712", sanitisedCallNumber("880+1712"))
        assertEquals("+8801712", sanitisedCallNumber("+880+1712"))
    }

    @Test
    fun keypadCharactersSurvive() {
        assertEquals("*121#", sanitisedCallNumber("*121#"))
    }

    @Test
    fun numberWithoutDigitsIsRejected() {
        assertNull(sanitisedCallNumber(""))
        assertNull(sanitisedCallNumber("   "))
        assertNull(sanitisedCallNumber("call me"))
        assertNull(sanitisedCallNumber("+"))
        assertNull(sanitisedCallNumber("*#"))
    }
}
