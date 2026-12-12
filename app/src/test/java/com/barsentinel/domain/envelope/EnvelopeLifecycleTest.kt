package com.barsentinel.domain.envelope

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Envelope lifecycle tests (Feature 1). Pins every allowed and forbidden
 * transition and every guard the detail screen relies on, so a later
 * change to the state machine fails loudly here first.
 */
class EnvelopeLifecycleTest {

    // Allowed transitions

    @Test
    fun draftCanGoToProposed() {
        assertTrue(EnvelopeLifecycle.canTransition("DRAFT", "PROPOSED"))
    }

    @Test
    fun proposedCanGoLive() {
        assertTrue(EnvelopeLifecycle.canTransition("PROPOSED", "LIVE"))
    }

    @Test
    fun proposedCanCloseSafe() {
        assertTrue(EnvelopeLifecycle.canTransition("PROPOSED", "CLOSED_SAFE"))
    }

    @Test
    fun liveCanCloseSafe() {
        assertTrue(EnvelopeLifecycle.canTransition("LIVE", "CLOSED_SAFE"))
    }

    // Forbidden transitions

    @Test
    fun draftCannotGoLiveDirectly() {
        assertFalse(EnvelopeLifecycle.canTransition("DRAFT", "LIVE"))
    }

    @Test
    fun draftCanCloseSafe() {
        // A draft the advocate no longer needs can be closed before
        // it is ever proposed; the detail screen offers Close on DRAFT.
        assertTrue(EnvelopeLifecycle.canTransition("DRAFT", "CLOSED_SAFE"))
    }

    @Test
    fun liveCannotGoBackToProposed() {
        assertFalse(EnvelopeLifecycle.canTransition("LIVE", "PROPOSED"))
    }

    @Test
    fun liveCannotGoBackToDraft() {
        assertFalse(EnvelopeLifecycle.canTransition("LIVE", "DRAFT"))
    }

    @Test
    fun proposedCannotGoBackToDraft() {
        assertFalse(EnvelopeLifecycle.canTransition("PROPOSED", "DRAFT"))
    }

    @Test
    fun liveCanExpire() {
        assertTrue(EnvelopeLifecycle.canTransition("LIVE", "EXPIRED"))
    }

    @Test
    fun onlyLiveCanExpire() {
        listOf("DRAFT", "PROPOSED", "ESCALATING", "CLOSED_SAFE", "CLOSED_SOS")
            .forEach { from ->
                assertFalse(
                    "$from -> EXPIRED must be forbidden",
                    EnvelopeLifecycle.canTransition(from, "EXPIRED")
                )
            }
    }

    @Test
    fun pastEndAndGraceOnlyForLive() {
        val end = 1_000_000L
        // Exactly at end + grace is not yet past it; one ms later is.
        assertFalse(
            EnvelopeLifecycle.isPastEndAndGrace("LIVE", end, 30, end + 30 * 60_000L)
        )
        assertTrue(
            EnvelopeLifecycle.isPastEndAndGrace("LIVE", end, 30, end + 30 * 60_000L + 1)
        )
        // A negative grace never shortens the window below the end.
        assertFalse(EnvelopeLifecycle.isPastEndAndGrace("LIVE", end, -5, end))
        assertTrue(EnvelopeLifecycle.isPastEndAndGrace("LIVE", end, -5, end + 1))
        listOf("DRAFT", "PROPOSED", "ESCALATING", "CLOSED_SAFE", "EXPIRED")
            .forEach { status ->
                assertFalse(
                    "$status past end + grace must not read as expirable",
                    EnvelopeLifecycle.isPastEndAndGrace(
                        status, end, 30, end + 31 * 60_000L
                    )
                )
            }
    }

    @Test
    fun liveCanBecomeEscalatingOnSos() {
        assertTrue(EnvelopeLifecycle.canTransition("LIVE", "ESCALATING"))
    }

    @Test
    fun escalatingCanCloseAsSos() {
        assertTrue(EnvelopeLifecycle.canTransition("ESCALATING", "CLOSED_SOS"))
    }

    @Test
    fun liveCannotBecomeActiveThroughThisMachine() {
        assertFalse(EnvelopeLifecycle.canTransition("LIVE", "ACTIVE"))
    }

    @Test
    fun noTransitionToItself() {
        listOf("DRAFT", "PROPOSED", "LIVE", "CLOSED_SAFE", "CLOSED_SOS", "EXPIRED").forEach { status ->
            assertFalse("Self-transition $status -> $status must be forbidden", EnvelopeLifecycle.canTransition(status, status))
        }
    }

