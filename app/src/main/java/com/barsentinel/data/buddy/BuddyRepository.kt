package com.barsentinel.data.buddy

import com.barsentinel.domain.buddy.BuddyListState
import com.barsentinel.domain.buddy.EnvelopeMirror
import com.barsentinel.domain.buddy.Proposal
import kotlinx.coroutines.flow.Flow

/** Outcome of a Firestore write. Messages are plain-language, for the screen. */
sealed interface BuddyResult {
    data object Ok : BuddyResult
    data class Failed(val message: String) : BuddyResult
}

/**
 * Buddy proposals and the envelope status mirror.
 *
 * Identity: buddy addressed by normalised phone; [saveOwnPhone]
 * records it under their uid for the security rules. Acceptance binds
 * buddyUid on the PROPOSAL only — the advocate binds it on the mirror
 * on their next mirror push (the buddy cannot write the mirror under
 * the rules). Watching queries proposals by buddyPhone so the rules
 * can prove readability, then filters ACCEPTED + own uid on device.
 *
 * Mirror writes are field-level: a status write omits location fields
 * entirely; only the location writer / SOS write / explicit clear
 * touch them.
 */
interface BuddyRepository {
    val isConfigured: Boolean

    suspend fun saveOwnPhone(uid: String, phoneNormalized: String): BuddyResult

    /** Clears the own-phone record (phone removed in Settings / sign-out / delete). */
    suspend fun clearOwnPhone(uid: String): BuddyResult

    /** Sends a proposal. Each attempt must use a NEW proposal doc id. */
    suspend fun sendProposal(proposal: Proposal): BuddyResult

    /**
     * Deletes a proposal this advocate sent (buddy switch supersedes
     * the old request, so the previous buddy can no longer see or
     * answer it). Rules allow the advocate to delete their own
     * proposal; a missing document is already superseded.
     */
    suspend fun deleteProposal(proposalId: String): BuddyResult

    fun observeIncoming(buddyPhoneNormalized: String): Flow<BuddyListState>

    fun observeProposal(proposalId: String): Flow<Proposal?>

    /** Accepts; binds buddyUid on the proposal only, never the mirror. */
    suspend fun acceptProposal(proposalId: String, buddyUid: String): BuddyResult

    /** Declines; writes buddyUid too (rules require it on any answer). */
    suspend fun declineProposal(proposalId: String, buddyUid: String): BuddyResult

    fun observeWatching(buddyUid: String): Flow<BuddyListState>

    fun observeMirror(envelopeId: String): Flow<EnvelopeMirror?>

    /**
     * Status mirror merge.
     * @param includeLocation true only for the SOS write carrying a fix.
     * @param clearLocation delete location fields + sharingOn=false (close/go-live).
     * @param clearSos delete sosAt/sosCategory (close/go-live: SOS expires).
     * @param clearPhones delete advocate/trusted phones (sign-out/delete).
     */
    suspend fun updateMirror(
        mirror: EnvelopeMirror,
        includeLocation: Boolean = false,
        clearLocation: Boolean = false,
        clearSos: Boolean = false,
        clearPhones: Boolean = false
    ): BuddyResult

    /**
     * Sign-out/delete cleanup, BEFORE the account goes: clear location
     * + phones on each mirror (delete doc where rules allow), clear
     * own phone. Best-effort per envelope; returns first failure.
     * Callers must also clear LocationSharingStore + stop the location
     * foreground service (see AccountCleanup).
     */
    suspend fun clearMirrorsAndPhone(uid: String, envelopeIds: List<String>): BuddyResult
}
