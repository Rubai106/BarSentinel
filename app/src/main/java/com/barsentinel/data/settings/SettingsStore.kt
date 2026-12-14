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

    init {
        // The own-phone and show-phone values used to be global, so a
        // second account on this phone inherited the first account's
        // number. They are per-account now (see ownPhone(uid) and
        // discoverableShowPhone(uid)); the legacy global values are
        // never adopted by any account and are dropped here.
        if (prefs.contains(KEY_OWN_PHONE) || prefs.contains(KEY_DISCOVERABLE_SHOW_PHONE)) {
            prefs.edit()
                .remove(KEY_OWN_PHONE)
                .remove(KEY_DISCOVERABLE_SHOW_PHONE)
                .apply()
        }
    }

    /** "en" or "bn". Default English. */
    var language: String
        get() = prefs.getString(KEY_LANGUAGE, "en") ?: "en"
        set(value) {
            prefs.edit().putString(KEY_LANGUAGE, if (value == "bn") "bn" else "en").apply()
        }

    /**
     * Safety settings are per account. The properties below keep
     * their old signatures (compile/SOS callers read them directly)
     * but resolve through the bound uid: [bindUser] is called on
     * sign-in/entry, [unbindUser] on sign-out, so a second account
     * never inherits e.g. one-tap SOS confirmation. With nobody
     * bound the defaults apply and writes are dropped rather than
     * landing in a global slot the next account would inherit.
     * Legacy global values migrate to the first bound uid (the
     * account they were set under) and are then removed.
     */
    fun bindUser(uid: String) {
        if (uid.isBlank()) return
        val editor = prefs.edit()
        if (prefs.contains(KEY_INTERVAL) &&
            !prefs.contains("$KEY_INTERVAL:$uid")
        ) {
            editor.putInt("$KEY_INTERVAL:$uid", prefs.getInt(KEY_INTERVAL, 30))
        }
        if (prefs.contains(KEY_SOS_WINDOW) &&
            !prefs.contains("$KEY_SOS_WINDOW:$uid")
        ) {
            editor.putInt("$KEY_SOS_WINDOW:$uid", prefs.getInt(KEY_SOS_WINDOW, 5))
        }
        if (prefs.contains(KEY_SOS_CONFIRMATION) &&
            !prefs.contains("$KEY_SOS_CONFIRMATION:$uid")
        ) {
            editor.putString(
                "$KEY_SOS_CONFIRMATION:$uid",
                prefs.getString(KEY_SOS_CONFIRMATION, SosConfirmationMode.DEFAULT)
            )
        }
        editor.remove(KEY_INTERVAL).remove(KEY_SOS_WINDOW)
            .remove(KEY_SOS_CONFIRMATION)
            .putString(KEY_BOUND_UID, uid)
            .apply()
    }

    /** Sign-out: no account is bound, so safety settings read as defaults. */
    fun unbindUser(uid: String? = null) {
        if (uid == null || prefs.getString(KEY_BOUND_UID, null) == uid) {
            prefs.edit().remove(KEY_BOUND_UID).apply()
        }
    }

    private val boundUid: String?
        get() = prefs.getString(KEY_BOUND_UID, null)?.takeIf { it.isNotBlank() }

    /** Removes [uid]'s safety settings (delete-my-data); other accounts stay. */
    fun clearSafetySettingsFor(uid: String) {
        prefs.edit()
            .remove("$KEY_INTERVAL:$uid")
            .remove("$KEY_SOS_WINDOW:$uid")
            .remove("$KEY_SOS_CONFIRMATION:$uid")
            .apply()
        unbindUser(uid)
    }

    /** Default check-in interval in minutes, offered by the compile wizard. Default 30. */
    var defaultIntervalMinutes: Int
        get() = boundUid?.let {
            prefs.getInt("$KEY_INTERVAL:$it", 30).coerceIn(5, 120)
        } ?: 30
        set(value) {
            val uid = boundUid ?: return
            prefs.edit().putInt("$KEY_INTERVAL:$uid", value.coerceIn(5, 120)).apply()
        }

    /** SOS cancel window in seconds. Default 5. */
    var sosWindowSeconds: Int
        get() = boundUid?.let {
            prefs.getInt("$KEY_SOS_WINDOW:$it", 5).coerceIn(3, 10)
        } ?: 5
        set(value) {
            val uid = boundUid ?: return
            prefs.edit().putInt("$KEY_SOS_WINDOW:$uid", value.coerceIn(3, 10)).apply()
        }

    /** SOS confirmation mode: "hold" (press and hold 3 seconds, the default) or "tap" (one tap). */
    var sosConfirmationMode: String
        get() = SosConfirmationMode.normalize(
            boundUid?.let {
                prefs.getString("$KEY_SOS_CONFIRMATION:$it", SosConfirmationMode.DEFAULT)
            } ?: SosConfirmationMode.DEFAULT
        )
        set(value) {
            val uid = boundUid ?: return
            prefs.edit().putString(
                "$KEY_SOS_CONFIRMATION:$uid", SosConfirmationMode.normalize(value)
            ).apply()
        }

    /**
     * [uid]'s own phone number, as typed (the buddy match key is the
     * normalised form). Scoped to the account: another account signing
     * in on this phone never sees or publishes this number.
     */
    fun ownPhone(uid: String): String =
        if (uid.isBlank()) "" else prefs.getString("$KEY_OWN_PHONE:$uid", "") ?: ""

    fun setOwnPhone(uid: String, value: String) {
        if (uid.isBlank()) return
        prefs.edit().putString("$KEY_OWN_PHONE:$uid", value).apply()
    }

    /** Latest buddy proposal doc id per envelope version (new id per attempt). */
    fun proposalId(envelopeId: String, version: Int): String? =
        prefs.getString("proposal:$envelopeId:v$version", null)

    fun saveProposalId(envelopeId: String, version: Int, proposalId: String) {
        prefs.edit().putString("proposal:$envelopeId:v$version", proposalId).apply()
    }

    /** Drops every stored proposal id for one envelope (practice-plan delete). */
    fun clearProposalIdsFor(envelopeId: String) {
        val editor = prefs.edit()
        prefs.all.keys
            .filter { it.startsWith("proposal:$envelopeId:") }
            .forEach { editor.remove(it) }
        editor.apply()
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
            // Turning off (or account cleanup): only the discoverable
            // marker goes. The per-account show-phone choice is kept
            // under its own uid, so it is never inherited by — or
            // cleared for — a different account.
            editor.remove(KEY_DISCOVERABLE_UID)
        } else {
            editor.putString(KEY_DISCOVERABLE_UID, uid)
            editor.putBoolean("$KEY_DISCOVERABLE_SHOW_PHONE:$uid", showPhone)
        }
        editor.apply()
    }

    /**
     * Whether [uid]'s published listing includes their number.
     * Per account, default off: a second account never inherits the
     * first account's choice to show a number.
     */
    fun discoverableShowPhone(uid: String): Boolean =
        uid.isNotBlank() && prefs.getBoolean("$KEY_DISCOVERABLE_SHOW_PHONE:$uid", false)

    fun setDiscoverableShowPhone(uid: String, showPhone: Boolean) {
        if (uid.isBlank()) return
        prefs.edit().putBoolean("$KEY_DISCOVERABLE_SHOW_PHONE:$uid", showPhone).apply()
    }

    companion object {
        private const val KEY_LANGUAGE = "language"
        private const val KEY_INTERVAL = "default_interval_minutes"
        private const val KEY_SOS_WINDOW = "sos_window_seconds"
        private const val KEY_SOS_CONFIRMATION = "sos_confirmation_mode"
        private const val KEY_OWN_PHONE = "own_phone"
        private const val KEY_DISCOVERABLE_UID = "discoverable_uid"
        private const val KEY_DISCOVERABLE_SHOW_PHONE = "discoverable_show_phone"
        private const val KEY_BOUND_UID = "bound_uid"
    }
}
