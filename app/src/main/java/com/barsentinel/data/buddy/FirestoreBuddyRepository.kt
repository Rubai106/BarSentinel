package com.barsentinel.data.buddy

import android.content.Context
import com.barsentinel.R
import com.barsentinel.data.auth.awaitTask
import com.barsentinel.data.location.wrapStoredLocale
import com.barsentinel.data.settings.SettingsStore
import com.barsentinel.domain.buddy.BuddyListEvent
import com.barsentinel.domain.buddy.BuddyListState
import com.barsentinel.domain.buddy.BuddyListStateMachine
import com.barsentinel.domain.buddy.EnvelopeMirror
import com.barsentinel.domain.buddy.Proposal
import com.barsentinel.domain.buddy.ProposalStatus
import com.barsentinel.domain.location.LocationSharing
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Firestore proposals and envelope mirrors (spec §11, screens 6–7).
 *
 * Construction touches nothing Firebase-related: [isConfigured] is
 * false without google-services.json, and every call then fails with
 * a plain message (or an empty flow) instead of crashing — the same
 * guard as [com.barsentinel.data.auth.FirebaseAuthRepository].
 *
 * Queries use one equality filter each and filter the rest on the
 * device, so no composite index is needed in the console.
 *
 * Offline behaviour: Firestore queues writes durably in the SDK and
 * syncs when connectivity returns, so mirror/proposal writes are NOT
 * refused offline — refusing them lost SOS/close state. The await is
 * bounded by [WRITE_TIMEOUT_MILLIS] so the screen never spins
 * forever; a timed-out write stays queued and may still land, so the
 * timeout message says exactly that, never "nothing was sent".
 *
 * Reads never fabricate emptiness: the buddy lists report their load
 * state ([BuddyListState]) instead of an empty list when the listener
 * errors or stays silent, and [observeMirror] answers "no mirror"
 * within [MIRROR_FIRST_SNAPSHOT_TIMEOUT_MILLIS] when offline with
 * nothing cached, so a `.first()` collector can never wait forever.
 */
class FirestoreBuddyRepository(context: Context) : BuddyRepository {

    private val appContext = context.applicationContext

    override val isConfigured: Boolean
        get() = FirebaseApp.getApps(appContext).isNotEmpty()

    private fun db(): FirebaseFirestore = FirebaseFirestore.getInstance()

    /**
     * Why a buddy write failed, as a code. The repository resolves the
     * code to a string resource in the advocate's stored language —
     * raw English and raw exception messages never reach the screen.
     * (BuddyResult.Failed carries the resolved text because its
     * consumers display it directly.)
     */
    private enum class BuddyError(val stringRes: Int) {
        NOT_CONFIGURED(R.string.buddy_error_not_configured),
        TIMEOUT(R.string.buddy_error_timeout),
        OFFLINE(R.string.buddy_error_offline),
        REQUEST_GONE(R.string.buddy_error_request_gone),
        ALREADY_ANSWERED(R.string.buddy_error_already_answered),
        GENERIC(R.string.buddy_error_generic)
    }

    private class CodedBuddyException(val error: BuddyError) : Exception()

    private fun failed(error: BuddyError): BuddyResult.Failed = BuddyResult.Failed(
        wrapStoredLocale(appContext).getString(error.stringRes)
    )

    private val notConfigured: BuddyResult.Failed
        get() = failed(BuddyError.NOT_CONFIGURED)

    private fun failure(e: Exception): BuddyResult.Failed = failed(
        when {
            e is CodedBuddyException -> e.error
            e is FirebaseFirestoreException &&
                e.code == FirebaseFirestoreException.Code.UNAVAILABLE ->
                BuddyError.OFFLINE
            e is FirebaseFirestoreException &&
                e.code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                BuddyError.TIMEOUT
            else -> BuddyError.GENERIC
        }
    )

    /** Queues the write in Firestore (offline-safe), bounded await. */
    private suspend fun write(block: suspend () -> Unit): BuddyResult {
        val completed: Boolean = try {
            var done = false
            withTimeoutOrNull(WRITE_TIMEOUT_MILLIS) {
                block()
                done = true
            }
            done
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            return failure(error)
        }
        if (!completed) return failed(BuddyError.TIMEOUT)
        return BuddyResult.Ok
    }

    override suspend fun saveOwnPhone(uid: String, phoneNormalized: String): BuddyResult {
        if (!isConfigured) return notConfigured
        return write {
            db().collection("users").document(uid).set(
                mapOf("phone" to phoneNormalized, "updatedAt" to System.currentTimeMillis()),
                SetOptions.merge()
            ).awaitTask()
        }
    }

