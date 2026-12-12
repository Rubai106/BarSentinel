package com.barsentinel.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Date/time formatting in the in-app language. Screens used to format
 * with a bare `DateTimeFormatter.ofPattern(...)`, which follows the
 * device locale — so a Bangla app on an English phone showed English
 * month names and Latin digits in dates. These helpers read the stored
 * language the same way MainActivity does (SharedPreferences file
 * "barsentinel_settings", key "language": "en" or "bn") and format with
 * that Locale, so dates match the rest of the screen.
 *
 * All display sites use these helpers. Stored access-log timestamps
 * are written through the same helper (VaultScreen.formatTime), so a
 * log line's timestamp is in the language the app was in when it was
 * written; the access-log display mapping keeps it as stored.
 */

/** The in-app language as a Locale, read the same way MainActivity reads it. */
fun appLocale(context: Context): Locale {
    val language = context
        .getSharedPreferences("barsentinel_settings", Context.MODE_PRIVATE)
        .getString("language", "en") ?: "en"
    return Locale.forLanguageTag(if (language == "bn") "bn" else "en")
}

/** Formats [epochMillis] with [pattern] in the in-app language, local zone. */
fun formatAppDateTime(
    context: Context,
    epochMillis: Long,
    pattern: String = "d MMM yyyy, HH:mm"
): String =
    Instant.ofEpochMilli(epochMillis)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern(pattern, appLocale(context)))

/** Composable form of [formatAppDateTime] for use inside screens. */
@Composable
fun formatAppDateTime(epochMillis: Long, pattern: String = "d MMM yyyy, HH:mm"): String {
    val context = LocalContext.current
    val formatter = remember(context, pattern) {
        DateTimeFormatter.ofPattern(pattern, appLocale(context))
    }
    return Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).format(formatter)
}
