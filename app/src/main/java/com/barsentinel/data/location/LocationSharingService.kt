package com.barsentinel.data.location

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.barsentinel.BarSentinelApp
import com.barsentinel.MainActivity
import com.barsentinel.R
import com.barsentinel.data.buddy.LocationMirrorWriter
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
 */
class LocationSharingService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var store: LocationSharingStore
    private lateinit var writer: LocationMirrorWriter
    private var fusedClient: FusedLocationProviderClient? = null
    private var callback: LocationCallback? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        store = LocationSharingStore(applicationContext)
        writer = LocationMirrorWriter(applicationContext)
        createChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID, notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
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
                val fix = LiveLocationFix(
                    latitude = location.latitude,
                    longitude = location.longitude,
                    timestampEpochMillis = System.currentTimeMillis(),
                    accuracyMeters = if (location.hasAccuracy()) {
                        location.accuracy.toDouble()
                    } else null
                )
                scope.launch { publishForSharingEnvelopes(fix) }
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

    private suspend fun publishForSharingEnvelopes(fix: LiveLocationFix?) {
        val ids = store.sharingEnvelopeIds()
        if (ids.isEmpty()) {
            stopSelf()
            return
        }
        val container = (application as? BarSentinelApp)?.container
        var anyLiveSharing = false
        for (envelopeId in ids) {
            val envelope = container?.let {
                runCatching {
                    it.envelopeDao.getAllVersions(envelopeId).first().firstOrNull()
                }.getOrNull()
            }
            // Without Room proof the envelope is LIVE, do not publish.
            if (envelope == null || envelope.status != EnvelopeLifecycle.LIVE) {
                if (envelope != null &&
                    envelope.status != EnvelopeLifecycle.ESCALATING
                ) {
                    store.remove(envelopeId)
                    runCatching { writer.clear(envelopeId) }
                }
                continue
            }
            anyLiveSharing = true
            val uid = store.advocateUid(envelopeId) ?: envelope.ownerId
            if (fix != null) {
                writer.publishFix(envelopeId, fix, uid, envelope.status, envelope.graceMinutes)
            } else {
                writer.publish(envelopeId, uid, envelope.status, envelope.graceMinutes)
            }
        }
        if (!anyLiveSharing && store.sharingEnvelopeIds().isEmpty()) stopSelf()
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

    /** True when the service start was accepted. Call from foreground. */
    fun start(context: Context): Boolean {
        val store = LocationSharingStore(context.applicationContext)
        if (store.sharingEnvelopeIds().isEmpty()) return false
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
                context.getString(R.string.location_sharing_service_failed)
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
}
