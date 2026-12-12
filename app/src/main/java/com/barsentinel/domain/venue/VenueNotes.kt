package com.barsentinel.domain.venue

/**
 * Venue notes: the advocate's own notes about places they visit.
 * Pure Kotlin, no Android. Validation returns an error code, never a
 * message — the screen maps the code to a string resource so the copy
 * follows the app language. Nothing here checks a venue against any
 * register; a note is only what the advocate wrote.
 */

/** Why a venue note cannot be saved yet. */
enum class VenueError {
    NAME_REQUIRED,
    NAME_TOO_LONG,
    AREA_TOO_LONG,
    NOTES_TOO_LONG,
    LAST_VISITED_IN_FUTURE,
    INVALID_LINK
}

/** Length caps, counted after trimming. */
const val VENUE_NAME_MAX_LENGTH = 100
const val VENUE_AREA_MAX_LENGTH = 100
const val VENUE_NOTES_MAX_LENGTH = 2000

/**
 * The whole form. Returns the first problem found, in field order, so
 * the screen shows one clear next step at a time, or null when the
 * note can be saved.
 *
 * [lastVisitedEpochMillis] is a calendar date stored as UTC midnight
 * (what the Material3 date picker returns). [nowEpochMillis] is the
 * caller's "now"; the form passes the end of the current local day so
 * picking today is never rejected just because UTC midnight of today
 * is still ahead of the clock in a UTC+ timezone.
 */
fun validateVenueNote(
    name: String,
    area: String,
    notes: String,
    lastVisitedEpochMillis: Long?,
    nowEpochMillis: Long,
    linkKind: String = "",
    linkedId: String? = null,
    /**
     * The caller's local "today" as a UTC-midnight calendar date (the
     * same encoding as [lastVisitedEpochMillis]). When given, the
     * future check compares calendar dates and is exact in every
     * timezone. When null it falls back to comparing against
     * [nowEpochMillis] as an instant, which can be off by a day near
     * midnight in UTC-negative zones — callers should pass it.
     */
    todayUtcMidnightEpochMillis: Long? = null
): VenueError? {
    if (name.isBlank()) return VenueError.NAME_REQUIRED
    if (name.trim().length > VENUE_NAME_MAX_LENGTH) return VenueError.NAME_TOO_LONG
    if (area.trim().length > VENUE_AREA_MAX_LENGTH) return VenueError.AREA_TOO_LONG
    if (notes.trim().length > VENUE_NOTES_MAX_LENGTH) return VenueError.NOTES_TOO_LONG
    if (lastVisitedEpochMillis != null && if (todayUtcMidnightEpochMillis != null) {
            utcDayStart(lastVisitedEpochMillis) > utcDayStart(todayUtcMidnightEpochMillis)
        } else {
            lastVisitedEpochMillis > nowEpochMillis
        }
    ) {
        return VenueError.LAST_VISITED_IN_FUTURE
    }
    // A link must name a known kind and carry that record's id; an
    // unlinked note must not carry a stray id.
    val kind = linkKind.trim().uppercase()
    val id = linkedId?.trim().orEmpty()
    when (kind) {
        "" -> if (id.isNotEmpty()) return VenueError.INVALID_LINK
        "ENVELOPE", "INCIDENT" -> if (id.isEmpty()) return VenueError.INVALID_LINK
        else -> return VenueError.INVALID_LINK
    }
    return null
}

/**
 * Most recently visited first; notes with no visit date go last.
 * Within the same visit date (or no date), the most recently updated
 * note comes first. The sort is stable, so fully tied notes keep
 * their incoming order.
 */
fun <T> sortVenuesByRecency(
    items: List<T>,
    lastVisited: (T) -> Long?,
    updatedAt: (T) -> Long
): List<T> = items.sortedWith(
    compareBy<T> { item -> if (lastVisited(item) == null) 1 else 0 }
        .thenByDescending { item -> lastVisited(item) ?: Long.MIN_VALUE }
        .thenByDescending { item -> updatedAt(item) }
)

/** Start of the UTC calendar day containing [epochMillis]. */
private fun utcDayStart(epochMillis: Long): Long =
    Math.floorDiv(epochMillis, 86_400_000L) * 86_400_000L
