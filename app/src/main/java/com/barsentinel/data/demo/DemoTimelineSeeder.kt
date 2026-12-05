package com.barsentinel.data.demo

import androidx.room.withTransaction
import com.barsentinel.data.local.BarSentinelDatabase
import com.barsentinel.data.local.ChainHeadAnchor
import com.barsentinel.data.local.TimelineWriter
import com.barsentinel.domain.compiler.EngagementCompiler
import com.barsentinel.domain.timeline.TimelineChain

/**
 * Seeds the demo envelope's timeline once, through the real
 * [TimelineWriter], so the six events the Home live preview displays are
 * genuinely stored and hash-chained — opening the timeline from Home
 * shows the same six events with a valid chain, instead of an empty
 * verifier. The events are synthetic demo content for the labelled
 * preview (draft, plan v1, plan v2 accepted, live, two check-ins) and
 * match the demo envelope's story: plan v2 accepted, check-in 2 of 5.
 *
 * Crash-safe: the read of what is already stored and the append of the
 * rest run in one Room transaction, so either all six events land or
 * none do. If an earlier version of the seeder was killed halfway, the
 * next launch resumes from the events already stored (they are a prefix
 * of the same six, in the same order) instead of stopping and leaving a
 * permanently incomplete timeline. Deleted with [DemoData] when real
 * envelopes land in Phase 3.
 */
object DemoTimelineSeeder {

    /** The six demo events, in order: type, payload, minutes before now. */
    private fun demoEvents(now: Long): List<Triple<String, String, Long>> {
        val minute = 60_000L
        return listOf(
            Triple(
                TimelineChain.DRAFT_CREATED,
                TimelineChain.draftCreatedPayload(
                    "ELEVATED",
                    EngagementCompiler.RULESET_VERSION,
                    DemoData.liveEnvelope.intervalMinutes
                ),
                now - 50 * minute
            ),
            Triple(
                TimelineChain.PROPOSED,
                TimelineChain.statusPayload("PROPOSED", "Plan v1 sent to buddy"),
                now - 48 * minute
            ),
            Triple(
                TimelineChain.PROPOSED,
                TimelineChain.statusPayload("PROPOSED", "Plan v2 sent to buddy"),
                now - 45 * minute
            ),
            Triple(
                TimelineChain.LIVE,
                TimelineChain.statusPayload("LIVE", "Envelope live"),
                now - 40 * minute
            ),
            Triple(
                TimelineChain.CHECKED_IN,
                TimelineChain.statusPayload("CHECKED_IN", "Check-in 1 of 5"),
                now - 30 * minute
            ),
            Triple(
                TimelineChain.CHECKED_IN,
                TimelineChain.statusPayload("CHECKED_IN", "Check-in 2 of 5"),
                now - 15 * minute
            )
        )
    }

    suspend fun seedIfAbsent(database: BarSentinelDatabase, anchor: ChainHeadAnchor) {
        val timelineDao = database.timelineDao()
        var lastSeeded: com.barsentinel.data.local.TimelineEventEntity? = null
        database.withTransaction {
            val existing = timelineDao.getAllList(DemoData.liveEnvelope.id)
            val events = demoEvents(System.currentTimeMillis())
            if (existing.size >= events.size) return@withTransaction
            val writer = TimelineWriter(timelineDao)
            events.drop(existing.size).forEach { (type, payload, timestamp) ->
                lastSeeded = writer.recordEvent(
                    envelopeId = DemoData.liveEnvelope.id,
                    eventType = type,
                    canonicalPayload = payload,
                    timestampEpochMillis = timestamp
                )
            }
        }
        // The anchor is recorded only after the transaction has committed:
        // SharedPreferences is not part of the Room transaction, so
        // recording it inside could leave it pointing at events that were
        // rolled back. When nothing was seeded (already complete), the
        // anchor is left as it is — the verifier reconciles a lagging one.
        lastSeeded?.let { anchor.put(it.envelopeId, it.sequence, it.eventHash) }
    }
}
