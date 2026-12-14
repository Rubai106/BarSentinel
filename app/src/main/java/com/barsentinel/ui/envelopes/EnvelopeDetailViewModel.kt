package com.barsentinel.ui.envelopes
import com.barsentinel.ui.UiMessage
import com.barsentinel.R

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.barsentinel.data.auth.AuthRepository
import com.barsentinel.data.buddy.BuddyRepository
import com.barsentinel.data.buddy.BuddyResult
import com.barsentinel.data.local.AcceptanceDao
import com.barsentinel.data.local.AcceptanceEntity
import com.barsentinel.data.local.BarSentinelDatabase
import com.barsentinel.data.local.ChainHeadAnchor
import com.barsentinel.data.local.CheckInDao
import com.barsentinel.data.local.CheckInEntity
import com.barsentinel.data.local.CompilerDao
import com.barsentinel.data.local.ContactDao
import com.barsentinel.data.local.ContactEntity
import com.barsentinel.data.local.EnvelopeDao
import com.barsentinel.data.local.EnvelopeEntity
import com.barsentinel.data.local.LocationSharingStore
import com.barsentinel.data.local.TimelineEventEntity
import com.barsentinel.data.local.TimelineWriter
import com.barsentinel.data.local.UserDao
import com.barsentinel.data.settings.SettingsStore
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.buddy.EnvelopeMirror
import com.barsentinel.domain.buddy.PhoneNormalization
import com.barsentinel.domain.buddy.Proposal
import com.barsentinel.domain.buddy.ProposalStatus
import com.barsentinel.data.location.LocationSharingServiceController
import com.barsentinel.domain.envelope.EnvelopeLifecycle
import com.barsentinel.domain.envelope.PlanSchedule
import com.barsentinel.domain.practice.PracticeMode
import com.barsentinel.domain.timeline.TimelineChain
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

/** One envelope's detail: latest version, buddy, check-ins, recent timeline. */
data class EnvelopeDetailUiState(
    val envelope: EnvelopeEntity? = null,
    val buddyName: String? = null,
    val buddyPhone: String? = null,
    val checkInCount: Int = 0,
    val lastCheckInEpochMillis: Long? = null,
    /** Most recent timeline events first, at most 4. */
    val recentEvents: List<TimelineEventEntity> = emptyList(),
    /** True when a buddy accepted this exact version. */
    val hasAcceptance: Boolean = false,
    val isBusy: Boolean = false,
    /** Short confirmation shown after an action succeeds ("Checked in"). */
    val confirmation: UiMessage? = null,
    /** Set when an action fails; the Room change and the timeline event are atomic, so nothing was stored. */
    val error: UiMessage? = null,
    /** True until the envelope versions first arrive; false after that, even when nothing was found. */
    val isLoading: Boolean = true,
    /** Trusted contacts, for the send-to-buddy picker. */
    val contacts: List<ContactEntity> = emptyList(),
    /** PENDING / ACCEPTED / DECLINED for this version's proposal; null when none was sent. */
    val proposalStatus: String? = null,
    /** Normalised phone the current version's proposal was sent to; null when none was sent. */
    val proposalBuddyPhone: String? = null,
    /** The buddy's uid once they accept; kept so mirror updates never wipe it. */
    val proposalBuddyUid: String? = null,
    /** True while a buddy request is being sent. */
    val sendingBuddy: Boolean = false,
    /** Current attempt's proposal doc id (new id per send). */
    val proposalId: String? = null,
    /** Active Required buddy precautions (R-01/R-05/R-07/R-12) on this version. */
    val requiredBuddyRuleIds: List<String> = emptyList(),
    /** This version's compiled precautions — the plan's protocol. */
    val precautions: List<com.barsentinel.data.local.PrecautionEntity> = emptyList(),
    /** Designated second contact's name, when the plan has one. */
    val secondContactName: String? = null,
    /** The advocate's own phone, so the picker can disable their own row. */
    val ownPhone: String? = null,
    /** LIVE past expected end + grace: the plan is being expired, sharing stops. */
    val isPastEndAndGrace: Boolean = false,
    /** Practice send in its visible waiting window, before the practice buddy accepts. */
    val practiceWaiting: Boolean = false,
    /** Practice plan deleted whole; the screen leaves at once. */
    val deleted: Boolean = false
) {
    /** True when "go live anyway" must not bypass buddy acceptance. */
    val requiresBuddyAcceptance: Boolean get() = requiredBuddyRuleIds.isNotEmpty()
}

/** A guard refusal with honest, specific copy for the screen. */
private class PlanActionException(val uiMessage: UiMessage) : Exception()

/**
 * Envelope detail actions (Feature 1). Every action writes the Room change
 * and its timeline event in one [withTransaction] block, and records the
 * chain-head anchor only after the transaction commits, from the returned
 * event — the same pattern as CompileViewModel.savePlan. The anchor is
 * never touched inside the transaction: SharedPreferences is not part of
 * it, so an anchor written mid-transaction could point at an event that
 * was rolled back.
 *
 * Each action re-checks its [EnvelopeLifecycle] guard inside the
 * transaction, so a stale screen cannot write a forbidden transition.
 *
 * Buddy (spec §11): sending a proposal writes a Firestore document the
 * buddy's phone observes, and every successful Room action also updates
 * the Firestore status mirror best-effort — a mirror failure never
 * blocks the UI or the local state, because Room is the truth and
 * Firestore persists offline. The proposal is observed live: when it
 * becomes ACCEPTED this screen stops asking for re-acceptance for this
 * version, and when it becomes DECLINED the screen offers to send again.
 */
