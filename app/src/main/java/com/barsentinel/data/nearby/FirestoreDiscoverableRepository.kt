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
        /** The payload itself breaks the listing caps; not a rules problem. */
        INVALID_LISTING,
        /** updatedAt is future-dated: this phone's clock is ahead. */
        CLOCK_AHEAD,
        TIMED_OUT,
        FAILED
    }

    /** One fetch: the parsed listings, and whether more may exist beyond the cap. */
    data class FetchResult(
        val listings: List<NearbyAdvocates.Listing>,
        val maybeMore: Boolean
    )

    /** The advocate's own listing as the server currently holds it. */
    data class OwnListing(
        val exists: Boolean,
        val listing: NearbyAdvocates.Listing?
    )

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

    /**
     * A PERMISSION_DENIED on a payload that already respects every
     * cap the rules enforce can only be the rules; a payload that
     * breaks a cap is reported as what it is, never as unpublished
     * rules.
     */
    private fun publishErrorOf(e: Exception, payload: Map<String, Any>): NearbyError =
        if (e is FirebaseFirestoreException &&
            e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED &&
            NearbyAdvocates.isFutureDated(payload)
        ) {
            // The rules refuse a future-dated updatedAt; naming that
            // "rules not published" would send the advocate to wait
            // for a publish that changes nothing.
            NearbyError.CLOCK_AHEAD
        } else if (e is FirebaseFirestoreException &&
            e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED &&
            !NearbyAdvocates.payloadRespectsCaps(payload)
        ) {
            NearbyError.INVALID_LISTING
        } else {
            errorOf(e)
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
        if (NearbyAdvocates.isFutureDated(payload)) {
            return Result.Failed(NearbyError.CLOCK_AHEAD)
        }
        if (!NearbyAdvocates.payloadRespectsCaps(payload)) {
            return Result.Failed(NearbyError.INVALID_LISTING)
        }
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
            Result.Failed(publishErrorOf(error, payload))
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
     * Current listings near [nearCellLat], parsed strictly (malformed
     * documents are dropped, never shown). The query is bounded to
     * the latitude cells that can be within range — a single-field
     * range, so no composite index is needed — instead of reading an
     * arbitrary first slice of the whole collection and calling it
     * "nearby". Still capped, and [FetchResult.maybeMore] says when
     * the cap may have hidden listings, so an empty result is never
     * claimed as proof nobody is near. Distance/staleness filtering
     * happens in the domain.
     */
    suspend fun fetchListings(nearCellLat: Long): Result<FetchResult> {
        if (!isConfigured) return Result.Failed(NearbyError.NOT_CONFIGURED)
        return try {
            val snapshot = withTimeoutOrNull(READ_TIMEOUT_MILLIS) {
                db().collection(COLLECTION)
                    .whereGreaterThanOrEqualTo(
                        NearbyAdvocates.FIELD_CELL_LAT,
                        nearCellLat - CELL_LAT_SPAN
                    )
                    .whereLessThanOrEqualTo(
                        NearbyAdvocates.FIELD_CELL_LAT,
                        nearCellLat + CELL_LAT_SPAN
                    )
                    .limit(MAX_LISTINGS)
                    .get()
                    .awaitTask()
            } ?: return Result.Failed(NearbyError.TIMED_OUT)
            val now = System.currentTimeMillis()
            val listings = snapshot.documents.mapNotNull { document ->
                document.data?.let { data ->
                    NearbyAdvocates.parseListing(document.id, data, now)
                }
            }
            Result.Ok(
                FetchResult(
                    listings = listings,
                    maybeMore = snapshot.size().toLong() >= MAX_LISTINGS
                )
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Result.Failed(errorOf(error))
        }
    }

    /**
     * The advocate's own listing as the server holds it now. Used to
     * reconcile the switches after a write times out: a timeout does
     * not mean the write failed, so the server — not a guess — decides
     * what the switch shows.
     */
    suspend fun fetchOwn(uid: String): Result<OwnListing> {
        if (!isConfigured) return Result.Failed(NearbyError.NOT_CONFIGURED)
        return try {
            val snapshot = withTimeoutOrNull(READ_TIMEOUT_MILLIS) {
                db().collection(COLLECTION).document(uid).get().awaitTask()
            } ?: return Result.Failed(NearbyError.TIMED_OUT)
            val listing = snapshot.data?.let { data ->
                NearbyAdvocates.parseListing(uid, data)
            }
            Result.Ok(OwnListing(exists = snapshot.exists(), listing = listing))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Result.Failed(errorOf(error))
        }
    }

    companion object {
        const val COLLECTION = "discoverable"
        const val MAX_LISTINGS = 200L

        /**
         * Latitude cells either side of the searcher that can hold a
         * listing within [NearbyAdvocates.MAX_DISTANCE_KM]: 10 km is
         * about 9 cells of 0.01°, plus margin for the cell centre
         * offset the distance is measured to.
         */
        const val CELL_LAT_SPAN = 11L
        const val WRITE_TIMEOUT_MILLIS = 20_000L
        const val READ_TIMEOUT_MILLIS = 20_000L
    }
}
