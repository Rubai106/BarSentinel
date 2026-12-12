package com.barsentinel.domain.chain

import java.security.MessageDigest

/**
 * Hash-chained timeline (spec §10). Every envelope event is appended as an
 * immutable record containing the previous event's hash:
 *
 *   event_hash = SHA-256(previous_hash | envelope_id | event_type | timestamp | canonical_payload)
 *
 * Timestamps use the canonical UTC epoch-millis form. The chain shows the
 * record has not changed since it was written; it does not show the events
 * themselves were true, and no screen may claim otherwise.
 *
 * Pure JVM code — no Android dependency — so the builder and verifier run as
 * plain unit tests and in the documented independent verification script.
 */
object HashChain {

    /** Previous-hash value for the first event of an envelope. */
    const val GENESIS_PREVIOUS_HASH = "0000000000000000000000000000000000000000000000000000000000000000"

    data class ChainEvent(
        val envelopeId: String,
        val sequence: Long,
        val eventType: String,
        /** UTC epoch millis; display converts to local time. */
        val timestampEpochMillis: Long,
        /** Canonical payload: stable key order, no whitespace variation. */
        val canonicalPayload: String,
        val previousHash: String,
        val eventHash: String
    )

    /**
     * Why a chain failed verification, as a code plus the numbers the
     * explanation needs. The domain never emits English: the display
     * layer words each code in the advocate's language.
     */
    enum class BrokenReason {
        /** Sequence gap or reorder: [Broken.expectedSequence] was due. */
        SEQUENCE_GAP,
        /** The event does not link to the preceding event's hash. */
        PREVIOUS_HASH_BROKEN,
        /** The event contents changed after writing. */
        HASH_MISMATCH
    }

    /** Why the stored chain does not match the chain-head anchor. */
    enum class AnchorMismatchReason {
        /** No events stored, but an anchor was recorded before. */
        EMPTY_BUT_ANCHORED,
        /** The stored record ends before the anchored event. */
        TRUNCATED,
        /** The anchored event's hash no longer matches. */
        ANCHORED_EVENT_CHANGED
    }

    sealed interface Verification {
        data object Valid : Verification
        data object Empty : Verification
        data class Broken(
            val sequence: Long,
            val reason: BrokenReason,
            /** Set for [BrokenReason.SEQUENCE_GAP]: the sequence that was due. */
            val expectedSequence: Long? = null
        ) : Verification
        /**
         * The chain itself is internally consistent, but it does not match
         * the chain-head anchor: events were cut off the end, or the event
         * at the anchored sequence was changed. See
         * [com.barsentinel.domain.timeline.TimelineChain.checkAnchor].
         */
        data class AnchorMismatch(
            val reason: AnchorMismatchReason,
            /** The anchored sequence the record was checked against. */
            val anchorSequence: Long,
            /** Last stored sequence, for [AnchorMismatchReason.TRUNCATED]. */
            val headSequence: Long? = null
        ) : Verification
    }

    fun hashEvent(
        previousHash: String,
        envelopeId: String,
        eventType: String,
        timestampEpochMillis: Long,
        canonicalPayload: String
    ): String {
        val material = listOf(
            previousHash,
            envelopeId,
            eventType,
            timestampEpochMillis.toString(),
            canonicalPayload
        ).joinToString("|")
        return sha256Hex(material)
    }

    /** Builds the next event in a chain, linking it to [previousEvent]. */
    fun append(
        previousEvent: ChainEvent?,
        envelopeId: String,
        eventType: String,
        timestampEpochMillis: Long,
        canonicalPayload: String
    ): ChainEvent {
        val previousHash = previousEvent?.eventHash ?: GENESIS_PREVIOUS_HASH
        val sequence = (previousEvent?.sequence ?: 0L) + 1L
        return ChainEvent(
            envelopeId = envelopeId,
            sequence = sequence,
            eventType = eventType,
            timestampEpochMillis = timestampEpochMillis,
            canonicalPayload = canonicalPayload,
            previousHash = previousHash,
            eventHash = hashEvent(
                previousHash,
                envelopeId,
                eventType,
                timestampEpochMillis,
                canonicalPayload
            )
        )
    }

    /**
     * Verifies a chain. Events must be in sequence order. The verifier names
     * the first broken link — it does not merely say "invalid" (spec §10).
     */
    fun verify(events: List<ChainEvent>): Verification {
        if (events.isEmpty()) return Verification.Empty
        var expectedPrevious = GENESIS_PREVIOUS_HASH
        var expectedSequence = 1L
        for (event in events) {
            if (event.sequence != expectedSequence) {
                return Verification.Broken(
                    event.sequence,
                    BrokenReason.SEQUENCE_GAP,
                    expectedSequence = expectedSequence
                )
            }
            if (event.previousHash != expectedPrevious) {
                return Verification.Broken(
                    event.sequence,
                    BrokenReason.PREVIOUS_HASH_BROKEN
                )
            }
            val recomputed = hashEvent(
                event.previousHash,
                event.envelopeId,
                event.eventType,
                event.timestampEpochMillis,
                event.canonicalPayload
            )
            if (recomputed != event.eventHash) {
                return Verification.Broken(
                    event.sequence,
                    BrokenReason.HASH_MISMATCH
                )
            }
            expectedPrevious = event.eventHash
            expectedSequence++
        }
        return Verification.Valid
    }

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
