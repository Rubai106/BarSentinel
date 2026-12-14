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
        var retry = false
        // Sharing ids plus pending-clear ids: a switch-off whose mirror
        // clear never landed must keep being retried by this sweep, or
        // the coordinates stay on the mirror indefinitely.
        val ids = sharingStore.sharingEnvelopeIds() +
            sharingStore.pendingClearEnvelopeIds()
        for (envelopeId in ids) {
            val envelope = runCatching {
                container.envelopeDao.getAllVersions(envelopeId).first().firstOrNull()
            }.getOrNull()
            if (envelope?.isPractice == true) {
                // Practice plans never share location and have no
                // mirror: drop any switch, publish nothing.
                sharingStore.remove(envelopeId)
                continue
            }
            val mirror = runCatching {
                container.buddyRepository.observeMirror(envelopeId).first()
            }.getOrNull()
            // A stale sosAt on a non-escalating mirror must not block a
            // clear; only a live escalation owns the mirror location.
            val escalating = envelope?.status == "ESCALATING" ||
                mirror?.status == "ESCALATING"
            if (sharingStore.isPendingClear(envelopeId) &&
                !sharingStore.isSharingOn(envelopeId)
            ) {
                // Pending clear only: never publish. SOS/escalation owns
                // the mirror location now, so the marker is dropped
                // WITHOUT clearing; otherwise clear, and drop the marker
                // only once the clear lands.
                if (escalating) {
                    sharingStore.clearPendingClear(envelopeId)
                } else if (runCatching { mirrorWriter.clear(envelopeId) }
                        .getOrDefault(false)
                ) {
                    sharingStore.clearPendingClear(envelopeId)
                } else {
                    retry = true
                }
                continue
            }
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
                    // Clear first; the switch key goes only on success.
                    // On failure keep a pending-clear marker (switch off,
                    // so nothing republishes) and ask WorkManager to retry.
                    if (runCatching { mirrorWriter.clear(envelopeId) }
                            .getOrDefault(false)
                    ) {
                        sharingStore.remove(envelopeId)
                    } else {
                        sharingStore.markPendingClear(
                            envelopeId,
                            sharingStore.advocateUid(envelopeId) ?: envelope?.ownerId
                        )
                        retry = true
                    }
                }
                LocationSharing.SweepAction.PRESERVE_SOS -> {
                    // Escalating/SOS: stop live sharing without clearing
                    // the mirror location SOS put there.
                    if (escalating) sharingStore.remove(envelopeId)
                }
                LocationSharing.SweepAction.SKIP_NOT_SHARING -> Unit
            }
        }
        if (sharingStore.sharingEnvelopeIds().isEmpty() &&
            sharingStore.pendingClearEnvelopeIds().isEmpty()
        ) {
            LocationSharingScheduler.cancel(applicationContext)
            LocationSharingServiceController.stop(applicationContext)
        }
        return if (retry) Result.retry() else Result.success()
    }

    companion object {
        const val UNIQUE_WORK_NAME = "location-sharing"
    }
}

object LocationSharingScheduler {
    /**
     * Schedule the backstop when something is sharing OR a mirror clear
     * is still pending; cancel only when both are empty.
     */
    fun schedule(context: Context) {
        val store = LocationSharingStore(context.applicationContext)
        if (store.sharingEnvelopeIds().isEmpty() &&
            store.pendingClearEnvelopeIds().isEmpty()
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
