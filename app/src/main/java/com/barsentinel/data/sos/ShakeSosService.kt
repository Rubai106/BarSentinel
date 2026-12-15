package com.barsentinel.data.sos

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.barsentinel.MainActivity
import com.barsentinel.R
import com.barsentinel.data.location.wrapStoredLocale
import com.barsentinel.widget.SosWidgetProvider
import java.util.ArrayDeque
import kotlin.math.sqrt

/**
 * Shake-to-SOS settings, in the same SharedPreferences file as
 * SettingsStore ("barsentinel_settings") so the coordinator's
 * Settings UI and this service read one place:
 *
 * - "shake_sos_enabled" (Boolean, default false): opt-in only. The
 *   service refuses to run while this is false.
 * - "shake_sensitivity" (Float, default [DEFAULT_SENSITIVITY]):
 *   shake threshold in m/s² above gravity. Lower = easier to
 *   trigger. Coerced to [MIN_SENSITIVITY]..[MAX_SENSITIVITY].
 *
 * The Settings UI should call [ShakeSosController.setEnabled] rather
 * than writing the preference directly, so the service and the
 * stored choice can never disagree.
 */
object ShakeSosSettings {
    const val PREFS_NAME = "barsentinel_settings"
    const val KEY_ENABLED = "shake_sos_enabled"
    const val KEY_SENSITIVITY = "shake_sensitivity"

    const val DEFAULT_SENSITIVITY = 12f
    const val MIN_SENSITIVITY = 6f
    const val MAX_SENSITIVITY = 25f

    fun isEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENABLED, false)

    fun sensitivity(context: Context): Float =
        prefs(context)
            .getFloat(KEY_SENSITIVITY, DEFAULT_SENSITIVITY)
            .coerceIn(MIN_SENSITIVITY, MAX_SENSITIVITY)

    fun setSensitivity(context: Context, value: Float) {
        prefs(context).edit()
            .putFloat(
                KEY_SENSITIVITY,
                value.coerceIn(MIN_SENSITIVITY, MAX_SENSITIVITY)
            )
            .apply()
    }

    internal fun setEnabledFlag(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}

/** Starts/stops [ShakeSosService] and keeps the opt-in flag honest. */
object ShakeSosController {

    /**
     * Turns shake-to-SOS on or off. Returns true only when the
     * requested state actually took effect: if the foreground
     * service cannot start (background-start rules, permission
     * revoked), the flag is put back to false and false is returned
     * so the UI never claims shake is on when it is not.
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
            ShakeSosSettings.setEnabledFlag(this, false)
            stopSelf()
            return
        } catch (error: IllegalStateException) {
            ShakeSosSettings.setEnabledFlag(this, false)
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
            stopSelf()
            return
        }
        sensorManager?.registerListener(
            this, sensor, SensorManager.SENSOR_DELAY_GAME
        )
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {
        if (intent?.action == ACTION_STOP) {
            ShakeSosSettings.setEnabledFlag(this, false)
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