    override suspend fun clearOwnPhone(uid: String): BuddyResult {
        if (!isConfigured) return notConfigured
        return write {
            // Delete the phone field; deleting the doc needs republished
            // rules, field delete works under current rules.
            try {
                db().collection("users").document(uid)
                    .update(mapOf("phone" to FieldValue.delete(), "updatedAt" to System.currentTimeMillis()))
                    .awaitTask()
            } catch (e: FirebaseFirestoreException) {
                if (e.code != FirebaseFirestoreException.Code.NOT_FOUND) throw e
            }
        }
    }

    /**
     * Mirrors the advocate's profile (display name + own phone) to
     * users/{uid}, so buddy lookups and other screens can find the
     * advocate by uid. Merge only: nothing else on the record is
     * touched. This is the record the Profile screen keeps up to date.
     */
    suspend fun saveUserRecord(uid: String, displayName: String, phone: String): BuddyResult {
        if (!isConfigured) return notConfigured
        return write {
            db().collection("users").document(uid).set(
                mapOf(
                    "displayName" to displayName,
                    "phone" to phone,
                    "updatedAt" to System.currentTimeMillis()
                ),
                SetOptions.merge()
            ).awaitTask()
        }
    }

    override suspend fun sendProposal(proposal: Proposal): BuddyResult {
        if (!isConfigured) return notConfigured
        // Record the proposal id locally BEFORE the write: offline, the
        // write times out on screen but stays queued in Firestore, and
        // acceptance observation/binding must still find this exact
        // document when it lands.
        runCatching {
            SettingsStore(appContext).saveProposalId(
                proposal.envelopeId, proposal.version, proposal.id
            )
        }
        return write {
            db().collection("proposals").document(proposal.id).set(proposal.toMap()).awaitTask()
        }
    }

    override suspend fun deleteProposal(proposalId: String): BuddyResult {
        if (!isConfigured) return notConfigured
        return write {
            // Deleting a missing doc succeeds in Firestore, so a
            // proposal already gone (account purge, earlier switch)
            // needs no special case.
            db().collection("proposals").document(proposalId)
                .delete().awaitTask()
        }
    }

