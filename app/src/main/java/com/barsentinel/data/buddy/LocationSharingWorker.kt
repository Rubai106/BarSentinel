package com.barsentinel.data.buddy

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.barsentinel.data.local.LocationSharingStore
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.envelope.EnvelopeLifecycle
import com.barsentinel.domain.location.LocationSharing
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Live-location refresher (feature-list #9). Runs every 15 minutes
 * while the phone is online and, for every envelope whose sharing
 * switch is on, writes one fresh fix to the mirror — latest fix only,
 * no trail. An envelope that is no longer LIVE has its switch turned
 * off and its mirror cleared, so sharing can never outlive the live
 * session it belonged to.
 *
 * No foreground service in this pass, and no continuous background
 * tracking: the worker only ever acts on envelopes the advocate
 * explicitly switched sharing on for, and only while they are LIVE.
 * Nothing is read or sent for any other envelope.
 *
 * The worker gets the [AppContainer] from the [WorkerFactory] the app
 * installs — never from a static holder — so it reads the same Room
 * database the screens use. The coordinator wires it into
 * [BuddyWorkerFactory] and schedules it; see the wiring snippet in
 * the item report.
 */
class LocationSharingWorker(
    appContext: Context,
    params: WorkerParameters,
    private val container: AppContainer
) : CoroutineWorker(appContext, params) {

    private val sharingStore = LocationSharingStore(appContext)
    private val mirrorWriter = LocationMirrorWriter(appContext)

    override suspend fun doWork(): Result {
        sharingStore.sharingEnvelopeIds().forEach { envelopeId ->
            val latest = runCatching {
                container.envelopeDao.getAllVersions(envelopeId).first().firstOrNull()
            }.getOrNull()
            if (latest == null) {
                // Envelope gone locally: switch off and clear, do not keep refreshing.
                sharingStore.setSharing(envelopeId, false)
                runCatching { mirrorWriter.clear(envelopeId) }
                return@forEach
            }
            if (latest.status == EnvelopeLifecycle.LIVE && sharingStore.isSharingOn(envelopeId)) {
                runCatching { mirrorWriter.publish(envelopeId) }
            } else {
                // No longer live, or switched off since the last run:
                // stop sharing for this envelope and clear the mirror.
                sharingStore.setSharing(envelopeId, false)
                runCatching { mirrorWriter.clear(envelopeId) }
            }
        }
        return Result.success()
    }

    companion object {
        const val UNIQUE_WORK_NAME = "location-sharing"
    }
}

/** Schedules the unique periodic live-location work: every 15 minutes, online only. */
object LocationSharingScheduler {
    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<LocationSharingWorker>(
            LocationSharing.REFRESH_INTERVAL_MINUTES.toLong(), TimeUnit.MINUTES
        )
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            LocationSharingWorker.UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }
}
