package com.barsentinel.data.local

import android.content.Context

/**
 * Per-envelope live-location sharing switch. SharedPreferences, default
 * off, not a Room entity. Only meaningful while LIVE.
 *
 * Stopping removes the key entirely ([remove]) so a stale `false` entry
 * can never be swept as if it were sharing. [sharingEnvelopeIds]
 * returns only ids switched ON.
 *
 * A failed mirror clear after a switch-off/revert is recorded as a
 * separate pending-clear marker ([markPendingClear]): the switch is
 * honestly OFF (so nothing republishes the fix), but the coordinates
 * may still be on the mirror, so the backstop sweep must keep
 * retrying the clear until it lands. Keeping the sharing key instead
 * would make the sweep publish a fresh fix for a LIVE envelope —
 * the opposite of stopping.
 */
class LocationSharingStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isSharingOn(envelopeId: String): Boolean =
        prefs.getBoolean(keyFor(envelopeId), false)

    fun setSharing(envelopeId: String, on: Boolean, advocateUid: String? = null) {
        if (!on) {
            remove(envelopeId)
            return
        }
        // Switching on supersedes any pending clear for this envelope.
        val editor = prefs.edit()
            .putBoolean(keyFor(envelopeId), true)
            .remove(pendingClearKeyFor(envelopeId))
        if (advocateUid != null) editor.putString(uidKeyFor(envelopeId), advocateUid)
        editor.apply()
    }

    /** Advocate uid recorded at toggle-on, for mirror fallback creation. */
    fun advocateUid(envelopeId: String): String? =
        prefs.getString(uidKeyFor(envelopeId), null)

    /**
     * Sharing is off, but the mirror clear has not landed yet: keep a
     * retry marker (and the uid) so the sweep can finish the clear.
     * The sharing key is removed, so nothing publishes meanwhile.
     */
    fun markPendingClear(envelopeId: String, advocateUid: String? = null) {
        val editor = prefs.edit()
            .remove(keyFor(envelopeId))
            .putBoolean(pendingClearKeyFor(envelopeId), true)
        if (advocateUid != null) editor.putString(uidKeyFor(envelopeId), advocateUid)
        editor.apply()
    }

    fun isPendingClear(envelopeId: String): Boolean =
        prefs.getBoolean(pendingClearKeyFor(envelopeId), false)

    /** Only envelope ids whose mirror clear still has to be retried. */
    fun pendingClearEnvelopeIds(): Set<String> =
        prefs.all.entries
            .filter { it.key.startsWith(PENDING_CLEAR_PREFIX) && it.value == true }
            .map { it.key.removePrefix(PENDING_CLEAR_PREFIX) }
            .toSet()

    /** The pending clear landed (or SOS superseded it): drop the marker. */
    fun clearPendingClear(envelopeId: String) {
        val editor = prefs.edit().remove(pendingClearKeyFor(envelopeId))
        if (!isSharingOn(envelopeId)) editor.remove(uidKeyFor(envelopeId))
        editor.apply()
    }

    /** Removes the switch (and uid) for one envelope: sharing has stopped. */
    fun remove(envelopeId: String) {
        prefs.edit()
            .remove(keyFor(envelopeId))
            .remove(pendingClearKeyFor(envelopeId))
            .remove(uidKeyFor(envelopeId))
            .apply()
    }

    /** Only envelope ids with sharing actually ON. */
    fun sharingEnvelopeIds(): Set<String> =
        prefs.all.entries
            .filter { it.key.startsWith(KEY_PREFIX) && it.value == true }
            .map { it.key.removePrefix(KEY_PREFIX) }
            .toSet()

    /** Honest FGS start failure for the UI to surface, or null. */
    fun recordServiceStartFailure(message: String?) {
        if (message == null) prefs.edit().remove(KEY_SERVICE_ERROR).apply()
        else prefs.edit().putString(KEY_SERVICE_ERROR, message).apply()
    }

    fun serviceStartFailure(): String? = prefs.getString(KEY_SERVICE_ERROR, null)

    /** Deletes every stored switch — sign-out / delete-my-data. */
    fun clearAll() {
        prefs.edit().clear().apply()
    }

    private fun keyFor(envelopeId: String): String = KEY_PREFIX + envelopeId
    private fun uidKeyFor(envelopeId: String): String = UID_PREFIX + envelopeId
    private fun pendingClearKeyFor(envelopeId: String): String =
        PENDING_CLEAR_PREFIX + envelopeId

    companion object {
        const val PREFS_NAME = "barsentinel_location_sharing"
        const val KEY_PREFIX = "sharing:"
        const val UID_PREFIX = "advocateUid:"
        const val PENDING_CLEAR_PREFIX = "pendingClear:"
        const val KEY_SERVICE_ERROR = "serviceStartError"
    }
}
