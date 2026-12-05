package com.barsentinel.ui.timeline

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.barsentinel.data.local.BarSentinelDatabase
import com.barsentinel.data.local.ChainHeadAnchor
import com.barsentinel.data.local.TimelineWriter
import com.barsentinel.domain.chain.HashChain
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The production verifier's missing-anchor path (audit fix, fourth
 * round). The unit tests cover TimelineChain.reconciledAnchor(); these
 * tests cover the real TimelineVerifyViewModel. When no anchor was ever
 * recorded — the app killed between the Room commit and the first anchor
 * write, or a record written before anchors existed — a verifying chain
 * must record its first anchor from the verified head, so a later
 * deletion of the newest events is detectable from now on. A missing
 * anchor is never read as tampering, and a broken or empty chain never
 * gains an anchor. Runs on a device or emulator
 * (`connectedDebugAndroidTest`); Room, SharedPreferences and the
 * ViewModel need the Android framework.
 */
@RunWith(AndroidJUnit4::class)
class TimelineVerifyMissingAnchorTest {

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
    private fun envelopeId() = "test-missing-anchor-" + UUID.randomUUID().toString()

    /** Builds the ViewModel and waits for its first verdict. */
    private fun firstVerdict(id: String): TimelineVerifyUiState {
        val viewModel = TimelineVerifyViewModel(id, db.timelineDao(), anchor)
        return runBlocking {
            withTimeout(10_000) {
                viewModel.state.first { !it.isLoading }
            }
        }
    }

    @Test
    fun missingAnchorRecordedFromVerifiedHead() = runBlocking {
        val id = envelopeId()
        val writer = TimelineWriter(db.timelineDao())
        // Two events committed, anchor never recorded: the kill window
        // between the Room commit and the first anchor write.
        repeat(2) { i ->
            writer.recordEvent(id, "EVENT_$i", """{"i":$i}""", 1_000L + i)
        }
        assertNull(anchor.get(id))

        val state = firstVerdict(id)
        assertEquals(HashChain.Verification.Valid, state.verdict)
        val recorded = anchor.get(id)
        assertNotNull(recorded)
        assertEquals(2L, recorded!!.sequence)
        assertEquals(state.events.last().eventHash, recorded.hash)
    }

    @Test
    fun emptyChainWithNoAnchorRecordsNothing() {
        val id = envelopeId()
        val state = firstVerdict(id)
        assertEquals(HashChain.Verification.Empty, state.verdict)
        assertNull(anchor.get(id))
    }

    @Test
    fun brokenChainWithNoAnchorRecordsNothing() = runBlocking {
        val id = envelopeId()
        val writer = TimelineWriter(db.timelineDao())
        repeat(2) { i ->
            writer.recordEvent(id, "EVENT_$i", """{"i":$i}""", 1_000L + i)
        }
        // Corrupt the second event's payload in place: the stored hash
        // no longer matches the content, so the chain is broken. The
        // data layer exposes no update path for timeline events, so the
        // corruption goes through the database directly — exactly what a
        // tamperer would have to do.
        db.openHelper.writableDatabase.execSQL(
            "UPDATE timeline_events SET canonicalPayload = 'tampered' " +
                "WHERE envelopeId = ? AND sequence = 2",
            arrayOf(id)
        )
        assertNull(anchor.get(id))

        val state = firstVerdict(id)
        assertTrue(state.verdict is HashChain.Verification.Broken)
        assertNull(anchor.get(id))
    }
}
