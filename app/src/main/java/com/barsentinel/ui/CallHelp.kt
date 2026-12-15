package com.barsentinel.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.barsentinel.R
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary

/**
 * Direct calling for the numbers the user taps to call (999, the
 * emergency directory). ACTION_DIAL only ever opened the dialler /
 * contacts app with the number filled in, so "Call 999" took extra
 * taps in an emergency. With CALL_PHONE granted, tapping Call places
 * the call straight away (ACTION_CALL).
 *
 * The tap is never a dead end:
 * - permission granted: the call is placed immediately;
 * - permission not asked yet, or denied once but askable again: a
 *   plain-language explanation shows first, then the system prompt;
 *   granting places the pending call, denying opens the dialler with
 *   the number filled in;
 * - permission permanently denied: the dialler opens with the number
 *   filled in, without a futile system prompt;
 * - no app can place the call or open the dialler: [DirectCaller.call]'s
 *   onFailure runs so the screen can say so where the user tapped.
 *
 * A call only ever starts from the user's own tap on a Call control;
 * nothing here dials on its own.
 */

/** What one tap on a Call control should do. Pure, so it is unit-tested. */
enum class CallAction {
    /** CALL_PHONE is granted: place the call now. */
    CALL_DIRECTLY,

    /** Explain, then ask for CALL_PHONE; call on grant, dialler on denial. */
    REQUEST_PERMISSION,

    /** Permanently denied (or no activity to ask from): open the dialler. */
    OPEN_DIALLER
}

/**
 * Decides [CallAction] from the permission state. Same shape as
 * [PermissionHelp.action], except a permanent denial opens the dialler
 * with the number filled in rather than app Settings: the user tapped
 * Call, possibly in an emergency, so they land one tap from calling
 * instead of in a settings page.
 *
 * [shouldShowRationale] is false both before the first ask and after a
 * permanent denial, so [requestedBefore] (tracked by [PermissionHelp])
 * is what tells those two apart: never asked means ask; asked, denied
 * and no rationale means the system would refuse silently, so go
 * straight to the dialler instead of a dead prompt.
 */
fun callAction(
    granted: Boolean,
    requestedBefore: Boolean,
    shouldShowRationale: Boolean
): CallAction = when {
    granted -> CallAction.CALL_DIRECTLY
    !requestedBefore -> CallAction.REQUEST_PERMISSION
    shouldShowRationale -> CallAction.REQUEST_PERMISSION
    else -> CallAction.OPEN_DIALLER
}

/**
 * Reduces [raw] to what may go into a tel: URI: digits, a leading +,
 * and the * / # keypad characters. Spaces, dashes and brackets a human
 * typed are dropped. Null when there is no digit to call.
 */
fun sanitisedCallNumber(raw: String): String? {
    val kept = raw.trim().filter { char ->
        char.isDigit() || char == '+' || char == '*' || char == '#'
    }
    val normalised = if (kept.startsWith("+")) {
        "+" + kept.drop(1).filter { char -> char != '+' }
    } else {
        kept.filter { char -> char != '+' }
    }
    return normalised.takeIf { number -> number.any { char -> char.isDigit() } }
}

