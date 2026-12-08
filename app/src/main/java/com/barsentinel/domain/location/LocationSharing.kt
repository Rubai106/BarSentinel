package com.barsentinel.domain.location

import com.barsentinel.domain.envelope.EnvelopeLifecycle

/**
 * Live session location (feature-list #9, job-list #7).
 *
 * Pure Kotlin — no Android or Firebase imports — so the rules run as
 * plain unit tests, the same way EnvelopeLifecycle and BuddyModels do.
 *
 * The rule is deliberately narrow:
 *
 * - Sharing may be on only while the envelope is LIVE, and only when
 *   the advocate explicitly switched it on for that envelope. The
 *   switch defaults to off, per envelope.
 * - The mirror holds the latest fix only — one latitude/longitude pair,
 *   overwritten on every refresh. No trail, no history, no list of
 *   past fixes anywhere in the payload.
 * - Stopping — switched off, or the envelope closing — clears the
 *   fields: latitude and longitude go back to null and sharingOn to
 *   false, so the buddy sees nothing afterwards.
 * - Nothing is shared outside a live envelope. There is no background
 *   tracking: refreshes happen only while LIVE and sharing is on.
 */
data class LiveLocationFix(
    val latitude: Double,
    val longitude: Double,
    val timestampEpochMillis: Long
)

object LocationSharing {

    /** How often the mirror fix refreshes while sharing is on. */
    const val REFRESH_INTERVAL_MINUTES = 15

    /** Mirror field names, shared with the writer and the Firestore rules. */
    const val FIELD_LAT = "lastKnownLat"
    const val FIELD_LNG = "lastKnownLng"
    const val FIELD_SHARING_ON = "sharingOn"
    const val FIELD_UPDATED_AT = "updatedAt"

    /** Sharing may be on only while the envelope is LIVE. */
    fun canShare(status: String): Boolean = status == EnvelopeLifecycle.LIVE

    /** The buddy may see a live position only for a LIVE envelope that is sharing. */
    fun isSharingVisible(status: String, sharingOn: Boolean): Boolean =
        status == EnvelopeLifecycle.LIVE && sharingOn

    /**
     * The mirror payload for one refresh: the latest fix only, plus the
     * sharing flag. Exactly four fields — there is nowhere in this map
     * for a previous fix to hide.
     */
    fun publishPayload(fix: LiveLocationFix): Map<String, Any?> = mapOf(
        FIELD_LAT to fix.latitude,
        FIELD_LNG to fix.longitude,
        FIELD_SHARING_ON to true,
        FIELD_UPDATED_AT to fix.timestampEpochMillis
    )

    /**
     * The mirror payload for stopping: latitude and longitude back to
     * null, sharing off. The writer turns the null coordinates into
     * field deletes so nothing stale remains in the document.
     */
    fun clearPayload(nowEpochMillis: Long): Map<String, Any?> = mapOf(
        FIELD_LAT to null,
        FIELD_LNG to null,
        FIELD_SHARING_ON to false,
        FIELD_UPDATED_AT to nowEpochMillis
    )
}
