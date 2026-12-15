package com.barsentinel.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/** What an "Allow" tap should do for a runtime permission. */
enum class PermissionAction {
    /** Already granted: the tap is a no-op. */
    ALREADY_GRANTED,

    /** Show the system permission dialog. */
    REQUEST_DIALOG,

    /**
     * Permanently denied ("don't ask again", or denied twice):
     * Android suppresses the dialog, so the only door left is the
     * app's page in system Settings.
     */
    OPEN_SETTINGS
}

/**
 * Shared runtime-permission helper for every Allow button (Home SMS
 * setup, Broadcast, SOS SMS / location / microphone / camera).
 *
 * The bug this fixes: an Allow tap that always launched
 * RequestPermission did nothing at all once the permission was
 * permanently denied, because Android suppresses the dialog and
 * answers "denied" immediately — the button looked broken and there
 * was no door to Settings.
 *
 * The decision needs to know whether we have ever asked:
 * shouldShowRequestPermissionRationale is false both before the
 * first ask and after a permanent denial, so "asked before" is
 * tracked in SharedPreferences (the existing settings file, so the
 * account wipe clears it with everything else). The flag is set
 * when a dialog is launched and cleared whenever the permission is
 * observed granted, so a later revoke in Settings counts as a fresh
 * ask and gets the dialog again instead of a Settings trip.
 *
 * One unavoidable dead tap: a permission permanently denied before
 * this helper existed has no flag, so the first Allow tap launches
 * the (suppressed) dialog once, records the ask, and the next tap
 * opens Settings.
 */
object PermissionHelp {

    private const val PREFS_NAME = "barsentinel_settings"
    private const val KEY_PREFIX = "permission_asked:"

    /**
     * Pure decision, unit-tested. For a group of permissions (fine +
     * coarse location) pass granted = any granted, askedBefore = all
     * asked, shouldShowRationale = any rationale.
     */
    fun action(
        granted: Boolean,
        askedBefore: Boolean,
        shouldShowRationale: Boolean
    ): PermissionAction = when {
        granted -> PermissionAction.ALREADY_GRANTED
        !askedBefore -> PermissionAction.REQUEST_DIALOG
        shouldShowRationale -> PermissionAction.REQUEST_DIALOG
        else -> PermissionAction.OPEN_SETTINGS
    }

    fun isGranted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) ==
            PackageManager.PERMISSION_GRANTED

    fun hasAsked(context: Context, permission: String): Boolean =
        prefs(context).getBoolean(KEY_PREFIX + permission, false)

    /** Record that a system dialog for [permission] was launched. */
    fun markAsked(context: Context, permission: String) {
        prefs(context).edit().putBoolean(KEY_PREFIX + permission, true).apply()
    }

    /**
     * Forget the ask history for [permission]. Call whenever the
     * permission is observed granted (dialog result, resume check),
     * so a later revoke starts fresh.
     */
    fun clearAsked(context: Context, permission: String) {
        prefs(context).edit().remove(KEY_PREFIX + permission).apply()
    }

    /** The app's page in system Settings, where permissions live. */
    fun openAppSettings(context: Context): Boolean = runCatching {
        context.startActivity(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null)
            )
        )
    }.isSuccess

    /**
     * Handles one Allow tap for a single permission: no-op when
     * granted, [launchDialog] when Android will still show the
     * dialog, app Settings when permanently denied. Returns the
     * action taken; if Settings could not be opened the dialog is
     * launched as a last resort and REQUEST_DIALOG is returned.
     */
    fun onAllowTapped(
        context: Context,
        permission: String,
        launchDialog: () -> Unit
    ): PermissionAction = onAllowTapped(context, listOf(permission), launchDialog)

    /**
     * Group form (fine + coarse location): granted when any member
     * is granted, permanently denied only when every member was
     * asked and none shows rationale.
     */
    fun onAllowTapped(
        context: Context,
        permissions: List<String>,
        launchDialog: () -> Unit
    ): PermissionAction {
        val decision = action(
            granted = permissions.any { isGranted(context, it) },
            askedBefore = permissions.all { hasAsked(context, it) },
            shouldShowRationale = permissions.any {
                shouldShowRationale(context, it)
            }
        )
        return when (decision) {
            PermissionAction.ALREADY_GRANTED -> {
                permissions.forEach { clearAsked(context, it) }
                decision
            }
            PermissionAction.REQUEST_DIALOG -> {
                permissions.forEach { markAsked(context, it) }
                launchDialog()
                decision
            }
            PermissionAction.OPEN_SETTINGS -> {
                if (openAppSettings(context)) {
                    decision
                } else {
                    // No Settings door on this device: the dialog is
                    // the only remaining move, even if Android may
                    // suppress it.
                    launchDialog()
                    PermissionAction.REQUEST_DIALOG
                }
            }
        }
    }

    private fun shouldShowRationale(
        context: Context,
        permission: String
    ): Boolean {
        val activity = context.findActivity() ?: return false
        return ActivityCompat.shouldShowRequestPermissionRationale(
            activity, permission
        )
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun Context.findActivity(): Activity? {
        var current: Context? = this
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return current as? Activity
    }
}
