package com.barsentinel.data.buddy

import android.content.Context
import com.barsentinel.data.auth.awaitTask
import com.barsentinel.domain.location.LiveLocationFix
import com.barsentinel.domain.location.LocationSharing
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Writes the live-location mirror for one envelope (feature-list #9).
 *
 * Writes directly to envelopeMirrors/{envelopeId} with FirebaseFirestore
 * — it does NOT go through [FirestoreBuddyRepository], which stays the
 * owner of proposals and the status mirror. Only the latest fix is ever
 * written: each publish overwrites the same two fields, so no trail is
 * built in Firestore either.
 *
 * Construction touches nothing Firebase-related: [isConfigured] is
 * false without google-services.json, and every call then fails softly
 * instead of crashing — the same guard as [FirestoreBuddyRepository].
 *
 * The fresh fix follows the SosSender pattern: one high-accuracy fix
 * with a timeout, never a cached or stale one — a wrong location is
 * worse than none. No fix in time means no write, and the previous fix
 * stays until the next refresh.
 */
class LocationMirrorWriter(context: Context) {

    private val appContext = context.applicationContext

    val isConfigured: Boolean
        get() = FirebaseApp.getApps(appContext).isNotEmpty()

    private fun db(): FirebaseFirestore = FirebaseFirestore.getInstance()

    /**
     * Runs one Firestore write with a hard bound. A write Task
     * completes only on the server acknowledgement, so a connection
     * that drops mid-run would otherwise hang the worker forever;
     * the worker only runs while online, but "online" can end between
     * the fix and the write. False on timeout or failure — the caller
     * reports that honestly, and the periodic worker tries again on
     * the next cadence.
     */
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

    /**
     * Gets one fresh fix and writes it as the latest fix, with
     * sharingOn=true. Returns false when Firebase is not set up, when
     * no fresh fix could be had in time, or when the write failed —
     * the caller reports that honestly, and the periodic worker tries
     * again on the next cadence.
     *
     * Field-level update only, never a set: only the four location
     * fields are written, so every other mirror field — status,
     * check-in times, SOS, and the buddy-call fields the coordinator
     * is adding — survives untouched. The fallback set-merge writes
     * the same four fields only, for a mirror document that does not
     * exist yet; it carries no nulls, so it deletes nothing.
     */
    suspend fun publish(envelopeId: String): Boolean {
        if (!isConfigured) return false
        val fix = currentFix() ?: return false
        val payload = LocationSharing.publishPayload(fix)
        if (write {
                db().collection("envelopeMirrors").document(envelopeId)
                    .update(payload)
                    .awaitTask()
            }
        ) return true
        return write {
            db().collection("envelopeMirrors").document(envelopeId)
                .set(payload, SetOptions.merge())
                .awaitTask()
        }
    }

    /**
     * Stops sharing for one envelope: the coordinates are deleted from
     * the mirror (not nulled — a null would linger as a field) and
     * sharingOn goes to false, so the buddy sees nothing afterwards.
     * Returns false when Firebase is not set up or the write failed.
     */
    suspend fun clear(envelopeId: String): Boolean {
        if (!isConfigured) return false
        return write {
            val payload = LocationSharing.clearPayload(System.currentTimeMillis())
                .toMutableMap()
            // A null would write a null field; a delete removes it.
            payload[LocationSharing.FIELD_LAT] = FieldValue.delete()
            payload[LocationSharing.FIELD_LNG] = FieldValue.delete()
            db().collection("envelopeMirrors").document(envelopeId)
                .update(payload)
                .awaitTask()
        }
    }

    /**
     * One fresh high-accuracy fix, or null: no fix in time, no location
     * permission, no Play services, or the provider failed. Never a
     * cached or stale fix.
     */
    private suspend fun currentFix(): LiveLocationFix? {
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
                                        timestampEpochMillis = System.currentTimeMillis()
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
        /** How long to wait for a fresh location fix before giving up. */
        const val LOCATION_TIMEOUT_MILLIS = 10_000L

        /**
         * How long one Firestore write may take. Same bound as the
         * buddy repository's writes: a healthy write answers in a
         * second or two.
         */
        const val WRITE_TIMEOUT_MILLIS = 20_000L
    }
}
