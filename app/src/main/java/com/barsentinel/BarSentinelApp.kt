package com.barsentinel

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import com.barsentinel.data.buddy.BuddyWorkerFactory
import com.barsentinel.data.buddy.LocationSharingScheduler
import com.barsentinel.data.buddy.MissedCheckInScheduler
import com.barsentinel.data.buddy.MissedCheckInWorker
import com.barsentinel.data.sos.SmsRetryWorkerFactory
import com.barsentinel.di.AppContainer

/**
 * Application entry point. Holds the [AppContainer], the single place where
 * the database and repositories are built (Phase 1 uses explicit construction
 * instead of a DI framework; Hilt arrives with the backend in Phase 3 —
 * see docs/architecture.md).
 *
 * Also owns the missed-check-in notification channel and the WorkManager
 * configuration: the [BuddyWorkerFactory] hands the container to the
 * [MissedCheckInWorker], so the worker reads the same repositories as
 * the screens.
 */
class BarSentinelApp : Application(), Configuration.Provider {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(applicationContext)
        createMissedCheckInChannel()
        MissedCheckInScheduler.schedule(this)
        LocationSharingScheduler.schedule(this)
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(AppWorkerFactory(container))
            .build()

    private fun createMissedCheckInChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                MissedCheckInWorker.CHANNEL_ID,
                "Missed check-ins",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts when an envelope you watch misses a check-in"
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }
}

/**
 * One WorkManager factory for every worker in the app: the buddy
 * workers (missed check-in + live location sharing, via
 * [BuddyWorkerFactory]) and the offline SMS retry worker. Each
 * delegate answers only for the worker class names it owns and
 * returns null otherwise, so an unknown worker is never built.
 */
class AppWorkerFactory(private val container: AppContainer) : WorkerFactory() {
    private val buddy = BuddyWorkerFactory(container)
    private val smsRetry = SmsRetryWorkerFactory(container)

    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters
    ): ListenableWorker? =
        buddy.createWorker(appContext, workerClassName, workerParameters)
            ?: smsRetry.createWorker(appContext, workerClassName, workerParameters)
}