    @Test
    fun closedSafeAcceptsNothing() {
        listOf("DRAFT", "PROPOSED", "LIVE", "ACTIVE", "ESCALATING", "CLOSED_SAFE", "CLOSED_SOS", "EXPIRED").forEach { to ->
            assertFalse("CLOSED_SAFE -> $to must be forbidden", EnvelopeLifecycle.canTransition("CLOSED_SAFE", to))
        }
    }

    @Test
    fun closedSosAcceptsNothing() {
        listOf("DRAFT", "PROPOSED", "LIVE", "ACTIVE", "ESCALATING", "CLOSED_SAFE", "CLOSED_SOS", "EXPIRED").forEach { to ->
            assertFalse("CLOSED_SOS -> $to must be forbidden", EnvelopeLifecycle.canTransition("CLOSED_SOS", to))
        }
    }

    @Test
    fun expiredAcceptsNothing() {
        listOf("DRAFT", "PROPOSED", "LIVE", "ACTIVE", "ESCALATING", "CLOSED_SAFE", "CLOSED_SOS", "EXPIRED").forEach { to ->
            assertFalse("EXPIRED -> $to must be forbidden", EnvelopeLifecycle.canTransition("EXPIRED", to))
        }
    }

    @Test
    fun unknownStatusAcceptsNothing() {
        assertFalse(EnvelopeLifecycle.canTransition("BOGUS", "LIVE"))
        assertFalse(EnvelopeLifecycle.canTransition("LIVE", "BOGUS"))
        assertFalse(EnvelopeLifecycle.canTransition("", ""))
    }

    // Check-in guard

    @Test
    fun checkInAllowedOnlyWhenLive() {
        assertTrue(EnvelopeLifecycle.canCheckIn("LIVE"))
    }

    @Test
    fun checkInForbiddenOnDraftProposedAndClosed() {
        assertFalse(EnvelopeLifecycle.canCheckIn("DRAFT"))
        assertFalse(EnvelopeLifecycle.canCheckIn("PROPOSED"))
        assertFalse(EnvelopeLifecycle.canCheckIn("ESCALATING"))
        assertFalse(EnvelopeLifecycle.canCheckIn("CLOSED_SAFE"))
        assertFalse(EnvelopeLifecycle.canCheckIn("CLOSED_SOS"))
        assertFalse(EnvelopeLifecycle.canCheckIn("EXPIRED"))
    }

    // Extend guard

    @Test
    fun extendAllowedOnlyWhenLive() {
        assertTrue(EnvelopeLifecycle.canExtend("LIVE"))
    }

    @Test
    fun extendForbiddenOnDraft() {
        assertFalse(EnvelopeLifecycle.canExtend("DRAFT"))
    }

    @Test
    fun extendForbiddenOnProposedAndClosed() {
        assertFalse(EnvelopeLifecycle.canExtend("PROPOSED"))
        assertFalse(EnvelopeLifecycle.canExtend("ESCALATING"))
        assertFalse(EnvelopeLifecycle.canExtend("CLOSED_SAFE"))
        assertFalse(EnvelopeLifecycle.canExtend("CLOSED_SOS"))
        assertFalse(EnvelopeLifecycle.canExtend("EXPIRED"))
    }

    // Close guard

    @Test
    fun closeAllowedFromDraftProposedAndLive() {
        assertTrue(EnvelopeLifecycle.canClose("DRAFT"))
        assertTrue(EnvelopeLifecycle.canClose("PROPOSED"))
        assertTrue(EnvelopeLifecycle.canClose("LIVE"))
    }

    @Test
    fun closeAllowedFromEscalating() {
        assertTrue(EnvelopeLifecycle.canClose("ESCALATING"))
    }

    @Test
    fun closeTwiceForbidden() {
        assertFalse(EnvelopeLifecycle.canClose("CLOSED_SAFE"))
        assertFalse(EnvelopeLifecycle.canClose("CLOSED_SOS"))
    }

    @Test
    fun closeForbiddenOnExpired() {
        assertFalse(EnvelopeLifecycle.canClose("EXPIRED"))
    }

    // Terminal statuses

    @Test
    fun terminalStatusesAreClosedSafeClosedSosAndExpired() {
        assertTrue(EnvelopeLifecycle.isTerminal("CLOSED_SAFE"))
        assertTrue(EnvelopeLifecycle.isTerminal("CLOSED_SOS"))
        assertTrue(EnvelopeLifecycle.isTerminal("EXPIRED"))
        assertFalse(EnvelopeLifecycle.isTerminal("DRAFT"))
        assertFalse(EnvelopeLifecycle.isTerminal("PROPOSED"))
        assertFalse(EnvelopeLifecycle.isTerminal("LIVE"))
    }
}
