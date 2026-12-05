package com.barsentinel.domain.timeline

import com.barsentinel.domain.chain.HashChain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Timeline writer tests (spec §10, Phase 3). The writer's chain logic is
 * pure, so these run without Room: build a chain the way the writer does
 * and verify it the way the screen does.
 */
class TimelineChainTest {

    private fun buildChain(n: Int): List<HashChain.ChainEvent> {
        val events = mutableListOf<HashChain.ChainEvent>()
        var previous: HashChain.ChainEvent? = null
        repeat(n) { i ->
            val next = TimelineChain.nextEvent(
                previous = previous,
                envelopeId = "env-1",
                eventType = "EVENT_$i",
                timestampEpochMillis = 1_700_000_000_000L + i * 1_000L,
                canonicalPayload = """{"i":$i}"""
            )
            events += next
            previous = next
        }
        return events
    }

    @Test
    fun firstEventLinksToGenesisAtSequenceOne() {
        val event = TimelineChain.nextEvent(
            previous = null,
            envelopeId = "env-1",
            eventType = TimelineChain.DRAFT_CREATED,
            timestampEpochMillis = 1_700_000_000_000L,
            canonicalPayload = TimelineChain.draftCreatedPayload("HIGH", "1.0.0", 30)
        )
        assertEquals(1L, event.sequence)
        assertEquals(HashChain.GENESIS_PREVIOUS_HASH, event.previousHash)
        assertEquals(TimelineChain.DRAFT_CREATED, event.eventType)
    }

    @Test
    fun secondEventLinksToFirstHashAtSequenceTwo() {
        val events = buildChain(2)
        assertEquals(2L, events[1].sequence)
        assertEquals(events[0].eventHash, events[1].previousHash)
    }

    @Test
    fun draftPayloadIsDeterministicAndCarriesTierRulesetInterval() {
        val a = TimelineChain.draftCreatedPayload("HIGH", "1.0.0", 30)
        val b = TimelineChain.draftCreatedPayload("HIGH", "1.0.0", 30)
        val c = TimelineChain.draftCreatedPayload("LOW", "1.0.0", 30)
        assertEquals(a, b)
        assertNotEquals(a, c)
        assertTrue(a.contains("\"tier\":\"HIGH\""))
        assertTrue(a.contains("\"ruleset\":\"1.0.0\""))
        assertTrue(a.contains("\"intervalMinutes\":30"))
    }

    @Test
    fun writerBuiltChainVerifiesValid() {
        assertEquals(HashChain.Verification.Valid, HashChain.verify(buildChain(5)))
    }

    @Test
    fun tamperedWriterBuiltEventFailsAtItsSequence() {
        val events = buildChain(5).toMutableList()
        events[2] = events[2].copy(canonicalPayload = """{"i":999}""")
        val result = HashChain.verify(events)
        assertTrue(result is HashChain.Verification.Broken)
        result as HashChain.Verification.Broken
        assertEquals(3L, result.sequence)
    }
}
