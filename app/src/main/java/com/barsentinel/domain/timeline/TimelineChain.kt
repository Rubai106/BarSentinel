package com.barsentinel.domain.timeline

import com.barsentinel.domain.chain.HashChain

/**
 * Timeline chain helpers (spec §10, Phase 3). Pure JVM code — no Android
 * dependency — so the writer's chain logic runs as plain unit tests, the
 * same way HashChain itself does.
 *
 * Event types are the envelope lifecycle; DRAFT_CREATED is the first event
 * of every envelope, written when a compiled plan is saved. Later hooks
 * (PROPOSED / LIVE / CHECKED_IN / CLOSED) append to the same chain by
 * reading the latest event first, so the chain can never fork.
 */
object TimelineChain {

    const val DRAFT_CREATED = "DRAFT_CREATED"
    const val PROPOSED = "PROPOSED"
    const val LIVE = "LIVE"
    const val CHECKED_IN = "CHECKED_IN"
    const val CLOSED = "CLOSED"

    /**
     * Canonical payload for a DRAFT_CREATED event. Fixed key order, no
     * whitespace variation — the hash depends on this exact string, so it
     * must never change shape once written.
     */
    fun draftCreatedPayload(tier: String, rulesetVersion: String, intervalMinutes: Int): String =
        """{"status":"DRAFT","tier":"$tier","ruleset":"$rulesetVersion","intervalMinutes":$intervalMinutes}"""

    /**
     * Canonical payload for the other lifecycle events (PROPOSED, LIVE,
     * CHECKED_IN, CLOSED). Same fixed-shape rule as [draftCreatedPayload]:
     * the string is part of the hash, so its shape must never change.
     */
    fun statusPayload(status: String, detail: String): String =
        """{"status":"$status","detail":"$detail"}"""

    /**
     * Builds the next event in an envelope's chain, linked to [previous]
     * (null for the first event, which links to the genesis hash).
     */
    fun nextEvent(
        previous: HashChain.ChainEvent?,
        envelopeId: String,
        eventType: String,
        timestampEpochMillis: Long,
        canonicalPayload: String
    ): HashChain.ChainEvent =
        HashChain.append(previous, envelopeId, eventType, timestampEpochMillis, canonicalPayload)
}
