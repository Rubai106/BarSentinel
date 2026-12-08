package com.barsentinel.data.buddy

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import com.barsentinel.MainActivity
import com.barsentinel.R
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.buddy.BuddyListState
import com.barsentinel.domain.buddy.MissedCheckIn
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Missed-check-in detector (spec §11). Runs every 15 minutes while the
 * buddy's phone is online and checks every envelope they watch: when
 * the mirror's next check-in is past due plus the advocate's grace, a
 * local notification fires. It works even when the advocate's phone is
 * dead, as long as the buddy's phone is alive and online.
 *
 * The worker gets the [AppContainer] from the [WorkerFactory] the app
 * installs — never from a static holder — so it reads the same
 * repositories the screens use. No location is read or sent here: the
 * notification carries the area label only.
 */
class MissedCheckInWorker(
    appContext: Context,
    params: WorkerParameters,
    private val container: AppContainer
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val uid = container.authRepository.currentUser()?.uid ?: return Result.success()
        // The list answers Loaded or Unavailable within the load bound
        // (offline completeness): never wait on a listener that stays
        // silent, and never read an empty list as "nothing watched".
        // Unavailable means nothing is known to be missed this cycle;
        // the next 15-minute run rechecks.
        val listState = container.buddyRepository.observeWatching(uid)
            .first { it is BuddyListState.Loaded || it is BuddyListState.Unavailable }
        val proposals = when (listState) {
            is BuddyListState.Loaded -> listState.proposals
            else -> return Result.success()
        }
        val now = System.currentTimeMillis()
        val notificationManager = applicationContext.getSystemService(
            Context.NOTIFICATION_SERVICE
        ) as NotificationManager
        proposals.forEach { proposal ->
            // Bounded by the repository too: offline with nothing
            // cached, the mirror answers "no mirror" within seconds
            // instead of waiting forever.
            val mirror = container.buddyRepository.observeMirror(proposal.envelopeId).first()
                ?: return@forEach
            val envelope = container.envelopeDao.getVersion(proposal.envelopeId, proposal.version)
                ?: return@forEach
            if (MissedCheckIn.isMissed(mirror, now, envelope.graceMinutes)) {
                val intent = Intent(applicationContext, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                }
                val pendingIntent = PendingIntent.getActivity(
                    applicationContext,
                    proposal.envelopeId.hashCode(),
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle("Check-in missed")
                    .setContentText(
                        "Check-in missed for ${proposal.areaLabel} — open the app to see the status"
                    )
                    .setContentIntent(pendingIntent)
                    .setAutoCancel(true)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .build()
                notificationManager.notify(proposal.envelopeId.hashCode(), notification)
            }
        }
        return Result.success()
    }

    companion object {
        const val CHANNEL_ID = "missed-check-in"
        const val UNIQUE_WORK_NAME = "missed-check-in"
    }
}

/** Schedules the unique periodic missed-check-in work: every 15 minutes, online only. */
object MissedCheckInScheduler {
    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<MissedCheckInWorker>(15, TimeUnit.MINUTES)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            MissedCheckInWorker.UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }
}

/** Builds the buddy-side workers with the app container; every other worker falls through to null. */
class BuddyWorkerFactory(
    private val container: AppContainer
) : WorkerFactory() {
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters
    ): ListenableWorker? {
        return if (workerClassName == MissedCheckInWorker::class.java.name) {
            MissedCheckInWorker(appContext, workerParameters, container)
        } else if (workerClassName == LocationSharingWorker::class.java.name) {
            LocationSharingWorker(appContext, workerParameters, container)
        } else {
            null
        }
    }
}
