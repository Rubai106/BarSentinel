package com.barsentinel.data.buddy

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.barsentinel.R
import com.barsentinel.data.local.TimelineWriter
import com.barsentinel.data.location.wrapStoredLocale
import com.barsentinel.data.sos.SmsDispatchResult
import com.barsentinel.data.sos.SmsDispatcher
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.sos.SosHomeRules
import com.barsentinel.domain.sos.SosRecipient
import com.barsentinel.domain.timeline.TimelineChain
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first

/**
 * Watch-me deadline worker (Fix Pass A, C5): when a check-in timer
 * ends without the advocate checking in or ending it, this phone
 * texts the circle that the check-in was missed. Before this, a
 * missed deadline alerted nobody unless a buddy happened to watch
 * the mirror in the app.
 *
 * Honest limits, matching the Watch-me copy exactly: the text goes
 * out only if this phone is on, has signal and still has SMS
 * permission at the deadline; it is sent once per exact end time
 * (a check-in extension reschedules, the old firing waits). The
 * outcome is written to the envelope timeline either way.
 */
class WatchDeadlineWorker(
    appContext: Context,
    params: WorkerParameters,
    private val container: AppContainer
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val envelopeId = inputData.getString(KEY_ENVELOPE_ID)
            ?: return Result.success()
        val scheduledEnd = inputData.getLong(KEY_END_MILLIS, 0L)
        if (scheduledEnd <= 0L) return Result.success()
        val envelope = runCatching {
            container.envelopeDao.getAllVersions(envelopeId).first().firstOrNull()
        }.getOrNull()
        val prefs = applicationContext.getSharedPreferences(
            PREFS_NAME, Context.MODE_PRIVATE
        )
        val lastAlerted = prefs.getLong(KEY_ALERTED_PREFIX + envelopeId, 0L)
            .takeIf { it > 0L }
        val now = System.currentTimeMillis()
        return when (
            SosHomeRules.watchDeadlineAction(
                status = envelope?.status,
                expectedEndEpochMillis = envelope?.expectedEndEpochMillis,
                scheduledEndEpochMillis = scheduledEnd,
                lastAlertedEndEpochMillis = lastAlerted,
                nowEpochMillis = now
            )
        ) {
            SosHomeRules.WatchDeadlineAction.DONE,
            SosHomeRules.WatchDeadlineAction.ALREADY_ALERTED -> Result.success()
            SosHomeRules.WatchDeadlineAction.WAIT -> {
                // End moved (check-in) or clock skew: re-arm for the
                // envelope's current end if it is still ahead.
                val currentEnd = envelope?.expectedEndEpochMillis
                if (currentEnd != null && currentEnd > now) {
                    WatchDeadlineScheduler.schedule(
                        applicationContext, envelopeId, currentEnd
                    )
                }
                Result.success()
            }
            SosHomeRules.WatchDeadlineAction.ALERT_CIRCLE -> {
                if (envelope == null) return Result.success()
                alertCircle(envelopeId, envelope.ownerId, scheduledEnd, prefs)
            }
        }
    }

    private suspend fun alertCircle(
        envelopeId: String,
        ownerId: String,
        endEpochMillis: Long,
        prefs: android.content.SharedPreferences
    ): Result {
        if (!hasSmsPermission()) {
            // Cannot text without permission; retrying will not grant
            // it. Record the miss honestly and stop — the Watch-me
            // copy states SMS permission is required for this text.
            recordOutcome(envelopeId, "missed check-in: SMS permission off, no text sent")
            prefs.edit()
                .putLong(KEY_ALERTED_PREFIX + envelopeId, endEpochMillis)
                .apply()
            return Result.success()
        }
        val contacts = runCatching {
            container.contactDao.getAllForOwnerList(ownerId)
        }.getOrDefault(emptyList())
        val ownPhone = runCatching {
            container.userDao.getById(ownerId)?.phone?.takeIf { it.isNotBlank() }
                ?: container.settingsStore.ownPhone(ownerId).takeIf { it.isNotBlank() }
        }.getOrNull()
        val recipients = SosHomeRules.validRecipients(
            contacts.map { SosRecipient(it.name, it.phone) }, ownPhone
        )
        if (recipients.isEmpty()) {
            recordOutcome(envelopeId, "missed check-in: no valid circle number, no text sent")
            prefs.edit()
                .putLong(KEY_ALERTED_PREFIX + envelopeId, endEpochMillis)
                .apply()
            return Result.success()
        }
        val localized = wrapStoredLocale(applicationContext)
        val advocateName = runCatching {
            container.userDao.getById(ownerId)?.displayName
                ?.takeIf { it.isNotBlank() }
        }.getOrNull() ?: localized.getString(R.string.watch_missed_default_name)
        val endLabel = SimpleDateFormat("HH:mm", Locale.getDefault())
            .format(Date(endEpochMillis))
        val body = localized.getString(
            R.string.watch_missed_sms_body, advocateName, endLabel
        )
        val sent = coroutineScope {
            recipients.map { recipient ->
                async {
                    SmsDispatcher.sendAndAwaitResult(
                        applicationContext, recipient.phoneNormalized, body
                    ) == SmsDispatchResult.SENT
                }
            }.awaitAll().count { it }
        }
        recordOutcome(
            envelopeId,
            "missed check-in: text sent to $sent of ${recipients.size} circle numbers"
        )
        if (sent == 0) {
            // Signal/radio failure: let WorkManager retry with
            // backoff instead of marking this deadline alerted.
            return Result.retry()
        }
        prefs.edit()
            .putLong(KEY_ALERTED_PREFIX + envelopeId, endEpochMillis)
            .apply()
        return Result.success()
    }

    private suspend fun recordOutcome(envelopeId: String, detail: String) {
        runCatching {
            val event = TimelineWriter(container.timelineDao).recordEvent(
                envelopeId = envelopeId,
                eventType = EVENT_MISSED_CHECK_IN,
                canonicalPayload = TimelineChain.statusPayload("LIVE", detail)
            )
            container.chainHeadAnchor.put(
                event.envelopeId, event.sequence, event.eventHash
            )
        }
    }

    private fun hasSmsPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            applicationContext, Manifest.permission.SEND_SMS
        ) == PackageManager.PERMISSION_GRANTED

    companion object {
        const val KEY_ENVELOPE_ID = "envelope_id"
        const val KEY_END_MILLIS = "end_millis"
        const val PREFS_NAME = "barsentinel_watch_deadline"
        const val KEY_ALERTED_PREFIX = "alerted:"
        const val EVENT_MISSED_CHECK_IN = "MISSED_CHECK_IN"
        const val TAG = "watch-deadline"
        fun uniqueWorkName(envelopeId: String) = "watch-deadline:$envelopeId"
    }
}

