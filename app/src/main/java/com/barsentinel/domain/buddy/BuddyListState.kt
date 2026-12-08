package com.barsentinel.domain.buddy

/**
 * What a Firestore-backed buddy list looks like on screen — offline
 * completeness (job-list #30).
 *
 * Pure Kotlin: no Android, no Firebase — the loading rules here are
 * unit tested in the sandbox, and the Firestore layer only reports
 * what these rules allow.
 *
 * The rule that matters most: an empty list and a list that could not
 * be loaded are NOT the same thing. Before this, a listener error
 * arrived as an empty list and a listener that never answered (offline
 * with nothing cached) left the screen showing "no requests" — both
 * claimed there was nothing to see when the truth was "could not
 * load". [Unavailable] is the third state, shown plainly on screen,
 * and it heals itself: the next snapshot that arrives moves the list
 * back to [Loaded].
 *
 * A second rule: once a list has loaded, a later failure never wipes
 * it. The cached list stays visible — it is real data from the cache
 * or the server — and the next snapshot refreshes it.
 */
sealed interface BuddyListState {
    /** Waiting for the first snapshot: the screen shows Loading. */
    data object Loading : BuddyListState

    /** A snapshot arrived — including a genuinely empty one, from the server or the cache. */
    data class Loaded(val proposals: List<Proposal>) : BuddyListState

    /** No snapshot arrived and none will: listener error, or the load timed out offline. */
    data object Unavailable : BuddyListState
}

/** What can happen to a buddy list while it loads. */
sealed interface BuddyListEvent {
    /** A snapshot arrived (server or cache), with the proposals it carries. */
    data class Snapshot(val proposals: List<Proposal>) : BuddyListEvent

    /** The listener failed: permission, or Firestore gave up. */
    data object ListenerFailed : BuddyListEvent

    /** No snapshot arrived within the load bound: offline with nothing cached. */
    data object LoadTimedOut : BuddyListEvent
}

/** The loading rules: which event moves which state where. */
object BuddyListStateMachine {
    fun next(state: BuddyListState, event: BuddyListEvent): BuddyListState {
        return when (state) {
            BuddyListState.Loading -> when (event) {
                is BuddyListEvent.Snapshot -> BuddyListState.Loaded(event.proposals)
                BuddyListEvent.ListenerFailed,
                BuddyListEvent.LoadTimedOut -> BuddyListState.Unavailable
            }
            is BuddyListState.Loaded -> when (event) {
                // A fresh snapshot replaces the list, whatever it holds.
                is BuddyListEvent.Snapshot -> BuddyListState.Loaded(event.proposals)
                // Once loaded, a failure or a timeout never wipes the
                // list: the cached proposals stay visible until a new
                // snapshot arrives.
                BuddyListEvent.ListenerFailed,
                BuddyListEvent.LoadTimedOut -> state
            }
            BuddyListState.Unavailable -> when (event) {
                // The list heals itself: a snapshot that arrives late
                // (connectivity returned) shows the real list.
                is BuddyListEvent.Snapshot -> BuddyListState.Loaded(event.proposals)
                BuddyListEvent.ListenerFailed,
                BuddyListEvent.LoadTimedOut -> state
            }
        }
    }
}
