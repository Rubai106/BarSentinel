package com.barsentinel.data.sos

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import com.barsentinel.data.local.OutboxMessageEntity
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.envelope.EnvelopeLifecycle
import com.barsentinel.domain.sos.QueuedSms
import com.barsentinel.domain.sos.SmsOutbox
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first

/**
 * SMS outbox drain. No internet constraint — SMS needs cellular only.
 * Each row is claimed atomically before dispatch and marked SENT only
 * on the radio's RESULT_OK. After draining, the next drain is always
 * scheduled for the earliest remaining retry time.
 *
 * Two honesty guards: without SEND_SMS permission nothing is claimed
 * or dispatched and no attempt is burned (rows defer intact); and a
 * row whose envelope has closed/expired since queueing is cancelled,
 * never dispatched after the advocate marked safe.
 */
class SmsRetryWorker(
    appContext: Context,
    params: WorkerParameters,
    private val container: AppContainer
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val now = System.currentTimeMillis()
            val pending = container.outboxDao.getPending()
                .filter { it.kind == SmsOutbox.KIND_SOS_SMS }
                .map { it.toQueuedSms() }
            val due = SmsOutbox.dueForRetry(pending, now)
            if (!hasSmsPermission()) {
                // Permission off: defer due rows without claiming or
                // burning attempts, then let the finally-block
                // schedule the re-check.
                for (queued in due) {
                    val deferred = SmsOutbox.deferForPermission(queued, now)
                    container.outboxDao.updateRetry(
                        id = deferred.id,
                        state = deferred.state,
                        attempts = deferred.attempts,
                        nextRetryAtEpochMillis = deferred.nextRetryAtEpochMillis
                    )
                }
                return Result.success()
            }
            // Concurrent per row: one recipient's 45s sentIntent wait
            // must not block the retries to everyone else.
            coroutineScope {
                due.map { queued ->
                    async {
                        if (envelopeClosed(queued.envelopeId)) {
                            val cancelled = SmsOutbox.cancelQueued(
                                queued.copy(state = SmsOutbox.STATE_QUEUED)
                            )
                            container.outboxDao.updateRetry(
                                id = cancelled.id,
                                state = cancelled.state,
                                attempts = cancelled.attempts,
                                nextRetryAtEpochMillis = null
                            )
                            return@async
                        }
                        val claimNow = System.currentTimeMillis()
                        val claimed = container.outboxDao.claim(
                            queued.id, claimNow, claimNow + SmsOutbox.CLAIM_LEASE_MILLIS
                        )
                        if (claimed == 0) return@async // another drain owns it
                        // Permission can be revoked between the check
                        // above and dispatch: re-check before sending,
                        // and hand the row back unburned if it is gone.
                        if (!hasSmsPermission()) {
                            val deferred = SmsOutbox.deferForPermission(
                                queued, System.currentTimeMillis()
                            )
                            container.outboxDao.updateRetry(
                                id = deferred.id,
                                state = deferred.state,
                                attempts = deferred.attempts,
                                nextRetryAtEpochMillis =
                                    deferred.nextRetryAtEpochMillis
                            )
                            return@async
                        }
                        val dispatch = SmsDispatcher.sendAndAwaitResult(
                            applicationContext, queued.recipientPhone, queued.body
                        )
                        val updated = when (dispatch) {
                            SmsDispatchResult.SENT -> SmsOutbox.recordAttempt(
                                queued, sent = true, nowEpochMillis = System.currentTimeMillis()
                            )
                            SmsDispatchResult.TIMED_OUT -> SmsOutbox.recordTimeout(
                                queued,
                                nowEpochMillis = System.currentTimeMillis(),
                                leaseExpiresAtEpochMillis =
                                    claimNow + SmsOutbox.CLAIM_LEASE_MILLIS
                            )
                            SmsDispatchResult.FAILED -> SmsOutbox.recordAttempt(
                                queued, sent = false, nowEpochMillis = System.currentTimeMillis()
                            )
                        }
                        container.outboxDao.updateRetry(
                            id = updated.id,
                            state = updated.state,
                            attempts = updated.attempts,
                            nextRetryAtEpochMillis = updated.nextRetryAtEpochMillis
                        )
                    }
                }.awaitAll()
            }
            Result.success()
        } catch (error: Exception) {
            Result.retry()
        } finally {
            // Always schedule the next drain at the earliest retry time.
            runCatching {
                val earliest = container.outboxDao.earliestPendingRetryAt()
                if (earliest != null) {
                    SmsRetryScheduler.enqueueAt(applicationContext, earliest)
                }
            }
        }
    }

    private fun hasSmsPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            applicationContext, Manifest.permission.SEND_SMS
        ) == PackageManager.PERMISSION_GRANTED

    /**
     * True when the envelope is terminal (closed/expired): its queued
     * SOS texts must not go out after the fact. A missing envelope
     * row reads as closed — there is no live SOS to text about.
     */
    private suspend fun envelopeClosed(envelopeId: String): Boolean {
        val envelope = runCatching {
            container.envelopeDao.getAllVersions(envelopeId).first().firstOrNull()
        }.getOrNull() ?: return true
        return EnvelopeLifecycle.isTerminal(envelope.status)
    }

    companion object {
        const val UNIQUE_WORK_NAME = "sms-retry"
        const val SCHEDULED_WORK_NAME = "sms-retry-scheduled"
    }
}

private fun OutboxMessageEntity.toQueuedSms(): QueuedSms = QueuedSms(
    id = id,
    envelopeId = envelopeId,
    recipientPhone = recipientPhone,
    body = body,
    attempts = channelAttempts,
    state = state,
    nextRetryAtEpochMillis = nextRetryAtEpochMillis
)

/**
 * Two chains, so a future-delayed drain can never block a fresh one:
 * immediate drains APPEND_OR_REPLACE on [SmsRetryWorker.UNIQUE_WORK_NAME]
 * (appending behind a running drain is fine — it runs right after),
 * while the delayed next-retry drain REPLACE-s on its own chain.
 * The old single APPEND_OR_REPLACE chain put an immediate drain
 * behind a delayed one, so a fresh SOS text could wait an hour.
 * No network constraint.
 */
object SmsRetryScheduler {
    fun enqueueNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<SmsRetryWorker>().build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            SmsRetryWorker.UNIQUE_WORK_NAME,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request
        )
    }

    fun enqueueAt(context: Context, earliestRetryAtEpochMillis: Long) {
        val delayMillis = (earliestRetryAtEpochMillis - System.currentTimeMillis())
            .coerceAtLeast(0L)
        if (delayMillis == 0L) {
            enqueueNow(context)
            return
        }
        val request = OneTimeWorkRequestBuilder<SmsRetryWorker>()
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            SmsRetryWorker.SCHEDULED_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    /** Cancels both chains (account deletion). */
    fun cancelAll(context: Context) {
        val manager = runCatching {
            WorkManager.getInstance(context.applicationContext)
        }.getOrNull() ?: return
        runCatching { manager.cancelUniqueWork(SmsRetryWorker.UNIQUE_WORK_NAME) }
        runCatching { manager.cancelUniqueWork(SmsRetryWorker.SCHEDULED_WORK_NAME) }
    }
}

class SmsRetryWorkerFactory(
    private val container: AppContainer
) : WorkerFactory() {
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters
    ): ListenableWorker? {
        return if (workerClassName == SmsRetryWorker::class.java.name) {
            SmsRetryWorker(appContext, workerParameters, container)
        } else {
            null
        }
    }
}
