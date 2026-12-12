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
import com.barsentinel.data.buddy.AccountCleanup
import com.barsentinel.data.buddy.BuddyWorkerFactory
import com.barsentinel.data.buddy.LocationSharingScheduler
import com.barsentinel.data.buddy.MissedCheckInScheduler
import com.barsentinel.data.buddy.MissedCheckInWorker
import com.barsentinel.data.location.LocationSharingService
import com.barsentinel.data.sos.SmsRetryScheduler
import com.barsentinel.data.sos.SmsRetryWorkerFactory
import com.barsentinel.data.auth.AuthState
import com.barsentinel.di.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Application entry point. [container] is lazy: WorkManager may ask
 * for [workManagerConfiguration] before [onCreate] finishes, and a
 * lateinit container read there crashed initialisation.
 */
class BarSentinelApp : Application(), Configuration.Provider {

    val container: AppContainer by lazy { AppContainer(applicationContext) }

    override fun onCreate() {
        super.onCreate()
        createChannels()
        MissedCheckInScheduler.schedule(this)
        // Backstop only when something is sharing (scheduler checks).
        LocationSharingScheduler.schedule(this)
        // Drain any queued SOS texts left from a previous run.
        runCatching { SmsRetryScheduler.enqueueNow(this) }
        observeSignOut()
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(AppWorkerFactory(container))
            .build()

    /**
     * On sign-out, stop location sharing locally at once. Mirror/phone
     * clearing must happen BEFORE sign-out (Settings call site, see
     * AccountCleanup) — after sign-out Firestore denies the writes.
     */
    private fun observeSignOut() {
        var wasSignedIn = false
        container.authRepository.let { auth ->
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
            scope.launch {
                auth.authState.collect { state ->
                    when (state) {
                        is AuthState.SignedIn -> wasSignedIn = true
                        AuthState.SignedOut -> {
                            if (wasSignedIn) {
                                wasSignedIn = false
                                AccountCleanup.clearLocalSharing(this@BarSentinelApp)
                            }
                        }
                        AuthState.Loading -> Unit
                    }
                }
            }
        }
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(
                MissedCheckInWorker.CHANNEL_ID,
                getString(R.string.missed_checkin_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = getString(R.string.missed_checkin_channel_description)
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(
                LocationSharingService.CHANNEL_ID,
                getString(R.string.location_sharing_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.location_sharing_channel_description)
            }
        )
    }
}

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
