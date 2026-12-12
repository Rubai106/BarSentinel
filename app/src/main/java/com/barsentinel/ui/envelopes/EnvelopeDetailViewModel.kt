package com.barsentinel.ui.envelopes
import com.barsentinel.ui.UiMessage
import com.barsentinel.R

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
import com.barsentinel.data.local.ContactDao
import com.barsentinel.data.local.ContactEntity
import com.barsentinel.data.local.EnvelopeDao
import com.barsentinel.data.local.EnvelopeEntity
import com.barsentinel.data.local.TimelineEventEntity
import com.barsentinel.data.local.TimelineWriter
import com.barsentinel.data.local.UserDao
import com.barsentinel.data.settings.SettingsStore
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.buddy.EnvelopeMirror
import com.barsentinel.domain.buddy.PhoneNormalization
import com.barsentinel.domain.buddy.Proposal
import com.barsentinel.domain.buddy.ProposalStatus
import com.barsentinel.domain.envelope.EnvelopeLifecycle
import com.barsentinel.domain.timeline.TimelineChain
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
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
    /** Current attempt's proposal doc id (new id per send/resend). */
    val proposalId: String? = null
)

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
    private val settingsStore: SettingsStore? = null
) : ViewModel() {

    private val _state = MutableStateFlow(EnvelopeDetailUiState())
    val state: StateFlow<EnvelopeDetailUiState> = _state.asStateFlow()

    /** The advocate's own phone from their profile; null until it loads or is not set. */
    private var advocatePhone: String? = null

    /** (id, version, buddyId) of the last envelope version buddy/acceptance were loaded for. */
    private var loadedBuddyKey: Triple<String, Int, String?>? = null

    /** Live observation of the current version's proposal; cancelled when the version changes. */
    private var proposalJob: Job? = null

    /** The contact the current proposal was sent to, so it can be resent (same document id). */
    private var lastSentContact: ContactEntity? = null

    init {
        viewModelScope.launch {
            envelopeDao.getAllVersions(envelopeId).collect { versions ->
                // Owner check: another account's plan reads as not found.
                val uid = authRepository.currentUser()?.uid
                val latest = versions.firstOrNull()
                    ?.takeIf { uid != null && it.ownerId == uid }
                _state.update { it.copy(envelope = latest, isLoading = false) }
                if (latest != null) {
                    val key = Triple(latest.id, latest.version, latest.buddyId)
                    if (key != loadedBuddyKey) {
                        loadedBuddyKey = key
                        loadBuddyAndAcceptance(latest)
                        observeProposalFor(latest)
                    }
                }
            }
        }
        viewModelScope.launch {
            checkInDao.getByEnvelope(envelopeId).collect { checkIns ->
                _state.update {
                    it.copy(
                        checkInCount = checkIns.size,
                        lastCheckInEpochMillis = checkIns.lastOrNull()?.timestampEpochMillis
                    )
                }
            }
        }
        viewModelScope.launch {
            database.timelineDao().getByEnvelope(envelopeId).collect { events ->
                _state.update { it.copy(recentEvents = events.takeLast(4).reversed()) }
            }
        }
        viewModelScope.launch {
            // Owner-scoped: the buddy picker and mirror trusted-contact
            // phone only ever see this account's contacts.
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
            // mirror. Loaded once; a profile edit afterwards is picked
            // up the next time the mirror is written.
            val uid = authRepository.currentUser()?.uid
            advocatePhone = uid?.let { userDao.getById(it)?.phone }
                ?.takeIf { it.isNotBlank() }
        }
    }

    private fun loadBuddyAndAcceptance(envelope: EnvelopeEntity) {
        viewModelScope.launch {
            val buddy = envelope.buddyId?.let { contactDao.getById(it) }
            val acceptances = acceptanceDao.getByEnvelopeVersion(envelope.id, envelope.version)
            _state.update {
                it.copy(
                    buddyName = buddy?.name,
                    buddyPhone = buddy?.phone,
                    hasAcceptance = acceptances.any { acceptance -> acceptance.decision == "ACCEPTED" }
                )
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
        val proposalId = proposalIdOverride ?: _state.value.proposalId
            ?: settingsStore?.proposalId(envelope.id, envelope.version)
            ?: proposalIdFor(envelope)
        proposalJob = viewModelScope.launch {
            buddyRepository.observeProposal(proposalId).collect { proposal ->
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
                    // Durable record: when the proposal becomes ACCEPTED,
                    // write the local acceptance row for this exact version
                    // (guarded, so a re-delivered snapshot cannot duplicate it).
                    if (currentProposal.status == ProposalStatus.ACCEPTED) {
                        val acceptedBuddyUid = currentProposal.buddyUid
                        if (acceptedBuddyUid != null) {
                            val existing = acceptanceDao.getByEnvelopeVersion(
                                envelope.id, envelope.version
                            )
                            if (existing.none { it.decision == "ACCEPTED" && it.buddyId == acceptedBuddyUid }) {
                                acceptanceDao.insert(
                                    AcceptanceEntity(
                                        envelopeId = envelope.id,
                                        envelopeVersion = envelope.version,
                                        buddyId = acceptedBuddyUid,
                                        decision = "ACCEPTED",
                                        timestampEpochMillis = currentProposal.decidedAtEpochMillis
                                            ?: System.currentTimeMillis()
                                    )
                                )
                            }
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
                            ).copy(buddyUid = currentProposal.buddyUid)
                        )
                    }
                    val stateValue = _state.value
                    _state.update {
                        it.copy(
                            proposalId = currentProposal.id,
                            proposalStatus = currentProposal.status,
                            proposalBuddyPhone = currentProposal.buddyPhone,
                            proposalBuddyUid = currentProposal.buddyUid,
                            hasAcceptance = if (currentProposal.status == ProposalStatus.ACCEPTED) {
                                true
                            } else {
                                stateValue.hasAcceptance
                            }
                        )
                    }
                }
            }
        }
    }

    /** Sends this version to a trusted contact as a buddy request. */
    fun sendToBuddy(contact: ContactEntity) {
        val envelope = _state.value.envelope ?: return
        val user = authRepository.currentUser()
        if (user == null) {
            _state.update { it.copy(error = UiMessage.Res(R.string.envelope_detail_error_sign_in)) }
            return
        }
        if (_state.value.sendingBuddy) return
        _state.update { it.copy(sendingBuddy = true, error = null, confirmation = null) }
        viewModelScope.launch {
            val proposal = Proposal(
                // New doc id per attempt: resend never overwrites an
                // answered (declined) proposal; answer-once holds.
                id = proposalIdFor(envelope) + "-" + UUID.randomUUID().toString(),
                envelopeId = envelope.id,
                version = envelope.version,
                advocateUid = user.uid,
                advocateName = user.displayName ?: user.email,
                buddyPhone = PhoneNormalization.normalize(contact.phone),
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
                    lastSentContact = contact
                    // Record who this version was sent to: the contact's
                    // local id (buddyId is a contact id everywhere it is
                    // read back), never the buddy's Firebase uid.
                    runCatching {
                        val fresh = envelopeDao.getLatestVersion(envelope.id)
                        if (fresh != null && fresh.version == envelope.version &&
                            fresh.buddyId != contact.id
                        ) {
                            envelopeDao.update(fresh.copy(buddyId = contact.id))
                        }
                    }
                    settingsStore?.saveProposalId(envelope.id, envelope.version, proposal.id)
                    _state.update {
                        it.copy(
                            sendingBuddy = false,
                            proposalId = proposal.id,
                            proposalBuddyUid = null,
                            proposalStatus = ProposalStatus.PENDING,
                            proposalBuddyPhone = proposal.buddyPhone,
                            confirmation = UiMessage.Res(R.string.envelope_detail_request_sent, listOf(contact.name))
                        )
                    }
                    observeProposalFor(envelope, proposal.id)
                    // Mirror carries grace + status for the buddy.
                    pushMirror(
                        mirrorFor(
                            envelope = envelope,
                            status = envelope.status,
                            lastCheckInAt = _state.value.lastCheckInEpochMillis,
                            nextCheckInDue = null
                        )
                    )
                }
                is BuddyResult.Failed -> {
                    _state.update { it.copy(sendingBuddy = false, error = UiMessage.Text(result.message)) }
                }
            }
        }
    }

    /** Re-sends as a NEW proposal document (answer-once preserved). */
    fun resendToBuddy() {
        val contact = lastSentContact ?: _state.value.contacts.firstOrNull { candidate ->
            PhoneNormalization.normalize(candidate.phone) ==
                _state.value.proposalBuddyPhone
        } ?: return
        sendToBuddy(contact)
    }

    /** DRAFT -> PROPOSED. */
    fun propose() {
        var actedOn: EnvelopeEntity? = null
        runAction(
            confirmation = UiMessage.Res(R.string.envelope_detail_plan_proposed),
            block = {
                val envelope = freshEnvelope()
                actedOn = envelope
                check(EnvelopeLifecycle.canTransition(envelope.status, EnvelopeLifecycle.PROPOSED)) {
                    "Cannot propose an envelope in status ${envelope.status}"
                }
                envelopeDao.update(envelope.copy(status = EnvelopeLifecycle.PROPOSED))
                timelineWriter.recordEvent(
                    envelopeId = envelope.id,
                    eventType = TimelineChain.PROPOSED,
                    canonicalPayload = TimelineChain.statusPayload(
                        EnvelopeLifecycle.PROPOSED, "Proposed to buddy"
                    )
                )
            },
            mirrorUpdate = {
                val envelope = actedOn ?: currentEnvelope()
                pushMirror(mirrorFor(envelope, EnvelopeLifecycle.PROPOSED, null, null))
            }
        )
    }

    /** PROPOSED -> LIVE. The buddy watches the mirror, so going live is visible to them. */
    fun markLive() {
        var actedOn: EnvelopeEntity? = null
        runAction(
            confirmation = UiMessage.Res(R.string.envelope_detail_live),
            block = {
                val envelope = freshEnvelope()
                actedOn = envelope
                check(EnvelopeLifecycle.canTransition(envelope.status, EnvelopeLifecycle.LIVE)) {
                    "Cannot mark an envelope in status ${envelope.status} live"
                }
                envelopeDao.update(envelope.copy(status = EnvelopeLifecycle.LIVE))
                timelineWriter.recordEvent(
                    envelopeId = envelope.id,
                    eventType = TimelineChain.LIVE,
                    canonicalPayload = TimelineChain.statusPayload(
                        EnvelopeLifecycle.LIVE, "Marked live"
                    )
                )
            },
            mirrorUpdate = {
                val envelope = actedOn ?: currentEnvelope()
                val now = System.currentTimeMillis()
                pushMirror(
                    mirrorFor(
                        envelope = envelope,
                        status = EnvelopeLifecycle.LIVE,
                        lastCheckInAt = null,
                        nextCheckInDue = now + envelope.intervalMinutes * 60_000L
                    ),
                    clearLocation = true,
                    clearSos = true
                )
            }
        )
    }

    /** Records an app check-in. Allowed only while LIVE; the envelope status does not change. */
    fun checkIn() {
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
                    )
                )
            }
        )
    }

    /** LIVE only: moves the expected end 30 minutes later, in place on the same version. */
    fun extend() {
        var actedOn: EnvelopeEntity? = null
        runAction(
            confirmation = UiMessage.Res(R.string.envelope_detail_extended),
            block = {
                val envelope = freshEnvelope()
                check(EnvelopeLifecycle.canExtend(envelope.status)) {
                    "Cannot extend an envelope in status ${envelope.status}"
                }
                val extended = envelope.copy(
                    expectedEndEpochMillis = envelope.expectedEndEpochMillis + 30 * 60_000L
                )
                actedOn = extended
                envelopeDao.update(extended)
                timelineWriter.recordEvent(
                    envelopeId = envelope.id,
                    eventType = TimelineChain.EXTENDED,
                    canonicalPayload = TimelineChain.statusPayload(
                        EnvelopeLifecycle.LIVE, "Expected end extended by 30 minutes"
                    )
                )
            },
            mirrorUpdate = {
                val envelope = actedOn ?: currentEnvelope()
                val stateValue = _state.value
                // Only the expected end moves: the next due stays last check-in + interval.
                val lastCheckIn = stateValue.lastCheckInEpochMillis ?: envelope.startEpochMillis
                pushMirror(
                    mirrorFor(
                        envelope = envelope,
                        status = EnvelopeLifecycle.LIVE,
                        lastCheckInAt = stateValue.lastCheckInEpochMillis,
                        nextCheckInDue = lastCheckIn + envelope.intervalMinutes * 60_000L
                    )
                )
            }
        )
    }

    /** PROPOSED or LIVE -> CLOSED_SAFE; ESCALATING -> CLOSED_SOS (closed after SOS). */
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
                    clearSos = true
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
     * cannot be replayed or overwritten.
     */
    private suspend fun freshEnvelope(): EnvelopeEntity =
        envelopeDao.getLatestVersion(envelopeId)
            ?: throw IllegalStateException("Envelope not found")

    /** Deterministic proposal document id: the advocate observes it later without storing the id. */
    private fun proposalIdFor(envelope: EnvelopeEntity): String = "${envelope.id}-v${envelope.version}"

    /**
     * Builds the status mirror for one envelope. SOS and location fields
     * stay null here — only SOS and the location writer write those —
     * and [pushMirror] merges with the mirror already in Firestore, so
     * a status write never wipes them. The phone fields are filled
     * from the profile and the trusted contacts, so the accepted buddy
     * can call / message without any number being invented: the
     * trusted contact is the first stored contact other than the
     * buddy this envelope was sent to (messaging the buddy themselves
     * would be messaging their own phone).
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
        advocatePhone = advocatePhone,
        trustedContactPhone = _state.value.contacts
            .filter { it.phone.isNotBlank() }
            .firstOrNull { contact ->
                PhoneNormalization.normalize(contact.phone) !=
                    PhoneNormalization.normalize(_state.value.proposalBuddyPhone ?: "")
            }?.phone,
        updatedAtEpochMillis = System.currentTimeMillis()
    )

    /**
     * Best-effort status mirror write. Location fields are omitted
     * entirely unless [clearLocation] — a check-in/extend/propose can
     * never wipe or resurrect a shared/SOS fix. No read-merge race:
     * field-level merge in the repository preserves untouched fields.
     */
    private suspend fun pushMirror(
        mirror: EnvelopeMirror,
        clearLocation: Boolean = false,
        clearSos: Boolean = false
    ) {
        runCatching {
            buddyRepository.updateMirror(
                mirror,
                includeLocation = false,
                clearLocation = clearLocation,
                clearSos = clearSos
            )
        }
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
            }.onFailure {
                _state.update {
                    it.copy(
                        isBusy = false,
                        error = UiMessage.Res(R.string.envelope_detail_save_failed)
                    )
                }
            }
        }
    }
}

class EnvelopeDetailViewModelFactory(
    private val container: AppContainer,
    private val envelopeId: String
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
            settingsStore = container.settingsStore
        ) as T
    }
}
