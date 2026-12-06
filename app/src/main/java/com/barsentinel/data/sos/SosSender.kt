package com.barsentinel.data.sos

import android.content.Context
import android.os.Build
import android.telephony.SmsManager
import com.barsentinel.domain.sos.SosLocation
import com.barsentinel.domain.sos.SosRecipient
import com.barsentinel.domain.sos.buildSosMessage
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** The outcome for one recipient: sent, or why not. Reported honestly to the screen. */
data class SosSendOutcome(
    val recipient: SosRecipient,
    val sent: Boolean,
    val error: String? = null
)

/** Everything one SOS send produced: per-recipient outcomes plus the location used. */
data class SosSendResult(
    val outcomes: List<SosSendOutcome>,
    val location: SosLocation?
) {
    val attemptedCount: Int get() = outcomes.size
    val sentCount: Int get() = outcomes.count { outcome -> outcome.sent }
    val failedCount: Int get() = outcomes.count { outcome -> !outcome.sent }
}

/**
 * Sends a real SOS: one SMS per recipient from this phone, with a fresh
 * location fix when one can be had in time. Plain class taking a
 * [Context] — the ViewModel factory builds it from the application
 * context, so AppContainer is untouched.
 *
 * Honest limits, stated here and on screen, not hidden: SMS delivery
 * is not guaranteed (the radio reports "sent", never "received"), a
 * missing fix is reported as "location unavailable" rather than a
 * stale fix, and a per-recipient failure never stops the other sends.
 * The caller (the ViewModel) decides what to record from [SosSendResult].
 */
class SosSender(context: Context) {

    private val appContext = context.applicationContext

    /**
     * Gets a fresh fix, sends the SOS text to every recipient, and
     * reports the real per-recipient outcome. Location is best effort:
     * null or failure inside [LOCATION_TIMEOUT_MILLIS] means the texts
     * still go out with "location unavailable".
     */
    suspend fun sendSos(
        advocateName: String,
        category: String,
        recipients: List<SosRecipient>
    ): SosSendResult {
        val now = System.currentTimeMillis()
        val location = currentLocation()
        val message = buildSosMessage(advocateName, category, now, location)
        val smsManager = smsManager()
        val outcomes = recipients.map { recipient ->
            runCatching {
                val parts = smsManager.divideMessage(message)
                smsManager.sendMultipartTextMessage(
                    recipient.phoneNormalized,
                    null,
                    parts,
                    null,
                    null
                )
                SosSendOutcome(recipient, sent = true)
            }.getOrElse { error ->
                SosSendOutcome(
                    recipient = recipient,
                    sent = false,
                    error = error.message ?: "Unknown error"
                )
            }
        }
        return SosSendResult(outcomes = outcomes, location = location)
    }

    /**
     * One fresh high-accuracy fix, or null: no fix in time, no location
     * permission, no Play services, or the provider failed. Never a
     * cached or stale fix — a wrong location is worse than none.
     */
    private suspend fun currentLocation(): SosLocation? {
        return try {
            withTimeoutOrNull(LOCATION_TIMEOUT_MILLIS) {
                suspendCancellableCoroutine { continuation ->
                    val tokenSource = CancellationTokenSource()
                    continuation.invokeOnCancellation { tokenSource.cancel() }
                    val client = LocationServices.getFusedLocationProviderClient(appContext)
                    client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, tokenSource.token)
                        .addOnSuccessListener { location ->
                            if (continuation.isActive) {
                                val fix = location?.let { SosLocation(it.latitude, it.longitude) }
                                continuation.resume(fix)
                            }
                        }
                        .addOnFailureListener {
                            if (continuation.isActive) continuation.resume(null)
                        }
                }
            }
        } catch (error: Exception) {
            null
        }
    }

    private fun smsManager(): SmsManager {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            appContext.getSystemService(SmsManager::class.java) ?: defaultSmsManager()
        } else {
            defaultSmsManager()
        }
    }

    @Suppress("DEPRECATION")
    private fun defaultSmsManager(): SmsManager = SmsManager.getDefault()

    companion object {
        /** How long to wait for a fresh location fix before sending without one. */
        const val LOCATION_TIMEOUT_MILLIS = 10_000L
    }
}
