package com.barsentinel.data.local

import android.content.Context

/**
 * Per-envelope live-location sharing switch. SharedPreferences, default
 * off, not a Room entity. Only meaningful while LIVE.
 *
 * Stopping removes the key entirely ([remove]) so a stale `false` entry
 * can never be swept as if it were sharing. [sharingEnvelopeIds]
 * returns only ids switched ON.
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
        val editor = prefs.edit().putBoolean(keyFor(envelopeId), true)
        if (advocateUid != null) editor.putString(uidKeyFor(envelopeId), advocateUid)
        editor.apply()
    }

    /** Advocate uid recorded at toggle-on, for mirror fallback creation. */
    fun advocateUid(envelopeId: String): String? =
        prefs.getString(uidKeyFor(envelopeId), null)

    /** Removes the switch (and uid) for one envelope: sharing has stopped. */
    fun remove(envelopeId: String) {
        prefs.edit().remove(keyFor(envelopeId)).remove(uidKeyFor(envelopeId)).apply()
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

    companion object {
        const val PREFS_NAME = "barsentinel_location_sharing"
        const val KEY_PREFIX = "sharing:"
        const val UID_PREFIX = "advocateUid:"
        const val KEY_SERVICE_ERROR = "serviceStartError"
    }
}
