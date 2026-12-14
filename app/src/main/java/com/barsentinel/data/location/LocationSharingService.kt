package com.barsentinel.data.location

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.Manifest
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.barsentinel.BarSentinelApp
import com.barsentinel.MainActivity
import com.barsentinel.R
import com.barsentinel.data.buddy.LocationMirrorWriter
import com.barsentinel.data.buddy.LocationSharingScheduler
import com.barsentinel.data.local.LocationSharingStore
import com.barsentinel.domain.envelope.EnvelopeLifecycle
import com.barsentinel.domain.location.LiveLocationFix
import com.barsentinel.domain.location.LocationSharing
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Visible location-type foreground service: runs ONLY while at least
 * one envelope is LIVE with sharing switched on. Persistent honest
 * notification. Publishes the latest fix about every 15 minutes via
 * [LocationMirrorWriter]; stops itself when nothing is sharing/live.
 *
 * Started from the foreground toggle (Android 14+ FGS rules); a
 * background start that is denied is recorded in
 * [LocationSharingStore] for the UI to show honestly.
 *
 * Lifecycle: an envelope that is missing, closed (or otherwise not
 * LIVE) has its mirror cleared and its switch removed, and the
 * service stops when no LIVE sharing envelope remains. ESCALATING
 * removes the switch and stops the service WITHOUT clearing the
 * mirror — that location is the SOS location. A clear that fails
 * keeps the switch key so the backstop sweep retries it; the service
 * still stops, because its notification must not claim sharing that
 * is no longer happening.
 */
class LocationSharingService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var store: LocationSharingStore
    private lateinit var writer: LocationMirrorWriter
    private var fusedClient: FusedLocationProviderClient? = null
    private var callback: LocationCallback? = null

    override fun onBind(intent: Intent?): IBinder? = null

    /** Notification strings in the stored in-app language (API 26–32 too). */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(wrapStoredLocale(newBase))
    }

    override fun onCreate() {
        super.onCreate()
        store = LocationSharingStore(applicationContext)
        writer = LocationMirrorWriter(applicationContext)
        createChannel()
        val notification = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (error: SecurityException) {
            // Location permission revoked between toggle and start
            // (Android 14+ refuses a location FGS without it). Stop
            // cleanly and surface the failure instead of crashing.
            store.recordServiceStartFailure(
                getString(R.string.location_sharing_service_failed)
            )
            stopSelf()
            return
        } catch (error: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException (API 31+):
            // background start denied. Same honest stop + surface.
            store.recordServiceStartFailure(
                getString(R.string.location_sharing_service_failed)
            )
            stopSelf()
            return
        }
        startUpdates()
        // Immediate fix so toggling on is visible to the buddy at once.
        scope.launch { publishForSharingEnvelopes(null) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        // Permission may have been revoked while the service ran:
        // never keep a "sharing" notification up when nothing can
        // publish. The switch stays on; the UI surfaces the denial
        // and re-granting + resume restarts the service.
        if (!LocationSharingServiceController.hasLocationPermission(this)) {
            store.recordServiceStartFailure(
                getString(R.string.location_sharing_service_failed)
            )
            stopSelf()
            return START_NOT_STICKY
        }
        scope.launch {
            if (store.sharingEnvelopeIds().isEmpty()) stopSelf()
            else publishForSharingEnvelopes(null)
        }
        return START_NOT_STICKY
    }

    private fun startUpdates() {
        val intervalMillis = LocationSharing.REFRESH_INTERVAL_MINUTES * 60_000L
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMillis)
            .setMinUpdateIntervalMillis(intervalMillis)
            .setWaitForAccurateLocation(false)
            .build()
        val locationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val location = result.lastLocation ?: return
                // The fix time is when the position was taken, not
                // when this callback received it — the buddy's
                // "updated N minutes ago" must age from the fix.
                val fix = LiveLocationFix(
                    latitude = location.latitude,
                    longitude = location.longitude,
                    timestampEpochMillis = if (location.time > 0L) {
                        location.time
                    } else {
                        System.currentTimeMillis()
                    },
                    accuracyMeters = if (location.hasAccuracy()) {
                        location.accuracy.toDouble()
                    } else null
                )
                // Capture the publish generation NOW, at fix receipt:
                // a clear that lands while this coroutine waits must
                // invalidate the publish, not be captured after it.
                val generations = store.sharingEnvelopeIds().associateWith { id ->
                    LocationMirrorWriter.guard.capture(id)
                }
                scope.launch { publishForSharingEnvelopes(fix, generations) }
            }
        }
        callback = locationCallback
        fusedClient = LocationServices.getFusedLocationProviderClient(applicationContext)
        try {
            fusedClient?.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
        } catch (_: SecurityException) {
            store.recordServiceStartFailure(
                getString(R.string.location_sharing_service_failed)
            )
            stopSelf()
        }
    }

    private suspend fun publishForSharingEnvelopes(
        fix: LiveLocationFix?,
        generations: Map<String, Long> = emptyMap()
    ) {
        val ids = store.sharingEnvelopeIds()
        if (ids.isEmpty()) {
            stopSelf()
            return
        }
        val container = (application as? BarSentinelApp)?.container
        if (container == null) {
            // Without Room there is no proof any envelope is LIVE:
            // publish nothing, stop, keep the switches for the next
            // app start to retry honestly.
            store.recordServiceStartFailure(
                getString(R.string.location_sharing_service_failed)
            )
            stopSelf()
            return
        }
        var anyLiveSharing = false
        var clearRetryNeeded = false
        for (envelopeId in ids) {
            // Switched off (or pending-clear) while this pass waited:
            // never publish for it again.
            if (!store.isSharingOn(envelopeId)) continue
            val versions = runCatching {
                container.envelopeDao.getAllVersions(envelopeId).first()
            }.getOrNull()
            if (versions == null) {
                // Room read failed: not proof the envelope is gone.
                // Keep the switch, publish nothing this pass; the
                // next fix / sweep retries.
                anyLiveSharing = true
                continue
            }
            val envelope = versions.firstOrNull()
            if (envelope == null) {
                // Missing envelope: clear the mirror, drop the switch
                // only once the clear lands so a failure is retried
                // by the sweep instead of leaking coordinates.
                if (runCatching { writer.clear(envelopeId) }.getOrDefault(false)) {
                    store.remove(envelopeId)
                } else {
                    clearRetryNeeded = true
                }
                continue
            }
            if (envelope.isPractice) {
                // Practice plans never publish location.
                store.remove(envelopeId)
                continue
            }
            val storedUid = store.advocateUid(envelopeId)
            if (storedUid != null && storedUid != envelope.ownerId) {
                // Another account's envelope: drop our switch, never
                // touch their mirror.
                store.remove(envelopeId)
                continue
            }
            when (envelope.status) {
                EnvelopeLifecycle.LIVE -> {
                    anyLiveSharing = true
                    val uid = storedUid ?: envelope.ownerId
                    val generation = generations[envelopeId]
                        ?: LocationMirrorWriter.guard.capture(envelopeId)
                    val published = if (fix != null) {
                        writer.publishFix(
                            envelopeId, fix, uid, envelope.status,
                            envelope.graceMinutes, generation
                        )
                    } else {
                        writer.publish(
                            envelopeId, uid, envelope.status,
                            envelope.graceMinutes
                        )
                    }
                    if (!published &&
                        !LocationSharingServiceController.hasLocationPermission(this)
                    ) {
                        // Permission revoked mid-sharing: surface it
                        // and stop rather than claim sharing.
                        store.recordServiceStartFailure(
                            getString(R.string.location_sharing_service_failed)
                        )
                        stopSelf()
                        return
                    }
                }
                EnvelopeLifecycle.ESCALATING -> {
                    // SOS owns the mirror location now. Stop live
                    // sharing without clearing it.
                    store.remove(envelopeId)
                }
                else -> {
                    // Closed / proposed / draft / expired: clear the
                    // mirror; keep the switch key on failure so the
                    // sweep retries the clear.
                    if (runCatching { writer.clear(envelopeId) }
                            .getOrDefault(false)
                    ) {
                        store.remove(envelopeId)
                    } else {
                        clearRetryNeeded = true
                    }
                }
            }
        }
        if (clearRetryNeeded) {
            // Backstop sweep retries the clear(s) that failed here.
            runCatching { LocationSharingScheduler.schedule(applicationContext) }
        }
        if (!anyLiveSharing) stopSelf()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.location_sharing_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.location_sharing_channel_description)
            }
        )
    }

    private fun buildNotification(): Notification {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.location_sharing_notification_title))
            .setContentText(getString(R.string.location_sharing_notification_text))
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    override fun onDestroy() {
        callback?.let { runCatching { fusedClient?.removeLocationUpdates(it) } }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "location-sharing"
        const val NOTIFICATION_ID = 4201
        const val ACTION_STOP = "com.barsentinel.action.STOP_LOCATION_SHARING"
    }
}

