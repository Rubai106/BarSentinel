package com.barsentinel.data.buddy

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import com.barsentinel.MainActivity
import com.barsentinel.R
import com.barsentinel.data.location.wrapStoredLocale
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.buddy.BuddyListState
import com.barsentinel.domain.buddy.MissedCheckIn
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Missed-check-in detector. Grace comes from Firestore (proposal,
 * then mirror) — never the buddy's local Room, which has no copy of
 * the advocate's envelope. Notifies ONCE per missed episode (one
 * next-due value), with localised strings, only when notification
 * permission is granted.
 */
class MissedCheckInWorker(
    appContext: Context,
    params: WorkerParameters,
    private val container: AppContainer
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val uid = container.authRepository.currentUser()?.uid ?: return Result.success()
        val listState = container.buddyRepository.observeWatching(uid)
            .first { it is BuddyListState.Loaded || it is BuddyListState.Unavailable }
        val proposals = when (listState) {
            is BuddyListState.Loaded -> listState.proposals
            else -> return Result.success()
        }
        val now = System.currentTimeMillis()
        val prefs = applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        // Notification strings in the stored in-app language: a
        // worker context never sees MainActivity's locale wrapping,
        // and per-app locales do not reach it below API 33.
        val localized = wrapStoredLocale(applicationContext)
        for (proposal in proposals) {
            val mirror = container.buddyRepository.observeMirror(proposal.envelopeId).first()
                ?: continue
            if (!MissedCheckIn.isMissed(proposal, mirror, now)) continue
            val episode = MissedCheckIn.episodeKey(proposal.envelopeId, mirror) ?: continue
            if (prefs.getString(KEY_PREFIX + proposal.envelopeId, null) == episode) {
                continue // already notified for this episode
            }
            if (!hasNotificationPermission()) continue
            ensureChannel(localized)
            val intent = Intent(applicationContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            val pendingIntent = PendingIntent.getActivity(
                applicationContext,
                proposal.envelopeId.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(localized, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(
                    localized.getString(R.string.missed_checkin_title)
                )
                .setContentText(
                    localized.getString(
                        R.string.missed_checkin_body, proposal.areaLabel
                    )
                )
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()
            val manager = applicationContext.getSystemService(
                Context.NOTIFICATION_SERVICE
            ) as NotificationManager
            manager.notify(proposal.envelopeId.hashCode(), notification)
            prefs.edit().putString(KEY_PREFIX + proposal.envelopeId, episode).apply()
        }
        return Result.success()
    }

    private fun hasNotificationPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            applicationContext, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun ensureChannel(localized: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = applicationContext.getSystemService(
            Context.NOTIFICATION_SERVICE
        ) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                localized.getString(R.string.missed_checkin_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = localized.getString(
                    R.string.missed_checkin_channel_description
                )
            }
        )
    }

    companion object {
        const val CHANNEL_ID = "missed-check-in"
        const val UNIQUE_WORK_NAME = "missed-check-in"
        const val PREFS_NAME = "barsentinel_missed_checkin"
        const val KEY_PREFIX = "notified:"
    }
}

object MissedCheckInScheduler {
    /**
     * Only ever scheduled while an account is signed in: the worker
     * watches that account's buddy proposals and can do nothing
     * signed out, so sign-out/delete cancel it instead of leaving
     * periodic work running for nobody.
     */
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

    fun cancel(context: Context) {
        runCatching {
            WorkManager.getInstance(context.applicationContext)
                .cancelUniqueWork(MissedCheckInWorker.UNIQUE_WORK_NAME)
        }
    }
}

/** Builds the buddy-side workers with the app container. */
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
        } else if (workerClassName == WatchDeadlineWorker::class.java.name) {
            WatchDeadlineWorker(appContext, workerParameters, container)
        } else {
            null
        }
    }
}
