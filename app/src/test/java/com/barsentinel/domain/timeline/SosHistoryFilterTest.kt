package com.barsentinel.domain.timeline

import com.barsentinel.domain.chain.HashChain
import com.barsentinel.domain.timeline.SosHistoryFilter.SosOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SOS history filter tests (completion build, job-list #17). Pure domain
 * tests: build chains the way the writers do and check only SOS events
 * survive, in the right order.
 */
class SosHistoryFilterTest {

    /** Builds one envelope's chain from (type, time, payload) triples. */
    private fun buildChain(
        envelopeId: String,
        vararg rows: Triple<String, Long, String>
    ): List<HashChain.ChainEvent> {
        val events = mutableListOf<HashChain.ChainEvent>()
        var previous: HashChain.ChainEvent? = null
        for ((type, time, payload) in rows) {
            val next = TimelineChain.nextEvent(
                previous = previous,
                envelopeId = envelopeId,
                eventType = type,
                timestampEpochMillis = time,
                canonicalPayload = payload
            )
            events += next
            previous = next
        }
        return events
    }

    private fun sosPayload(category: String, sent: Int = 2, attempted: Int = 2): String =
        TimelineChain.statusPayload(
            "ESCALATING",
            "SOS $category: $sent of $attempted texts sent"
        )

    private fun closedAfterSosPayload(): String =
        TimelineChain.statusPayload("CLOSED_SOS", "Closed after SOS")

    private fun closedSafelyPayload(): String =
        TimelineChain.statusPayload("CLOSED_SAFE", "Closed safely")

    @Test
    fun picksOnlySosEvents() {
        val events = buildChain(
            "env-1",
            Triple(TimelineChain.DRAFT_CREATED, 1_000L, TimelineChain.draftCreatedPayload("HIGH", "1.0.0", 30)),
            Triple(TimelineChain.PROPOSED, 2_000L, TimelineChain.statusPayload("PROPOSED", "")),
            Triple(TimelineChain.LIVE, 3_000L, TimelineChain.statusPayload("LIVE", "")),
            Triple(TimelineChain.SOS, 4_000L, sosPayload("Unsafe")),
            Triple(TimelineChain.CHECKED_IN, 5_000L, TimelineChain.statusPayload("LIVE", "")),
            Triple(TimelineChain.EXTENDED, 6_000L, TimelineChain.statusPayload("LIVE", "Expected end extended by 30 minutes")),
            Triple(TimelineChain.REVISED, 7_000L, TimelineChain.statusPayload("LIVE", ""))
        )
        val result = SosHistoryFilter.filter(events)
        assertEquals(1, result.size)
        assertEquals(SosOutcome.FIRED, result[0].outcome)
        assertEquals("env-1", result[0].envelopeId)
        assertEquals(4_000L, result[0].timestampEpochMillis)
        assertEquals("Unsafe", result[0].category)
    }

    @Test
    fun newestFirstAcrossEnvelopes() {
        val first = buildChain(
            "env-1",
            Triple(TimelineChain.SOS, 1_000L, sosPayload("Unsafe"))
        )
        val second = buildChain(
            "env-2",
            Triple(TimelineChain.SOS, 3_000L, sosPayload("Medical"))
        )
        val third = buildChain(
            "env-3",
            Triple(TimelineChain.SOS, 2_000L, sosPayload("Other"))
        )
        val result = SosHistoryFilter.filter(first + second + third)
        assertEquals(listOf(3_000L, 2_000L, 1_000L), result.map { it.timestampEpochMillis })
        assertEquals(listOf("Medical", "Other", "Unsafe"), result.map { it.category })
    }

    @Test
    fun ignoresOtherEventTypesEntirely() {
        val events = buildChain(
            "env-1",
            Triple(TimelineChain.DRAFT_CREATED, 1_000L, TimelineChain.draftCreatedPayload("HIGH", "1.0.0", 30)),
            Triple(TimelineChain.PROPOSED, 2_000L, TimelineChain.statusPayload("PROPOSED", "")),
            Triple(TimelineChain.LIVE, 3_000L, TimelineChain.statusPayload("LIVE", "")),
            Triple(TimelineChain.CHECKED_IN, 4_000L, TimelineChain.statusPayload("LIVE", "")),
            Triple(TimelineChain.EXTENDED, 5_000L, TimelineChain.statusPayload("LIVE", "Expected end extended by 30 minutes")),
            Triple(TimelineChain.REVISED, 6_000L, TimelineChain.statusPayload("LIVE", "")),
            Triple("SOMETHING_NEW", 7_000L, TimelineChain.statusPayload("LIVE", ""))
        )
        assertTrue(SosHistoryFilter.filter(events).isEmpty())
    }

    @Test
    fun emptyInputGivesEmptyOutput() {
        assertTrue(SosHistoryFilter.filter(emptyList()).isEmpty())
    }

    @Test
    fun closedAfterSosBecomesClosedEntryWithSosCategory() {
        val events = buildChain(
            "env-1",
            Triple(TimelineChain.SOS, 1_000L, sosPayload("Medical")),
            Triple(TimelineChain.CLOSED, 2_000L, closedAfterSosPayload())
        )
        val result = SosHistoryFilter.filter(events)
        assertEquals(2, result.size)
        assertEquals(SosOutcome.CLOSED, result[0].outcome)
        assertEquals(2_000L, result[0].timestampEpochMillis)
        assertEquals("Medical", result[0].category)
        assertEquals(SosOutcome.FIRED, result[1].outcome)
        assertEquals("Medical", result[1].category)
    }

    @Test
    fun closedWithoutSosIsIgnored() {
        val events = buildChain(
            "env-1",
            Triple(TimelineChain.LIVE, 1_000L, TimelineChain.statusPayload("LIVE", "")),
            Triple(TimelineChain.CLOSED, 2_000L, closedSafelyPayload())
        )
        assertTrue(SosHistoryFilter.filter(events).isEmpty())
    }

    @Test
    fun closedBeforeSosDoesNotCountAsClosedAfterSos() {
        // A CLOSED that precedes the SOS in the same chain (an odd but
        // possible stale ordering) must not be reported as closed-after-SOS.
        val events = buildChain(
            "env-1",
            Triple(TimelineChain.CLOSED, 1_000L, closedSafelyPayload()),
            Triple(TimelineChain.SOS, 2_000L, sosPayload("Unsafe"))
        )
        val result = SosHistoryFilter.filter(events)
        assertEquals(1, result.size)
        assertEquals(SosOutcome.FIRED, result[0].outcome)
    }

    @Test
    fun sosCancelledTypeMapsToCancelledOutcome() {
        // No writer emits SOS_CANCELLED today; the filter recognises it
        // so a future writer needs no filter change.
        val events = buildChain(
            "env-1",
            Triple(SosHistoryFilter.SOS_CANCELLED, 1_000L, sosPayload("Unsafe"))
        )
        val result = SosHistoryFilter.filter(events)
        assertEquals(1, result.size)
        assertEquals(SosOutcome.CANCELLED, result[0].outcome)
        assertEquals("Unsafe", result[0].category)
    }

    @Test
    fun categoryFallsBackToUnknownWhenPayloadHasNoDetail() {
        val events = buildChain(
            "env-1",
            Triple(TimelineChain.SOS, 1_000L, """{"status":"ESCALATING"}""")
        )
        val result = SosHistoryFilter.filter(events)
        assertEquals(1, result.size)
        assertEquals("", result[0].category)
    }

    @Test
    fun inputOrderDoesNotMatter() {
        val events = buildChain(
            "env-1",
            Triple(TimelineChain.SOS, 1_000L, sosPayload("Unsafe")),
            Triple(TimelineChain.CLOSED, 2_000L, closedAfterSosPayload())
        )
        val forward = SosHistoryFilter.filter(events)
        val reversed = SosHistoryFilter.filter(events.reversed())
        assertEquals(forward, reversed)
    }
}
