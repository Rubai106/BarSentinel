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
import com.barsentinel.data.local.LocationSharingStore
import com.barsentinel.data.location.LocationSharingService
import com.barsentinel.data.location.LocationSharingServiceController
import com.barsentinel.data.location.wrapStoredLocale
import com.barsentinel.data.sos.ShakeSosController
import com.barsentinel.data.sos.SmsRetryScheduler
import com.barsentinel.data.sos.SmsRetryWorkerFactory
import com.barsentinel.data.auth.AuthState
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.envelope.EnvelopeLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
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
        // Missed-check-in periodic work is scheduled by
        // observeSignOut only while an account is signed in.
        // Backstop only when something is sharing (scheduler checks).
        LocationSharingScheduler.schedule(this)
        // Drain any queued SOS texts left from a previous run.
        runCatching { SmsRetryScheduler.enqueueNow(this) }
        restartSharingIfNeeded()
        // Shake flag vs service: restart listening if the bound
        // account left it on (reboot/process death), stop if not.
        runCatching { ShakeSosController.reconcile(this) }
        observeSignOut()
    }

    /**
     * Process death / reboot must not silently end live sharing the
     * advocate switched on: if the store still holds a LIVE envelope
     * with sharing on (owned by the signed-in account, location
     * permission still granted), restart the foreground service.
     * A background-start denial is recorded by the controller and
     * surfaced in the UI; the backstop sweep and the envelope
     * screen's resume path retry from the foreground.
     */
    private fun restartSharingIfNeeded() {
        val store = LocationSharingStore(applicationContext)
        val sharingIds = store.sharingEnvelopeIds()
        if (sharingIds.isEmpty()) return
        if (!LocationSharingServiceController.hasLocationPermission(this)) return
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch {
            // currentUser() can be null while Firebase restores the
            // saved session; wait for the first settled auth state.
            val settled = kotlinx.coroutines.withTimeoutOrNull(10_000L) {
                container.authRepository.authState
                    .first { it !is AuthState.Loading }
            }
            val uid = (settled as? AuthState.SignedIn)?.user?.uid
                ?: return@launch
            val anyLiveSharing = sharingIds.any { envelopeId ->
                if (!store.isSharingOn(envelopeId)) return@any false
                val envelope = runCatching {
                    container.envelopeDao.getAllVersions(envelopeId)
                        .first().firstOrNull()
                }.getOrNull()
                envelope != null &&
                    envelope.status == EnvelopeLifecycle.LIVE &&
                    envelope.ownerId == uid
            }
            if (anyLiveSharing) {
                LocationSharingServiceController.start(this@BarSentinelApp)
                LocationSharingScheduler.schedule(this@BarSentinelApp)
            }
        }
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
                        is AuthState.SignedIn -> {
                            wasSignedIn = true
                            MissedCheckInScheduler.schedule(this@BarSentinelApp)
                        }
                        AuthState.SignedOut -> {
                            // No account remains: cancel the periodic
                            // work (also clears any schedule an older
                            // build left running signed out).
                            MissedCheckInScheduler.cancel(this@BarSentinelApp)
                            if (wasSignedIn) {
                                wasSignedIn = false
                                AccountCleanup.clearLocalSharing(this@BarSentinelApp)
                                // Backstop: shake must not open SOS
                                // for a signed-out account. The flag
                                // itself is cleared by AccountCleanup
                                // before sign-out; reconcile here only
                                // stops the service (nobody bound).
                                ShakeSosController.reconcile(this@BarSentinelApp)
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
        // Channel names in the stored in-app language, not the
        // system language (API 26–32 per-app locale gap).
        val localized = wrapStoredLocale(this)
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(
                MissedCheckInWorker.CHANNEL_ID,
                localized.getString(R.string.missed_checkin_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = localized.getString(
                    R.string.missed_checkin_channel_description
                )
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(
                LocationSharingService.CHANNEL_ID,
                localized.getString(R.string.location_sharing_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = localized.getString(
                    R.string.location_sharing_channel_description
                )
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
