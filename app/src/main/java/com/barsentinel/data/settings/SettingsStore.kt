package com.barsentinel.data.settings

import android.content.Context
import com.barsentinel.domain.settings.SosConfirmationMode

/**
 * App settings, kept in SharedPreferences (spec §11, screen 14).
 * Plain values only — no account data, no passwords, no location.
 * The language choice is applied with AppCompatDelegate per-app
 * locales; the i18n pass extracts the strings, this store only
 * remembers the choice.
 */
class SettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences("barsentinel_settings", Context.MODE_PRIVATE)

    /** "en" or "bn". Default English. */
    var language: String
        get() = prefs.getString(KEY_LANGUAGE, "en") ?: "en"
        set(value) {
            prefs.edit().putString(KEY_LANGUAGE, if (value == "bn") "bn" else "en").apply()
        }

    /** Default check-in interval in minutes, offered by the compile wizard. Default 30. */
    var defaultIntervalMinutes: Int
        get() = prefs.getInt(KEY_INTERVAL, 30).coerceIn(5, 120)
        set(value) {
            prefs.edit().putInt(KEY_INTERVAL, value.coerceIn(5, 120)).apply()
        }

    /** SOS cancel window in seconds. Default 5. */
    var sosWindowSeconds: Int
        get() = prefs.getInt(KEY_SOS_WINDOW, 5).coerceIn(3, 10)
        set(value) {
            prefs.edit().putInt(KEY_SOS_WINDOW, value.coerceIn(3, 10)).apply()
        }

    /** SOS confirmation mode: "hold" (press and hold 3 seconds, the default) or "tap" (one tap). */
    var sosConfirmationMode: String
        get() = SosConfirmationMode.normalize(prefs.getString(KEY_SOS_CONFIRMATION, SosConfirmationMode.DEFAULT))
        set(value) {
            prefs.edit().putString(KEY_SOS_CONFIRMATION, SosConfirmationMode.normalize(value)).apply()
        }

    /** The user's own phone number, as typed (the buddy match key is the normalised form). */
    var ownPhone: String
        get() = prefs.getString(KEY_OWN_PHONE, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_OWN_PHONE, value).apply()
        }

    /** Latest buddy proposal doc id per envelope version (new id per attempt). */
    fun proposalId(envelopeId: String, version: Int): String? =
        prefs.getString("proposal:$envelopeId:v$version", null)

    fun saveProposalId(envelopeId: String, version: Int, proposalId: String) {
        prefs.edit().putString("proposal:$envelopeId:v$version", proposalId).apply()
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }

    /**
     * Nearby-advocates discoverability, remembered per account: the
     * switch is on only for the uid that turned it on, so a second
     * account on this phone never inherits the first one's listing.
     * Default off; nothing is published until the advocate opts in.
     */
    fun isDiscoverable(uid: String): Boolean =
        prefs.getString(KEY_DISCOVERABLE_UID, null) == uid

    fun setDiscoverable(uid: String?, showPhone: Boolean) {
        val editor = prefs.edit()
        if (uid == null) {
            editor.remove(KEY_DISCOVERABLE_UID)
        } else {
            editor.putString(KEY_DISCOVERABLE_UID, uid)
        }
        editor.putBoolean(KEY_DISCOVERABLE_SHOW_PHONE, showPhone)
        editor.apply()
    }

    /** Whether the published listing includes the advocate's number. */
    var discoverableShowPhone: Boolean
        get() = prefs.getBoolean(KEY_DISCOVERABLE_SHOW_PHONE, false)
        set(value) {
            prefs.edit().putBoolean(KEY_DISCOVERABLE_SHOW_PHONE, value).apply()
        }

    companion object {
        private const val KEY_LANGUAGE = "language"
        private const val KEY_INTERVAL = "default_interval_minutes"
        private const val KEY_SOS_WINDOW = "sos_window_seconds"
        private const val KEY_SOS_CONFIRMATION = "sos_confirmation_mode"
        private const val KEY_OWN_PHONE = "own_phone"
        private const val KEY_DISCOVERABLE_UID = "discoverable_uid"
        private const val KEY_DISCOVERABLE_SHOW_PHONE = "discoverable_show_phone"
    }
}
