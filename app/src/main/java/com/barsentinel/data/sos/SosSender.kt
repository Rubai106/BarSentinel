package com.barsentinel.data.sos

import android.content.Context
import com.barsentinel.data.local.OutboxDao
import com.barsentinel.data.local.OutboxMessageEntity
import com.barsentinel.domain.sos.SmsOutbox
import com.barsentinel.domain.sos.SosLocation
import com.barsentinel.domain.sos.SosMessageTemplate
import com.barsentinel.domain.sos.SosRecipient
import com.barsentinel.domain.sos.buildSosMessage
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import kotlin.coroutines.resume

data class SosSendOutcome(
    val recipient: SosRecipient,
    val sent: Boolean,
    val queued: Boolean = false,
    val error: String? = null
)

data class SosSendResult(
    val outcomes: List<SosSendOutcome>,
    val location: SosLocation?
) {
    val attemptedCount: Int get() = outcomes.size
    val sentCount: Int get() = outcomes.count { it.sent }
    val failedCount: Int get() = outcomes.count { !it.sent && !it.queued }
    val queuedCount: Int get() = outcomes.count { it.queued }
}

/**
 * Sends a real SOS. SMS is attempted regardless of internet (cellular
 * only), each recipient claimed in the outbox (SENDING) before
 * dispatch, and SENT only on the radio's RESULT_OK per part
 * ([SmsDispatcher]). Error/timeout queues the row for retry; queued
 * is never shown as sent. GPS wait capped at 5s so the alert is not
 * delayed. Message built from the localised template the UI passes.
 */
class SosSender(
    context: Context,
    private val outboxDao: OutboxDao? = null
) {
    private val appContext = context.applicationContext

    suspend fun sendSos(
        advocateName: String,
        category: String,
        recipients: List<SosRecipient>,
        envelopeId: String? = null,
        template: SosMessageTemplate = SosMessageTemplate.ENGLISH,
        categoryLabel: String = category
    ): SosSendResult {
        val now = System.currentTimeMillis()
        val location = currentLocation()
        val message = buildSosMessage(advocateName, categoryLabel, now, location, template)
        val outcomes = mutableListOf<SosSendOutcome>()
        try {
            for (recipient in recipients) {
                // Per-recipient guard: one failure never stops the rest.
                outcomes += runCatching {
                    sendToRecipient(recipient, envelopeId, message, now)
                }.getOrElse { error ->
                    SosSendOutcome(
                        recipient = recipient,
                        sent = false,
                        queued = false,
                        error = error.message ?: "Unknown error"
                    )
                }
            }
        } finally {
            if (outcomes.any { it.queued }) {
                runCatching { SmsRetryScheduler.enqueueNow(appContext) }
            }
        }
        return SosSendResult(outcomes = outcomes, location = location)
    }

    private suspend fun sendToRecipient(
        recipient: SosRecipient,
        envelopeId: String?,
        message: String,
        batchMillis: Long
    ): SosSendOutcome {
        val dao = outboxDao
        var rowId: String? = null
        if (dao != null && envelopeId != null) {
            rowId = SmsOutbox.batchIdPrefix(batchMillis) + UUID.randomUUID().toString()
            // Claim row before send (SENDING with lease).
            dao.insert(
                OutboxMessageEntity(
                    id = rowId,
                    envelopeId = envelopeId,
                    kind = SmsOutbox.KIND_SOS_SMS,
                    recipientPhone = recipient.phoneNormalized,
                    body = message,
                    channelAttempts = 0,
                    state = SmsOutbox.STATE_SENDING,
                    nextRetryAtEpochMillis = batchMillis + SmsOutbox.CLAIM_LEASE_MILLIS
                )
            )
        }
        val sent = SmsDispatcher.sendAndAwaitResult(
            appContext, recipient.phoneNormalized, message
        )
        if (dao != null && envelopeId != null && rowId != null) {
            if (sent) {
                dao.updateRetry(rowId, SmsOutbox.STATE_SENT, 0, null)
            } else {
                val queued = SmsOutbox.recordAttempt(
                    SmsOutbox.enqueue(rowId, envelopeId, recipient.phoneNormalized, message, batchMillis),
                    sent = false,
                    nowEpochMillis = System.currentTimeMillis()
                )
                dao.updateRetry(
                    rowId, queued.state, queued.attempts, queued.nextRetryAtEpochMillis
                )
                return SosSendOutcome(
                    recipient = recipient,
                    sent = false,
                    queued = queued.state == SmsOutbox.STATE_QUEUED,
                    error = if (queued.state == SmsOutbox.STATE_FAILED) {
                        "SMS could not be sent"
                    } else null
                )
            }
        }
        return SosSendOutcome(recipient = recipient, sent = sent, queued = false)
    }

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
                                val fix = location?.let {
                                    SosLocation(
                                        it.latitude, it.longitude,
                                        if (it.hasAccuracy()) it.accuracy.toDouble() else null
                                    )
                                }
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

    companion object {
        /** Pre-SMS GPS cap: the alert must not wait on a fix. */
        const val LOCATION_TIMEOUT_MILLIS = 5_000L
    }
}
