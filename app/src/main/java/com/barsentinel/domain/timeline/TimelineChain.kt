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
    /** End time extended by 30 minutes on a live envelope. */
    const val EXTENDED = "EXTENDED"
    /** A revised plan saved as a new envelope version, re-acceptance pending. */
    const val REVISED = "REVISED"
    /** An SOS fired from a live envelope: texts attempted, mirror escalated. */
    const val SOS = "SOS"

    /**
     * Canonical payload for a DRAFT_CREATED event. Fixed key order, no
     * whitespace variation — the hash depends on this exact string, so it
     * must never change shape once written.
     */
    fun draftCreatedPayload(tier: String, rulesetVersion: String, intervalMinutes: Int): String =
        """{"status":${jsonString("DRAFT")},"tier":${jsonString(tier)},"ruleset":${jsonString(rulesetVersion)},"intervalMinutes":$intervalMinutes}"""

    /**
     * Canonical payload for the other lifecycle events (PROPOSED, LIVE,
     * CHECKED_IN, CLOSED). Same fixed-shape rule as [draftCreatedPayload]:
     * the string is part of the hash, so its shape must never change.
     */
    fun statusPayload(status: String, detail: String): String =
        """{"status":${jsonString(status)},"detail":${jsonString(detail)}}"""

    /**
     * JSON string literal with deterministic escaping: quotes, backslashes
     * and control characters are escaped, everything else passes through
     * unchanged. Payloads are built by hand (no JSON library in the domain
     * layer), so without this a quote or line break in a future detail
     * string would produce invalid JSON — and a different hash for the
     * same event on a re-encode.
     */
    fun jsonString(value: String): String {
        val out = StringBuilder(value.length + 2)
        out.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                '\b' -> out.append("\\b")
                '' -> out.append("\\f")
                else -> if (ch < ' ') {
                    out.append("\\u%04x".format(ch.code))
                } else {
                    out.append(ch)
                }
            }
        }
        out.append('"')
        return out.toString()
    }

    /**
     * Outcome of checking the stored chain against the chain-head anchor
     * — the (sequence, hash) of the last event the writer recorded, kept
     * in a separate store from the database ([ChainHeadAnchor]).
     */
    sealed interface AnchorCheck {
        data object Ok : AnchorCheck
        data class Mismatch(val reason: String) : AnchorCheck
    }

    /**
     * Checks the stored events against the anchor. The hash chain alone
     * cannot detect events cut off the end: the remaining prefix still
     * verifies. The anchor catches that — the stored head must reach at
     * least the anchored sequence, and the event at that sequence must
     * carry the anchored hash. A lagging anchor (the app was killed
     * between writing the event and recording the anchor) is fine: the
     * head is ahead of it and the anchored event still matches.
     *
     * What this does NOT establish: someone who rewrites the database
     * and the anchor together can produce another internally valid chain.
     * The anchor raises the bar from "rewrite one file" to "rewrite two
     * stores consistently" and catches truncation and casual tampering;
     * it is not proof against a determined rewrite of the whole device.
     * No anchor (null sequence/hash — for example events written before
     * anchors existed) means no anchor check, not a failure.
     */
    fun checkAnchor(
        events: List<HashChain.ChainEvent>,
        anchorSequence: Long?,
        anchorHash: String?
    ): AnchorCheck {
        if (anchorSequence == null || anchorHash == null) return AnchorCheck.Ok
        if (events.isEmpty()) {
            return AnchorCheck.Mismatch(
                "The timeline is empty, but event #$anchorSequence was recorded before. " +
                    "Every event has been removed."
            )
        }
        val headSequence = events.maxOf { it.sequence }
        if (headSequence < anchorSequence) {
            return AnchorCheck.Mismatch(
                "The stored record ends at event #$headSequence, but event #$anchorSequence " +
                    "was recorded before. Events were cut off the end."
            )
        }
        val anchored = events.firstOrNull { it.sequence == anchorSequence }
        if (anchored == null || anchored.eventHash != anchorHash) {
            return AnchorCheck.Mismatch(
                "The event at #$anchorSequence does not match the recorded hash. " +
                    "The stored record was changed after writing."
            )
        }
        return AnchorCheck.Ok
    }

    /**
     * Decides what the chain-head anchor should hold after a chain has
     * been verified as [HashChain.Verification.Valid]. A lagging anchor
     * (the app was killed between committing an event and recording the
     * anchor) is advanced to the verified head — otherwise a later
     * deletion of the newest events would still match the stale anchor
     * and go undetected. Returns null when the anchor needs no change:
     * no events, no anchor recorded yet but nothing to anchor to, the
     * anchor already at the head, or the head behind the anchor (that
     * last case is an [AnchorCheck.Mismatch], never a reconcile — the
     * anchor must never move backwards).
     *
     * Call only after [checkAnchor] has passed: reconciling an
     * unverified chain would bless a tampered record.
     */
    fun reconciledAnchor(
        events: List<HashChain.ChainEvent>,
        anchorSequence: Long?,
        anchorHash: String?
    ): Pair<Long, String>? {
        if (events.isEmpty()) return null
        val head = events.maxBy { it.sequence }
        if (anchorSequence == null || anchorHash == null) {
            return head.sequence to head.eventHash
        }
        if (head.sequence <= anchorSequence) return null
        val anchored = events.firstOrNull { it.sequence == anchorSequence }
        if (anchored == null || anchored.eventHash != anchorHash) return null
        return head.sequence to head.eventHash
    }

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