/** Schedules/cancels the one deadline firing per Watch-me envelope. */
object WatchDeadlineScheduler {

    fun schedule(context: Context, envelopeId: String, endEpochMillis: Long) {
        val delayMillis = (endEpochMillis - System.currentTimeMillis())
            .coerceAtLeast(0L)
        val request = OneTimeWorkRequestBuilder<WatchDeadlineWorker>()
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .setInputData(
                workDataOf(
                    WatchDeadlineWorker.KEY_ENVELOPE_ID to envelopeId,
                    WatchDeadlineWorker.KEY_END_MILLIS to endEpochMillis
                )
            )
            .addTag(WatchDeadlineWorker.TAG)
            .build()
        runCatching {
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(
                    WatchDeadlineWorker.uniqueWorkName(envelopeId),
                    ExistingWorkPolicy.REPLACE,
                    request
                )
        }
    }

    fun cancel(context: Context, envelopeId: String) {
        runCatching {
            WorkManager.getInstance(context.applicationContext)
                .cancelUniqueWork(WatchDeadlineWorker.uniqueWorkName(envelopeId))
        }
    }

    /** Account deletion: no deadline text may fire afterwards. */
    fun cancelAll(context: Context) {
        runCatching {
            WorkManager.getInstance(context.applicationContext)
                .cancelAllWorkByTag(WatchDeadlineWorker.TAG)
        }
    }
}
