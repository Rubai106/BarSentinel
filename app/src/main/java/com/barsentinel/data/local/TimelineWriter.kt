package com.barsentinel.data.local

import com.barsentinel.domain.chain.HashChain
import com.barsentinel.domain.timeline.TimelineChain

/** Stored event -> chain event. Field-for-field copy; the verifier checks these exact values. */
fun TimelineEventEntity.toChainEvent(): HashChain.ChainEvent = HashChain.ChainEvent(
    envelopeId = envelopeId,
    sequence = sequence,
    eventType = type,
    timestampEpochMillis = timestampEpochMillis,
    canonicalPayload = canonicalPayload,
    previousHash = previousHash,
    eventHash = eventHash
)

/** Chain event -> stored event. */
fun HashChain.ChainEvent.toEntity(): TimelineEventEntity = TimelineEventEntity(
    envelopeId = envelopeId,
    sequence = sequence,
    type = eventType,
    timestampEpochMillis = timestampEpochMillis,
    canonicalPayload = canonicalPayload,
    previousHash = previousHash,
    eventHash = eventHash
)

/**
 * Appends lifecycle events to an envelope's hash-chained timeline
 * (spec §10, Phase 3). Every append reads the latest stored event first,
 * so the chain can never fork; the timeline table itself is append-only
 * and exposes no update or delete path.
 *
 * The writer never touches the chain-head anchor ([ChainHeadAnchor]).
 * SharedPreferences is not part of a Room transaction, so updating the
 * anchor inside a transaction could leave it pointing at an event that
 * was rolled back. The caller records the anchor after the transaction
 * commits, from the returned event — see CompileViewModel.savePlan and
 * DemoTimelineSeeder.
 */
class TimelineWriter(
    private val timelineDao: TimelineDao
) {

    /**
     * Appends one event to an envelope's chain, reading the latest stored
     * event first so the chain can never fork. Callers inside a Room
     * transaction (for example the atomic draft save) join that
     * transaction; otherwise the insert is its own write. The returned
     * entity is what the caller anchors after the transaction commits.
     */
    suspend fun recordEvent(
        envelopeId: String,
        eventType: String,
        canonicalPayload: String,
        timestampEpochMillis: Long = System.currentTimeMillis()
    ): TimelineEventEntity {
        val previous = timelineDao.getLatest(envelopeId)?.toChainEvent()
        val next = TimelineChain.nextEvent(
            previous = previous,
            envelopeId = envelopeId,
            eventType = eventType,
            timestampEpochMillis = timestampEpochMillis,
            canonicalPayload = canonicalPayload
        )
        val entity = next.toEntity()
        timelineDao.insert(entity)
        return entity
    }

    /**
     * Records the creation of a draft envelope as the first timeline
     * event. The payload carries the compiled tier, the ruleset version
     * and the check-in interval, so the record shows what was agreed
     * at the time — not just that something was created.
     */
    suspend fun recordDraftCreated(
        envelopeId: String,
        tier: String,
        rulesetVersion: String,
        intervalMinutes: Int,
        timestampEpochMillis: Long = System.currentTimeMillis()
    ): TimelineEventEntity = recordEvent(
        envelopeId = envelopeId,
        eventType = TimelineChain.DRAFT_CREATED,
        canonicalPayload = TimelineChain.draftCreatedPayload(tier, rulesetVersion, intervalMinutes),
        timestampEpochMillis = timestampEpochMillis
    )
}
