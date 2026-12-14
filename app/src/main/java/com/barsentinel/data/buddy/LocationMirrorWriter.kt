package com.barsentinel.data.buddy

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.barsentinel.data.auth.awaitTask
import com.barsentinel.domain.location.LiveLocationFix
import com.barsentinel.domain.location.LocationPublishGuard
import com.barsentinel.domain.location.LocationSharing
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Writes the live-location fields of one envelope mirror. Only the
 * latest fix; field-level update, never a status overwrite.
 *
 * Generation guard: [clear] invalidates in-flight publishes so a fix
 * captured before sharing stopped cannot land after the clear.
 * Fallback creation (mirror doc missing) happens ONLY on NOT_FOUND
 * and carries advocateUid + status, so the doc is readable/owned —
 * never an orphan location-only doc.
 */
class LocationMirrorWriter(context: Context) {

    private val appContext = context.applicationContext

    val isConfigured: Boolean
        get() = FirebaseApp.getApps(appContext).isNotEmpty()

    private fun db(): FirebaseFirestore = FirebaseFirestore.getInstance()

    /**
     * Defence in depth: a practice plan's location never leaves the
     * phone, whoever calls publish. The envelope row is read straight
     * from the Room database file (this writer has no DAO); a lookup
     * that cannot prove the plan is real fails closed.
     */
    private fun isPracticeEnvelope(envelopeId: String): Boolean {
        val dbFile = appContext.getDatabasePath("barsentinel.db")
        if (!dbFile.exists()) return true
        return runCatching {
            SQLiteDatabase.openDatabase(
                dbFile.path, null, SQLiteDatabase.OPEN_READONLY
            ).use { sqlite ->
                sqlite.rawQuery(
                    "SELECT isPractice FROM envelopes WHERE id = ? " +
                        "ORDER BY version DESC LIMIT 1",
                    arrayOf(envelopeId)
                ).use { cursor ->
                    // No row: not a plan this phone knows — fail closed.
                    if (!cursor.moveToFirst()) true else cursor.getInt(0) != 0
                }
            }
        }.getOrDefault(true)
    }

    private suspend fun write(block: suspend () -> Unit): Boolean {
        return try {
            var done = false
            withTimeoutOrNull(WRITE_TIMEOUT_MILLIS) {
                block()
                done = true
            }
            done
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            false
        }
    }

    /** Fresh fix + publish. False = no fix / not configured / write failed. */
    suspend fun publish(
        envelopeId: String,
        advocateUid: String? = null,
        status: String = "LIVE",
        graceMinutes: Int? = null
    ): Boolean {
        if (!isConfigured) return false
        if (isPracticeEnvelope(envelopeId)) return false
        val generation = guard.capture(envelopeId)
        val fix = currentFix() ?: return false
        return publishFix(envelopeId, fix, advocateUid, status, graceMinutes, generation)
    }

    /** Publish a fix obtained by the foreground service. */
    suspend fun publishFix(
        envelopeId: String,
        fix: LiveLocationFix,
        advocateUid: String? = null,
        status: String = "LIVE",
        graceMinutes: Int? = null,
        generation: Long = guard.capture(envelopeId)
    ): Boolean {
        if (!isConfigured) return false
        if (isPracticeEnvelope(envelopeId)) return false
        if (!guard.isCurrent(envelopeId, generation)) return false
        val payload = LocationSharing.publishPayload(fix).toMutableMap()
        if (fix.accuracyMeters == null) {
            payload[LocationSharing.FIELD_LOCATION_ACCURACY] = FieldValue.delete()
        }
        var notFound = false
        val updated = write {
            try {
                db().collection("envelopeMirrors").document(envelopeId)
                    .update(payload).awaitTask()
            } catch (e: FirebaseFirestoreException) {
                if (e.code == FirebaseFirestoreException.Code.NOT_FOUND) {
                    notFound = true
                } else throw e
            }
        }
        if (updated && !notFound) return true
        if (!notFound) return false
        // Only NOT_FOUND may create, and only with owner + status.
        val uid = advocateUid?.takeIf { it.isNotBlank() } ?: return false
        if (!guard.isCurrent(envelopeId, generation)) return false
        val createPayload = payload.toMutableMap()
        createPayload["envelopeId"] = envelopeId
        createPayload["advocateUid"] = uid
        createPayload["status"] = status
        graceMinutes?.let { createPayload["graceMinutes"] = it }
        return write {
            db().collection("envelopeMirrors").document(envelopeId)
                .set(createPayload, SetOptions.merge()).awaitTask()
        }
    }

    /**
     * Stops sharing: deletes coordinates/accuracy/fix-time, sharingOn
     * false. A missing mirror doc is already clear (true).
     */
    suspend fun clear(envelopeId: String): Boolean {
        guard.invalidate(envelopeId)
        if (!isConfigured) return false
        return write {
            val payload = LocationSharing.clearPayload(System.currentTimeMillis())
                .toMutableMap()
            payload[LocationSharing.FIELD_LAT] = FieldValue.delete()
            payload[LocationSharing.FIELD_LNG] = FieldValue.delete()
            payload[LocationSharing.FIELD_LOCATION_UPDATED_AT] = FieldValue.delete()
            payload[LocationSharing.FIELD_LOCATION_ACCURACY] = FieldValue.delete()
            try {
                db().collection("envelopeMirrors").document(envelopeId)
                    .update(payload).awaitTask()
            } catch (e: FirebaseFirestoreException) {
                if (e.code != FirebaseFirestoreException.Code.NOT_FOUND) throw e
            }
        }
    }

    /** One fresh fix (fine or approximate), never cached/stale. */
    suspend fun currentFix(): LiveLocationFix? {
        return try {
            withTimeoutOrNull(LOCATION_TIMEOUT_MILLIS) {
                suspendCancellableCoroutine { continuation ->
                    val tokenSource = CancellationTokenSource()
                    continuation.invokeOnCancellation { tokenSource.cancel() }
                    val client = LocationServices.getFusedLocationProviderClient(appContext)
                    client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, tokenSource.token)
                        .addOnSuccessListener { location ->
                            if (continuation.isActive) {
                                val fix = location?.let {
                                    LiveLocationFix(
                                        latitude = it.latitude,
                                        longitude = it.longitude,
                                        // The fix's own time, not receipt time:
                                        // a stale fix must look stale.
                                        timestampEpochMillis = it.time.takeIf { t -> t > 0 }
                                            ?: System.currentTimeMillis(),
                                        accuracyMeters = if (it.hasAccuracy()) {
                                            it.accuracy.toDouble()
                                        } else null
                                    )
                                }
                                continuation.resume(fix)
                            }
                        }
                        .addOnFailureListener {
                            if (continuation.isActive) continuation.resume(null)
                        }
                }
            }
        } catch (error: Exception) {
            null
        }
    }

    companion object {
        const val LOCATION_TIMEOUT_MILLIS = 10_000L
        const val WRITE_TIMEOUT_MILLIS = 20_000L

        /** Shared across writer instances in this process. */
        val guard = LocationPublishGuard()
    }
}
