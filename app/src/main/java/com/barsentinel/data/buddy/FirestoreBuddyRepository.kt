package com.barsentinel.data.buddy

import android.content.Context
import com.barsentinel.data.auth.awaitTask
import com.barsentinel.domain.buddy.EnvelopeMirror
import com.barsentinel.domain.buddy.Proposal
import com.barsentinel.domain.buddy.ProposalStatus
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf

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

    override suspend fun saveOwnPhone(uid: String, phoneNormalized: String): BuddyResult {
        if (!isConfigured) return notConfigured
        return runCatching {
            db().collection("users").document(uid).set(
                mapOf("phone" to phoneNormalized, "updatedAt" to System.currentTimeMillis()),
                SetOptions.merge()
            ).awaitTask()
            BuddyResult.Ok
        }.getOrElse { e -> failure(e as? Exception ?: Exception(e.toString())) }
    }

    /**
     * Mirrors the advocate's profile (display name + own phone) to
     * users/{uid}, so buddy lookups and other screens can find the
     * advocate by uid. Merge only: nothing else on the record is
     * touched. This is the record the Profile screen keeps up to date.
     */
    suspend fun saveUserRecord(uid: String, displayName: String, phone: String): BuddyResult {
        if (!isConfigured) return notConfigured
        return runCatching {
            db().collection("users").document(uid).set(
                mapOf(
                    "displayName" to displayName,
                    "phone" to phone,
                    "updatedAt" to System.currentTimeMillis()
                ),
                SetOptions.merge()
            ).awaitTask()
            BuddyResult.Ok
        }.getOrElse { e -> failure(e as? Exception ?: Exception(e.toString())) }
    }

    override suspend fun sendProposal(proposal: Proposal): BuddyResult {
        if (!isConfigured) return notConfigured
        return runCatching {
            db().collection("proposals").document(proposal.id).set(proposal.toMap()).awaitTask()
            BuddyResult.Ok
        }.getOrElse { e -> failure(e as? Exception ?: Exception(e.toString())) }
    }

    override fun observeIncoming(buddyPhoneNormalized: String): Flow<List<Proposal>> {
        if (!isConfigured || buddyPhoneNormalized.isBlank()) return flowOf(emptyList())
        return callbackFlow {
            val registration = db().collection("proposals")
                .whereEqualTo("buddyPhone", buddyPhoneNormalized)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        trySend(emptyList())
                        return@addSnapshotListener
                    }
                    val list = snapshot?.documents
                        ?.mapNotNull { it.toProposal() }
                        ?.filter { it.status == ProposalStatus.PENDING }
                        ?.sortedByDescending { it.createdAtEpochMillis }
                        ?: emptyList()
                    trySend(list)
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
        return runCatching {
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
            BuddyResult.Ok
        }.getOrElse { e -> failure(e as? Exception ?: Exception(e.toString())) }
    }

    override suspend fun declineProposal(proposalId: String): BuddyResult {
        if (!isConfigured) return notConfigured
        return runCatching {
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
            BuddyResult.Ok
        }.getOrElse { e -> failure(e as? Exception ?: Exception(e.toString())) }
    }

    override fun observeWatching(buddyUid: String): Flow<List<Proposal>> {
        if (!isConfigured || buddyUid.isBlank()) return flowOf(emptyList())
        return callbackFlow {
            val registration = db().collection("proposals")
                .whereEqualTo("buddyUid", buddyUid)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        trySend(emptyList())
                        return@addSnapshotListener
                    }
                    val list = snapshot?.documents
                        ?.mapNotNull { it.toProposal() }
                        ?.filter { it.status == ProposalStatus.ACCEPTED }
                        ?.sortedByDescending { it.createdAtEpochMillis }
                        ?: emptyList()
                    trySend(list)
                }
            awaitClose { registration.remove() }
        }
    }

    override fun observeMirror(envelopeId: String): Flow<EnvelopeMirror?> {
        if (!isConfigured) return flowOf(null)
        return callbackFlow {
            val registration = db().collection("envelopeMirrors").document(envelopeId)
                .addSnapshotListener { snapshot, _ ->
                    trySend(snapshot?.toMirror())
                }
            awaitClose { registration.remove() }
        }
    }

    override suspend fun updateMirror(mirror: EnvelopeMirror): BuddyResult {
        if (!isConfigured) return notConfigured
        return runCatching {
            db().collection("envelopeMirrors").document(mirror.envelopeId)
                .set(mirror.toMap(), SetOptions.merge()).awaitTask()
            BuddyResult.Ok
        }.getOrElse { e -> failure(e as? Exception ?: Exception(e.toString())) }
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
