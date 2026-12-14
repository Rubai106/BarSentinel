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
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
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
        categoryLabel: String = category,
        locale: Locale = Locale.ENGLISH,
        locationApproximate: Boolean = false
    ): SosSendResult {
        val now = System.currentTimeMillis()
        val location = currentLocation(locationApproximate)
        val message = buildSosMessage(advocateName, categoryLabel, now, location, template, locale)
        // Concurrent per recipient (buddy is first in the list and its
        // outcome stays first): a 45s sentIntent wait for one recipient
        // must not serially delay the texts to everyone else.
        var outcomes: List<SosSendOutcome> = emptyList()
        try {
            outcomes = coroutineScope {
                recipients.map { recipient ->
                    async {
                        runCatching {
                            sendToRecipient(recipient, envelopeId, message, now)
                        }.getOrElse {
                            SosSendOutcome(
                                recipient = recipient,
                                sent = false,
                                queued = false,
                                error = "SMS could not be sent"
                            )
                        }
                    }
                }.awaitAll()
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
            // Claim row before send (SENDING with lease). If the claim
            // insert fails, still attempt the SMS — a bookkeeping
            // failure must never block an SOS dispatch.
            val claimed = runCatching {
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
            }.isSuccess
            if (!claimed) rowId = null
        }
        val dispatch = SmsDispatcher.sendAndAwaitResult(
            appContext, recipient.phoneNormalized, message
        )
        val sent = dispatch == SmsDispatchResult.SENT
        if (dao != null && envelopeId != null && rowId != null) {
            if (sent) {
                // Sent is sent: a bookkeeping failure here must not
                // flip the outcome to failed (retry would duplicate).
                runCatching {
                    dao.updateRetry(rowId, SmsOutbox.STATE_SENT, 0, null)
                }
            } else {
                val base = SmsOutbox.enqueue(
                    rowId, envelopeId, recipient.phoneNormalized, message, batchMillis
                )
                // Timeout = unknown delivery: respect the claim lease
                // instead of requeueing for a near-immediate resend.
                val queued = if (dispatch == SmsDispatchResult.TIMED_OUT) {
                    SmsOutbox.recordTimeout(
                        base,
                        nowEpochMillis = System.currentTimeMillis(),
                        leaseExpiresAtEpochMillis = batchMillis + SmsOutbox.CLAIM_LEASE_MILLIS
                    )
                } else {
                    SmsOutbox.recordAttempt(
                        base, sent = false, nowEpochMillis = System.currentTimeMillis()
                    )
                }
                runCatching {
                    dao.updateRetry(
                        rowId, queued.state, queued.attempts, queued.nextRetryAtEpochMillis
                    )
                }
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

    private suspend fun currentLocation(callerApproximate: Boolean = false): SosLocation? {
        val fineGranted = ContextCompat.checkSelfPermission(
            appContext, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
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
                                    val accuracy = if (it.hasAccuracy()) {
                                        it.accuracy.toDouble()
                                    } else null
                                    SosLocation(
                                        it.latitude, it.longitude, accuracy,
                                        approximate = callerApproximate || !fineGranted ||
                                            (accuracy != null && accuracy >= APPROXIMATE_ACCURACY_METERS)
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

        /** Fixes no better than this are labelled approximate in the SMS. */
        const val APPROXIMATE_ACCURACY_METERS = 500.0
    }
}