class EnvelopeDetailViewModel(
    private val envelopeId: String,
    private val database: BarSentinelDatabase,
    private val envelopeDao: EnvelopeDao,
    private val timelineWriter: TimelineWriter,
    private val contactDao: ContactDao,
    private val checkInDao: CheckInDao,
    private val acceptanceDao: AcceptanceDao,
    private val userDao: UserDao,
    private val authRepository: AuthRepository,
    private val buddyRepository: BuddyRepository,
    private val chainHeadAnchor: ChainHeadAnchor? = null,
    private val settingsStore: SettingsStore? = null,
    private val compilerDao: CompilerDao? = null,
    private val locationSharingStore: LocationSharingStore? = null,
    private val appContext: Context? = null
) : ViewModel() {

    private val _state = MutableStateFlow(EnvelopeDetailUiState())
    val state: StateFlow<EnvelopeDetailUiState> = _state.asStateFlow()

    /** The advocate's own phone from their profile; null until it loads or is not set. */
    private var advocatePhone: String? = null

    /** (id, version, buddyId) of the last envelope version buddy/acceptance were loaded for. */
    private var loadedBuddyKey: Triple<String, Int, String?>? = null

    /** Live observation of the current version's proposal; cancelled when the version changes. */
    private var proposalJob: Job? = null

    /** Proposal doc currently observed; stale emissions for a switched buddy are ignored. */
    private var observedProposalId: String? = null

    /** (id, version) an expiry transition is already running for. */
    private var expiringKey: Pair<String, Int>? = null

    init {
        viewModelScope.launch {
            envelopeDao.getAllVersions(envelopeId).collect { versions ->
                // Owner check: another account's plan reads as not found.
                val uid = authRepository.currentUser()?.uid
                val latest = versions.firstOrNull()
                    ?.takeIf { uid != null && it.ownerId == uid }
                val pastEnd = latest != null && EnvelopeLifecycle.isPastEndAndGrace(
                    latest.status, latest.expectedEndEpochMillis,
                    latest.graceMinutes, System.currentTimeMillis()
                )
                _state.update {
                    it.copy(
                        envelope = latest,
                        isLoading = false,
                        isPastEndAndGrace = pastEnd
                    )
                }
                if (latest != null) {
                    val key = Triple(latest.id, latest.version, latest.buddyId)
                    if (key != loadedBuddyKey) {
                        loadedBuddyKey = key
                        loadBuddyAndAcceptance(latest)
                        observeProposalFor(latest)
                    }
                    // No silent forever-LIVE: past end + grace the plan
                    // expires (sharing stops with the status change).
                    if (pastEnd) expireIfOverdue(latest)
                }
            }
        }
        // Check-in/timeline collectors are owner-scoped: they only run
        // once the envelope is confirmed to belong to this account, so
        // another account's plan leaks no counts or events here.
        viewModelScope.launch {
            val uid = authRepository.currentUser()?.uid ?: return@launch
            val owned = runCatching {
                envelopeDao.getAllVersions(envelopeId).first().firstOrNull()
            }.getOrNull()?.takeIf { it.ownerId == uid } ?: return@launch
            launch {
                checkInDao.getByEnvelope(owned.id).collect { checkIns ->
                    _state.update {
                        it.copy(
                            checkInCount = checkIns.size,
                            lastCheckInEpochMillis =
                                checkIns.lastOrNull()?.timestampEpochMillis
                        )
                    }
                }
            }
            launch {
                database.timelineDao().getByEnvelope(owned.id).collect { events ->
                    _state.update {
                        it.copy(recentEvents = events.takeLast(4).reversed())
                    }
                }
            }
        }
        viewModelScope.launch {
            // Owner-scoped: the buddy picker only ever sees this
            // account's contacts.
            val uid = authRepository.currentUser()?.uid
            if (uid == null) {
                _state.update { it.copy(contacts = emptyList()) }
            } else {
                contactDao.getAllForOwner(uid).collect { contacts ->
                    _state.update { it.copy(contacts = contacts) }
                }
            }
        }
        viewModelScope.launch {
            // The advocate's own phone, for the buddy-call fields on the
            // mirror and the self-buddy guard. Profile first, then the
            // per-account own-phone setting.
            val uid = authRepository.currentUser()?.uid
            advocatePhone = uid?.let { userDao.getById(it)?.phone }
                ?.takeIf { it.isNotBlank() }
                ?: uid?.let { settingsStore?.ownPhone(it) }
                    ?.takeIf { it.isNotBlank() }
            _state.update { it.copy(ownPhone = advocatePhone) }
        }
    }

    /**
     * Acceptance counts only for the CURRENT buddy on this exact
     * version: a row from a previous buddy (before a switch, R-12) or
     * for another version never counts. Rows store the buddy's uid;
     * the Home fallback stores the contact id, so either identity
     * matching the current buddy counts, and a known proposal phone
     * that is not the current buddy's phone voids the match.
     */
    private suspend fun computeHasAcceptance(envelope: EnvelopeEntity): Boolean {
        if (envelope.isPractice) {
            // Only the practice buddy's acceptance counts here, and
            // it counts nowhere else (PracticeMode keeps them apart).
            return acceptanceDao
                .getByEnvelopeVersion(envelope.id, envelope.version)
                .any { acceptance ->
                    PracticeMode.isPracticeAcceptance(
                        isPractice = true,
                        envelopeBuddyId = envelope.buddyId,
                        acceptanceBuddyId = acceptance.buddyId,
                        decision = acceptance.decision
                    )
                }
        }
        val stateValue = _state.value
        if (stateValue.proposalStatus == ProposalStatus.ACCEPTED &&
            stateValue.proposalBuddyPhone != null
        ) {
            val buddy = envelope.buddyId?.let {
                contactDao.getByIdOwned(it, envelope.ownerId)
            }
            if (buddy == null ||
                PhoneNormalization.normalize(buddy.phone) ==
                stateValue.proposalBuddyPhone
            ) {
                return true
            }
        }
        val buddy = envelope.buddyId?.let {
            contactDao.getByIdOwned(it, envelope.ownerId)
        }
        val proposalPhone = stateValue.proposalBuddyPhone
        if (proposalPhone != null && buddy != null &&
            PhoneNormalization.normalize(buddy.phone) != proposalPhone
        ) {
            return false
        }
        val acceptances =
            acceptanceDao.getByEnvelopeVersion(envelope.id, envelope.version)
        return acceptances.any { acceptance ->
            acceptance.decision == "ACCEPTED" &&
                (acceptance.buddyId == stateValue.proposalBuddyUid ||
                    acceptance.buddyId == envelope.buddyId)
        }
    }

    /** Active Required buddy precaution rule ids stored for this version. */
    private suspend fun requiredBuddyRules(envelope: EnvelopeEntity): List<String> {
        val precautions = compilerDao
            ?.getPrecautionsList(envelope.id, envelope.version)
            ?: return emptyList()
        return precautions
            .filter {
                it.state == "ACTIVE" &&
                    it.ruleId in EnvelopeLifecycle.REQUIRED_BUDDY_RULES
            }
            .map { it.ruleId }
            .sorted()
    }

    /**
     * LIVE past expected end + grace -> EXPIRED, once per version.
     * The mirror is cleared of location/SOS and sharing stops with the
     * status change; a failed clear leaves a pending-clear marker so
     * the sweep keeps retrying instead of leaking coordinates.
     */
    private fun expireIfOverdue(envelope: EnvelopeEntity) {
        if (!EnvelopeLifecycle.isPastEndAndGrace(
                envelope.status, envelope.expectedEndEpochMillis,
                envelope.graceMinutes, System.currentTimeMillis()
            )
        ) return
        val key = envelope.id to envelope.version
        if (expiringKey == key) return
        expiringKey = key
        viewModelScope.launch {
            val expired = runCatching {
                val uid = authRepository.currentUser()?.uid
                    ?: return@runCatching false
                val event = database.withTransaction {
                    val fresh = envelopeDao.getLatestVersion(envelope.id)
                        ?: return@withTransaction null
                    if (fresh.ownerId != uid || fresh.version != envelope.version ||
                        !EnvelopeLifecycle.isPastEndAndGrace(
                            fresh.status, fresh.expectedEndEpochMillis,
                            fresh.graceMinutes, System.currentTimeMillis()
                        )
                    ) {
                        return@withTransaction null
                    }
                    envelopeDao.update(
                        fresh.copy(status = EnvelopeLifecycle.EXPIRED)
                    )
                    timelineWriter.recordEvent(
                        envelopeId = fresh.id,
                        eventType = "EXPIRED",
                        canonicalPayload = TimelineChain.statusPayload(
                            EnvelopeLifecycle.EXPIRED,
                            "Expected end and grace passed without closing"
                        )
                    )
                } ?: return@runCatching false
                chainHeadAnchor?.put(event.envelopeId, event.sequence, event.eventHash)
                true
            }.getOrDefault(false)
            if (expired) {
                _state.update {
                    it.copy(
                        isPastEndAndGrace = true,
                        confirmation = UiMessage.Res(R.string.plan_expired_confirmation)
                    )
                }
                pushMirror(
                    mirrorFor(
                        envelope = envelope,
                        status = EnvelopeLifecycle.EXPIRED,
                        lastCheckInAt = _state.value.lastCheckInEpochMillis,
                        nextCheckInDue = null
                    ),
                    clearLocation = true,
                    clearSos = true,
                    isPractice = envelope.isPractice
                )
            }
        }
    }

    private fun loadBuddyAndAcceptance(envelope: EnvelopeEntity) {
        viewModelScope.launch {
            // Owner-checked reads: another account's contact reads as absent.
            val buddy = envelope.buddyId?.let {
                contactDao.getByIdOwned(it, envelope.ownerId)
            }
            val second = envelope.secondContactId?.let {
                contactDao.getByIdOwned(it, envelope.ownerId)
            }
            val required = requiredBuddyRules(envelope)
            val precautions = compilerDao
                ?.getPrecautionsList(envelope.id, envelope.version)
                ?.filter { it.state == "ACTIVE" }
                ?: emptyList()
            val accepted = computeHasAcceptance(envelope)
            _state.update {
                // A version/buddy change since the load started makes
                // these values stale; the newer load wins.
                if (it.envelope?.id != envelope.id ||
                    it.envelope?.version != envelope.version ||
                    it.envelope?.buddyId != envelope.buddyId
                ) {
                    it
                } else {
                    it.copy(
                        buddyName = buddy?.name,
                        buddyPhone = buddy?.phone,
                        secondContactName = second?.name,
                        requiredBuddyRuleIds = required,
                        precautions = precautions,
                        hasAcceptance = accepted
                    )
                }
            }
        }
    }

    /**
     * Observes the proposal for this exact envelope version. The document
     * id is deterministic ("<envelopeId>-v<version>"), so the advocate
     * needs no stored id to find it again.
     *
     * When the proposal becomes ACCEPTED, the re-acceptance-pending state
     * for this version clears: [EnvelopeDetailUiState.hasAcceptance] is
     * what the go-live warning and the LIVE banner read, and a new
     * version starts pending again because it has no acceptance of its
     * own. Acceptance is also written as a durable local
     * [com.barsentinel.data.local.AcceptanceEntity] row, so the record
     * survives an app restart — not just the in-session flag.
     */
    private fun observeProposalFor(
        envelope: EnvelopeEntity,
        proposalIdOverride: String? = null
    ) {
        proposalJob?.cancel()
        if (!PracticeMode.usesFirestore(envelope.isPractice)) {
            // No proposal document exists for a practice plan, ever.
            observedProposalId = null
            _state.update {
                it.copy(
                    proposalStatus = null,
                    proposalBuddyPhone = null,
                    proposalBuddyUid = null
                )
            }
            return
        }
        val proposalId = proposalIdOverride ?: _state.value.proposalId
            ?: settingsStore?.proposalId(envelope.id, envelope.version)
            ?: proposalIdFor(envelope)
        observedProposalId = proposalId
        proposalJob = viewModelScope.launch {
            buddyRepository.observeProposal(proposalId).collect { proposal ->
                // Stale emission for a superseded/switched proposal, or a
                // document that is not this envelope/version/advocate:
                // never let it set acceptance for the current buddy.
                if (observedProposalId != proposalId) return@collect
                if (proposal != null &&
                    (proposal.envelopeId != envelope.id ||
                        proposal.version != envelope.version ||
                        proposal.advocateUid != envelope.ownerId)
                ) {
                    return@collect
                }
                val currentProposal = proposal
                if (currentProposal == null) {
                    _state.update {
                        it.copy(
                            proposalStatus = null,
                            proposalBuddyPhone = null,
                            proposalBuddyUid = null
                        )
                    }
                } else {
                    // Durable local record of the decision on this exact
                    // version — DECLINED included. A decline is stored
                    // under a suffixed key: the acceptance table's key
                    // is (envelope, version, buddy), so a plain decline
                    // row would block recording a later acceptance by
                    // the same buddy on a resent proposal.
                    if (currentProposal.status == ProposalStatus.ACCEPTED ||
                        currentProposal.status == ProposalStatus.DECLINED
                    ) {
                        val decidedBuddyKey = currentProposal.buddyUid
                            ?: envelope.buddyId
                            ?: currentProposal.buddyPhone
                        val rowKey = if (
                            currentProposal.status == ProposalStatus.DECLINED
                        ) {
                            "$decidedBuddyKey#DECLINED"
                        } else {
                            decidedBuddyKey
                        }
                        val existing = acceptanceDao.getByEnvelopeVersion(
                            envelope.id, envelope.version
                        )
                        if (existing.none {
                                it.decision == currentProposal.status &&
                                    it.buddyId == rowKey
                            }
                        ) {
                            acceptanceDao.insert(
                                AcceptanceEntity(
                                    envelopeId = envelope.id,
                                    envelopeVersion = envelope.version,
                                    buddyId = rowKey,
                                    decision = currentProposal.status,
                                    timestampEpochMillis =
                                        currentProposal.decidedAtEpochMillis
                                            ?: System.currentTimeMillis()
                                )
                            )
                        }
                    }
                    if (currentProposal.status == ProposalStatus.ACCEPTED &&
                        currentProposal.buddyUid != null &&
                        _state.value.proposalBuddyUid != currentProposal.buddyUid
                    ) {
                        // Advocate binds buddyUid on the mirror (buddy
                        // cannot write it). Status fields only; location
                        // omitted, so sharing/SOS location is untouched.
                        val env = _state.value.envelope ?: envelope
                        pushMirror(
                            mirrorFor(
                                envelope = env,
                                status = env.status,
                                lastCheckInAt = _state.value.lastCheckInEpochMillis,
                                nextCheckInDue = null
                            ).copy(buddyUid = currentProposal.buddyUid),
                            isPractice = env.isPractice
                        )
                    }
                    _state.update {
                        it.copy(
                            proposalId = currentProposal.id,
                            proposalStatus = currentProposal.status,
                            proposalBuddyPhone = currentProposal.buddyPhone,
                            proposalBuddyUid = currentProposal.buddyUid
                        )
                    }
                    // Acceptance is recomputed against the current
                    // buddy identity, never set blindly from a status.
                    val env = _state.value.envelope ?: envelope
                    val accepted = computeHasAcceptance(env)
                    _state.update { it.copy(hasAcceptance = accepted) }
                }
            }
        }
    }

    /**
     * Sends this version to a trusted contact as a buddy request.
     *
     * Guards (all re-checked on fresh rows, not screen state): only a
     * DRAFT/PROPOSED plan; the contact must belong to this account
     * (the stored row is used, never the passed object's phone); a
     * valid phone; never the advocate themselves; never the plan's
     * second contact; and not again to the same buddy while their
     * request is PENDING or already ACCEPTED. Switching buddy applies
     * R-12: the old acceptance is void for this version, the mirror's
     * buddy binding is dropped, and the change is recorded as a
     * timeline event in the same transaction as the buddyId update —
     * never a silent mutation of the version row.
     *
     * A successful send is also the DRAFT -> PROPOSED transition:
     * there is no separate "propose" step, and a failed or refused
     * send leaves the plan a draft.
     *
     * On a switch the old proposal document is deleted once the new
     * one is sent (supersede), so the previous buddy can no longer
     * see or answer it, and the mirror push below clears the old
     * buddyUid binding (a null buddyUid is an explicit delete in the
     * payload). If the delete fails the old request may still be
     * visible to them, but their answer cannot set acceptance here:
     * observation moves to the new proposal and acceptance is
     * identity-checked.
     */
    fun sendToBuddy(contact: ContactEntity) {
        if (_state.value.envelope?.isPractice == true) {
            // A practice plan is never sent to a real contact.
            _state.update {
                it.copy(error = UiMessage.Res(R.string.plan_error_send_status))
            }
            return
        }
        val user = authRepository.currentUser()
        if (user == null) {
            _state.update {
                it.copy(error = UiMessage.Res(R.string.envelope_detail_error_sign_in))
            }
            return
        }
        if (_state.value.sendingBuddy) return
        _state.update { it.copy(sendingBuddy = true, error = null, confirmation = null) }
        viewModelScope.launch {
            fun refuse(message: UiMessage) {
                _state.update { it.copy(sendingBuddy = false, error = message) }
            }
            val envelope = runCatching { freshEnvelope() }.getOrNull()
            if (envelope == null) {
                refuse(UiMessage.Res(R.string.envelope_detail_save_failed))
                return@launch
            }
            if (envelope.status != EnvelopeLifecycle.DRAFT &&
                envelope.status != EnvelopeLifecycle.PROPOSED
            ) {
                refuse(UiMessage.Res(R.string.plan_error_send_status))
                return@launch
            }
            val storedContact = contactDao.getByIdOwned(contact.id, user.uid)
            if (storedContact == null) {
                refuse(UiMessage.Res(R.string.plan_error_send_not_owned))
                return@launch
            }
            val buddyPhone = PhoneNormalization.normalize(storedContact.phone)
            if (!isValidPhone(buddyPhone)) {
                refuse(UiMessage.Res(R.string.plan_error_send_phone))
                return@launch
            }
            val ownPhone = advocatePhone
                ?: userDao.getById(user.uid)?.phone?.takeIf { it.isNotBlank() }
                ?: settingsStore?.ownPhone(user.uid)?.takeIf { it.isNotBlank() }
            if (ownPhone != null &&
                PhoneNormalization.normalize(ownPhone) == buddyPhone
            ) {
                refuse(UiMessage.Res(R.string.plan_error_send_self))
                return@launch
            }
            if (storedContact.id == envelope.secondContactId) {
                refuse(UiMessage.Res(R.string.plan_error_send_second_contact))
                return@launch
            }
            val stateValue = _state.value
            val currentBuddyPhone = stateValue.proposalBuddyPhone
                ?: envelope.buddyId?.let {
                    contactDao.getByIdOwned(it, envelope.ownerId)?.phone
                }?.let { PhoneNormalization.normalize(it) }
            if (currentBuddyPhone == buddyPhone) {
                when (stateValue.proposalStatus) {
                    ProposalStatus.PENDING -> {
                        refuse(UiMessage.Res(R.string.plan_error_send_same_buddy))
                        return@launch
                    }
                    ProposalStatus.ACCEPTED -> {
                        refuse(UiMessage.Res(R.string.plan_error_send_accepted))
                        return@launch
                    }
                }
            }
            val switchedBuddy = currentBuddyPhone != null &&
                currentBuddyPhone != buddyPhone
            // The proposal being superseded on a switch, captured
            // before the new send overwrites the stored id.
            val supersededProposalId = if (switchedBuddy) {
                stateValue.proposalId
                    ?: settingsStore?.proposalId(envelope.id, envelope.version)
            } else {
                null
            }
            val proposal = Proposal(
                // New doc id per attempt: a re-send never overwrites an
                // answered (declined) proposal; answer-once holds.
                id = proposalIdFor(envelope) + "-" + UUID.randomUUID().toString(),
                envelopeId = envelope.id,
                version = envelope.version,
                advocateUid = user.uid,
                advocateName = user.displayName ?: user.email,
                buddyPhone = buddyPhone,
                buddyUid = null,
                envelopeType = envelope.type,
                areaLabel = envelope.areaLabel,
                startEpochMillis = envelope.startEpochMillis,
                expectedEndEpochMillis = envelope.expectedEndEpochMillis,
                intervalMinutes = envelope.intervalMinutes,
                graceMinutes = envelope.graceMinutes,
                tier = envelope.tier,
                status = ProposalStatus.PENDING,
                createdAtEpochMillis = System.currentTimeMillis()
            )
            when (val result = buddyRepository.sendProposal(proposal)) {
                is BuddyResult.Ok -> {
                    // Record who this version was sent to — the
                    // contact's local id (buddyId is a contact id
                    // everywhere it is read back), never the buddy's
                    // Firebase uid — with a timeline event, atomically.
                    runCatching {
                        val event = database.withTransaction {
                            val fresh = envelopeDao.getLatestVersion(envelope.id)
                            if (fresh == null || fresh.ownerId != user.uid ||
                                fresh.version != envelope.version ||
                                (fresh.buddyId == storedContact.id &&
                                    fresh.status != EnvelopeLifecycle.DRAFT)
                            ) {
                                null
                            } else {
                                // The send itself proposes the plan:
                                // DRAFT -> PROPOSED lands in the same
                                // transaction as the buddy assignment.
                                val proposing =
                                    fresh.status == EnvelopeLifecycle.DRAFT
                                val newStatus = if (proposing) {
                                    EnvelopeLifecycle.PROPOSED
                                } else {
                                    fresh.status
                                }
                                envelopeDao.update(
                                    fresh.copy(
                                        buddyId = storedContact.id,
                                        status = newStatus
                                    )
                                )
                                timelineWriter.recordEvent(
                                    envelopeId = fresh.id,
                                    eventType = if (proposing) {
                                        TimelineChain.PROPOSED
                                    } else {
                                        "BUDDY_CHANGED"
                                    },
                                    canonicalPayload = TimelineChain.statusPayload(
                                        newStatus,
                                        when {
                                            proposing -> "Proposed to buddy"
                                            switchedBuddy ->
                                                "Buddy changed; previous acceptance " +
                                                    "void for this version (R-12)"
                                            else -> "Buddy request sent"
                                        }
                                    )
                                )
                            }
                        }
                        if (event != null) {
                            chainHeadAnchor?.put(
                                event.envelopeId, event.sequence, event.eventHash
                            )
                        }
                    }
                    settingsStore?.saveProposalId(
                        envelope.id, envelope.version, proposal.id
                    )
                    _state.update {
                        it.copy(
                            sendingBuddy = false,
                            proposalId = proposal.id,
                            // R-12: a switch voids the old acceptance
                            // and the old buddy binding at once.
                            proposalBuddyUid = null,
                            hasAcceptance = if (switchedBuddy) {
                                false
                            } else {
                                it.hasAcceptance
                            },
                            proposalStatus = ProposalStatus.PENDING,
                            proposalBuddyPhone = proposal.buddyPhone,
                            buddyName = storedContact.name,
                            buddyPhone = storedContact.phone,
                            confirmation = if (switchedBuddy) {
                                UiMessage.Res(R.string.plan_buddy_switched)
                            } else {
                                UiMessage.Res(
                                    R.string.envelope_detail_request_sent,
                                    listOf(storedContact.name)
                                )
                            }
                        )
                    }
                    observeProposalFor(envelope, proposal.id)
                    // Mirror carries grace + expected end + status for
                    // the buddy. On a switch the old buddy's binding
                    // and any stale location are cleared.
                    pushMirror(
                        mirrorFor(
                            envelope = envelope.copy(buddyId = storedContact.id),
                            status = if (envelope.status == EnvelopeLifecycle.DRAFT) {
                                EnvelopeLifecycle.PROPOSED
                            } else {
                                envelope.status
                            },
                            lastCheckInAt = _state.value.lastCheckInEpochMillis,
                            nextCheckInDue = null
                        ).copy(buddyUid = null),
                        clearLocation = switchedBuddy,
                        clearSos = switchedBuddy,
                        isPractice = envelope.isPractice
                    )
                    // Supersede: delete the previous buddy's proposal
                    // so they can no longer see or answer it. Best
                    // effort after the new request has landed; a
                    // failure leaves it readable by them, but their
                    // answer cannot set acceptance (see above).
                    if (supersededProposalId != null &&
                        supersededProposalId != proposal.id
                    ) {
                        runCatching {
                            buddyRepository.deleteProposal(supersededProposalId)
                        }
                    }
                }
                is BuddyResult.Failed -> {
                    _state.update {
                        it.copy(
                            sendingBuddy = false,
                            error = UiMessage.Text(result.message)
                        )
                    }
                }
            }
        }
    }

    /**
     * Sends a practice plan to the practice buddy. Local only: no
     * Firestore proposal, no mirror, no contact is touched. The plan
     * moves DRAFT -> PROPOSED with a practice-tagged timeline event,
     * the screen shows the waiting state for a few seconds, then the
     * practice buddy's acceptance is recorded as a local row (sentinel
     * buddy id) with its own timeline event. Leaving the screen
     * mid-wait cancels the acceptance; the plan stays PROPOSED and
     * the send door is offered again, so nothing is half-claimed.
     * Closing or revising the plan during the wait also stops the
     * acceptance: it only lands on the same version, still proposed.
     */
    fun sendToPracticeBuddy() {
        if (_state.value.practiceWaiting || _state.value.sendingBuddy) return
        viewModelScope.launch {
            val envelope = runCatching { freshEnvelope() }.getOrNull()
            if (envelope == null || !envelope.isPractice) {
                _state.update {
                    it.copy(
                        error = UiMessage.Res(R.string.plan_error_send_status)
                    )
                }
                return@launch
            }
            val alreadyAccepted = computeHasAcceptance(envelope)
            if (!PracticeMode.canSendToPracticeBuddy(
                    isPractice = true,
                    status = envelope.status,
                    hasPracticeAcceptance = alreadyAccepted,
                    waiting = false
                )
            ) {
                _state.update {
                    it.copy(
                        hasAcceptance = alreadyAccepted,
                        error = if (alreadyAccepted) {
                            null
                        } else {
                            UiMessage.Res(R.string.plan_error_send_status)
                        },
                        confirmation = if (alreadyAccepted) {
                            UiMessage.Res(
                                R.string.practice_accepted_confirmation
                            )
                        } else {
                            null
                        }
                    )
                }
                return@launch
            }
            _state.update {
                it.copy(
                    practiceWaiting = true,
                    error = null,
                    confirmation = null
                )
            }
            val sent = runCatching {
                val event = database.withTransaction {
                    val fresh = freshEnvelope()
                    check(fresh.isPractice && fresh.version == envelope.version) {
                        "Practice plan changed while sending"
                    }
                    check(
                        fresh.status == EnvelopeLifecycle.DRAFT ||
                            fresh.status == EnvelopeLifecycle.PROPOSED
                    ) {
                        "Cannot send a practice plan in status ${fresh.status}"
                    }
                    envelopeDao.update(
                        fresh.copy(
                            buddyId = PracticeMode.BUDDY_ID,
                            status = EnvelopeLifecycle.PROPOSED
                        )
                    )
                    timelineWriter.recordEvent(
                        envelopeId = fresh.id,
                        eventType = TimelineChain.PROPOSED,
                        canonicalPayload = TimelineChain.statusPayload(
                            EnvelopeLifecycle.PROPOSED,
                            "Practice: sent to the practice buddy " +
                                "(not a real person); nobody was contacted"
                        )
                    )
                }
                chainHeadAnchor?.put(
                    event.envelopeId, event.sequence, event.eventHash
                )
            }
            if (sent.isFailure) {
                _state.update {
                    it.copy(
                        practiceWaiting = false,
                        error = UiMessage.Res(
                            R.string.envelope_detail_save_failed
                        )
                    )
                }
                return@launch
            }
            delay(PracticeMode.ACCEPT_DELAY_MILLIS)
            val accepted = runCatching {
                val event = database.withTransaction {
                    val fresh = freshEnvelope()
                    if (!fresh.isPractice ||
                        fresh.version != envelope.version ||
                        fresh.status != EnvelopeLifecycle.PROPOSED
                    ) {
                        // Closed or revised during the wait: no
                        // acceptance lands on a plan that moved on.
                        null
                    } else {
                        acceptanceDao.insert(
                            AcceptanceEntity(
                                envelopeId = fresh.id,
                                envelopeVersion = fresh.version,
                                buddyId = PracticeMode.BUDDY_ID,
                                decision = ProposalStatus.ACCEPTED,
                                timestampEpochMillis =
                                    System.currentTimeMillis()
                            )
                        )
                        timelineWriter.recordEvent(
                            envelopeId = fresh.id,
                            eventType = "PRACTICE_ACCEPTED",
                            canonicalPayload = TimelineChain.statusPayload(
                                EnvelopeLifecycle.PROPOSED,
                                "Practice buddy accepted " +
                                    "(not a real person); nobody is watching"
                            )
                        )
                    }
                }
                if (event != null) {
                    chainHeadAnchor?.put(
                        event.envelopeId, event.sequence, event.eventHash
                    )
                }
                event != null
            }.getOrDefault(false)
            _state.update {
                it.copy(
                    practiceWaiting = false,
                    hasAcceptance = if (accepted) true else it.hasAcceptance,
                    confirmation = if (accepted) {
                        UiMessage.Res(R.string.practice_accepted_confirmation)
                    } else {
                        null
                    }
                )
            }
        }
    }

    /**
     * Deletes a practice plan whole, in one transaction: every
     * version, compiler inputs, precautions, acceptances, check-ins,
     * outbox rows, evidence rows, the incident record and the
     * timeline events (PracticeMode.DELETE_TABLES), with venue notes
     * unlinked rather than deleted. The chain-head anchor, stored
     * proposal ids and any sharing switch for the envelope are
     * cleared after the transaction commits, and evidence files the
     * deleted rows named are removed from disk. Real plans have no
     * delete path: the fresh row must be practice, checked inside
     * the transaction and again in the envelope delete query itself.
     */
    fun deletePracticePlan() {
        if (_state.value.isBusy) return
        _state.update { it.copy(isBusy = true, error = null, confirmation = null) }
        viewModelScope.launch {
            val result = runCatching {
                val envelope = freshEnvelope()
                check(envelope.isPractice) { "Not a practice plan" }
                // Never under a live/escalating plan: an SOS
                // recording could still be saving into the vault
                // bound to this envelope. Close first, then delete.
                check(
                    envelope.status != EnvelopeLifecycle.LIVE &&
                        envelope.status != EnvelopeLifecycle.ESCALATING
                ) { "Practice plan is live" }
                val evidenceFiles = database.evidenceDao()
                    .getFileReferencesByEnvelopeOwned(envelope.id, envelope.ownerId)
                database.withTransaction {
                    val fresh = freshEnvelope()
                    check(fresh.isPractice) { "Not a practice plan" }
                    check(
                        fresh.status != EnvelopeLifecycle.LIVE &&
                            fresh.status != EnvelopeLifecycle.ESCALATING
                    ) { "Practice plan is live" }
                    database.timelineDao().deleteByEnvelope(fresh.id)
                    database.compilerDao().deleteInputsByEnvelope(fresh.id)
                    database.compilerDao().deletePrecautionsByEnvelope(fresh.id)
                    acceptanceDao.deleteByEnvelope(fresh.id)
                    checkInDao.deleteByEnvelope(fresh.id)
                    database.outboxDao().deleteByEnvelope(fresh.id)
                    database.evidenceDao()
                        .deleteByEnvelopeOwned(fresh.id, fresh.ownerId)
                    database.incidentDao()
                        .deleteByEnvelopeOwned(fresh.id, fresh.ownerId)
                    database.venueDao()
                        .clearLinkToEnvelope(fresh.id, fresh.ownerId)
                    val removed = envelopeDao.deletePracticePlan(
                        fresh.id, fresh.ownerId
                    )
                    check(removed > 0) { "Practice plan was not deleted" }
                }
                // After the commit: anchor, proposal ids, sharing
                // switch and evidence files for the deleted plan.
                chainHeadAnchor?.remove(envelope.id)
                settingsStore?.clearProposalIdsFor(envelope.id)
                locationSharingStore?.remove(envelope.id)
                appContext?.let { context ->
                    LocationSharingServiceController.stopIfNoOtherSharing(
                        context, envelope.id
                    )
                    val filesRoot = context.filesDir.canonicalPath
                    evidenceFiles.filter { it.isNotBlank() }.forEach { path ->
                        val file = File(path)
                        if (file.canonicalPath.startsWith(filesRoot)) {
                            file.delete()
                        }
                    }
                }
            }
            if (result.isSuccess) {
                _state.update { it.copy(isBusy = false, deleted = true) }
            } else {
                _state.update {
                    it.copy(
                        isBusy = false,
                        error = UiMessage.Res(
                            R.string.envelope_detail_save_failed
                        )
                    )
                }
            }
        }
    }

    /** A phone the buddy can actually be matched on: 10–15 digits. */
    private fun isValidPhone(normalized: String): Boolean {
        val digits = normalized.filter { it.isDigit() }
        return digits.length in 10..15
    }

    /**
     * PROPOSED -> LIVE. The buddy watches the mirror, so going live is
     * visible to them.
     *
     * Enforcement lives here, not just in the warning dialog: while a
     * Required buddy precaution (R-01/R-05/R-07/R-12) is active on
     * this version, "go live anyway" cannot bypass the current
     * buddy's acceptance; R-05 also needs a designated second contact
     * distinct from the buddy. Without a Required buddy precaution,
     * going live without acceptance stays allowed. Another LIVE or
     * ESCALATING plan blocks go-live (an overdue LIVE plan is expired
     * first instead of blocking forever).
     */
    fun markLive() {
        if (_state.value.isBusy) return
        viewModelScope.launch {
            val envelope = runCatching { freshEnvelope() }.getOrNull()
            if (envelope == null) {
                _state.update {
                    it.copy(error = UiMessage.Res(R.string.envelope_detail_save_failed))
                }
                return@launch
            }
            if (!EnvelopeLifecycle.canTransition(
                    envelope.status, EnvelopeLifecycle.LIVE
                )
            ) {
                _state.update {
                    it.copy(error = UiMessage.Res(R.string.envelope_detail_save_failed))
                }
                return@launch
            }
            // One live plan at a time.
            val others = runCatching {
                envelopeDao.getLatestVersionsForOwner(envelope.ownerId).first()
            }.getOrDefault(emptyList())
                .filter { it.id != envelope.id }
            val blocking = others.firstOrNull {
                it.status == EnvelopeLifecycle.ESCALATING ||
                    (it.status == EnvelopeLifecycle.LIVE &&
                        !EnvelopeLifecycle.isPastEndAndGrace(
                            it.status, it.expectedEndEpochMillis,
                            it.graceMinutes, System.currentTimeMillis()
                        ))
            }
            if (blocking != null) {
                _state.update {
                    it.copy(error = UiMessage.Res(R.string.plan_error_other_live))
                }
                return@launch
            }
            others.filter {
                EnvelopeLifecycle.isPastEndAndGrace(
                    it.status, it.expectedEndEpochMillis,
                    it.graceMinutes, System.currentTimeMillis()
                )
            }.forEach { expireIfOverdue(it) }

            val required = requiredBuddyRules(envelope)
            _state.update { it.copy(requiredBuddyRuleIds = required) }
            if (required.isNotEmpty() && !computeHasAcceptance(envelope)) {
                _state.update {
                    it.copy(
                        hasAcceptance = false,
                        error = UiMessage.Res(
                            R.string.plan_error_required_buddy,
                            listOf(required.joinToString(", "))
                        )
                    )
                }
                return@launch
            }
            if (!envelope.isPractice && "R-05" in required) {
                val second = envelope.secondContactId?.let {
                    contactDao.getByIdOwned(it, envelope.ownerId)
                }
                val buddy = envelope.buddyId?.let {
                    contactDao.getByIdOwned(it, envelope.ownerId)
                }
                if (second == null || second.id == envelope.buddyId ||
                    (buddy != null &&
                        PhoneNormalization.normalize(second.phone) ==
                        PhoneNormalization.normalize(buddy.phone))
                ) {
                    _state.update {
                        it.copy(
                            error = UiMessage.Res(R.string.plan_error_second_contact)
                        )
                    }
                    return@launch
                }
            }
            var actedOn: EnvelopeEntity? = null
            runAction(
                confirmation = UiMessage.Res(R.string.envelope_detail_live),
                block = {
                    val fresh = freshEnvelope()
                    actedOn = fresh
                    check(
                        EnvelopeLifecycle.canTransition(
                            fresh.status, EnvelopeLifecycle.LIVE
                        )
                    ) {
                        "Cannot mark an envelope in status ${fresh.status} live"
                    }
                    envelopeDao.update(fresh.copy(status = EnvelopeLifecycle.LIVE))
                    timelineWriter.recordEvent(
                        envelopeId = fresh.id,
                        eventType = TimelineChain.LIVE,
                        canonicalPayload = TimelineChain.statusPayload(
                            EnvelopeLifecycle.LIVE, "Marked live"
                        )
                    )
                },
                mirrorUpdate = {
                    val env = actedOn ?: currentEnvelope()
                    val now = System.currentTimeMillis()
                    pushMirror(
                        mirrorFor(
                            envelope = env,
                            status = EnvelopeLifecycle.LIVE,
                            lastCheckInAt = null,
                            nextCheckInDue = now + env.intervalMinutes * 60_000L
                        ),
                        clearLocation = true,
                        clearSos = true,
                        isPractice = env.isPractice
                    )
                }
            )
        }
    }

    /** Records an app check-in. Allowed only while LIVE; the envelope status does not change. */
    fun checkIn() {
        val current = _state.value.envelope
        if (current != null && EnvelopeLifecycle.isPastEndAndGrace(
                current.status, current.expectedEndEpochMillis,
                current.graceMinutes, System.currentTimeMillis()
            )
        ) {
            expireIfOverdue(current)
            _state.update {
                it.copy(error = UiMessage.Res(R.string.plan_error_expired))
            }
            return
        }
        val now = System.currentTimeMillis()
        var actedOn: EnvelopeEntity? = null
        runAction(
            confirmation = UiMessage.Res(R.string.envelope_detail_checked_in),
            block = {
                val envelope = freshEnvelope()
                actedOn = envelope
                check(EnvelopeLifecycle.canCheckIn(envelope.status)) {
                    "Cannot check in while the envelope is ${envelope.status}"
                }
                checkInDao.insert(
                    CheckInEntity(
                        envelopeId = envelope.id,
                        timestampEpochMillis = now,
                        source = "APP",
                        // A local record, not a sent message: nothing was delivered anywhere.
                        deliveryState = "RECORDED"
                    )
                )
                timelineWriter.recordEvent(
                    envelopeId = envelope.id,
                    eventType = TimelineChain.CHECKED_IN,
                    canonicalPayload = TimelineChain.statusPayload(
                        EnvelopeLifecycle.LIVE, "Checked in from the app"
                    ),
                    timestampEpochMillis = now
                )
            },
            mirrorUpdate = {
                val envelope = actedOn ?: currentEnvelope()
                pushMirror(
                    mirrorFor(
                        envelope = envelope,
                        status = EnvelopeLifecycle.LIVE,
                        lastCheckInAt = now,
                        nextCheckInDue = now + envelope.intervalMinutes * 60_000L
                    ),
                    isPractice = envelope.isPractice
                )
            }
        )
    }

    /**
     * LIVE only: moves the expected end 30 minutes later, in place on
     * the same version. The mirror carries the new expected end, so
     * the buddy sees the extension. Limits: the plan may not span
     * more than [PlanSchedule.MAX_SPAN_MINUTES], an overdue plan
     * expires instead of extending, and an extension that takes a
     * before-dark plan after dark is refused — that changes the
     * precautions, so it must go through revise/recompile instead.
     */
    fun extend() {
        if (_state.value.isBusy) return
        viewModelScope.launch {
            val envelope = runCatching { freshEnvelope() }.getOrNull()
            if (envelope == null ||
                !EnvelopeLifecycle.canExtend(envelope.status)
            ) {
                _state.update {
                    it.copy(error = UiMessage.Res(R.string.envelope_detail_save_failed))
                }
                return@launch
            }
            val now = System.currentTimeMillis()
            if (EnvelopeLifecycle.isPastEndAndGrace(
                    envelope.status, envelope.expectedEndEpochMillis,
                    envelope.graceMinutes, now
                )
            ) {
                expireIfOverdue(envelope)
                _state.update {
                    it.copy(error = UiMessage.Res(R.string.plan_error_expired))
                }
                return@launch
            }
            val newEnd = envelope.expectedEndEpochMillis + 30 * 60_000L
            if (newEnd - envelope.startEpochMillis >
                PlanSchedule.MAX_SPAN_MINUTES * 60_000L ||
                newEnd - now > PlanSchedule.MAX_SPAN_MINUTES * 60_000L
            ) {
                _state.update {
                    it.copy(error = UiMessage.Res(R.string.plan_error_extend_limit))
                }
                return@launch
            }
            val storedAfterDark = compilerDao
                ?.getInput(envelope.id, envelope.version)
                ?.finishesAfterDark
                ?: PlanSchedule.finishesAfterDark(envelope.expectedEndEpochMillis)
            if (!storedAfterDark && PlanSchedule.finishesAfterDark(newEnd)) {
                _state.update {
                    it.copy(
                        error = UiMessage.Res(R.string.plan_error_extend_after_dark)
                    )
                }
                return@launch
            }
            var actedOn: EnvelopeEntity? = null
            runAction(
                confirmation = UiMessage.Res(R.string.envelope_detail_extended),
                block = {
                    val fresh = freshEnvelope()
                    check(EnvelopeLifecycle.canExtend(fresh.status)) {
                        "Cannot extend an envelope in status ${fresh.status}"
                    }
                    // Re-derive from the fresh row so a concurrent
                    // extend cannot be overwritten with a stale end.
                    val extended = fresh.copy(
                        expectedEndEpochMillis =
                            fresh.expectedEndEpochMillis + 30 * 60_000L
                    )
                    actedOn = extended
                    envelopeDao.update(extended)
                    timelineWriter.recordEvent(
                        envelopeId = fresh.id,
                        eventType = TimelineChain.EXTENDED,
                        canonicalPayload = TimelineChain.statusPayload(
                            EnvelopeLifecycle.LIVE,
                            "Expected end extended by 30 minutes"
                        )
                    )
                },
                mirrorUpdate = {
                    val env = actedOn ?: currentEnvelope()
                    val stateValue = _state.value
                    // Only the expected end moves: the next due stays
                    // last check-in + interval. mirrorFor carries the
                    // new expectedEndEpochMillis to the buddy.
                    val lastCheckIn = stateValue.lastCheckInEpochMillis
                        ?: env.startEpochMillis
                    pushMirror(
                        mirrorFor(
                            envelope = env,
                            status = EnvelopeLifecycle.LIVE,
                            lastCheckInAt = stateValue.lastCheckInEpochMillis,
                            nextCheckInDue =
                                lastCheckIn + env.intervalMinutes * 60_000L
                        ),
                        isPractice = env.isPractice
                    )
                }
            )
        }
    }

    /** DRAFT/PROPOSED/LIVE -> CLOSED_SAFE; ESCALATING -> CLOSED_SOS (closed after SOS). */
    fun close() {
        // Computed once in the block and reused by the mirror update: the
        // state may already hold the post-close envelope when the mirror
        // runs, so re-reading the status there could pick the wrong one.
        var closedStatus = EnvelopeLifecycle.CLOSED_SAFE
        var actedOn: EnvelopeEntity? = null
        runAction(
            confirmation = UiMessage.Res(R.string.envelope_detail_closed),
            block = {
                val envelope = freshEnvelope()
                actedOn = envelope
                check(EnvelopeLifecycle.canClose(envelope.status)) {
                    "Cannot close an envelope in status ${envelope.status}"
                }
                closedStatus = if (envelope.status == EnvelopeLifecycle.ESCALATING) {
                    EnvelopeLifecycle.CLOSED_SOS
                } else {
                    EnvelopeLifecycle.CLOSED_SAFE
                }
                val closedNote = if (closedStatus == EnvelopeLifecycle.CLOSED_SOS) {
                    "Closed after SOS"
                } else {
                    "Closed safely"
                }
                envelopeDao.update(envelope.copy(status = closedStatus))
                timelineWriter.recordEvent(
                    envelopeId = envelope.id,
                    eventType = TimelineChain.CLOSED,
                    canonicalPayload = TimelineChain.statusPayload(
                        closedStatus, closedNote
                    )
                )
            },
            mirrorUpdate = {
                val envelope = actedOn ?: currentEnvelope()
                val stateValue = _state.value
                pushMirror(
                    mirrorFor(
                        envelope = envelope,
                        status = closedStatus,
                        lastCheckInAt = stateValue.lastCheckInEpochMillis,
                        nextCheckInDue = null
                    ),
                    clearLocation = true,
                    clearSos = true,
                    isPractice = envelope.isPractice
                )
            }
        )
    }

    private fun currentEnvelope(): EnvelopeEntity =
        _state.value.envelope ?: throw IllegalStateException("Envelope not loaded yet")

    /**
     * The latest stored version, re-read inside the action transaction.
     * Lifecycle guards run on this fresh row, never on the possibly
     * stale screen state, so a transition another write already made
     * cannot be replayed or overwritten. Owner-checked: every plan
     * action refuses another account's envelope.
     */
    private suspend fun freshEnvelope(): EnvelopeEntity {
        val uid = authRepository.currentUser()?.uid
            ?: throw IllegalStateException("Nobody is signed in")
        val latest = envelopeDao.getLatestVersion(envelopeId)
            ?: throw IllegalStateException("Envelope not found")
        check(latest.ownerId == uid) { "Envelope belongs to another account" }
        return latest
    }

    /** Deterministic proposal document id: the advocate observes it later without storing the id. */
    private fun proposalIdFor(envelope: EnvelopeEntity): String = "${envelope.id}-v${envelope.version}"

    /**
     * Builds the status mirror for one envelope. SOS and location fields
     * stay null here — only SOS and the location writer write those —
     * and [pushMirror] merges with the mirror already in Firestore, so
     * a status write never wipes them. The advocate's own phone is
     * filled from the profile so the accepted buddy can call them
     * without any number being invented. A trusted contact's number
     * is never shared with the buddy: the repository deletes that
     * field on every mirror write, whatever is put here.
     */
    private fun mirrorFor(
        envelope: EnvelopeEntity,
        status: String,
        lastCheckInAt: Long?,
        nextCheckInDue: Long?
    ): EnvelopeMirror = EnvelopeMirror(
        envelopeId = envelope.id,
        advocateUid = envelope.ownerId,
        buddyUid = _state.value.proposalBuddyUid,
        status = status,
        lastCheckInAtEpochMillis = lastCheckInAt,
        nextCheckInDueEpochMillis = nextCheckInDue,
        sosAtEpochMillis = null,
        sosCategory = null,
        lastKnownLat = null,
        lastKnownLng = null,
        sharingOn = null,
        graceMinutes = envelope.graceMinutes,
        // Current expected end (extensions included) for the buddy.
        expectedEndEpochMillis = envelope.expectedEndEpochMillis,
        advocatePhone = advocatePhone,
        trustedContactPhone = _state.value.contacts
            .filter { it.phone.isNotBlank() }
            .filter { contact ->
                PhoneNormalization.normalize(contact.phone) !=
                    PhoneNormalization.normalize(_state.value.proposalBuddyPhone ?: "")
            }
            // The designated second contact first, else any other contact.
            .sortedByDescending { it.id == envelope.secondContactId }
            .firstOrNull()?.phone,
        updatedAtEpochMillis = System.currentTimeMillis()
    )

    /**
     * Best-effort status mirror write. Location fields are omitted
     * entirely unless [clearLocation] — a check-in/extend/propose can
     * never wipe or resurrect a shared/SOS fix. No read-merge race:
     * field-level merge in the repository preserves untouched fields.
     *
     * A clear that fails (close/go-live/expire/buddy-switch) leaves a
     * pending-clear marker and stops sharing locally, so the sweep
     * keeps retrying the clear and nothing republishes meanwhile. A
     * clear that lands removes the sharing switch outright.
     */
    private suspend fun pushMirror(
        mirror: EnvelopeMirror,
        clearLocation: Boolean = false,
        clearSos: Boolean = false,
        isPractice: Boolean = false
    ): Boolean {
        if (!PracticeMode.usesFirestore(isPractice)) {
            // Practice: no mirror exists and none is created. Local
            // sharing state is still dropped so nothing can publish.
            locationSharingStore?.remove(mirror.envelopeId)
            appContext?.let { context ->
                LocationSharingServiceController.stopIfNoOtherSharing(
                    context, mirror.envelopeId
                )
            }
            return true
        }
        val result = runCatching {
            buddyRepository.updateMirror(
                mirror,
                includeLocation = false,
                clearLocation = clearLocation,
                clearSos = clearSos
            )
        }.getOrNull()
        val landed = result is BuddyResult.Ok
        if (clearLocation) {
            if (landed) {
                locationSharingStore?.remove(mirror.envelopeId)
            } else {
                locationSharingStore?.markPendingClear(
                    mirror.envelopeId, mirror.advocateUid
                )
            }
            appContext?.let { context ->
                LocationSharingServiceController.stopIfNoOtherSharing(
                    context, mirror.envelopeId
                )
            }
        }
        return landed
    }

    /**
     * Runs [block] — Room change plus timeline event — in one transaction,
     * then records the anchor from the returned event once committed.
     * [mirrorUpdate] runs after success, best-effort: a mirror failure
     * never changes the confirmation or the local state.
     */
    private fun runAction(
        confirmation: UiMessage,
        block: suspend () -> TimelineEventEntity,
        mirrorUpdate: (suspend () -> Unit)? = null
    ) {
        if (_state.value.isBusy) return
        _state.update { it.copy(isBusy = true, error = null, confirmation = null) }
        viewModelScope.launch {
            runCatching {
                database.withTransaction { block() }
            }.onSuccess { event ->
                chainHeadAnchor?.put(event.envelopeId, event.sequence, event.eventHash)
                _state.update { it.copy(isBusy = false, confirmation = confirmation) }
                mirrorUpdate?.let { update ->
                    runCatching { update() }
                }
            }.onFailure { failure ->
                _state.update {
                    it.copy(
                        isBusy = false,
                        error = (failure as? PlanActionException)?.uiMessage
                            ?: UiMessage.Res(R.string.envelope_detail_save_failed)
                    )
                }
            }
        }
    }
}

class EnvelopeDetailViewModelFactory(
    private val container: AppContainer,
    private val envelopeId: String,
    /**
     * Application context, for the location-sharing pending-clear
     * marker and stopping the sharing service on close/go-live/expire.
     * The detail screen must pass context.applicationContext here;
     * without it those local stops cannot run from the ViewModel.
     */
    private val appContext: Context? = null
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(EnvelopeDetailViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return EnvelopeDetailViewModel(
            envelopeId = envelopeId,
            database = container.database,
            envelopeDao = container.database.envelopeDao(),
            timelineWriter = TimelineWriter(container.database.timelineDao()),
            contactDao = container.database.contactDao(),
            checkInDao = container.database.checkInDao(),
            acceptanceDao = container.database.acceptanceDao(),
            userDao = container.database.userDao(),
            authRepository = container.authRepository,
            buddyRepository = container.buddyRepository,
            chainHeadAnchor = container.chainHeadAnchor,
            settingsStore = container.settingsStore,
            compilerDao = container.compilerDao,
            locationSharingStore = appContext?.let { LocationSharingStore(it) },
            appContext = appContext
        ) as T
    }
}