/** Start/stop helpers with honest failure recording. */
object LocationSharingServiceController {

    /** Fine or coarse: approximate sharing is accepted. */
    fun hasLocationPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

    /**
     * True when the service start was accepted. Call from foreground.
     * Permission is rechecked here so no resume/restart path can
     * start a location FGS the system will refuse.
     */
    fun start(context: Context): Boolean {
        val store = LocationSharingStore(context.applicationContext)
        if (store.sharingEnvelopeIds().isEmpty()) return false
        if (!hasLocationPermission(context)) {
            store.recordServiceStartFailure(
                wrapStoredLocale(context.applicationContext)
                    .getString(R.string.location_sharing_service_failed)
            )
            return false
        }
        val intent = Intent(context, LocationSharingService::class.java)
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
            store.recordServiceStartFailure(null)
            true
        } catch (error: Exception) {
            // Android 12+/14+ background FGS denial lands here.
            store.recordServiceStartFailure(
                wrapStoredLocale(context.applicationContext)
                    .getString(R.string.location_sharing_service_failed)
            )
            false
        }
    }

    fun stop(context: Context) {
        runCatching {
            context.stopService(Intent(context, LocationSharingService::class.java))
        }
    }

    /** Stop only when nothing is sharing any more. */
    fun stopIfNothingSharing(context: Context) {
        if (LocationSharingStore(context.applicationContext)
                .sharingEnvelopeIds().isEmpty()
        ) {
            stop(context)
        }
    }

    /**
     * Stop when no envelope OTHER than [envelopeId] is sharing. Used
     * when this envelope's switch key is deliberately kept for a
     * clear-retry: the key must not keep the service (and its
     * "sharing" notification) alive on its own.
     */
    fun stopIfNoOtherSharing(context: Context, envelopeId: String) {
        val others = LocationSharingStore(context.applicationContext)
            .sharingEnvelopeIds() - envelopeId
        if (others.isEmpty()) stop(context)
    }
}
