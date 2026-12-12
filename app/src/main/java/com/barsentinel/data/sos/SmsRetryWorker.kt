package com.barsentinel.data.sos

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import com.barsentinel.data.local.OutboxMessageEntity
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.sos.QueuedSms
import com.barsentinel.domain.sos.SmsOutbox
import java.util.concurrent.TimeUnit

/**
 * SMS outbox drain. No internet constraint — SMS needs cellular only.
 * Each row is claimed atomically before dispatch and marked SENT only
 * on the radio's RESULT_OK. After draining, the next drain is always
 * scheduled for the earliest remaining retry time.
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
            for (queued in due) {
                val claimNow = System.currentTimeMillis()
                val claimed = container.outboxDao.claim(
                    queued.id, claimNow, claimNow + SmsOutbox.CLAIM_LEASE_MILLIS
                )
                if (claimed == 0) continue // another drain owns it
                val sent = SmsDispatcher.sendAndAwaitResult(
                    applicationContext, queued.recipientPhone, queued.body
                )
                val updated = SmsOutbox.recordAttempt(
                    queued, sent = sent, nowEpochMillis = System.currentTimeMillis()
                )
                container.outboxDao.updateRetry(
                    id = updated.id,
                    state = updated.state,
                    attempts = updated.attempts,
                    nextRetryAtEpochMillis = updated.nextRetryAtEpochMillis
                )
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

    companion object {
        const val UNIQUE_WORK_NAME = "sms-retry"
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
 * APPEND_OR_REPLACE with initial delay to the earliest retry — a
 * drain queued for later never blocks an earlier one, and vice versa.
 * No network constraint.
 */
object SmsRetryScheduler {
    fun enqueueNow(context: Context) {
        enqueueAt(context, System.currentTimeMillis())
    }

    fun enqueueAt(context: Context, earliestRetryAtEpochMillis: Long) {
        val delayMillis = (earliestRetryAtEpochMillis - System.currentTimeMillis())
            .coerceAtLeast(0L)
        val request = OneTimeWorkRequestBuilder<SmsRetryWorker>()
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            SmsRetryWorker.UNIQUE_WORK_NAME,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request
        )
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
