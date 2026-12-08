package com.barsentinel.domain.buddy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Offline completeness (job-list #30): a buddy list that could not be
 * loaded is never an empty list, and a list that already loaded is
 * never wiped by a later failure. Pure Kotlin — the Firestore layer
 * only reports what these rules allow.
 */
class BuddyListStateTest {

    private fun proposal(id: String) = Proposal(
        id = id,
        envelopeId = "env-$id",
        version = 1,
        advocateUid = "advocate-1",
        advocateName = "Advocate",
        buddyPhone = "+8801712345678",
        envelopeType = "BAR",
        areaLabel = "Dhanmondi",
        startEpochMillis = 1_000L,
        expectedEndEpochMillis = 2_000L,
        intervalMinutes = 30,
        tier = "STANDARD",
        createdAtEpochMillis = 500L
    )

    private val one = listOf(proposal("p1"))
    private val two = listOf(proposal("p1"), proposal("p2"))

    // Loading

    @Test
    fun loadingSnapshotEmptyLoadsAnEmptyList() {
        val next = BuddyListStateMachine.next(
            BuddyListState.Loading, BuddyListEvent.Snapshot(emptyList())
        )
        assertEquals(BuddyListState.Loaded(emptyList()), next)
    }

    @Test
    fun loadingSnapshotLoadsTheProposals() {
        val next = BuddyListStateMachine.next(BuddyListState.Loading, BuddyListEvent.Snapshot(one))
        assertEquals(BuddyListState.Loaded(one), next)
    }

    @Test
    fun loadingListenerFailureIsUnavailable() {
        val next = BuddyListStateMachine.next(
            BuddyListState.Loading, BuddyListEvent.ListenerFailed
        )
        assertEquals(BuddyListState.Unavailable, next)
    }

    @Test
    fun loadingTimeoutIsUnavailable() {
        val next = BuddyListStateMachine.next(
            BuddyListState.Loading, BuddyListEvent.LoadTimedOut
        )
        assertEquals(BuddyListState.Unavailable, next)
    }

    // Loaded: a later failure never wipes the list

    @Test
    fun loadedSnapshotReplacesTheList() {
        val next = BuddyListStateMachine.next(
            BuddyListState.Loaded(one), BuddyListEvent.Snapshot(two)
        )
        assertEquals(BuddyListState.Loaded(two), next)
    }

    @Test
    fun loadedSnapshotEmptyIsAGenuinelyEmptyList() {
        val next = BuddyListStateMachine.next(
            BuddyListState.Loaded(one), BuddyListEvent.Snapshot(emptyList())
        )
        assertEquals(BuddyListState.Loaded(emptyList()), next)
    }

    @Test
    fun loadedListenerFailureKeepsTheList() {
        val loaded = BuddyListState.Loaded(one)
        val next = BuddyListStateMachine.next(loaded, BuddyListEvent.ListenerFailed)
        assertEquals(loaded, next)
    }

    @Test
    fun loadedTimeoutKeepsTheList() {
        val loaded = BuddyListState.Loaded(one)
        val next = BuddyListStateMachine.next(loaded, BuddyListEvent.LoadTimedOut)
        assertEquals(loaded, next)
    }

    // Unavailable: heals itself on the next snapshot

    @Test
    fun unavailableSnapshotLoadsTheList() {
        val next = BuddyListStateMachine.next(
            BuddyListState.Unavailable, BuddyListEvent.Snapshot(one)
        )
        assertEquals(BuddyListState.Loaded(one), next)
    }

    @Test
    fun unavailableListenerFailureStaysUnavailable() {
        val next = BuddyListStateMachine.next(
            BuddyListState.Unavailable, BuddyListEvent.ListenerFailed
        )
        assertEquals(BuddyListState.Unavailable, next)
    }

    @Test
    fun unavailableTimeoutStaysUnavailable() {
        val next = BuddyListStateMachine.next(
            BuddyListState.Unavailable, BuddyListEvent.LoadTimedOut
        )
        assertEquals(BuddyListState.Unavailable, next)
    }

    @Test
    fun loadedListHoldsTheProposalsItWasGiven() {
        val loaded = BuddyListState.Loaded(two)
        assertEquals(2, loaded.proposals.size)
        assertTrue(loaded.proposals.map { it.id }.containsAll(listOf("p1", "p2")))
    }
}
