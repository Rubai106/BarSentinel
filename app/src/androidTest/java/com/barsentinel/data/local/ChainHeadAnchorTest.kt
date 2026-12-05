package com.barsentinel.data.local

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.barsentinel.domain.chain.HashChain
import com.barsentinel.domain.timeline.TimelineChain
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Chain-head anchor consistency (audit fix, third round). The anchor is
 * recorded only after the Room transaction commits — never inside it —
 * because SharedPreferences is not part of the transaction. These tests
 * run on a device or emulator (`connectedDebugAndroidTest`); they cannot
 * run on the JVM, because Room and SharedPreferences need the Android
 * framework.
 */
@RunWith(AndroidJUnit4::class)
class ChainHeadAnchorTest {

    private lateinit var db: BarSentinelDatabase
    private lateinit var anchor: ChainHeadAnchor

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(
            context,
            BarSentinelDatabase::class.java
        ).build()
        anchor = ChainHeadAnchor(context)
    }

    @After
    fun closeDb() {
        db.close()
    }

    /** A fresh envelope id per test, so no test reads another's anchor. */
    private fun envelopeId() = "test-anchor-" + UUID.randomUUID().toString()

    @Test
    fun anchorNotRecordedWhenTransactionRollsBack() = runBlocking {
        val id = envelopeId()
        runCatching {
            db.withTransaction {
                TimelineWriter(db.timelineDao()).recordDraftCreated(
                    envelopeId = id,
                    tier = "STANDARD",
                    rulesetVersion = "1.0.1",
                    intervalMinutes = 30,
                    timestampEpochMillis = 1_000L
                )
                throw IllegalStateException("simulated failure after the write")
            }
        }
        // The caller records the anchor only after the transaction
        // commits, so a rollback must leave no anchor at all — and no
        // event, so there is nothing for a stale anchor to point at.
        assertNull(anchor.get(id))
        assertEquals(0, db.timelineDao().getByEnvelope(id).first().size)
    }

    @Test
    fun anchorAdvancesAfterInterruptionAndVerification() = runBlocking {
        val id = envelopeId()
        val writer = TimelineWriter(db.timelineDao())
        // Four events, each committed, with the anchor recorded after
        // each commit — the way the app writes them.
        repeat(4) { i ->
            val event = writer.recordEvent(id, "EVENT_$i", """{"i":$i}""", 1_000L + i)
            anchor.put(id, event.sequence, event.eventHash)
        }
        // Then the app was killed after the fourth event committed but
        // before its anchor update: rewind the anchor to event #3.
        val third = db.timelineDao().getAllList(id)[2]
        anchor.put(id, third.sequence, third.eventHash)

        // The stored chain verifies, and the lagging anchor matches
        // (event #3 is intact), so the verifier accepts it — but it must
        // then advance the anchor to the verified head, or a later
        // deletion of event #4 would still match the stale anchor.
        val chain = db.timelineDao().getAllList(id).map { it.toChainEvent() }
        assertEquals(HashChain.Verification.Valid, HashChain.verify(chain))
        val lagging = anchor.get(id)!!
        assertEquals(
            TimelineChain.AnchorCheck.Ok,
            TimelineChain.checkAnchor(chain, lagging.sequence, lagging.hash)
        )
        val reconciled = TimelineChain.reconciledAnchor(chain, lagging.sequence, lagging.hash)
        assertNotNull(reconciled)
        reconciled?.let { (sequence, hash) -> anchor.put(id, sequence, hash) }
        val after = anchor.get(id)!!
        assertEquals(4L, after.sequence)
        assertEquals(chain.last().eventHash, after.hash)
    }
}
