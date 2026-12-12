package com.barsentinel.data.nearby

import android.content.Context
import com.barsentinel.data.auth.awaitTask
import com.barsentinel.data.buddy.LocationMirrorWriter
import com.barsentinel.domain.location.LiveLocationFix
import com.barsentinel.domain.nearby.NearbyAdvocates
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Discoverable-advocate listings over Firestore (`discoverable/{uid}`).
 *
 * Same guard as the buddy repository: construction touches nothing
 * Firebase-related; without google-services.json every call fails
 * with a plain result instead of crashing.
 *
 * Honest degradation: if the Firestore rules for `discoverable` have
 * not been published yet, reads and writes come back PERMISSION_DENIED
 * and are reported as [NearbyError.RULES_NOT_PUBLISHED] so the screen
 * can say exactly that — never a crash, never fake results.
 *
 * Only coarse cell indices are ever written (see [NearbyAdvocates]);
 * the advocate's exact position stays on this phone.
 */
class FirestoreDiscoverableRepository(context: Context) {

    private val appContext = context.applicationContext
    private val locationWriter = LocationMirrorWriter(appContext)

    val isConfigured: Boolean
        get() = FirebaseApp.getApps(appContext).isNotEmpty()

    private fun db(): FirebaseFirestore = FirebaseFirestore.getInstance()

    enum class NearbyError {
        NOT_CONFIGURED,
        RULES_NOT_PUBLISHED,
        TIMED_OUT,
        FAILED
    }

    sealed interface Result<out T> {
        data class Ok<T>(val value: T) : Result<T>
        data class Failed(val error: NearbyError) : Result<Nothing>
    }

    private fun errorOf(e: Exception): NearbyError =
        if (e is FirebaseFirestoreException &&
            e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
        ) {
            NearbyError.RULES_NOT_PUBLISHED
        } else {
            NearbyError.FAILED
        }

    /** One fresh fix (fine or approximate), never cached/stale. */
    suspend fun currentFix(): LiveLocationFix? = locationWriter.currentFix()

    /**
     * Publishes (or refreshes) the advocate's own listing. The whole
     * document is rewritten, so turning "show my number" off removes
     * the phone field rather than leaving it behind.
     */
    suspend fun publish(uid: String, payload: Map<String, Any>): Result<Unit> {
        if (!isConfigured) return Result.Failed(NearbyError.NOT_CONFIGURED)
        return try {
            var done = false
            withTimeoutOrNull(WRITE_TIMEOUT_MILLIS) {
                db().collection(COLLECTION).document(uid).set(payload).awaitTask()
                done = true
            }
            if (done) Result.Ok(Unit) else Result.Failed(NearbyError.TIMED_OUT)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Result.Failed(errorOf(error))
        }
    }

    /** Deletes the advocate's own listing. Already gone counts as done. */
    suspend fun remove(uid: String): Result<Unit> {
        if (!isConfigured) return Result.Failed(NearbyError.NOT_CONFIGURED)
        return try {
            var done = false
            withTimeoutOrNull(WRITE_TIMEOUT_MILLIS) {
                try {
                    db().collection(COLLECTION).document(uid).delete().awaitTask()
                } catch (e: FirebaseFirestoreException) {
                    if (e.code != FirebaseFirestoreException.Code.NOT_FOUND) throw e
                }
                done = true
            }
            if (done) Result.Ok(Unit) else Result.Failed(NearbyError.TIMED_OUT)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Result.Failed(errorOf(error))
        }
    }

    /**
     * All current listings, parsed strictly (malformed documents are
     * dropped, never shown). Bounded so a huge collection cannot hang
     * the screen; distance/staleness filtering happens in the domain.
     */
    suspend fun fetchListings(): Result<List<NearbyAdvocates.Listing>> {
        if (!isConfigured) return Result.Failed(NearbyError.NOT_CONFIGURED)
        return try {
            val snapshot = withTimeoutOrNull(READ_TIMEOUT_MILLIS) {
                db().collection(COLLECTION).limit(MAX_LISTINGS).get().awaitTask()
            } ?: return Result.Failed(NearbyError.TIMED_OUT)
            val listings = snapshot.documents.mapNotNull { document ->
                document.data?.let { data -> NearbyAdvocates.parseListing(document.id, data) }
            }
            Result.Ok(listings)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Result.Failed(errorOf(error))
        }
    }

    companion object {
        const val COLLECTION = "discoverable"
        const val MAX_LISTINGS = 200L
        const val WRITE_TIMEOUT_MILLIS = 20_000L
        const val READ_TIMEOUT_MILLIS = 20_000L
    }
}
