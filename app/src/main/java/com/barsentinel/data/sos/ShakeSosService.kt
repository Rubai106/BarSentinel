package com.barsentinel.data.sos

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.barsentinel.MainActivity
import com.barsentinel.R
import com.barsentinel.data.location.wrapStoredLocale
import com.barsentinel.widget.SosWidgetProvider
import java.util.ArrayDeque
import kotlin.math.sqrt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Shake-to-SOS settings, in the same SharedPreferences file as
 * SettingsStore ("barsentinel_settings"), PER ACCOUNT: keys are
 * "shake_sos_enabled:<uid>" / "shake_sensitivity:<uid>", resolved
 * through SettingsStore's bound uid ("bound_uid"), so a second
 * account on this phone never inherits the first account's shake
 * choice and sign-out/delete can clear exactly one account's keys.
 * The legacy global keys migrate to the first bound uid that reads
 * them, then are removed. With nobody bound, shake reads as off
 * and writes are dropped.
 *
 * The Settings UI should call [ShakeSosController.setEnabled] rather
 * than writing the preference directly, so the service and the
 * stored choice can never disagree.
 */
object ShakeSosSettings {
    const val PREFS_NAME = "barsentinel_settings"
    const val KEY_ENABLED = "shake_sos_enabled"
    const val KEY_SENSITIVITY = "shake_sensitivity"
    private const val KEY_BOUND_UID = "bound_uid"

    const val DEFAULT_SENSITIVITY = 12f
    const val MIN_SENSITIVITY = 6f
    const val MAX_SENSITIVITY = 25f

    /** The signed-in/bound account these settings belong to, if any. */
    fun boundUid(context: Context): String? =
        prefs(context).getString(KEY_BOUND_UID, null)?.takeIf { it.isNotBlank() }

    fun isEnabled(context: Context): Boolean {
        val uid = boundUid(context) ?: return false
        migrateLegacy(context, uid)
        return prefs(context).getBoolean("$KEY_ENABLED:$uid", false)
    }

    /** True when [uid] has ever configured shake (pill shows its state). */
    fun isConfigured(context: Context, uid: String?): Boolean {
        if (uid.isNullOrBlank()) return false
        migrateLegacy(context, uid)
        return prefs(context).contains("$KEY_ENABLED:$uid")
    }

    fun sensitivity(context: Context): Float {
        val uid = boundUid(context) ?: return DEFAULT_SENSITIVITY
        migrateLegacy(context, uid)
        return prefs(context)
            .getFloat("$KEY_SENSITIVITY:$uid", DEFAULT_SENSITIVITY)
            .coerceIn(MIN_SENSITIVITY, MAX_SENSITIVITY)
    }

    fun setSensitivity(context: Context, value: Float) {
        val uid = boundUid(context) ?: return
        prefs(context).edit()
            .putFloat(
                "$KEY_SENSITIVITY:$uid",
                value.coerceIn(MIN_SENSITIVITY, MAX_SENSITIVITY)
            )
            .apply()
    }

    internal fun setEnabledFlag(context: Context, enabled: Boolean) {
        val uid = boundUid(context) ?: return
        prefs(context).edit().putBoolean("$KEY_ENABLED:$uid", enabled).apply()
    }

    /** Sign-out/delete: drop [uid]'s shake keys (other accounts stay). */
    fun clearFor(context: Context, uid: String?) {
        val editor = prefs(context).edit()
        if (!uid.isNullOrBlank()) {
            editor.remove("$KEY_ENABLED:$uid").remove("$KEY_SENSITIVITY:$uid")
        }
        // Legacy globals belong to whoever was bound; never let the
        // next account adopt them after a sign-out/delete.
        editor.remove(KEY_ENABLED).remove(KEY_SENSITIVITY)
        editor.apply()
    }

    private fun migrateLegacy(context: Context, uid: String) {
        val prefs = prefs(context)
        if (!prefs.contains(KEY_ENABLED) && !prefs.contains(KEY_SENSITIVITY)) return
        val editor = prefs.edit()
        if (prefs.contains(KEY_ENABLED) && !prefs.contains("$KEY_ENABLED:$uid")) {
            editor.putBoolean("$KEY_ENABLED:$uid", prefs.getBoolean(KEY_ENABLED, false))
        }
        if (prefs.contains(KEY_SENSITIVITY) &&
            !prefs.contains("$KEY_SENSITIVITY:$uid")
        ) {
            editor.putFloat(
                "$KEY_SENSITIVITY:$uid",
                prefs.getFloat(KEY_SENSITIVITY, DEFAULT_SENSITIVITY)
            )
        }
        editor.remove(KEY_ENABLED).remove(KEY_SENSITIVITY).apply()
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}

/** Starts/stops [ShakeSosService] and keeps the opt-in flag honest. */
object ShakeSosController {