    override fun observeIncoming(buddyPhoneNormalized: String): Flow<BuddyListState> {
        if (!isConfigured || buddyPhoneNormalized.isBlank()) {
            return flowOf(BuddyListState.Loaded(emptyList()))
        }
        return callbackFlow {
            val stateLock = Any()
            var state: BuddyListState = BuddyListState.Loading
            trySend(state)
            fun emit(event: BuddyListEvent) {
                val (old, next) = synchronized(stateLock) {
                    val nextState = BuddyListStateMachine.next(state, event)
                    val oldState = state
                    state = nextState
                    oldState to nextState
                }
                if (next != old) trySend(next)
            }
            val registration = db().collection("proposals")
                .whereEqualTo("buddyPhone", buddyPhoneNormalized)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        emit(BuddyListEvent.ListenerFailed)
                        return@addSnapshotListener
                    }
                    val now = System.currentTimeMillis()
                    val list = snapshot?.documents
                        ?.mapNotNull { it.toProposal() }
                        ?.filter { it.status == ProposalStatus.PENDING }
                        // A request whose plan has already ended is
                        // stale: accepting it watches nothing.
                        ?.filter {
                            it.expectedEndEpochMillis <= 0L ||
                                it.expectedEndEpochMillis >= now
                        }
                        // Superseded versions of one envelope collapse
                        // to the latest version (then latest attempt).
                        ?.groupBy { it.envelopeId }
                        ?.values
                        ?.map { versions ->
                            versions.maxWith(
                                compareBy<Proposal> { it.version }
                                    .thenBy { it.createdAtEpochMillis }
                            )
                        }
                        ?.sortedByDescending { it.createdAtEpochMillis }
                        ?: emptyList()
                    emit(BuddyListEvent.Snapshot(list))
                }
            // Offline with nothing cached, the listener stays silent:
            // say so within the bound instead of leaving the screen on
            // "Loading" forever. A snapshot that arrives later (the
            // phone comes back online) still moves the list to Loaded.
            launch {
                delay(LIST_LOAD_TIMEOUT_MILLIS)
                emit(BuddyListEvent.LoadTimedOut)
            }
            awaitClose { registration.remove() }
        }
    }

    override fun observeProposal(proposalId: String): Flow<Proposal?> {
        if (!isConfigured) return flowOf(null)
        return callbackFlow {
            val registration = db().collection("proposals").document(proposalId)
                .addSnapshotListener { snapshot, _ ->
                    trySend(snapshot?.toProposal())
                }
            awaitClose { registration.remove() }
        }
    }

    override suspend fun acceptProposal(proposalId: String, buddyUid: String): BuddyResult {
        if (!isConfigured) return notConfigured
        return write {
            db().runTransaction { transaction ->
                val proposalRef = db().collection("proposals").document(proposalId)
                val snapshot = transaction.get(proposalRef)
                val proposal = snapshot.toProposal()
                    ?: throw CodedBuddyException(BuddyError.REQUEST_GONE)
                if (proposal.status != ProposalStatus.PENDING) {
                    throw CodedBuddyException(BuddyError.ALREADY_ANSWERED)
                }
                transaction.update(proposalRef, mapOf(
                    "status" to ProposalStatus.ACCEPTED,
                    "buddyUid" to buddyUid,
                    "decidedAt" to System.currentTimeMillis()
                ))
                // No mirror write here: the buddy cannot write the
                // mirror under the rules. The advocate binds buddyUid
                // on the mirror on their next pushMirror, which runs
                // when acceptance is observed (EnvelopeDetailViewModel).
                null
            }.awaitTask()
        }
    }

    override suspend fun declineProposal(proposalId: String, buddyUid: String): BuddyResult {
        if (!isConfigured) return notConfigured
        return write {
            db().runTransaction { transaction ->
                val proposalRef = db().collection("proposals").document(proposalId)
                val snapshot = transaction.get(proposalRef)
                val proposal = snapshot.toProposal()
                    ?: throw CodedBuddyException(BuddyError.REQUEST_GONE)
                if (proposal.status != ProposalStatus.PENDING) {
                    throw CodedBuddyException(BuddyError.ALREADY_ANSWERED)
                }
                transaction.update(proposalRef, mapOf(
                    "status" to ProposalStatus.DECLINED,
                    // Rules require buddyUid == auth uid on ANY answer.
                    "buddyUid" to buddyUid,
                    "decidedAt" to System.currentTimeMillis()
                ))
                null
            }.awaitTask()
        }
    }

    override fun observeWatching(buddyUid: String): Flow<BuddyListState> {
        if (!isConfigured || buddyUid.isBlank()) {
            return flowOf(BuddyListState.Loaded(emptyList()))
        }
        return callbackFlow {
            val stateLock = Any()
            var state: BuddyListState = BuddyListState.Loading
            trySend(state)
            fun emit(event: BuddyListEvent) {
                val (old, next) = synchronized(stateLock) {
                    val nextState = BuddyListStateMachine.next(state, event)
                    val oldState = state
                    state = nextState
                    oldState to nextState
                }
                if (next != old) trySend(next)
            }
            var registration: com.google.firebase.firestore.ListenerRegistration? = null
            // Query by buddyPhone == own phone so the rules can prove
            // readability (a buddyUid query cannot be proven from the
            // phone record). ACCEPTED + own uid filtered on device.
            // Fallback to buddyUid query only when no phone is saved
            // (works once republished rules allow buddyUid reads).
            launch {
                val ownPhone = runCatching {
                    withTimeoutOrNull(LIST_LOAD_TIMEOUT_MILLIS) {
                        db().collection("users").document(buddyUid).get().awaitTask()
                            .getString("phone")
                    }
                }.getOrNull()?.takeIf { it.isNotBlank() }
                val query = if (ownPhone != null) {
                    db().collection("proposals").whereEqualTo("buddyPhone", ownPhone)
                } else {
                    db().collection("proposals").whereEqualTo("buddyUid", buddyUid)
                }
                registration = query.addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        emit(BuddyListEvent.ListenerFailed)
                        return@addSnapshotListener
                    }
                    val list = snapshot?.documents
                        ?.mapNotNull { it.toProposal() }
                        // Bound to THIS buddy uid only. A replaced buddy
                        // loses mirror access when the advocate binds
                        // the new buddyUid on the mirror (rules), even
                        // though their old accepted proposal row remains
                        // theirs to read.
                        ?.filter {
                            it.status == ProposalStatus.ACCEPTED && it.buddyUid == buddyUid
                        }
                        // One row per envelope: the latest version.
                        ?.groupBy { it.envelopeId }
                        ?.values
                        ?.map { versions ->
                            versions.maxWith(
                                compareBy<Proposal> { it.version }
                                    .thenBy { it.createdAtEpochMillis }
                            )
                        }
                        ?.sortedByDescending { it.createdAtEpochMillis }
                        ?: emptyList()
                    emit(BuddyListEvent.Snapshot(list))
                }
            }
            launch {
                delay(LIST_LOAD_TIMEOUT_MILLIS)
                emit(BuddyListEvent.LoadTimedOut)
            }
            awaitClose { registration?.remove() }
        }
    }

    override fun observeMirror(envelopeId: String): Flow<EnvelopeMirror?> {
        if (!isConfigured) return flowOf(null)
        return callbackFlow {
            val emitted = AtomicBoolean(false)
            val registration = db().collection("envelopeMirrors").document(envelopeId)
                .addSnapshotListener { snapshot, _ ->
                    emitted.set(true)
                    trySend(snapshot?.toMirror())
                }
            launch {
                delay(MIRROR_FIRST_SNAPSHOT_TIMEOUT_MILLIS)
                if (emitted.compareAndSet(false, true)) trySend(null)
            }
            awaitClose { registration.remove() }
        }
    }

    override suspend fun updateMirror(
        mirror: EnvelopeMirror,
        includeLocation: Boolean,
        clearLocation: Boolean,
        clearSos: Boolean,
        clearPhones: Boolean
    ): BuddyResult {
        if (!isConfigured) return notConfigured
        return write {
            val payload = mirror.toStatusMap(
                includeLocation = includeLocation,
                clearLocation = clearLocation,
                clearSos = clearSos,
                clearPhones = clearPhones
            )
            db().collection("envelopeMirrors").document(mirror.envelopeId)
                .set(payload, SetOptions.merge()).awaitTask()
        }
    }

    override suspend fun clearMirrorsAndPhone(
        uid: String,
        envelopeIds: List<String>
    ): BuddyResult {
        if (!isConfigured) return notConfigured
        // Also clear mirrors this account owns that local ids do not
        // know about (envelope deleted locally, another phone): query
        // by advocateUid and union with the known ids. A failed query
        // is a failure, not silent success.
        val queriedIds = queryIds("envelopeMirrors", "advocateUid", uid)
            ?: return failed(BuddyError.TIMEOUT)
        val ids = (envelopeIds + queriedIds).distinct()
        // Parallel: sequential bounded writes could hang sign-out for
        // WRITE_TIMEOUT x N envelopes.
        val results = coroutineScope {
            ids.map { envelopeId ->
                async {
                    write {
                        val payload = mapOf<String, Any?>(
                            LocationSharing.FIELD_LAT to FieldValue.delete(),
                            LocationSharing.FIELD_LNG to FieldValue.delete(),
                            LocationSharing.FIELD_LOCATION_UPDATED_AT to FieldValue.delete(),
                            LocationSharing.FIELD_LOCATION_ACCURACY to FieldValue.delete(),
                            LocationSharing.FIELD_SHARING_ON to false,
                            "advocatePhone" to FieldValue.delete(),
                            "trustedContactPhone" to FieldValue.delete(),
                            "updatedAt" to System.currentTimeMillis()
                        )
                        try {
                            db().collection("envelopeMirrors").document(envelopeId)
                                .update(payload).awaitTask()
                        } catch (e: FirebaseFirestoreException) {
                            if (e.code != FirebaseFirestoreException.Code.NOT_FOUND) throw e
                        }
                    }
                }
            }.awaitAll()
        }
        val phoneResult = clearOwnPhone(uid)
        return (results + phoneResult)
            .filterIsInstance<BuddyResult.Failed>()
            .firstOrNull() ?: BuddyResult.Ok
    }

    /**
     * Account-deletion purge: DELETE this account's cloud copies —
     * proposals it sent, envelope mirrors it owns (a LIVE mirror must
     * not keep alerting the buddy after deletion), and the users/{uid}
     * phone-lookup record — not just clear fields. Ids are queried by
     * advocateUid so copies local state does not know about go too;
     * [envelopeIds] are attempted as well. The discoverability listing
     * is removed by AccountCleanup. Proposals where this account is
     * the BUDDY belong to the advocate and rules rightly refuse their
     * deletion; they are not touched.
     */
    suspend fun purgeAccountData(
        uid: String,
        envelopeIds: List<String>
    ): BuddyResult {
        if (!isConfigured) return notConfigured
        val proposalIds = queryIds("proposals", "advocateUid", uid)
            ?: return failed(BuddyError.TIMEOUT)
        val mirrorIds = queryIds("envelopeMirrors", "advocateUid", uid)
            ?: return failed(BuddyError.TIMEOUT)
        val refs = proposalIds.map { db().collection("proposals").document(it) } +
            (mirrorIds + envelopeIds).distinct()
                .map { db().collection("envelopeMirrors").document(it) } +
            db().collection("users").document(uid)
        val results = refs.chunked(400).map { chunk ->
            write {
                val batch = db().batch()
                chunk.forEach { batch.delete(it) }
                batch.commit().awaitTask()
            }
        }
        return results.filterIsInstance<BuddyResult.Failed>().firstOrNull()
            ?: BuddyResult.Ok
    }

    /** Document ids in [collection] where [field] == [value]; null on timeout/failure. */
    private suspend fun queryIds(
        collection: String,
        field: String,
        value: String
    ): List<String>? = try {
        withTimeoutOrNull(LIST_LOAD_TIMEOUT_MILLIS) {
            db().collection(collection).whereEqualTo(field, value)
                .get().awaitTask().documents.map { it.id }
        }
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        null
    }

    companion object {
        /**
         * How long an online Firestore write may take before the
         * screen is told it did not work. A healthy write answers in
         * a second or two; twenty seconds is generous, and it bounds
         * a stalled connection instead of hanging on it.
         */
        const val WRITE_TIMEOUT_MILLIS = 20_000L

        /**
         * How long a buddy list may stay silent before the screen is
         * told it could not be loaded. Offline with nothing cached,
         * the listener never answers at all.
         */
        const val LIST_LOAD_TIMEOUT_MILLIS = 10_000L

        /**
         * How long [observeMirror] may stay silent before answering
         * "no mirror". Kept shorter than the list bound: SOS reads
         * the mirror once and must not wait on it.
         */
        const val MIRROR_FIRST_SNAPSHOT_TIMEOUT_MILLIS = 5_000L

    }
}

