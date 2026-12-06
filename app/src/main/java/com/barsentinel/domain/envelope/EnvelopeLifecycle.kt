package com.barsentinel.domain.envelope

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
 *   PROPOSED -> CLOSED_SAFE (closed before going live)
 *
 * ACTIVE and ESCALATING are statuses other features (escalation, SOS)
 * move an envelope into; this state machine defines no outgoing
 * transition for them, and CLOSED_SAFE / CLOSED_SOS / EXPIRED are
 * terminal — nothing leaves them. A transition this machine does not
 * list is forbidden, not merely unimplemented in the UI: the
 * ViewModels re-check the guard before writing.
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

    /** The only status changes this feature performs. */
    private val allowedTransitions: Map<String, Set<String>> = mapOf(
        DRAFT to setOf(PROPOSED),
        PROPOSED to setOf(LIVE, CLOSED_SAFE),
        LIVE to setOf(CLOSED_SAFE)
    )

    /** True only for a status change this feature performs. */
    fun canTransition(from: String, to: String): Boolean =
        allowedTransitions[from]?.contains(to) == true

    /** A check-in counts only while the envelope is live. */
    fun canCheckIn(status: String): Boolean = status == LIVE

    /** The end time moves only while the envelope is live. */
    fun canExtend(status: String): Boolean = status == LIVE

    /** Closing is allowed from PROPOSED or LIVE, and nowhere else. */
    fun canClose(status: String): Boolean = status == PROPOSED || status == LIVE

    /** Terminal statuses: no transition, check-in, extend or close leaves them. */
    fun isTerminal(status: String): Boolean =
        status == CLOSED_SAFE || status == CLOSED_SOS || status == EXPIRED
}