    /**
     * REAL service state, observed by Home's pill: true only while
     * the service is actually listening. The stored flag alone must
     * never be shown as "shake on" after a reboot/kill stopped the
     * service.
     */
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    internal fun setRunning(value: Boolean) {
        _running.value = value
    }

    /** True on API 33+ when the alert notification cannot be shown yet. */
    fun needsNotificationPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED

    /**
     * Asks for POST_NOTIFICATIONS from the toggle path. The You
     * toggle passes its Activity context through [setEnabled], which
     * calls this; a UI with its own permission launcher may call it
     * directly instead. Without the grant the service still listens,
     * but neither its persistent notification nor the shake alert
     * can be shown — so the request belongs in the toggle, not later.
     */
    fun requestNotificationPermission(context: Context) {
        if (!needsNotificationPermission(context)) return
        val activity = context as? Activity ?: return
        runCatching {
            ActivityCompat.requestPermissions(
                activity,
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                REQUEST_POST_NOTIFICATIONS
            )
        }
    }

    /**
     * Turns shake-to-SOS on or off for the bound account. Returns
     * true only when the requested state actually took effect: if
     * the foreground service cannot start (background-start rules,
     * permission revoked), the flag is put back to false and false
     * is returned so the UI never claims shake is on when it is not.
     * Turning on also requests POST_NOTIFICATIONS (see above).
     */
    fun setEnabled(context: Context, enabled: Boolean): Boolean {
        val appContext = context.applicationContext
        if (!enabled) {
            ShakeSosSettings.setEnabledFlag(appContext, false)
            appContext.stopService(
                Intent(appContext, ShakeSosService::class.java)
            )
            return true
        }
        if (ShakeSosSettings.boundUid(appContext) == null) return false
        requestNotificationPermission(context)
        ShakeSosSettings.setEnabledFlag(appContext, true)
        return try {
            ContextCompat.startForegroundService(
                appContext,
                Intent(appContext, ShakeSosService::class.java)
            )
            true
        } catch (error: IllegalStateException) {
            ShakeSosSettings.setEnabledFlag(appContext, false)
            false
        } catch (error: SecurityException) {
            ShakeSosSettings.setEnabledFlag(appContext, false)
            false
        }
    }

    /**
     * Reconciles flag vs service after reboot, process death or a
     * background kill: if the bound account has shake on but the
     * service is not running, try to restart it. A background-start
     * denial keeps the flag (the next foreground reconcile retries)
     * instead of silently turning the advocate's choice off; Home's
     * pill reads [running], so it never claims shake is on meanwhile.
     * With nobody bound (signed out) the service is stopped.
     */
    fun reconcile(context: Context) {
        val appContext = context.applicationContext
        if (ShakeSosSettings.boundUid(appContext) == null ||
            !ShakeSosSettings.isEnabled(appContext)
        ) {
            if (_running.value) {
                appContext.stopService(
                    Intent(appContext, ShakeSosService::class.java)
                )
            }
            return
        }
        if (_running.value) return
        runCatching {
            ContextCompat.startForegroundService(
                appContext,
                Intent(appContext, ShakeSosService::class.java)
            )
        }
    }

    /**
     * Sign-out/delete hook (AccountCleanup): stop the service and
     * clear [uid]'s shake keys so the next account starts clean and
     * no shake alert can open SOS for a signed-out account.
     */
    fun stopAndClear(context: Context, uid: String?) {
        val appContext = context.applicationContext
        runCatching {
            appContext.stopService(
                Intent(appContext, ShakeSosService::class.java)
            )
        }
        setRunning(false)
        ShakeSosSettings.clearFor(appContext, uid)
    }

    private const val REQUEST_POST_NOTIFICATIONS = 4107
}

/**
 * Boot restart: if the bound account left shake on, try to restart
 * listening after reboot. Android may deny a foreground-service
 * start from boot for this type; the flag is kept either way and
 * [ShakeSosController.reconcile] retries on the next app open, with
 * Home's pill showing the real (not-running) state until then.
 */
class ShakeSosBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED) {
            ShakeSosController.reconcile(context)
        }
    }
}

/**
 * Opt-in shake-to-SOS foreground service (Direction A). While the
 * advocate has it switched on, a persistent notification says so
 * and offers Stop. A firm shake (several acceleration peaks above
 * the sensitivity threshold inside a short window) posts a
 * full-screen-intent notification that opens the app on the SOS
 * screen via the same "open_sos" extra as the widget.
 *
 * The shake itself sends nothing: the device-auth gate and the
 * cancel window in the app still decide whether an SOS fires.
 * Android 14+ only grants full-screen intents automatically to
 * calling/alarm apps; without that grant the alert arrives as a
 * heads-up notification the advocate taps — the copy says "open
 * BarSentinel to confirm", which is true either way.
 */
class ShakeSosService : Service(), SensorEventListener {

    private var sensorManager: SensorManager? = null
    private var accelerometer: Sensor? = null

