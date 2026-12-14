package com.barsentinel.domain.timeline

import com.barsentinel.domain.chain.HashChain

/**
 * SOS history filter (completion build, job-list #17). Pure Kotlin — no
 * Android dependency — so it runs as plain unit tests like TimelineChain.
 *
 * Reads timeline events only; writes nothing and changes no schema.
 *
 * What the timeline actually records today:
 * - An SOS that was sent is one [TimelineChain.SOS] event. Its payload
 *   detail reads "SOS <category>: N of M texts sent…" ("Practice SOS
 *   <category>: …" for a practice plan), so the category is parsed
 *   out of the detail (see [categoryFromPayload]).
 * - An envelope closed after an SOS is a [TimelineChain.CLOSED] event
 *   whose payload status is CLOSED_SOS. The filter therefore reports a
 *   CLOSED entry only for a CLOSED event that follows an SOS in the same
 *   envelope's chain, carrying the category of that SOS.
 * - A cancelled SOS is NOT in the timeline: SosMachine.cancel() records
 *   nothing ("Nothing is sent and nothing is recorded"), so there is no
 *   cancelled SOS to list today. The [SosOutcome.CANCELLED] outcome and
 *   the [SOS_CANCELLED] type are recognised anyway, so if a writer ever
 *   records cancellations they appear without a filter change — but no
 *   such writer exists, and the screen says so plainly.
 *
 * Every other event type (DRAFT_CREATED, PROPOSED, LIVE, CHECKED_IN,
 * EXTENDED, REVISED, BUDDY_CHANGED, EXPIRED, and anything unknown) is
 * ignored. Output is newest first, by event time.
 */
object SosHistoryFilter {

    /**
     * Event type for a cancelled SOS. No writer emits this today (see the
     * class doc); it is recognised here so a future writer needs no
     * filter change.
     */
    const val SOS_CANCELLED = "SOS_CANCELLED"

    /** One row of the SOS history list. */
    data class SosHistoryEntry(
        val envelopeId: String,
        val timestampEpochMillis: Long,
        /** SOS category as recorded ("Unsafe", "Medical", "Other"), or "" when unknown. */
        val category: String,
        val outcome: SosOutcome,
        /** Practice SOS: labelled in history, never read as a real alert. */
        val isPractice: Boolean = false
    )

    enum class SosOutcome {
        FIRED,
        CANCELLED,
        CLOSED
    }

    /**
     * Picks the SOS history out of timeline events. Events may arrive in
     * any order and may span several envelopes; each envelope's chain is
     * walked in sequence order so a CLOSED is only counted when an SOS
     * for that same envelope came before it.
     */
    fun filter(
        events: List<HashChain.ChainEvent>,
        practiceEnvelopeIds: Set<String> = emptySet()
    ): List<SosHistoryEntry> {
        val entries = mutableListOf<SosHistoryEntry>()
        val byEnvelope = events.groupBy { it.envelopeId }
        for ((envelopeId, envelopeEvents) in byEnvelope) {
            val inOrder = envelopeEvents.sortedBy { it.sequence }
            var lastSosCategory = ""
            var sawSos = false
            for (event in inOrder) {
                when (event.eventType) {
                    TimelineChain.SOS -> {
                        val category = categoryFromPayload(event.canonicalPayload)
                        lastSosCategory = category
                        sawSos = true
                        entries += SosHistoryEntry(
                            envelopeId = envelopeId,
                            timestampEpochMillis = event.timestampEpochMillis,
                            category = category,
                            outcome = SosOutcome.FIRED,
                            isPractice = envelopeId in practiceEnvelopeIds
                        )
                    }
                    SOS_CANCELLED -> {
                        val category = categoryFromPayload(event.canonicalPayload)
                        lastSosCategory = category
                        entries += SosHistoryEntry(
                            envelopeId = envelopeId,
                            timestampEpochMillis = event.timestampEpochMillis,
                            category = category,
                            outcome = SosOutcome.CANCELLED,
                            isPractice = envelopeId in practiceEnvelopeIds
                        )
                    }
                    TimelineChain.CLOSED -> {
                        if (sawSos) {
                            entries += SosHistoryEntry(
                                envelopeId = envelopeId,
                                timestampEpochMillis = event.timestampEpochMillis,
                                category = lastSosCategory,
                                outcome = SosOutcome.CLOSED,
                                isPractice = envelopeId in practiceEnvelopeIds
                            )
                        }
                    }
                    else -> {
                        // Not an SOS event: ignored.
                    }
                }
            }
        }
        return entries.sortedWith(
            compareByDescending<SosHistoryEntry> { it.timestampEpochMillis }
                .thenByDescending { it.outcome.ordinal }
        )
    }

    /**
     * Pulls the SOS category out of a canonical payload. SOS payloads are
     * built by TimelineChain.statusPayload with a detail of the form
     * "SOS <category>: N of M texts sent…". Anything that does not match
     * that shape yields "" (unknown) instead of guessing.
     */
    fun categoryFromPayload(canonicalPayload: String): String {
        val detail = extractDetail(canonicalPayload) ?: return ""
        val afterSos = when {
            detail.startsWith("Practice SOS ") ->
                detail.removePrefix("Practice SOS ")
            detail.startsWith("SOS ") -> detail.removePrefix("SOS ")
            else -> return ""
        }
        val colon = afterSos.indexOf(':')
        if (colon <= 0) return ""
        return afterSos.substring(0, colon).trim()
    }

    /**
     * Reads the "detail" string out of a canonical payload of the form
     * {"status":"…","detail":"…"}. Hand-rolled, like TimelineChain's
     * JSON helpers — there is no JSON library in the domain layer.
     * Returns null when the payload has no readable detail.
     */
    fun extractDetail(canonicalPayload: String): String? {
        val key = "\"detail\":\""
        val start = canonicalPayload.indexOf(key)
        if (start < 0) return null
        val out = StringBuilder()
        var i = start + key.length
        while (i < canonicalPayload.length) {
            val ch = canonicalPayload[i]
            when (ch) {
                '\\' -> {
                    if (i + 1 >= canonicalPayload.length) return null
                    when (canonicalPayload[i + 1]) {
                        '"' -> out.append('"')
                        '\\' -> out.append('\\')
                        'n' -> out.append('\n')
                        'r' -> out.append('\r')
                        't' -> out.append('\t')
                        else -> return null
                    }
                    i += 2
                }
                '"' -> return out.toString()
                else -> {
                    out.append(ch)
                    i++
                }
            }
        }
        return null
    }
}
