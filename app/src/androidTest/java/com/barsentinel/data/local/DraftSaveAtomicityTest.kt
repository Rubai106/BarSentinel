package com.barsentinel.data.local

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Draft-save atomicity (audit fix, P0). A draft save writes four parts —
 * envelope, compiler input, precautions, timeline event — and they must
 * land together or not at all. These tests run on a device or emulator
 * (`connectedDebugAndroidTest`); they cannot run on the JVM, because Room
 * needs the Android framework. The unit-test suite (Gate G1) covers the
 * compiler and chain logic; this file covers the persistence contract.
 */
@RunWith(AndroidJUnit4::class)
class DraftSaveAtomicityTest {

    private lateinit var db: BarSentinelDatabase

    @Before
    fun createDb() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            BarSentinelDatabase::class.java
        ).build()
    }

    @After
    fun closeDb() {
        db.close()
    }

    private fun envelope(id: String) = EnvelopeEntity(
        id = id,
        ownerId = "test-owner",
        version = 1,
        status = "DRAFT",
        type = "CLIENT_MEETING",
        venueCategory = "KNOWN_VENUE",
        areaLabel = "Area not set yet",
        startEpochMillis = 1_000L,
        expectedEndEpochMillis = 4_600_000L,
        intervalMinutes = 30,
        graceMinutes = 10,
        tier = "STANDARD",
        rulesetVersion = "1.0.1",
        buddyId = null,
        secondContactId = null,
        createdAtEpochMillis = 1_000L
    )

    private fun input(id: String) = CompilerInputEntity(
        envelopeId = id,
        envelopeVersion = 1,
        engagementType = "CLIENT_MEETING",
        venueFamiliarity = "KNOWN_VENUE",
        finishesAfterDark = false,
        durationMinutes = 60,
        company = "WITH_COLLEAGUE",
        counterparty = "KNOWN",
        travel = "OWN_TRANSPORT",
        connectivity = "GOOD"
    )

    private fun precaution(id: String) = PrecautionEntity(
        envelopeId = id,
        envelopeVersion = 1,
        ruleId = "R-09",
        level = "CONSIDER",
        action = "Notify a contact of your expected end time",
        triggerText = "A hearing at a known venue.",
        state = "ACTIVE",
        stateReason = null
    )

    @Test
    fun failedTransactionLeavesNothing() = runBlocking {
        val envelopeId = "test-envelope-failed"
        runCatching {
            db.withTransaction {
                db.envelopeDao().insert(envelope(envelopeId))
                db.compilerDao().insertInput(input(envelopeId))
                db.compilerDao().insertPrecautions(listOf(precaution(envelopeId)))
                TimelineWriter(db.timelineDao()).recordDraftCreated(
                    envelopeId = envelopeId,
                    tier = "STANDARD",
                    rulesetVersion = "1.0.1",
                    intervalMinutes = 30,
                    timestampEpochMillis = 1_000L
                )
                throw IllegalStateException("simulated failure after all four writes")
            }
        }
        assertNull(db.envelopeDao().getVersion(envelopeId, 1))
        assertNull(db.compilerDao().getInput(envelopeId, 1))
        assertEquals(0, db.compilerDao().getPrecautions(envelopeId, 1).first().size)
        assertEquals(0, db.timelineDao().getByEnvelope(envelopeId).first().size)
    }

    @Test
    fun successfulTransactionStoresAllFourParts() = runBlocking {
        val envelopeId = "test-envelope-ok"
        db.withTransaction {
            db.envelopeDao().insert(envelope(envelopeId))
            db.compilerDao().insertInput(input(envelopeId))
            db.compilerDao().insertPrecautions(listOf(precaution(envelopeId)))
            TimelineWriter(db.timelineDao()).recordDraftCreated(
                envelopeId = envelopeId,
                tier = "STANDARD",
                rulesetVersion = "1.0.1",
                intervalMinutes = 30,
                timestampEpochMillis = 1_000L
            )
        }
        assertEquals(envelopeId, db.envelopeDao().getVersion(envelopeId, 1)?.id)
        assertEquals(envelopeId, db.compilerDao().getInput(envelopeId, 1)?.envelopeId)
        val precautions = db.compilerDao().getPrecautions(envelopeId, 1).first()
        assertEquals(1, precautions.size)
        assertEquals("R-09", precautions.first().ruleId)
        assertEquals(1, db.timelineDao().getByEnvelope(envelopeId).first().size)
    }
}
