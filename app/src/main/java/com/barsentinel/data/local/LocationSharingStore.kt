package com.barsentinel.data.local

import android.content.Context

/**
 * Per-envelope live-location sharing switch (feature-list #9).
 *
 * SharedPreferences, keyed by envelope id, boolean, default false.
 * Deliberately NOT a Room entity: the switch is a local UI choice, not
 * part of the envelope record, so there is no schema change for this
 * item and nothing about it enters the hash-chained timeline.
 *
 * The switch is only meaningful while the envelope is LIVE — callers
 * must check [com.barsentinel.domain.location.LocationSharing.canShare]
 * before acting on a stored `true` — and the worker clears stale
 * entries when the envelope is no longer live.
 */
class LocationSharingStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** False until the advocate explicitly switches sharing on for this envelope. */
    fun isSharingOn(envelopeId: String): Boolean =
        prefs.getBoolean(keyFor(envelopeId), false)

    fun setSharing(envelopeId: String, on: Boolean) {
        prefs.edit().putBoolean(keyFor(envelopeId), on).apply()
    }

    /** Every envelope id with a stored sharing entry, for the worker's sweep. */
    fun sharingEnvelopeIds(): Set<String> =
        prefs.all.keys
            .filter { it.startsWith(KEY_PREFIX) }
            .map { it.removePrefix(KEY_PREFIX) }
            .toSet()

    /** Deletes every stored switch — used by Settings "Delete my data" so no switch survives a wipe. */
    fun clearAll() {
        prefs.edit().clear().apply()
    }

    private fun keyFor(envelopeId: String): String = KEY_PREFIX + envelopeId

    companion object {
        const val PREFS_NAME = "barsentinel_location_sharing"
        const val KEY_PREFIX = "sharing:"
    }
}