/** Explicit field maps: no reflection, no hidden fields, nothing stored that the model does not name. */
private fun Proposal.toMap(): Map<String, Any?> = mapOf(
    "envelopeId" to envelopeId,
    "version" to version,
    "advocateUid" to advocateUid,
    "advocateName" to advocateName,
    "buddyPhone" to buddyPhone,
    "buddyUid" to buddyUid,
    "envelopeType" to envelopeType,
    "areaLabel" to areaLabel,
    "start" to startEpochMillis,
    "expectedEnd" to expectedEndEpochMillis,
    "intervalMinutes" to intervalMinutes,
    "graceMinutes" to graceMinutes,
    "tier" to tier,
    "status" to status,
    "createdAt" to createdAtEpochMillis,
    "decidedAt" to decidedAtEpochMillis
)

/** Status payload: location omitted unless SOS/clear. Null buddy/next-due/phones are explicit deletes, so a replaced buddy or removed number never persists on the mirror. */
private fun EnvelopeMirror.toStatusMap(
    includeLocation: Boolean,
    clearLocation: Boolean,
    clearSos: Boolean,
    clearPhones: Boolean
): Map<String, Any?> {
    val payload = mutableMapOf<String, Any?>(
        "envelopeId" to envelopeId,
        "advocateUid" to advocateUid,
        "status" to status,
        "updatedAt" to updatedAtEpochMillis
    )
    payload["buddyUid"] = buddyUid ?: FieldValue.delete()
    lastCheckInAtEpochMillis?.let { payload["lastCheckInAt"] = it }
    payload["nextCheckInDue"] = nextCheckInDueEpochMillis ?: FieldValue.delete()
    graceMinutes?.let { payload["graceMinutes"] = it }
    // Current expected end (extensions included), so the buddy sees
    // the plan move; omitted when the caller does not know it, never
    // deleted — a status write must not wipe a known end.
    expectedEndEpochMillis?.takeIf { it > 0L }
        ?.let { payload["expectedEnd"] = it }
    if (clearSos) {
        payload["sosAt"] = FieldValue.delete()
        payload["sosCategory"] = FieldValue.delete()
    } else {
        payload["sosAt"] = sosAtEpochMillis ?: FieldValue.delete()
        payload["sosCategory"] = sosCategory ?: FieldValue.delete()
    }
    // The advocate's own phone is shared with the bound buddy; a
    // trusted contact's number is NOT: nobody designated that contact
    // for sharing, so the field is always deleted here whatever the
    // caller put in the mirror. (SOS SMS still goes to contacts
    // directly from this phone; that is the advocate's own send.)
    payload["trustedContactPhone"] = FieldValue.delete()
    if (clearPhones || advocatePhone.isNullOrBlank()) {
        payload["advocatePhone"] = FieldValue.delete()
    } else {
        payload["advocatePhone"] = advocatePhone
    }
    when {
        clearLocation -> {
            payload[LocationSharing.FIELD_LAT] = FieldValue.delete()
            payload[LocationSharing.FIELD_LNG] = FieldValue.delete()
            payload[LocationSharing.FIELD_LOCATION_UPDATED_AT] = FieldValue.delete()
            payload[LocationSharing.FIELD_LOCATION_ACCURACY] = FieldValue.delete()
            payload[LocationSharing.FIELD_SHARING_ON] = false
        }
        includeLocation -> {
            // SOS fix: explicit values or explicit deletes when no fix,
            // so a stale shared fix never poses as the SOS location.
            payload[LocationSharing.FIELD_LAT] =
                lastKnownLat ?: FieldValue.delete()
            payload[LocationSharing.FIELD_LNG] =
                lastKnownLng ?: FieldValue.delete()
            payload[LocationSharing.FIELD_LOCATION_UPDATED_AT] =
                locationUpdatedAtEpochMillis ?: FieldValue.delete()
            payload[LocationSharing.FIELD_LOCATION_ACCURACY] =
                locationAccuracyMeters ?: FieldValue.delete()
            sharingOn?.let { payload[LocationSharing.FIELD_SHARING_ON] = it }
        }
        else -> Unit // status write: location fields omitted entirely
    }
    return payload
}

