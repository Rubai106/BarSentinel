package com.barsentinel.data.demo

import com.barsentinel.data.local.TimelineDao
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
 * Idempotent: it does nothing when the demo envelope already has events,
 * so it never duplicates or rewrites the chain. Deleted with [DemoData]
 * when real envelopes land in Phase 3.
 */
object DemoTimelineSeeder {

    suspend fun seedIfAbsent(timelineDao: TimelineDao) {
        if (timelineDao.getLatest(DemoData.liveEnvelope.id) != null) return
        val writer = TimelineWriter(timelineDao)
        val now = System.currentTimeMillis()
        val minute = 60_000L
        writer.recordDraftCreated(
            envelopeId = DemoData.liveEnvelope.id,
            tier = "ELEVATED",
            rulesetVersion = EngagementCompiler.RULESET_VERSION,
            intervalMinutes = DemoData.liveEnvelope.intervalMinutes,
            timestampEpochMillis = now - 50 * minute
        )
        writer.recordEvent(
            envelopeId = DemoData.liveEnvelope.id,
            eventType = TimelineChain.PROPOSED,
            canonicalPayload = TimelineChain.statusPayload("PROPOSED", "Plan v1 sent to buddy"),
            timestampEpochMillis = now - 48 * minute
        )
        writer.recordEvent(
            envelopeId = DemoData.liveEnvelope.id,
            eventType = TimelineChain.PROPOSED,
            canonicalPayload = TimelineChain.statusPayload("PROPOSED", "Plan v2 sent to buddy"),
            timestampEpochMillis = now - 45 * minute
        )
        writer.recordEvent(
            envelopeId = DemoData.liveEnvelope.id,
            eventType = TimelineChain.LIVE,
            canonicalPayload = TimelineChain.statusPayload("LIVE", "Envelope live"),
            timestampEpochMillis = now - 40 * minute
        )
        writer.recordEvent(
            envelopeId = DemoData.liveEnvelope.id,
            eventType = TimelineChain.CHECKED_IN,
            canonicalPayload = TimelineChain.statusPayload("CHECKED_IN", "Check-in 1 of 5"),
            timestampEpochMillis = now - 30 * minute
        )
        writer.recordEvent(
            envelopeId = DemoData.liveEnvelope.id,
            eventType = TimelineChain.CHECKED_IN,
            canonicalPayload = TimelineChain.statusPayload("CHECKED_IN", "Check-in 2 of 5"),
            timestampEpochMillis = now - 15 * minute
        )
    }
}
