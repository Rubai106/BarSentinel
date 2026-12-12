package com.barsentinel.data.sos

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.telephony.SmsManager
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

/**
 * Sends one SMS and waits for the radio's per-part sent result.
 * "Sent" means every part reported [Activity.RESULT_OK] through its
 * sentIntent — never merely "SmsManager did not throw", and never
 * gated on internet (SMS needs cellular only).
 */
/** SENT = radio confirmed; FAILED = radio/app said no; TIMED_OUT = unknown, may still deliver. */
enum class SmsDispatchResult { SENT, FAILED, TIMED_OUT }

object SmsDispatcher {

    const val RESULT_TIMEOUT_MILLIS = 45_000L

    suspend fun sendAndAwaitResult(
        context: Context,
        phone: String,
        body: String
    ): SmsDispatchResult {
        val appContext = context.applicationContext
        val smsManager = smsManager(appContext)
        val parts = try {
            smsManager.divideMessage(body)
        } catch (_: Exception) {
            return SmsDispatchResult.FAILED
        }
        if (parts.isEmpty()) return SmsDispatchResult.FAILED
        val action = "com.barsentinel.SMS_SENT." + UUID.randomUUID().toString()
        val remaining = AtomicInteger(parts.size)
        val anyError = java.util.concurrent.atomic.AtomicBoolean(false)
        return withTimeoutOrNull(RESULT_TIMEOUT_MILLIS) {
            suspendCancellableCoroutine { continuation ->
                val receiver = object : BroadcastReceiver() {
                    override fun onReceive(receiverContext: Context, intent: Intent) {
                        if (resultCode != Activity.RESULT_OK) anyError.set(true)
                        if (remaining.decrementAndGet() <= 0) {
                            runCatching { appContext.unregisterReceiver(this) }
                            if (continuation.isActive) {
                                continuation.resume(
                                    if (anyError.get()) SmsDispatchResult.FAILED
                                    else SmsDispatchResult.SENT
                                )
                            }
                        }
                    }
                }
                val filter = IntentFilter(action)
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        appContext.registerReceiver(
                            receiver, filter, Context.RECEIVER_NOT_EXPORTED
                        )
                    } else {
                        @Suppress("UnspecifiedRegisterReceiverFlag")
                        appContext.registerReceiver(receiver, filter)
                    }
                } catch (_: Exception) {
                    if (continuation.isActive) continuation.resume(SmsDispatchResult.FAILED)
                    return@suspendCancellableCoroutine
                }
                continuation.invokeOnCancellation {
                    runCatching { appContext.unregisterReceiver(receiver) }
                }
                val sentIntents = ArrayList<PendingIntent>(parts.size)
                for (index in parts.indices) {
                    val intent = Intent(action).setPackage(appContext.packageName)
                    sentIntents += PendingIntent.getBroadcast(
                        appContext,
                        index,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                    )
                }
                try {
                    smsManager.sendMultipartTextMessage(
                        phone, null, parts, sentIntents, null
                    )
                } catch (_: Exception) {
                    runCatching { appContext.unregisterReceiver(receiver) }
                    if (continuation.isActive) continuation.resume(SmsDispatchResult.FAILED)
                }
            }
        } ?: SmsDispatchResult.TIMED_OUT
    }

    private fun smsManager(context: Context): SmsManager {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(SmsManager::class.java) ?: defaultSmsManager()
        } else {
            defaultSmsManager()
        }
    }

    @Suppress("DEPRECATION")
    private fun defaultSmsManager(): SmsManager = SmsManager.getDefault()
}
