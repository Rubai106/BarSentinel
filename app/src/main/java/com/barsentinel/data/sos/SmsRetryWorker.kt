package com.barsentinel.data.sos

import android.content.Context
import android.os.Build
import android.telephony.SmsManager
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import com.barsentinel.data.local.OutboxMessageEntity
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.sos.QueuedSms
import com.barsentinel.domain.sos.SmsOutbox

/**
 * Offline SMS queue drain (audit gap #10). Runs when connectivity
 * returns and sends every QUEUED SOS text, oldest first. Each attempt
 * is counted; after [SmsOutbox.MAX_ATTEMPTS] attempts a row is marked
 * FAILED and never retried again.
 *
 * Queued is never shown as sent: a row only becomes SENT after
 * SmsManager accepted it, and the screen reads state through
 * [SmsOutbox.isShownAsSent].
 *
 * The worker gets the [AppContainer] from the [WorkerFactory] the app
 * installs — never from a static holder — so it reads the same
 * outbox the SOS screen uses.
 */
class SmsRetryWorker(
    appContext: Context,
    params: WorkerParameters,
    private val container: AppContainer
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val pending = container.outboxDao.getPending()
                .filter { row -> row.kind == SmsOutbox.KIND_SOS_SMS }
                .map { row -> row.toQueuedSms() }
            val due = SmsOutbox.dueForRetry(pending, System.currentTimeMillis())
            val smsManager = smsManager()
            for (queued in due) {
                val sent = runCatching {
                    val parts = smsManager.divideMessage(queued.body)
                    smsManager.sendMultipartTextMessage(
                        queued.recipientPhone,
                        null,
                        parts,
                        null,
                        null
                    )
                    true
                }.getOrElse { false }
                val updated = SmsOutbox.recordAttempt(
                    queued,
                    sent = sent,
                    nowEpochMillis = System.currentTimeMillis()
                )
                container.outboxDao.updateRetry(
                    id = updated.id,
                    state = updated.state,
                    attempts = updated.attempts,
                    nextRetryAtEpochMillis = updated.nextRetryAtEpochMillis
                )
                // A failed row that is still QUEUED gets another run
                // once its backoff expires; re-enqueue so the worker
                // wakes again when connectivity is next available.
                if (!sent && updated.state == SmsOutbox.STATE_QUEUED) {
                    SmsRetryScheduler.enqueueNow(applicationContext)
                }
            }
            Result.success()
        } catch (error: Exception) {
            // The drain itself broke (e.g. the database was briefly
            // unavailable): let WorkManager retry the whole drain
            // later. Rows already updated above keep their new state.
            Result.retry()
        }
    }

    private fun smsManager(): SmsManager {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            applicationContext.getSystemService(SmsManager::class.java)
                ?: defaultSmsManager()
        } else {
            defaultSmsManager()
        }
    }

    @Suppress("DEPRECATION")
    private fun defaultSmsManager(): SmsManager = SmsManager.getDefault()

    companion object {
        const val UNIQUE_WORK_NAME = "sms-retry"
    }
}

private fun OutboxMessageEntity.toQueuedSms(): QueuedSms {
    return QueuedSms(
        id = id,
        envelopeId = envelopeId,
        recipientPhone = recipientPhone,
        body = body,
        attempts = channelAttempts,
        state = state,
        nextRetryAtEpochMillis = nextRetryAtEpochMillis
    )
}

/**
 * Schedules a one-time retry drain, constrained to connectivity: the
 * work only runs once the phone is back online, which is exactly when
 * a queued SOS text can go out. KEEP means a drain already waiting
 * covers rows queued since — it drains everything due, not just the
 * row that triggered it.
 */
object SmsRetryScheduler {
    fun enqueueNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<SmsRetryWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            SmsRetryWorker.UNIQUE_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            request
        )
    }
}

/** Builds [SmsRetryWorker] with the app container; every other worker falls through to null. */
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
