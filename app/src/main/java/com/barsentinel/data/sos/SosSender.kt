package com.barsentinel.data.sos

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.telephony.SmsManager
import com.barsentinel.data.local.OutboxDao
import com.barsentinel.data.local.OutboxMessageEntity
import com.barsentinel.domain.sos.SmsOutbox
import com.barsentinel.domain.sos.SosLocation
import com.barsentinel.domain.sos.SosRecipient
import com.barsentinel.domain.sos.buildSosMessage
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import kotlin.coroutines.resume

/** The outcome for one recipient: sent, queued for later, or why not. Reported honestly to the screen. */
data class SosSendOutcome(
    val recipient: SosRecipient,
    val sent: Boolean,
    /** True when the text is sitting in the outbox, waiting for signal: queued is never shown as sent. */
    val queued: Boolean = false,
    val error: String? = null
)

/** Everything one SOS send produced: per-recipient outcomes plus the location used. */
data class SosSendResult(
    val outcomes: List<SosSendOutcome>,
    val location: SosLocation?
) {
    val attemptedCount: Int get() = outcomes.size
    val sentCount: Int get() = outcomes.count { outcome -> outcome.sent }
    val failedCount: Int get() = outcomes.count { outcome -> !outcome.sent && !outcome.queued }
    val queuedCount: Int get() = outcomes.count { outcome -> outcome.queued }
}

/**
 * Sends a real SOS: one SMS per recipient from this phone, with a fresh
 * location fix when one can be had in time. Plain class taking a
 * [Context] — the ViewModel factory builds it from the application
 * context, so AppContainer is untouched.
 *
 * Offline SMS queue (audit gap #10): when there is no connectivity, or
 * a send throws, the text goes into the Room outbox instead of being
 * silently dropped — one row per recipient, state QUEUED — and
 * [SmsRetryWorker] sends it when connectivity returns. A queued text
 * is reported as queued, never as sent. Successful sends are recorded
 * as SENT rows, so the SOS screen and the timeline can show the real
 * per-recipient state.
 *
 * The outbox is only used when an [OutboxDao] and an [envelopeId] are
 * supplied (the coordinator wires both in). Without them the sender
 * behaves exactly as before: direct sends, failures reported as failed.
 *
 * Honest limits, stated here and on screen, not hidden: SMS delivery
 * is not guaranteed (the radio reports "sent", never "received"), a
 * missing fix is reported as "location unavailable" rather than a
 * stale fix, and a per-recipient failure never stops the other sends.
 * The caller (the ViewModel) decides what to record from [SosSendResult].
 */
class SosSender(
    context: Context,
    private val outboxDao: OutboxDao? = null
) {

    private val appContext = context.applicationContext

    /**
     * Gets a fresh fix, sends the SOS text to every recipient, and
     * reports the real per-recipient outcome. Location is best effort:
     * null or failure inside [LOCATION_TIMEOUT_MILLIS] means the texts
     * still go out with "location unavailable".
     *
     * When [envelopeId] is supplied and the outbox is wired in, a
     * recipient with no connectivity gets a QUEUED row instead of a
     * failed send, and a send that throws is queued the same way.
     */
    suspend fun sendSos(
        advocateName: String,
        category: String,
        recipients: List<SosRecipient>,
        envelopeId: String? = null
    ): SosSendResult {
        val now = System.currentTimeMillis()
        val location = currentLocation()
        val message = buildSosMessage(advocateName, category, now, location)
        val smsManager = smsManager()
        val online = isOnline()
        val outcomes = recipients.map { recipient ->
            if (outboxDao != null && envelopeId != null && !online) {
                enqueue(recipient, envelopeId, message, now, attempted = false)
                SosSendOutcome(recipient, sent = false, queued = true)
            } else {
                runCatching {
                    val parts = smsManager.divideMessage(message)
                    smsManager.sendMultipartTextMessage(
                        recipient.phoneNormalized,
                        null,
                        parts,
                        null,
                        null
                    )
                    if (outboxDao != null && envelopeId != null) {
                        recordSent(recipient, envelopeId, message, now)
                    }
                    SosSendOutcome(recipient, sent = true)
                }.getOrElse { error ->
                    if (outboxDao != null && envelopeId != null) {
                        enqueue(recipient, envelopeId, message, now, attempted = true)
                        SosSendOutcome(
                            recipient = recipient,
                            sent = false,
                            queued = true,
                            error = error.message ?: "Unknown error"
                        )
                    } else {
                        SosSendOutcome(
                            recipient = recipient,
                            sent = false,
                            error = error.message ?: "Unknown error"
                        )
                    }
                }
            }
        }
        if (outcomes.any { it.queued }) {
            SmsRetryScheduler.enqueueNow(appContext)
        }
        return SosSendResult(outcomes = outcomes, location = location)
    }

    /**
     * Whether this phone currently has connectivity, per
     * ConnectivityManager. This is the trigger for queueing: with no
     * connection an SMS send would fail, so the text waits in the
     * outbox instead. (SMS itself travels over the cellular radio, not
     * the internet — connectivity here is the available proxy for
     * "signal", not a claim that SMS needs the internet.)
     */
    private fun isOnline(): Boolean {
        val manager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE)
            as? ConnectivityManager ?: return false
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** One QUEUED outbox row for a text that could not go out now. */
    private suspend fun enqueue(
        recipient: SosRecipient,
        envelopeId: String,
        message: String,
        now: Long,
        attempted: Boolean
    ) {
        val dao = outboxDao ?: return
        var queued = SmsOutbox.enqueue(
            id = UUID.randomUUID().toString(),
            envelopeId = envelopeId,
            recipientPhone = recipient.phoneNormalized,
            body = message,
            nowEpochMillis = now
        )
        // A send that was attempted and threw counts as one attempt,
        // with the retry pushed out by the backoff; a text queued
        // without any attempt stays at zero attempts, due immediately.
        if (attempted) {
            queued = SmsOutbox.recordAttempt(queued, sent = false, nowEpochMillis = now)
        }
        dao.insert(
            OutboxMessageEntity(
                id = queued.id,
                envelopeId = queued.envelopeId,
                kind = SmsOutbox.KIND_SOS_SMS,
                recipientPhone = queued.recipientPhone,
                body = queued.body,
                channelAttempts = queued.attempts,
                state = queued.state,
                nextRetryAtEpochMillis = queued.nextRetryAtEpochMillis
            )
        )
    }

    /** One SENT outbox row, so the screen can show the text really went out. */
    private suspend fun recordSent(
        recipient: SosRecipient,
        envelopeId: String,
        message: String,
        now: Long
    ) {
        val dao = outboxDao ?: return
        dao.insert(
            OutboxMessageEntity(
                id = UUID.randomUUID().toString(),
                envelopeId = envelopeId,
                kind = SmsOutbox.KIND_SOS_SMS,
                recipientPhone = recipient.phoneNormalized,
                body = message,
                channelAttempts = 0,
                state = SmsOutbox.STATE_SENT,
                nextRetryAtEpochMillis = null
            )
        )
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
