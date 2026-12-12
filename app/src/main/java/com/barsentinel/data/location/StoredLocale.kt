package com.barsentinel.data.location

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * Returns a context whose resources resolve in the language stored in
 * SettingsStore (SharedPreferences file "barsentinel_settings", key
 * "language": "en" or "bn").
 *
 * MainActivity wraps its base context the same way, but a Service,
 * a WorkManager worker and the Application itself never see that
 * wrapping — and below API 33 the per-app locale set through
 * AppCompatDelegate does not reach them either. Notification titles
 * and channel names built from an unwrapped context therefore came
 * out in the system language on API 26–32 instead of the in-app
 * language the advocate picked. Every notification-building context
 * outside the activity goes through here.
 */
fun wrapStoredLocale(context: Context): Context {
    val language = context
        .getSharedPreferences("barsentinel_settings", Context.MODE_PRIVATE)
        .getString("language", "en") ?: "en"
    val locale = Locale.forLanguageTag(if (language == "bn") "bn" else "en")
    val config = Configuration(context.resources.configuration)
    config.setLocale(locale)
    return context.createConfigurationContext(config)
}
