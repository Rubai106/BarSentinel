package com.barsentinel.data.draft

import android.content.Context

/**
 * Remembers which envelope a compile-wizard run is revising. The
 * invalidation diff screen writes the envelope id here (together with
 * the edited answers in [CompileDraftStore]) before opening the wizard;
 * [com.barsentinel.ui.compile.CompileViewModel] reads it on init and,
 * instead of creating a fresh DRAFT envelope, saves the wizard's result
 * as a new PROPOSED version of that envelope. The entry is cleared
 * once the revision is saved, or when the wizard is left without
 * saving, so a later fresh compile is never mistaken for a revise.
 * SharedPreferences only — no Room.
 */
class RevisionStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun put(envelopeId: String) {
        prefs.edit().putString(KEY_ENVELOPE_ID, envelopeId).apply()
    }

    fun get(): String? = prefs.getString(KEY_ENVELOPE_ID, null)

    fun clear() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val PREFS_NAME = "barsentinel_revision"
        const val KEY_ENVELOPE_ID = "envelope_id"
    }
}
