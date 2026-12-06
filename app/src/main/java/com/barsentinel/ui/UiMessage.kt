package com.barsentinel.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.barsentinel.R

/**
 * A user-visible message that can be translated. ViewModels never hold a
 * resolved string: they hold one of these, and the composable that shows
 * it resolves it in the current locale.
 *
 * - [Res]: a string resource, with format arguments when the copy has them.
 * - [Text]: raw text with no translation — an error handed back by Firebase,
 *   Firestore, or another layer outside the app's own copy.
 * - [WithFileSize]: a resource whose single argument is a file size,
 *   formatted for the current locale (bytes / KB / MB).
 */
sealed interface UiMessage {
    data class Res(@StringRes val resId: Int, val args: List<Any> = emptyList()) : UiMessage
    data class Text(val text: String) : UiMessage
    data class WithFileSize(@StringRes val resId: Int, val sizeBytes: Long) : UiMessage
}

/** Resolves a message to the string shown on screen, in the current locale. */
@Composable
fun UiMessage.resolve(): String = when (this) {
    is UiMessage.Res -> stringResource(resId, *args.toTypedArray())
    is UiMessage.Text -> text
    is UiMessage.WithFileSize -> stringResource(resId, formatFileSize(sizeBytes))
}

/** A file size in the current locale: bytes below 1 KB, KB below 1 MB, MB above. */
@Composable
fun formatFileSize(bytes: Long): String = when {
    bytes < 1024L -> stringResource(R.string.settings_file_size_bytes, bytes)
    bytes < 1024L * 1024L -> stringResource(R.string.settings_file_size_kb, bytes / 1024L)
    else -> stringResource(R.string.settings_file_size_mb, bytes / (1024L * 1024L))
}