    /** Timestamps of recent above-threshold peaks. */
    private val peakTimes = ArrayDeque<Long>() // java.util, oldest first
    private var wasAboveThreshold = false
    private var lastAlertAtMillis = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    /** Notification strings in the stored in-app language (API 26-32 too). */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(wrapStoredLocale(newBase))
    }

    override fun onCreate() {
        super.onCreate()
        createChannels()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID, buildNotification(),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, buildNotification())
            }
        } catch (error: SecurityException) {
            // Keep the advocate's flag: reconcile retries from the
            // foreground. Running stays false, so no UI claims on.
            ShakeSosController.setRunning(false)
            stopSelf()
            return
        } catch (error: IllegalStateException) {
            ShakeSosController.setRunning(false)
            stopSelf()
            return
        }
        sensorManager =
            getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        accelerometer =
            sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val sensor = accelerometer
        if (sensorManager == null || sensor == null) {
            // No accelerometer: shake can never fire, so do not keep
            // a notification up claiming it can.
            ShakeSosSettings.setEnabledFlag(this, false)
            ShakeSosController.setRunning(false)
            stopSelf()
            return
        }
        sensorManager?.registerListener(
            this, sensor, SensorManager.SENSOR_DELAY_GAME
        )
        ShakeSosController.setRunning(true)
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {
        if (intent?.action == ACTION_STOP) {
            ShakeSosSettings.setEnabledFlag(this, false)
            ShakeSosController.setRunning(false)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!ShakeSosSettings.isEnabled(this)) {
            // Opted out (or restarted after opt-out): never run.
            stopSelf()
            return START_NOT_STICKY
        }
        // Sticky so a system kill while opted in restarts listening;
        // the enabled check above keeps an opted-out phone stopped.
        return START_STICKY
    }

    override fun onDestroy() {
        ShakeSosController.setRunning(false)
        sensorManager?.unregisterListener(this)
        sensorManager = null
        accelerometer = null
        super.onDestroy()
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || event.sensor.type != Sensor.TYPE_ACCELEROMETER) {
            return
        }
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]
        val magnitude = sqrt(x * x + y * y + z * z)
        val aboveGravity = magnitude - SensorManager.GRAVITY_EARTH
        val threshold = ShakeSosSettings.sensitivity(this)
        val above = aboveGravity > threshold
        if (above && !wasAboveThreshold) {
            val now = System.currentTimeMillis()
            peakTimes.addLast(now)
            while (peakTimes.isNotEmpty() &&
                now - (peakTimes.peekFirst() ?: now) > SHAKE_WINDOW_MILLIS
            ) {
                peakTimes.removeFirst()
            }
            if (peakTimes.size >= PEAKS_REQUIRED &&
                now - lastAlertAtMillis > ALERT_COOLDOWN_MILLIS
            ) {
                lastAlertAtMillis = now
                peakTimes.clear()
                postShakeAlert()
            }
        }
        wasAboveThreshold = above
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun openSosPendingIntent(requestCode: Int): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra(SosWidgetProvider.EXTRA_OPEN_SOS, true)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            this, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildNotification(): Notification {
        val stopIntent = Intent(this, ShakeSosService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this, REQUEST_STOP, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.shake_sos_notification_title))
            .setContentText(getString(R.string.shake_sos_notification_text))
            .setContentIntent(openSosPendingIntent(REQUEST_OPEN))
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(
                0, getString(R.string.shake_sos_stop), stopPendingIntent
            )
            .build()
    }

    private fun postShakeAlert() {
        val openPendingIntent = openSosPendingIntent(REQUEST_ALERT_OPEN)
        val notification =
            NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(getString(R.string.shake_sos_alert_title))
                .setContentText(getString(R.string.shake_sos_alert_text))
                .setContentIntent(openPendingIntent)
                .setFullScreenIntent(openPendingIntent, true)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .addAction(
                    0, getString(R.string.shake_sos_open), openPendingIntent
                )
                .build()
        val manager =
            getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        manager?.notify(ALERT_NOTIFICATION_ID, notification)
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager =
            getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.shake_sos_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description =
                    getString(R.string.shake_sos_channel_description)
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(
                ALERT_CHANNEL_ID,
                getString(R.string.shake_sos_alert_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            )
        )
    }

    companion object {
        const val ACTION_STOP = "com.barsentinel.action.STOP_SHAKE_SOS"

        private const val CHANNEL_ID = "shake_sos"
        private const val ALERT_CHANNEL_ID = "shake_sos_alert"
        private const val NOTIFICATION_ID = 4102
        private const val ALERT_NOTIFICATION_ID = 4103
        private const val REQUEST_OPEN = 4104
        private const val REQUEST_STOP = 4105
        private const val REQUEST_ALERT_OPEN = 4106

        /** Peaks above threshold needed inside the window: a shake, not a bump. */
        private const val PEAKS_REQUIRED = 3
        private const val SHAKE_WINDOW_MILLIS = 1_200L
        private const val ALERT_COOLDOWN_MILLIS = 5_000L
    }
}
