package com.barsentinel.domain.envelope

import java.time.Instant
import java.time.ZoneId

/**
 * Envelope lifecycle state machine (spec §8, Feature 1).
 *
 * Pure Kotlin — no Android or Room imports — so the rules run as plain
 * unit tests, the same way HashChain and TimelineChain do.
 *
 * Statuses are stored as strings on [com.barsentinel.data.local.EnvelopeEntity].
 * The transitions this feature implements are the ones the UI offers:
 *
 *   DRAFT -> PROPOSED -> LIVE -> CLOSED_SAFE
 *   DRAFT/PROPOSED -> CLOSED_SAFE (closed before going live)
 *   LIVE -> ESCALATING (SOS) -> CLOSED_SOS (closed after SOS)
 *   LIVE -> EXPIRED (expected end + grace passed without closing)
 *
 * ACTIVE is a status other features move an envelope into; this state
 * machine defines no outgoing transition for it, and CLOSED_SAFE /
 * CLOSED_SOS / EXPIRED are terminal — nothing leaves them. A transition
 * this machine does not list is forbidden, not merely unimplemented in
 * the UI: the ViewModels re-check the guard before writing.
 */
object EnvelopeLifecycle {

    const val DRAFT = "DRAFT"
    const val PROPOSED = "PROPOSED"
    const val LIVE = "LIVE"
    const val ACTIVE = "ACTIVE"
    const val ESCALATING = "ESCALATING"
    const val CLOSED_SAFE = "CLOSED_SAFE"
    const val CLOSED_SOS = "CLOSED_SOS"
    const val EXPIRED = "EXPIRED"

    /**
     * Required precautions whose terms are about the buddy: going live
     * without that buddy's acceptance would bypass them, so the
     * "go live anyway" override never applies while one is active.
     * R-02 (after dark) and R-06 (return transport) are Required too,
     * but their terms are not buddy acceptance, so they do not block
     * an otherwise buddy-optional plan from going live.
     */
    val REQUIRED_BUDDY_RULES: Set<String> = setOf("R-01", "R-05", "R-07", "R-12")

    /** The only status changes this feature performs. */
    private val allowedTransitions: Map<String, Set<String>> = mapOf(
        DRAFT to setOf(PROPOSED, CLOSED_SAFE),
        PROPOSED to setOf(LIVE, CLOSED_SAFE),
        LIVE to setOf(CLOSED_SAFE, ESCALATING, EXPIRED),
        ESCALATING to setOf(CLOSED_SOS)
    )

    /** True only for a status change this feature performs. */
    fun canTransition(from: String, to: String): Boolean =
        allowedTransitions[from]?.contains(to) == true

    /** A check-in counts only while the envelope is live. */
    fun canCheckIn(status: String): Boolean = status == LIVE

    /** The end time moves only while the envelope is live. */
    fun canExtend(status: String): Boolean = status == LIVE

    /** Closing is allowed from DRAFT, PROPOSED, LIVE or ESCALATING, and nowhere else. */
    fun canClose(status: String): Boolean =
        status == DRAFT || status == PROPOSED || status == LIVE || status == ESCALATING

    /** Terminal statuses: no transition, check-in, extend or close leaves them. */
    fun isTerminal(status: String): Boolean =
        status == CLOSED_SAFE || status == CLOSED_SOS || status == EXPIRED

    /**
     * A LIVE plan whose expected end plus grace has passed is expired,
     * not silently live forever: the caller moves it to [EXPIRED],
     * which also stops location sharing (sharing is LIVE-only).
     */
    fun isPastEndAndGrace(
        status: String,
        expectedEndEpochMillis: Long,
        graceMinutes: Int,
        nowEpochMillis: Long
    ): Boolean = status == LIVE &&
        nowEpochMillis > expectedEndEpochMillis + graceMinutes.coerceAtLeast(0) * 60_000L
}

/**
 * Schedule/area validation shared by the wizard and the revision save,
 * so a plan can never be stored with a backwards, already-finished or
 * implausibly long schedule, or an area label long enough to be an
 * exact address (the buddy sees this exact text on the proposal).
 */
object PlanSchedule {

    const val MAX_AREA_LENGTH = 80
    const val MIN_SPAN_MINUTES = 15
    const val MAX_SPAN_MINUTES = 12 * 60

    enum class Error {
        AREA_BLANK, AREA_TOO_LONG, MISSING_TIME, END_NOT_AFTER_START,
        END_IN_PAST, SPAN_TOO_SHORT, SPAN_TOO_LONG
    }

    fun validate(
        areaLabel: String,
        startEpochMillis: Long?,
        endEpochMillis: Long?,
        nowEpochMillis: Long
    ): Error? = when {
        areaLabel.isBlank() -> Error.AREA_BLANK
        areaLabel.trim().length > MAX_AREA_LENGTH -> Error.AREA_TOO_LONG
        startEpochMillis == null || endEpochMillis == null -> Error.MISSING_TIME
        endEpochMillis <= startEpochMillis -> Error.END_NOT_AFTER_START
        endEpochMillis <= nowEpochMillis -> Error.END_IN_PAST
        endEpochMillis - startEpochMillis < MIN_SPAN_MINUTES * 60_000L ->
            Error.SPAN_TOO_SHORT
        endEpochMillis - startEpochMillis > MAX_SPAN_MINUTES * 60_000L ->
            Error.SPAN_TOO_LONG
        else -> null
    }

    /** Whole minutes between start and end, at least 1. */
    fun durationMinutes(startEpochMillis: Long, endEpochMillis: Long): Int =
        ((endEpochMillis - startEpochMillis) / 60_000L).toInt().coerceAtLeast(1)

    /**
     * "Finishes after dark", derived from the schedule instead of asked
     * separately (the two could contradict each other): the end falls
     * at/after 18:00 or before 06:00 local time.
     */
    fun finishesAfterDark(endEpochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val hour = Instant.ofEpochMilli(endEpochMillis).atZone(zone).hour
        return hour >= 18 || hour < 6
    }
}
