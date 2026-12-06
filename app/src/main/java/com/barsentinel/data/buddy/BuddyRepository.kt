package com.barsentinel.data.buddy

import com.barsentinel.domain.buddy.EnvelopeMirror
import com.barsentinel.domain.buddy.Proposal
import kotlinx.coroutines.flow.Flow

/** Outcome of a Firestore write. Messages are plain-language, for the screen. */
sealed interface BuddyResult {
    data object Ok : BuddyResult
    data class Failed(val message: String) : BuddyResult
}

/**
 * Buddy proposals and the envelope status mirror, behind one interface
 * (spec §11, screens 6–7). The app's screens talk only to this
 * contract; [FirestoreBuddyRepository] is the only implementation.
 *
 * Identity: the buddy is addressed by their normalised phone number
 * ([com.barsentinel.domain.buddy.PhoneNormalization]). The buddy's own
 * app matches proposals against the number they saved in Settings, and
 * [saveOwnPhone] records that number under their uid so the security
 * rules can check it. Acceptance is the step that binds the buddy's
 * uid to the proposal and the mirror — before that, the proposal
 * carries no uid at all.
 *
 * Data rule: proposals and mirrors carry the envelope type and area
 * label only — no client names, no case numbers, no location while
 * the envelope is healthy.
 */
interface BuddyRepository {
    /** True when Firebase is configured on this build (google-services.json present). */
    val isConfigured: Boolean

    /** Records this user's own phone number under their uid (for the security rules). */
    suspend fun saveOwnPhone(uid: String, phoneNormalized: String): BuddyResult

    /** Sends a proposal for one exact envelope version. */
    suspend fun sendProposal(proposal: Proposal): BuddyResult

    /** Pending proposals addressed to this normalised phone number, newest first. */
    fun observeIncoming(buddyPhoneNormalized: String): Flow<List<Proposal>>

    /** One proposal, live — follows accept/decline as it happens. */
    fun observeProposal(proposalId: String): Flow<Proposal?>

    /** Accepts a pending proposal; binds the buddy's uid to it and the mirror. */
    suspend fun acceptProposal(proposalId: String, buddyUid: String): BuddyResult

    /** Declines a pending proposal. */
    suspend fun declineProposal(proposalId: String): BuddyResult

    /** Envelopes this buddy accepted and is watching, newest first. */
    fun observeWatching(buddyUid: String): Flow<List<Proposal>>

    /** The live status mirror of one envelope. */
    fun observeMirror(envelopeId: String): Flow<EnvelopeMirror?>

    /** Writes (or merges) the status mirror for one envelope. */
    suspend fun updateMirror(mirror: EnvelopeMirror): BuddyResult
}
