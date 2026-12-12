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

    @Test
    fun jsonStringEscapesQuotesBackslashesAndNewlines() {
        val payload = TimelineChain.statusPayload(
            "PROPOSED",
            "Say \"hi\" \\ and a new\nline"
        )
        assertEquals(
            """{"status":"PROPOSED","detail":"Say \"hi\" \\ and a new\nline"}""",
            payload
        )
    }

    @Test
    fun jsonStringEscapesControlCharacters() {
        assertEquals("\"\\u0001\"", TimelineChain.jsonString("\u0001"))
        assertEquals("\"a\\tb\"", TimelineChain.jsonString("a\tb"))
    }

    @Test
    fun anchorCheckPassesWhenHeadMatchesAnchor() {
        val events = buildChain(4)
        val head = events.last()
        assertEquals(
            TimelineChain.AnchorCheck.Ok,
            TimelineChain.checkAnchor(events, head.sequence, head.eventHash)
        )
    }

    @Test
    fun anchorCheckPassesWhenAnchorLagsBehindHead() {
        // The app was killed between writing event #4 and recording the
        // anchor, so the anchor still points at #3. The head is ahead and
        // the anchored event matches, so this is not tampering.
        val events = buildChain(4)
        val third = events[2]
        assertEquals(
            TimelineChain.AnchorCheck.Ok,
            TimelineChain.checkAnchor(events, third.sequence, third.eventHash)
        )
    }

    @Test
    fun anchorCheckFailsWhenEventsCutOffTheEnd() {
        val full = buildChain(5)
        val truncated = full.take(3)
        val head = full.last()
        val result = TimelineChain.checkAnchor(truncated, head.sequence, head.eventHash)
        assertTrue(result is TimelineChain.AnchorCheck.Mismatch)
        result as TimelineChain.AnchorCheck.Mismatch
        assertEquals(HashChain.AnchorMismatchReason.TRUNCATED, result.reason)
        assertEquals(5L, result.anchorSequence)
        assertEquals(3L, result.headSequence)
    }

    @Test
    fun anchorCheckFailsWhenAnchoredEventHashChanged() {
        val events = buildChain(4)
        val third = events[2]
        val result = TimelineChain.checkAnchor(events, third.sequence, "deadbeef")
        assertTrue(result is TimelineChain.AnchorCheck.Mismatch)
    }

    @Test
    fun anchorCheckFailsWhenAllEventsRemoved() {
        val result = TimelineChain.checkAnchor(emptyList(), 4L, "deadbeef")
        assertTrue(result is TimelineChain.AnchorCheck.Mismatch)
        result as TimelineChain.AnchorCheck.Mismatch
        assertEquals(HashChain.AnchorMismatchReason.EMPTY_BUT_ANCHORED, result.reason)
        assertEquals(4L, result.anchorSequence)
    }

    @Test
    fun anchorCheckPassesWithNoAnchorRecorded() {
        assertEquals(
            TimelineChain.AnchorCheck.Ok,
            TimelineChain.checkAnchor(buildChain(3), null, null)
        )
    }

    @Test
    fun reconciledAnchorAdvancesLaggingAnchorToVerifiedHead() {
        // The app was killed after event #4 committed but before the
        // anchor was recorded, so the anchor still says #3. After the
        // chain verifies, the anchor must move to #4 — otherwise a later
        // deletion of #4 would still match the stale anchor.
        val events = buildChain(4)
        val third = events[2]
        val head = events.last()
        assertEquals(
            head.sequence to head.eventHash,
            TimelineChain.reconciledAnchor(events, third.sequence, third.eventHash)
        )
    }

    @Test
    fun reconciledAnchorIsNullWhenAlreadyAtHead() {
        val events = buildChain(4)
        val head = events.last()
        assertEquals(
            null,
            TimelineChain.reconciledAnchor(events, head.sequence, head.eventHash)
        )
    }

    @Test
    fun reconciledAnchorRecordsFirstAnchorWhenNoneExists() {
        val events = buildChain(3)
        val head = events.last()
        assertEquals(
            head.sequence to head.eventHash,
            TimelineChain.reconciledAnchor(events, null, null)
        )
    }

    @Test
    fun reconciledAnchorIsNullWithNoEvents() {
        assertEquals(
            null,
            TimelineChain.reconciledAnchor(emptyList(), 2L, "deadbeef")
        )
    }

    @Test
    fun reconciledAnchorNeverMovesBackwards() {
        // Head behind the anchor: that is a mismatch, not a reconcile.
        val events = buildChain(3)
        assertEquals(
            null,
            TimelineChain.reconciledAnchor(events, 5L, "deadbeef")
        )
    }

    @Test
    fun reconciledAnchorIsNullWhenAnchoredHashDoesNotMatch() {
        val events = buildChain(4)
        assertEquals(
            null,
            TimelineChain.reconciledAnchor(events, 3L, "deadbeef")
        )
    }
}