private fun DocumentSnapshot.toProposal(): Proposal? {
    val data = data ?: return null
    return Proposal(
        id = id,
        envelopeId = data.string("envelopeId"),
        version = data.long("version")?.toInt() ?: 0,
        advocateUid = data.string("advocateUid"),
        advocateName = data.string("advocateName"),
        buddyPhone = data.string("buddyPhone"),
        buddyUid = data["buddyUid"] as? String,
        envelopeType = data.string("envelopeType"),
        areaLabel = data.string("areaLabel"),
        startEpochMillis = data.long("start") ?: 0L,
        expectedEndEpochMillis = data.long("expectedEnd") ?: 0L,
        intervalMinutes = data.long("intervalMinutes")?.toInt() ?: 0,
        // Missing grace stays null so MissedCheckIn.graceFor can fall
        // back to the mirror grace instead of masking it with a default.
        graceMinutes = data.long("graceMinutes")?.toInt(),
        tier = data.string("tier"),
        status = data.string("status", ProposalStatus.PENDING),
        createdAtEpochMillis = data.long("createdAt") ?: 0L,
        decidedAtEpochMillis = data.long("decidedAt")
    )
}

private fun DocumentSnapshot.toMirror(): EnvelopeMirror? {
    val data = data ?: return null
    return EnvelopeMirror(
        envelopeId = id,
        advocateUid = data.string("advocateUid"),
        buddyUid = data["buddyUid"] as? String,
        status = data.string("status", ""),
        lastCheckInAtEpochMillis = data.long("lastCheckInAt"),
        nextCheckInDueEpochMillis = data.long("nextCheckInDue"),
        sosAtEpochMillis = data.long("sosAt"),
        sosCategory = data["sosCategory"] as? String,
        lastKnownLat = (data["lastKnownLat"] as? Number)?.toDouble(),
        lastKnownLng = (data["lastKnownLng"] as? Number)?.toDouble(),
        sharingOn = data["sharingOn"] as? Boolean,
        locationUpdatedAtEpochMillis = data.long("locationUpdatedAt"),
        locationAccuracyMeters = (data["locationAccuracyMeters"] as? Number)?.toDouble(),
        graceMinutes = data.long("graceMinutes")?.toInt(),
        expectedEndEpochMillis = data.long("expectedEnd"),
        advocatePhone = data["advocatePhone"] as? String,
        trustedContactPhone = data["trustedContactPhone"] as? String,
        updatedAtEpochMillis = data.long("updatedAt") ?: 0L
    )
}

private fun Map<String, Any?>.string(key: String, default: String = ""): String =
    this[key] as? String ?: default

private fun Map<String, Any?>.long(key: String): Long? = when (val value = this[key]) {
    is Long -> value
    is Number -> value.toLong()
    else -> null
}
