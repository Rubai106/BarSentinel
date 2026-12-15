package com.barsentinel.domain.location

import com.barsentinel.domain.envelope.EnvelopeLifecycle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Live session location rules: sharing only while LIVE, latest fix
 * only in the mirror payload, and stopping clears the fields.
 */
class LocationSharingTest {

    private val fix = LiveLocationFix(
        latitude = 23.8103,
        longitude = 90.4125,
        timestampEpochMillis = 1_700_000_000_000L
    )

    // canShare — only LIVE

    @Test
    fun sharingAllowedWhileLive() {
        assertTrue(LocationSharing.canShare(EnvelopeLifecycle.LIVE))
    }

    @Test
    fun sharingNotAllowedWhileProposed() {
        assertFalse(LocationSharing.canShare(EnvelopeLifecycle.PROPOSED))
    }

    @Test
    fun sharingNotAllowedWhileDraft() {
        assertFalse(LocationSharing.canShare(EnvelopeLifecycle.DRAFT))
    }

    @Test
    fun sharingNotAllowedWhileEscalating() {
        assertFalse(LocationSharing.canShare(EnvelopeLifecycle.ESCALATING))
    }

    @Test
    fun sharingNotAllowedAfterSafeClose() {
        assertFalse(LocationSharing.canShare(EnvelopeLifecycle.CLOSED_SAFE))
    }

    @Test
    fun sharingNotAllowedAfterSosClose() {
        assertFalse(LocationSharing.canShare(EnvelopeLifecycle.CLOSED_SOS))
    }

    @Test
    fun sharingNotAllowedWhenExpired() {
        assertFalse(LocationSharing.canShare(EnvelopeLifecycle.EXPIRED))
    }

    // isSharingVisible — LIVE and sharing on, nothing else

    @Test
    fun visibleWhenLiveAndSharing() {
        assertTrue(LocationSharing.isSharingVisible(EnvelopeLifecycle.LIVE, true))
    }

    @Test
    fun notVisibleWhenLiveButNotSharing() {
        assertFalse(LocationSharing.isSharingVisible(EnvelopeLifecycle.LIVE, false))
    }

    @Test
    fun notVisibleWhenSharingFlagSetButNotLive() {
        assertFalse(LocationSharing.isSharingVisible(EnvelopeLifecycle.CLOSED_SAFE, true))
        assertFalse(LocationSharing.isSharingVisible(EnvelopeLifecycle.ESCALATING, true))
        assertFalse(LocationSharing.isSharingVisible(EnvelopeLifecycle.PROPOSED, true))
    }

    // publishPayload — latest fix only, no trail

    @Test
    fun publishPayloadHoldsLatestFixOnly() {
        val payload = LocationSharing.publishPayload(fix)
        assertEquals(23.8103, payload[LocationSharing.FIELD_LAT] as Double, 0.0)
        assertEquals(90.4125, payload[LocationSharing.FIELD_LNG] as Double, 0.0)
        assertEquals(true, payload[LocationSharing.FIELD_SHARING_ON])
        assertEquals(1_700_000_000_000L, payload[LocationSharing.FIELD_UPDATED_AT])
    }

    @Test
    fun publishPayloadHasExactlySixFields() {
        val payload = LocationSharing.publishPayload(fix)
        assertEquals(6, payload.size)
    }

    @Test
    fun publishPayloadCarriesNoHistory() {
        val payload = LocationSharing.publishPayload(fix)
        assertFalse(payload.keys.any { it.contains("history", ignoreCase = true) })
        assertFalse(payload.keys.any { it.contains("trail", ignoreCase = true) })
        assertFalse(payload.values.any { it is List<*> })
    }

    @Test
    fun newerFixOverwritesOlderFix() {
        val older = LiveLocationFix(23.0, 90.0, 1_000L)
        val newer = LiveLocationFix(24.0, 91.0, 2_000L)
        val olderPayload = LocationSharing.publishPayload(older)
        val newerPayload = LocationSharing.publishPayload(newer)
        assertEquals(24.0, newerPayload[LocationSharing.FIELD_LAT] as Double, 0.0)
        assertEquals(91.0, newerPayload[LocationSharing.FIELD_LNG] as Double, 0.0)
        assertEquals(olderPayload.size, newerPayload.size)
    }

    // clearPayload — stopping clears the fields

    @Test
    fun clearPayloadNullsCoordinates() {
        val payload = LocationSharing.clearPayload(2_000L)
        assertNull(payload[LocationSharing.FIELD_LAT])
        assertNull(payload[LocationSharing.FIELD_LNG])
    }

    @Test
    fun clearPayloadTurnsSharingOff() {
        val payload = LocationSharing.clearPayload(2_000L)
        assertEquals(false, payload[LocationSharing.FIELD_SHARING_ON])
    }

    @Test
    fun clearPayloadStampsNow() {
        val payload = LocationSharing.clearPayload(2_000L)
        assertEquals(2_000L, payload[LocationSharing.FIELD_UPDATED_AT])
    }

    @Test
    fun sweepNeverClearsSosLocation() {
        assertEquals(
            LocationSharing.SweepAction.PRESERVE_SOS,
            LocationSharing.sweepAction(true, "CLOSED_SAFE", "ESCALATING", 123L)
        )
        assertEquals(
            LocationSharing.SweepAction.SKIP_NOT_SHARING,
            LocationSharing.sweepAction(false, "CLOSED_SAFE", null, null)
        )
        assertEquals(
            LocationSharing.SweepAction.CLEAR_AND_REMOVE,
            LocationSharing.sweepAction(true, "CLOSED_SAFE", "CLOSED_SAFE", null)
        )
    }

    @Test
    fun publishGuardBlocksStalePublishAfterClear() {
        val guard = LocationPublishGuard()
        val generation = guard.capture("env-1")
        guard.invalidate("env-1")
        assertFalse(guard.isCurrent("env-1", generation))
        assertTrue(guard.isCurrent("env-1", guard.capture("env-1")))
    }

    @Test
    fun ageAndApproximate() {
        assertEquals(5L, LocationSharing.ageMinutes(0L, 5 * 60_000L))
        assertTrue(LocationSharing.isApproximate(500.0))
        assertFalse(LocationSharing.isApproximate(10.0))
    }

    @Test
    fun refreshIntervalIsFifteenMinutes() {
        assertEquals(15, LocationSharing.REFRESH_INTERVAL_MINUTES)
    }

    @Test
    fun sweepStaleSosAtAloneDoesNotWedgeSharing() {
        // sosAt residue on a closed mirror: clear, do not preserve forever.
        assertEquals(
            LocationSharing.SweepAction.CLEAR_AND_REMOVE,
            LocationSharing.sweepAction(true, "CLOSED_SAFE", "CLOSED_SAFE", 123L)
        )
        // sosAt residue while still LIVE: publish as normal.
        assertEquals(
            LocationSharing.SweepAction.PUBLISH,
            LocationSharing.sweepAction(true, "LIVE", "LIVE", 123L)
        )
        // A genuinely escalating envelope still preserves.
        assertEquals(
            LocationSharing.SweepAction.PRESERVE_SOS,
            LocationSharing.sweepAction(true, "ESCALATING", "LIVE", null)
        )
    }
}
