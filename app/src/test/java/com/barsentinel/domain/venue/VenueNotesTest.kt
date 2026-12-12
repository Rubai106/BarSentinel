package com.barsentinel.domain.venue

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VenueNotesTest {

    private val now = 1_700_000_000_000L

    private fun validate(
        name: String = "Dhaka Judge Court",
        area: String = "Old Dhaka",
        notes: String = "Wait by the main gate.",
        lastVisited: Long? = now - 86_400_000L
    ): VenueError? = validateVenueNote(name, area, notes, lastVisited, now)

    @Test
    fun validNotePasses() {
        assertNull(validate())
    }

    @Test
    fun optionalFieldsMayBeBlank() {
        assertNull(validate(area = "", notes = "", lastVisited = null))
        assertNull(validate(area = "   ", notes = "   ", lastVisited = null))
    }

    @Test
    fun nameIsRequired() {
        assertEquals(VenueError.NAME_REQUIRED, validate(name = ""))
        assertEquals(VenueError.NAME_REQUIRED, validate(name = "   "))
    }

    @Test
    fun nameAtLimitPassesAndOverLimitFails() {
        assertNull(validate(name = "A".repeat(VENUE_NAME_MAX_LENGTH)))
        assertEquals(
            VenueError.NAME_TOO_LONG,
            validate(name = "A".repeat(VENUE_NAME_MAX_LENGTH + 1))
        )
    }

    @Test
    fun areaAtLimitPassesAndOverLimitFails() {
        assertNull(validate(area = "A".repeat(VENUE_AREA_MAX_LENGTH)))
        assertEquals(
            VenueError.AREA_TOO_LONG,
            validate(area = "A".repeat(VENUE_AREA_MAX_LENGTH + 1))
        )
    }

    @Test
    fun notesAtLimitPassAndOverLimitFail() {
        assertNull(validate(notes = "A".repeat(VENUE_NOTES_MAX_LENGTH)))
        assertEquals(
            VenueError.NOTES_TOO_LONG,
            validate(notes = "A".repeat(VENUE_NOTES_MAX_LENGTH + 1))
        )
    }

    @Test
    fun lengthCapsCountTrimmedText() {
        assertNull(validate(name = "  " + "A".repeat(VENUE_NAME_MAX_LENGTH) + "  "))
        assertNull(validate(notes = "  " + "A".repeat(VENUE_NOTES_MAX_LENGTH) + "\n"))
    }

    @Test
    fun lastVisitedTodayPassesAndTomorrowFails() {
        assertNull(validate(lastVisited = now))
        assertEquals(
            VenueError.LAST_VISITED_IN_FUTURE,
            validate(lastVisited = now + 1L)
        )
        assertEquals(
            VenueError.LAST_VISITED_IN_FUTURE,
            validate(lastVisited = now + 86_400_000L)
        )
    }

    @Test
    fun firstProblemInFieldOrderWins() {
        assertEquals(
            VenueError.NAME_REQUIRED,
            validate(name = "", area = "A".repeat(VENUE_AREA_MAX_LENGTH + 1))
        )
        assertEquals(
            VenueError.AREA_TOO_LONG,
            validate(
                area = "A".repeat(VENUE_AREA_MAX_LENGTH + 1),
                notes = "A".repeat(VENUE_NOTES_MAX_LENGTH + 1),
                lastVisited = now + 1L
            )
        )
        assertEquals(
            VenueError.NOTES_TOO_LONG,
            validate(
                notes = "A".repeat(VENUE_NOTES_MAX_LENGTH + 1),
                lastVisited = now + 1L
            )
        )
    }

    private data class Row(val id: String, val lastVisited: Long?, val updatedAt: Long)

    private fun sortedIds(rows: List<Row>): List<String> =
        sortVenuesByRecency(rows, { it.lastVisited }, { it.updatedAt }).map { it.id }

    @Test
    fun mostRecentlyVisitedComesFirst() {
        val rows = listOf(
            Row("older", lastVisited = 100L, updatedAt = 900L),
            Row("newer", lastVisited = 300L, updatedAt = 100L),
            Row("middle", lastVisited = 200L, updatedAt = 500L)
        )
        assertEquals(listOf("newer", "middle", "older"), sortedIds(rows))
    }

    @Test
    fun noVisitDateGoesLastEvenWhenJustUpdated() {
        val rows = listOf(
            Row("undated", lastVisited = null, updatedAt = 9_999L),
            Row("dated", lastVisited = 1L, updatedAt = 1L)
        )
        assertEquals(listOf("dated", "undated"), sortedIds(rows))
    }

    @Test
    fun sameVisitDateFallsBackToMostRecentlyUpdated() {
        val rows = listOf(
            Row("stale", lastVisited = 100L, updatedAt = 100L),
            Row("fresh", lastVisited = 100L, updatedAt = 200L)
        )
        assertEquals(listOf("fresh", "stale"), sortedIds(rows))
    }

    @Test
    fun undatedNotesSortByMostRecentlyUpdated() {
        val rows = listOf(
            Row("stale", lastVisited = null, updatedAt = 100L),
            Row("fresh", lastVisited = null, updatedAt = 200L),
            Row("dated", lastVisited = 50L, updatedAt = 1L)
        )
        assertEquals(listOf("dated", "fresh", "stale"), sortedIds(rows))
    }

    @Test
    fun emptyAndSingleListsAreUnchanged() {
        assertEquals(emptyList<String>(), sortedIds(emptyList()))
        assertEquals(
            listOf("only"),
            sortedIds(listOf(Row("only", lastVisited = null, updatedAt = 1L)))
        )
    }

    @Test
    fun invalidLinkKindRejected() {
        assertEquals(
            VenueError.INVALID_LINK,
            validateVenueNote("Court", "", "", null, now, linkKind = "CLIENT", linkedId = "x")
        )
        assertEquals(
            VenueError.INVALID_LINK,
            validateVenueNote("Court", "", "", null, now, linkKind = "ENVELOPE", linkedId = null)
        )
        assertEquals(
            VenueError.INVALID_LINK,
            validateVenueNote("Court", "", "", null, now, linkKind = "", linkedId = "stray")
        )
        assertNull(
            validateVenueNote("Court", "", "", null, now, linkKind = "ENVELOPE", linkedId = "env-1")
        )
        assertNull(
            validateVenueNote("Court", "", "", null, now, linkKind = "INCIDENT", linkedId = "env-1")
        )
    }

    @Test
    fun futureCheckComparesCalendarDatesInAnyTimezone() {
        // Local today = 2026-12-12 (UTC-midnight encoding). Picking
        // today passes and tomorrow fails regardless of the instant
        // "now" falls at within the local day.
        val today = 1_797_033_600_000L // 2026-12-12T00:00:00Z
        assertNull(
            validateVenueNote(
                "Court", "", "", today, today - 12 * 3_600_000L,
                todayUtcMidnightEpochMillis = today
            )
        )
        assertEquals(
            VenueError.LAST_VISITED_IN_FUTURE,
            validateVenueNote(
                "Court", "", "", today + 86_400_000L, today + 12 * 3_600_000L,
                todayUtcMidnightEpochMillis = today
            )
        )
    }
}