/**
 * Places direct calls from a tap. Get one from [rememberDirectCaller]
 * in composition, then call [call] from the tap handler:
 *
 * ```
 * val directCaller = rememberDirectCaller()
 * // in the tap handler:
 * directCaller.call("999") { /* show "no calling app" message */ }
 * ```
 */
class DirectCaller internal constructor(
    private val onCall: (number: String, onFailure: () -> Unit) -> Unit
) {
    /**
     * Calls [number] directly when CALL_PHONE allows it, asking in
     * context when it does not, and falling back to the dialler with
     * the number filled in whenever a direct call is not possible.
     * [onFailure] runs only when neither the call nor the dialler
     * could be opened (or [number] has no digit to call).
     */
    fun call(number: String, onFailure: () -> Unit = {}) {
        onCall(number, onFailure)
    }
}

private data class PendingCall(
    val number: String,
    val onFailure: () -> Unit
)

/**
 * The hosting activity, unwrapping locale/context wrappers.
 * (PermissionHelp has the same unwrap privately; the rationale check
 * below needs the activity itself.)
 */
private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}

/**
 * Remembers a [DirectCaller] for this composition, including the
 * permission explanation dialog and the system prompt. The caller
 * object itself is rebuilt each recomposition so its tap handler
 * always sees current state; the pending call and dialog visibility
 * are the remembered parts.
 */
@Composable
fun rememberDirectCaller(): DirectCaller {
    val context = LocalContext.current
    val pendingState = remember { mutableStateOf<PendingCall?>(null) }
    val showExplanationState = remember { mutableStateOf(false) }

    fun openDialler(number: String, onFailure: () -> Unit) {
        val dialIntent = Intent(
            Intent.ACTION_DIAL,
            Uri.fromParts("tel", number, null)
        )
        try {
            context.startActivity(dialIntent)
        } catch (notFound: ActivityNotFoundException) {
            onFailure()
        } catch (security: SecurityException) {
            onFailure()
        }
    }

    fun placeCall(number: String, onFailure: () -> Unit) {
        // Re-checked at the point of use: the permission could have
        // been revoked between the tap decision (or the grant) and
        // here, and ACTION_CALL without it throws SecurityException.
        if (ContextCompat.checkSelfPermission(
                context, Manifest.permission.CALL_PHONE
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            openDialler(number, onFailure)
            return
        }
        val callIntent = Intent(
            Intent.ACTION_CALL,
            Uri.fromParts("tel", number, null)
        )
        try {
            context.startActivity(callIntent)
        } catch (notFound: ActivityNotFoundException) {
            // No telephony app can place it; the dialler may still open.
            openDialler(number, onFailure)
        } catch (security: SecurityException) {
            // Permission revoked between the check and the call, or an
            // OEM restriction: the dialler needs no permission.
            openDialler(number, onFailure)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            // Forget the ask history, so a later revoke in Settings
            // counts as a fresh ask (PermissionHelp's convention).
            PermissionHelp.clearAsked(context, Manifest.permission.CALL_PHONE)
        }
        val pending = pendingState.value
        pendingState.value = null
        if (pending != null) {
            if (granted) {
                placeCall(pending.number, pending.onFailure)
            } else {
                openDialler(pending.number, pending.onFailure)
            }
        }
    }

    if (showExplanationState.value) {
        // Dismissing the explanation (button, outside tap or Back)
        // opens the dialler with the number filled in: the user
        // tapped Call, so they still land one tap from calling.
        fun dismissToDialler() {
            showExplanationState.value = false
            val pending = pendingState.value
            pendingState.value = null
            if (pending != null) {
                openDialler(pending.number, pending.onFailure)
            }
        }
        AlertDialog(
            modifier = Modifier.safeDrawingPadding().imePadding(),
            properties = DialogProperties(decorFitsSystemWindows = false),
            onDismissRequest = { dismissToDialler() },
            containerColor = BentoSurface,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    stringResource(R.string.call_permission_title),
                    color = TextPrimary
                )
            },
            text = {
                Text(
                    stringResource(R.string.call_permission_body),
                    color = TextSecondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showExplanationState.value = false
                    PermissionHelp.markAsked(
                        context, Manifest.permission.CALL_PHONE
                    )
                    val launched = runCatching {
                        permissionLauncher.launch(Manifest.permission.CALL_PHONE)
                    }.isSuccess
                    if (!launched) {
                        dismissToDialler()
                    }
                }) {
                    Text(
                        stringResource(R.string.common_allow),
                        color = BentoTeal,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { dismissToDialler() }) {
                    Text(
                        stringResource(R.string.call_permission_open_dialler),
                        color = TextSecondary,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        )
    }

    return DirectCaller { rawNumber, onFailure ->
        val number = sanitisedCallNumber(rawNumber)
        if (number == null) {
            onFailure()
        } else {
            val granted = PermissionHelp.isGranted(
                context, Manifest.permission.CALL_PHONE
            )
            if (granted) {
                PermissionHelp.clearAsked(
                    context, Manifest.permission.CALL_PHONE
                )
            }
            val activity = context.findActivity()
            val action = if (!granted && activity == null) {
                // Nowhere to show the system prompt from.
                CallAction.OPEN_DIALLER
            } else {
                callAction(
                    granted = granted,
                    requestedBefore = PermissionHelp.hasAsked(
                        context, Manifest.permission.CALL_PHONE
                    ),
                    shouldShowRationale = activity?.let { host ->
                        ActivityCompat.shouldShowRequestPermissionRationale(
                            host,
                            Manifest.permission.CALL_PHONE
                        )
                    } ?: false
                )
            }
            when (action) {
                CallAction.CALL_DIRECTLY -> placeCall(number, onFailure)
                CallAction.OPEN_DIALLER -> openDialler(number, onFailure)
                CallAction.REQUEST_PERMISSION -> {
                    pendingState.value = PendingCall(number, onFailure)
                    showExplanationState.value = true
                }
            }
        }
    }
}
