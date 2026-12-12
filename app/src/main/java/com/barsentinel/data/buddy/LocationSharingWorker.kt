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
import com.barsentinel.data.location.LocationSharingServiceController
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.location.LocationSharing
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Backstop sweep only — the foreground service is the live refresher.
 * Sweeps ONLY ids still switched on, never clears an escalating/SOS
 * mirror, removes the switch key when sharing ends, and cancels the
 * periodic work when nothing is sharing.
 */
class LocationSharingWorker(
    appContext: Context,
    params: WorkerParameters,
    private val container: AppContainer
) : CoroutineWorker(appContext, params) {

    private val sharingStore = LocationSharingStore(appContext)
    private val mirrorWriter = LocationMirrorWriter(appContext)

    override suspend fun doWork(): Result {
        for (envelopeId in sharingStore.sharingEnvelopeIds()) {
            val envelope = runCatching {
                container.envelopeDao.getAllVersions(envelopeId).first().firstOrNull()
            }.getOrNull()
            val mirror = runCatching {
                container.buddyRepository.observeMirror(envelopeId).first()
            }.getOrNull()
            when (
                LocationSharing.sweepAction(
                    sharingOn = sharingStore.isSharingOn(envelopeId),
                    envelopeStatus = envelope?.status,
                    mirrorStatus = mirror?.status,
                    mirrorSosAtEpochMillis = mirror?.sosAtEpochMillis
                )
            ) {
                LocationSharing.SweepAction.PUBLISH -> {
                    val uid = sharingStore.advocateUid(envelopeId) ?: envelope?.ownerId
                    runCatching {
                        mirrorWriter.publish(
                            envelopeId, uid, envelope?.status ?: "LIVE",
                            envelope?.graceMinutes
                        )
                    }
                }
                LocationSharing.SweepAction.CLEAR_AND_REMOVE -> {
                    sharingStore.remove(envelopeId)
                    runCatching { mirrorWriter.clear(envelopeId) }
                }
                LocationSharing.SweepAction.PRESERVE_SOS,
                LocationSharing.SweepAction.SKIP_NOT_SHARING -> Unit
            }
        }
        if (sharingStore.sharingEnvelopeIds().isEmpty()) {
            LocationSharingScheduler.cancel(applicationContext)
            LocationSharingServiceController.stop(applicationContext)
        }
        return Result.success()
    }

    companion object {
        const val UNIQUE_WORK_NAME = "location-sharing"
    }
}

object LocationSharingScheduler {
    /** Schedule backstop only when something is actually sharing. */
    fun schedule(context: Context) {
        if (LocationSharingStore(context.applicationContext)
                .sharingEnvelopeIds().isEmpty()
        ) {
            cancel(context)
            return
        }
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

    fun cancel(context: Context) {
        runCatching {
            WorkManager.getInstance(context.applicationContext)
                .cancelUniqueWork(LocationSharingWorker.UNIQUE_WORK_NAME)
        }
    }
}
