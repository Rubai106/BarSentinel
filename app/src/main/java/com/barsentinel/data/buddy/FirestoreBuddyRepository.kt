package com.barsentinel.data.buddy

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.barsentinel.data.auth.awaitTask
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
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CancellationException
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
 * Offline behaviour (job-list #30 audit): a Firestore write Task
 * completes only when the server acknowledges it, so a bare await
 * never returns while offline — the write sits durably queued in the
 * SDK and the screen spins forever. Every write here therefore goes
 * through [write]: an offline pre-check fails fast with a plain
 * "you're offline, nothing was sent", and an online attempt that
 * stalls is bounded by [WRITE_TIMEOUT_MILLIS] instead of hanging.
 * A timed-out write may still land later (Firestore keeps it queued),
 * so the timeout reports the generic failure, never "nothing was
 * sent" — only the offline pre-check can honestly say that.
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

    private val notConfigured = BuddyResult.Failed(
        "Firebase is not set up on this build, so buddy requests cannot be sent. " +
            "Rebuild with google-services.json in the app folder."
    )

    private fun failure(e: Exception): BuddyResult.Failed =
        BuddyResult.Failed("That did not work (${e.message ?: "unknown error"}). Try again.")

    /**
     * Whether this phone can reach the internet right now. Firestore
     * needs a proven route to the server — a captive-portal Wi-Fi
     * cannot reach it — so this asks for a validated network, not
     * just one that claims internet capability. (SMS is different:
     * it travels over the cellular radio, so the SOS sender's looser
     * check is the right gate there; here the strict one is.)
     */
    private fun isOnline(): Boolean {
        val manager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE)
            as? ConnectivityManager ?: return false
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /**
     * Runs one Firestore write with the offline rules: refuse fast
     * while offline (nothing is attempted, so nothing can be claimed
     * sent), and bound an online attempt so a stalled connection can
     * never leave the screen spinning forever.
     */
    private suspend fun write(block: suspend () -> Unit): BuddyResult {
        if (!isOnline()) return BuddyResult.Failed(OFFLINE_MESSAGE)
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
        if (!completed) return BuddyResult.Failed(TIMEOUT_MESSAGE)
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
        return write {
            db().collection("proposals").document(proposal.id).set(proposal.toMap()).awaitTask()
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
                    val list = snapshot?.documents
                        ?.mapNotNull { it.toProposal() }
                        ?.filter { it.status == ProposalStatus.PENDING }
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
                    ?: throw IllegalStateException("This request no longer exists.")
                if (proposal.status != ProposalStatus.PENDING) {
                    throw IllegalStateException("This request was already answered.")
                }
                transaction.update(proposalRef, mapOf(
                    "status" to ProposalStatus.ACCEPTED,
                    "buddyUid" to buddyUid,
                    "decidedAt" to System.currentTimeMillis()
                ))
                transaction.set(
                    db().collection("envelopeMirrors").document(proposal.envelopeId),
                    mapOf("buddyUid" to buddyUid, "updatedAt" to System.currentTimeMillis()),
                    SetOptions.merge()
                )
                null
            }.awaitTask()
        }
    }

    override suspend fun declineProposal(proposalId: String): BuddyResult {
        if (!isConfigured) return notConfigured
        return write {
            db().runTransaction { transaction ->
                val proposalRef = db().collection("proposals").document(proposalId)
                val snapshot = transaction.get(proposalRef)
                val proposal = snapshot.toProposal()
                    ?: throw IllegalStateException("This request no longer exists.")
                if (proposal.status != ProposalStatus.PENDING) {
                    throw IllegalStateException("This request was already answered.")
                }
                transaction.update(proposalRef, mapOf(
                    "status" to ProposalStatus.DECLINED,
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
            val registration = db().collection("proposals")
                .whereEqualTo("buddyUid", buddyUid)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        emit(BuddyListEvent.ListenerFailed)
                        return@addSnapshotListener
                    }
                    val list = snapshot?.documents
                        ?.mapNotNull { it.toProposal() }
                        ?.filter { it.status == ProposalStatus.ACCEPTED }
                        ?.sortedByDescending { it.createdAtEpochMillis }
                        ?: emptyList()
                    emit(BuddyListEvent.Snapshot(list))
                }
            // Same bound as the incoming list: silence is reported as
            // Unavailable, never as an empty list.
            launch {
                delay(LIST_LOAD_TIMEOUT_MILLIS)
                emit(BuddyListEvent.LoadTimedOut)
            }
            awaitClose { registration.remove() }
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
            // Offline with nothing cached, the listener stays silent —
            // and a `.first()` collector (SOS, envelope detail, the
            // missed-check-in worker) would wait forever. Answer "no
            // mirror" within the bound so the caller can proceed; the
            // real snapshot still arrives later and is delivered
            // normally to collectors that stay listening.
            launch {
                delay(MIRROR_FIRST_SNAPSHOT_TIMEOUT_MILLIS)
                if (emitted.compareAndSet(false, true)) trySend(null)
            }
            awaitClose { registration.remove() }
        }
    }

    override suspend fun updateMirror(mirror: EnvelopeMirror): BuddyResult {
        if (!isConfigured) return notConfigured
        return write {
            db().collection("envelopeMirrors").document(mirror.envelopeId)
                .set(mirror.toMap().withoutNullsExceptLocation(), SetOptions.merge()).awaitTask()
        }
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

        /**
         * Offline, no write is attempted at all — so this can honestly
         * say nothing was sent. (A timed-out write cannot say that:
         * Firestore keeps it queued and it may still land.)
         */
        const val OFFLINE_MESSAGE =
            "You're offline — nothing was sent. Try again when you're back online."

        /** An online write that stalled past the bound. */
        const val TIMEOUT_MESSAGE =
            "That did not work (the server did not answer in time). Try again."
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
    "tier" to tier,
    "status" to status,
    "createdAt" to createdAtEpochMillis,
    "decidedAt" to decidedAtEpochMillis
)

private fun EnvelopeMirror.toMap(): Map<String, Any?> = mapOf(
    "envelopeId" to envelopeId,
    "advocateUid" to advocateUid,
    "buddyUid" to buddyUid,
    "status" to status,
    "lastCheckInAt" to lastCheckInAtEpochMillis,
    "nextCheckInDue" to nextCheckInDueEpochMillis,
    "sosAt" to sosAtEpochMillis,
    "sosCategory" to sosCategory,
    "lastKnownLat" to lastKnownLat,
    "lastKnownLng" to lastKnownLng,
    "advocatePhone" to advocatePhone,
    "trustedContactPhone" to trustedContactPhone,
    "updatedAt" to updatedAtEpochMillis
)

/**
 * A mirror merge must never delete a field it does not know: drop
 * nulls, except the two location fields — a null there is the
 * deliberate "clear the location" (closed envelope), and only there.
 * So a fresh mirror built from a timed-out read (SOS offline, slow
 * network) can never wipe the buddy uid, check-in times or phone
 * numbers an existing mirror already holds. For a mirror that
 * genuinely does not exist yet, omitting a null writes the same
 * document as writing the null — a missing field reads as null.
 */
private fun Map<String, Any?>.withoutNullsExceptLocation(): Map<String, Any?> =
    filter { (key, value) ->
        value != null || key == LocationSharing.FIELD_LAT || key == LocationSharing.FIELD_LNG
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
        lastKnownLat = data["lastKnownLat"] as? Double,
        lastKnownLng = data["lastKnownLng"] as? Double,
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
