package com.barsentinel.domain.location

import com.barsentinel.domain.envelope.EnvelopeLifecycle

/**
 * Live session location. Pure Kotlin rules.
 *
 * Sharing may be on only while LIVE and explicitly switched on. The
 * mirror holds the latest fix only (no trail). A visible location-type
 * foreground service refreshes it about every [REFRESH_INTERVAL_MINUTES]
 * minutes while sharing; WorkManager is only a backstop sweep.
 * Stopping deletes coordinates, accuracy and fix time and sets
 * sharingOn=false.
 */
data class LiveLocationFix(
    val latitude: Double,
    val longitude: Double,
    val timestampEpochMillis: Long,
    val accuracyMeters: Double? = null
)

object LocationSharing {

    const val REFRESH_INTERVAL_MINUTES = 15

    /** Accuracy at/above this is labelled approximate to the buddy. */
    const val APPROXIMATE_ACCURACY_METERS = 100.0

    const val FIELD_LAT = "lastKnownLat"
    const val FIELD_LNG = "lastKnownLng"
    const val FIELD_SHARING_ON = "sharingOn"
    const val FIELD_UPDATED_AT = "updatedAt"
    const val FIELD_LOCATION_UPDATED_AT = "locationUpdatedAt"
    const val FIELD_LOCATION_ACCURACY = "locationAccuracyMeters"

    fun canShare(status: String): Boolean = status == EnvelopeLifecycle.LIVE

    fun isSharingVisible(status: String, sharingOn: Boolean): Boolean =
        status == EnvelopeLifecycle.LIVE && sharingOn

    /** Latest fix only: coordinates, sharing flag, fix time and accuracy. */
    fun publishPayload(fix: LiveLocationFix): Map<String, Any?> = mapOf(
        FIELD_LAT to fix.latitude,
        FIELD_LNG to fix.longitude,
        FIELD_SHARING_ON to true,
        FIELD_LOCATION_UPDATED_AT to fix.timestampEpochMillis,
        FIELD_LOCATION_ACCURACY to fix.accuracyMeters,
        FIELD_UPDATED_AT to fix.timestampEpochMillis
    )

    /** Stopping: writer converts null location fields to field deletes. */
    fun clearPayload(nowEpochMillis: Long): Map<String, Any?> = mapOf(
        FIELD_LAT to null,
        FIELD_LNG to null,
        FIELD_LOCATION_UPDATED_AT to null,
        FIELD_LOCATION_ACCURACY to null,
        FIELD_SHARING_ON to false,
        FIELD_UPDATED_AT to nowEpochMillis
    )

    fun isApproximate(accuracyMeters: Double?): Boolean =
        accuracyMeters != null && accuracyMeters >= APPROXIMATE_ACCURACY_METERS

    /** Whole minutes since the fix, never negative; null when unknown. */
    fun ageMinutes(locationUpdatedAtEpochMillis: Long?, nowEpochMillis: Long): Long? {
        val updatedAt = locationUpdatedAtEpochMillis ?: return null
        return ((nowEpochMillis - updatedAt).coerceAtLeast(0L)) / 60_000L
    }

    /**
     * Sweep rule: only ids still switched on are swept, and an
     * escalating mirror is never cleared by the sweep — that
     * location is the SOS location. A stale sosAt on a
     * non-escalating mirror does NOT preserve: end-SOS clears sosAt,
     * and any residue must not wedge sharing forever (never publish,
     * never clear).
     */
    fun sweepAction(
        sharingOn: Boolean,
        envelopeStatus: String?,
        mirrorStatus: String?,
        mirrorSosAtEpochMillis: Long?
    ): SweepAction {
        if (!sharingOn) return SweepAction.SKIP_NOT_SHARING
        if (mirrorStatus == EnvelopeLifecycle.ESCALATING) {
            return SweepAction.PRESERVE_SOS
        }
        if (envelopeStatus == EnvelopeLifecycle.LIVE) return SweepAction.PUBLISH
        if (envelopeStatus == EnvelopeLifecycle.ESCALATING) return SweepAction.PRESERVE_SOS
        return SweepAction.CLEAR_AND_REMOVE
    }

    enum class SweepAction { PUBLISH, CLEAR_AND_REMOVE, PRESERVE_SOS, SKIP_NOT_SHARING }
}

/**
 * Generation guard: a clear bumps the generation, so a publish that
 * started before the clear cannot dispatch after it. Thread-safe.
 */
class LocationPublishGuard {
    private val generations = mutableMapOf<String, Long>()

    @Synchronized
    fun capture(envelopeId: String): Long = generations[envelopeId] ?: 0L

    @Synchronized
    fun invalidate(envelopeId: String): Long {
        val next = (generations[envelopeId] ?: 0L) + 1L
        generations[envelopeId] = next
        return next
    }

    @Synchronized
    fun isCurrent(envelopeId: String, generation: Long): Boolean =
        (generations[envelopeId] ?: 0L) == generation
}
