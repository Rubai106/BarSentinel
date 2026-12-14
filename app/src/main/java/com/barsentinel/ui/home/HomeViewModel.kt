package com.barsentinel.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.barsentinel.data.auth.AuthRepository
import com.barsentinel.data.buddy.BuddyRepository
import androidx.room.withTransaction
import com.barsentinel.data.local.AcceptanceDao
import com.barsentinel.data.local.AcceptanceEntity
import com.barsentinel.data.local.BarSentinelDatabase
import com.barsentinel.data.local.ChainHeadAnchor
import com.barsentinel.data.local.CheckInDao
import com.barsentinel.data.local.CheckInEntity
import com.barsentinel.data.local.ContactDao
import com.barsentinel.data.local.EnvelopeDao
import com.barsentinel.data.local.EnvelopeEntity
import com.barsentinel.data.local.TimelineDao
import com.barsentinel.data.local.TimelineEventEntity
import com.barsentinel.data.local.TimelineWriter
import com.barsentinel.data.local.UserDao
import com.barsentinel.data.settings.SettingsStore
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.buddy.EnvelopeMirror
import com.barsentinel.domain.buddy.ProposalStatus
import com.barsentinel.domain.envelope.EnvelopeLifecycle
import com.barsentinel.domain.practice.PracticeMode
import com.barsentinel.domain.timeline.TimelineChain
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Home dashboard state, from real Room data only. Priority order for the
 * hero: escalating (SOS in progress) first — Home must never claim "no
 * live plan" while an SOS is active — then live, then proposed, then
 * none. The buddy card and recent activity read the same real rows.
 */
sealed interface HomeUiState {
    data object Loading : HomeUiState
    data class NoEnvelope(
        /** Real drafts only; a practice draft is labelled separately. */
        val draftCount: Int = 0,
        /** The one real draft to open when there is exactly one. */
        val draftId: String? = null,
        val hasPracticeDraft: Boolean = false
    ) : HomeUiState
    data class Proposed(
        val envelope: EnvelopeEntity,
        val buddyName: String?,
        val buddyPhone: String?,
        /** Real acceptance for this exact version; null = no decision yet. */
        val acceptance: String?,
        /** A proposal is out and awaiting the buddy's decision. */
        val proposalPending: Boolean = false
    ) : HomeUiState
    data class Live(
        val envelope: EnvelopeEntity,
        val minutesLeft: Int,
        val nextCheckInMinutes: Int,
        /** True when the next check-in time has already passed. */
        val nextCheckInOverdue: Boolean = false,
        val checkInCurrent: Int,
        val checkInTotal: Int,
        val buddyName: String?,
        val buddyPhone: String?,
        /** Real acceptance for this exact version; null = not accepted (yet). */
        val acceptance: String? = null
    ) : HomeUiState
    data class Escalating(
        val envelope: EnvelopeEntity,
        val buddyName: String?,
        val buddyPhone: String?,
        /** Real acceptance for this exact version; null = not accepted (yet). */
        val acceptance: String? = null
    ) : HomeUiState
}

class HomeViewModel(
    private val envelopeDao: EnvelopeDao,
    private val timelineDao: TimelineDao,
    private val contactDao: ContactDao,
    private val acceptanceDao: AcceptanceDao,
    private val checkInDao: CheckInDao,
    private val userDao: UserDao,
    private val authRepository: AuthRepository? = null,
    private val buddyRepository: BuddyRepository? = null,
    private val settingsStore: SettingsStore? = null,
    private val database: BarSentinelDatabase? = null,
    private val chainHeadAnchor: ChainHeadAnchor? = null
) : ViewModel() {

    private val _state = MutableStateFlow<HomeUiState>(HomeUiState.Loading)
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    /** Advocate's display name for the greeting; empty until loaded. */
    private val _advocateName = MutableStateFlow("")
    val advocateName: StateFlow<String> = _advocateName.asStateFlow()

    /** Profile photo path for the greeting avatar; empty = initials. */
    private val _photoPath = MutableStateFlow("")
    val photoPath: StateFlow<String> = _photoPath.asStateFlow()

    /** Newest timeline events across this account's plans. */
    private val _recentEvents = MutableStateFlow<List<TimelineEventEntity>>(emptyList())
    val recentEvents: StateFlow<List<TimelineEventEntity>> = _recentEvents.asStateFlow()

    /** Envelope the Timeline quick action opens; null when no plan exists. */
    private val _latestEnvelopeId = MutableStateFlow<String?>(null)
    val latestEnvelopeId: StateFlow<String?> = _latestEnvelopeId.asStateFlow()

    /** Practice plan ids, so recent activity can label practice events. */
    private val _practiceEnvelopeIds = MutableStateFlow<Set<String>>(emptySet())
    val practiceEnvelopeIds: StateFlow<Set<String>> = _practiceEnvelopeIds.asStateFlow()

    /** True briefly after a Home check-in so the button can confirm. */
    private val _justCheckedIn = MutableStateFlow(false)
    val justCheckedIn: StateFlow<Boolean> = _justCheckedIn.asStateFlow()

    /** True when the last Home check-in could not be saved. */
    private val _checkInFailed = MutableStateFlow(false)
    val checkInFailed: StateFlow<Boolean> = _checkInFailed.asStateFlow()

    private var latest: List<EnvelopeEntity> = emptyList()
    private var checkingIn = false

    /**
     * The live Firestore proposal status (PENDING/ACCEPTED/DECLINED) for
     * the current plan's exact version, and which envelope/version it
     * belongs to. Null status = no proposal document (never sent, or
     * not loaded yet): the local acceptance rows are the fallback.
     */
    private var proposalStatus: String? = null
    private var proposalKey: Pair<String, Int>? = null
    private var observedProposalId: String? = null
    private var proposalJob: Job? = null

    init {
        // Owner-scoped: a second account starts with an empty Home.
        val uid = authRepository?.currentUser()?.uid
        viewModelScope.launch {
            if (uid == null) {
                latest = emptyList()
                refresh()
            } else {
                loadProfile(uid)
                envelopeDao.getLatestVersionsForOwner(uid).collect { envelopes ->
                    latest = envelopes
                    _practiceEnvelopeIds.value = envelopes
                        .filter { it.isPractice }.map { it.id }.toSet()
                    _latestEnvelopeId.value = envelopes
                        .maxByOrNull { it.createdAtEpochMillis }?.id
                    refresh()
                }
            }
        }
        viewModelScope.launch {
            if (uid != null) {
                timelineDao.getRecentForOwner(uid, RECENT_LIMIT).collect { events ->
                    _recentEvents.value = events
                }
            }
        }
        // Minutes-left counts down while Home is open.
        viewModelScope.launch {
            while (true) {
                delay(30_000)
                refresh()
            }
        }
    }

    private suspend fun loadProfile(uid: String) {
        val profile = runCatching { userDao.getById(uid) }.getOrNull()
        _advocateName.value = profile?.displayName
            ?.takeIf { it.isNotBlank() }
            ?: authRepository?.currentUser()?.displayName.orEmpty()
        _photoPath.value = profile?.photoPath.orEmpty()
    }

    /**
     * Re-read on entry/resume: the greeting (a profile edit may have
     * landed since this ViewModel was created — tab ViewModels are
     * kept) and the buddy acceptance for the current plan.
     */
    fun onResume() {
        viewModelScope.launch {
            authRepository?.currentUser()?.uid?.let { loadProfile(it) }
            refresh()
        }
    }

    /**
     * Observes the Firestore proposal for this exact envelope version,
     * the same way the plan detail screen does: the stored proposal id
     * for the version, else the deterministic "<id>-v<version>". A
     * decision is also recorded as a local acceptance row (guarded, so
     * a re-delivered snapshot cannot duplicate it) — DECLINED included,
     * so the declined state is reachable and survives a restart. A
     * decline is stored under a "<key>#DECLINED" row key, like the
     * plan detail screen: the acceptance table's key is (envelope,
     * version, buddy), so a plain decline row would block recording a
     * later acceptance by the same buddy on a resent proposal.
     */
    private fun observeProposalFor(envelope: EnvelopeEntity) {
        // Practice plans have no Firestore proposal to observe; their
        // acceptance is the local practice row, read in refresh().
        if (!PracticeMode.usesFirestore(envelope.isPractice)) {
            proposalJob?.cancel()
            proposalKey = null
            observedProposalId = null
            proposalStatus = null
            return
        }
        val key = envelope.id to envelope.version
        val proposalId = settingsStore?.proposalId(envelope.id, envelope.version)
            ?: "${envelope.id}-v${envelope.version}"
        // Same plan version and same proposal document: already
        // observing (or already answered with no document — restarting
        // a completed flow from refresh() would loop). A resend stores
        // a new proposal id, which does restart the observation.
        if (key == proposalKey && proposalId == observedProposalId) return
        proposalKey = key
        observedProposalId = proposalId
        proposalStatus = null
        proposalJob?.cancel()
        val repo = buddyRepository ?: return
        proposalJob = viewModelScope.launch {
            repo.observeProposal(proposalId).collect { proposal ->
                if (proposalKey != key) return@collect
                proposalStatus = proposal?.status
                if (proposal != null &&
                    (proposal.status == ProposalStatus.ACCEPTED ||
                        proposal.status == ProposalStatus.DECLINED)
                ) {
                    val decidedBuddyKey = proposal.buddyUid ?: envelope.buddyId
                    if (decidedBuddyKey != null) {
                        val rowKey = if (
                            proposal.status == ProposalStatus.DECLINED
                        ) {
                            "$decidedBuddyKey#DECLINED"
                        } else {
                            decidedBuddyKey
                        }
                        runCatching {
                            val existing = acceptanceDao.getByEnvelopeVersion(
                                envelope.id, envelope.version
                            )
                            if (existing.none {
                                    it.decision == proposal.status && it.buddyId == rowKey
                                }
                            ) {
                                acceptanceDao.insert(
                                    AcceptanceEntity(
                                        envelopeId = envelope.id,
                                        envelopeVersion = envelope.version,
                                        buddyId = rowKey,
                                        decision = proposal.status,
                                        timestampEpochMillis = proposal.decidedAtEpochMillis
                                            ?: System.currentTimeMillis()
                                    )
                                )
                            }
                        }
                    }
                }
                refresh()
            }
        }
    }

    /**
     * Records a check-in from Home, exactly as the plan detail screen
     * does: check-in row + hash-chained event locally, then a best-effort
     * mirror merge so the buddy's next-check-in time moves too. The
     * existing mirror is read first and copied, so buddy binding, phones
     * and any live location fields are preserved untouched.
     */
    fun checkIn() {
        val live = (_state.value as? HomeUiState.Live) ?: return
        if (checkingIn) return
        checkingIn = true
        _checkInFailed.value = false
        val envelope = live.envelope
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            val result = runCatching {
                val fresh = envelopeDao.getLatestVersion(envelope.id) ?: envelope
                // Past end + grace the plan expires instead of taking
                // another check-in (same rule as the plan detail).
                if (EnvelopeLifecycle.isPastEndAndGrace(
                        fresh.status, fresh.expectedEndEpochMillis,
                        fresh.graceMinutes, now
                    )
                ) {
                    expireEnvelope(fresh)
                    error("Plan expired")
                }
                check(fresh.id == envelope.id && fresh.version == envelope.version &&
                    fresh.ownerId == envelope.ownerId) {
                    "Plan changed"
                }
                check(EnvelopeLifecycle.canCheckIn(fresh.status)) {
                    "Cannot check in while the envelope is ${fresh.status}"
                }
                // Row + hash-chained event in one transaction; the
                // anchor is recorded after it commits, from the
                // returned event (SharedPreferences is not part of a
                // Room transaction).
                val write: suspend () -> TimelineEventEntity = {
                    checkInDao.insert(
                        CheckInEntity(
                            envelopeId = fresh.id,
                            timestampEpochMillis = now,
                            source = "APP",
                            // A local record, not a sent message: nothing was delivered anywhere.
                            deliveryState = "RECORDED"
                        )
                    )
                    TimelineWriter(timelineDao).recordEvent(
                        envelopeId = fresh.id,
                        eventType = TimelineChain.CHECKED_IN,
                        canonicalPayload = TimelineChain.statusPayload(
                            EnvelopeLifecycle.LIVE, "Checked in from the app"
                        ),
                        timestampEpochMillis = now
                    )
                }
                val event = if (database != null) {
                    database.withTransaction { write() }
                } else {
                    write()
                }
                chainHeadAnchor?.put(event.envelopeId, event.sequence, event.eventHash)
                fresh
            }
            val fresh = result.getOrNull()
            if (fresh == null) {
                _checkInFailed.value = true
            } else {
                _justCheckedIn.value = true
                refresh()
                // Practice check-ins stay on this phone: no mirror.
                if (!PracticeMode.usesFirestore(fresh.isPractice)) {
                    delay(2_500)
                    _justCheckedIn.value = false
                    checkingIn = false
                    return@launch
                }
                // Best-effort mirror merge after the local save: creates
                // the mirror when none exists yet, and never overwrites
                // an escalating/SOS mirror status with LIVE.
                val repo = buddyRepository
                if (repo != null) {
                    try {
                        val mirror = repo.observeMirror(fresh.id).first()
                        val nextDue = now + fresh.intervalMinutes * 60_000L
                        val updated = if (mirror != null) {
                            mirror.copy(
                                status = if (mirror.status == "ESCALATING" ||
                                    mirror.sosAtEpochMillis != null
                                ) {
                                    mirror.status
                                } else {
                                    EnvelopeLifecycle.LIVE
                                },
                                lastCheckInAtEpochMillis = now,
                                nextCheckInDueEpochMillis = nextDue,
                                updatedAtEpochMillis = now
                            )
                        } else {
                            EnvelopeMirror(
                                envelopeId = fresh.id,
                                advocateUid = fresh.ownerId,
                                status = EnvelopeLifecycle.LIVE,
                                lastCheckInAtEpochMillis = now,
                                nextCheckInDueEpochMillis = nextDue,
                                graceMinutes = fresh.graceMinutes,
                                advocatePhone = userDao.getById(fresh.ownerId)
                                    ?.phone?.takeIf { it.isNotBlank() },
                                updatedAtEpochMillis = now
                            )
                        }
                        repo.updateMirror(updated, includeLocation = false)
                    } catch (failure: Exception) {
                        // Mirror is best-effort; the local check-in stands.
                        if (failure is kotlinx.coroutines.CancellationException) throw failure
                    }
                }
                delay(2_500)
                _justCheckedIn.value = false
            }
            checkingIn = false
        }
    }

    /**
     * Expires one overdue LIVE plan exactly as the plan detail does:
     * re-read inside the transaction, status + hash-chained EXPIRED
     * event together, anchor after commit, then a best-effort mirror
     * clear for a real plan so sharing stops with the status change.
     * True when this call expired it.
     */
    private suspend fun expireEnvelope(envelope: EnvelopeEntity): Boolean {
        if (!EnvelopeLifecycle.isPastEndAndGrace(
                envelope.status, envelope.expectedEndEpochMillis,
                envelope.graceMinutes, System.currentTimeMillis()
            )
        ) return false
        val expired = runCatching {
            val write: suspend () -> TimelineEventEntity? = {
                val fresh = envelopeDao.getLatestVersion(envelope.id)
                if (fresh == null || fresh.ownerId != envelope.ownerId ||
                    fresh.version != envelope.version ||
                    !EnvelopeLifecycle.isPastEndAndGrace(
                        fresh.status, fresh.expectedEndEpochMillis,
                        fresh.graceMinutes, System.currentTimeMillis()
                    )
                ) {
                    null
                } else {
                    envelopeDao.update(
                        fresh.copy(status = EnvelopeLifecycle.EXPIRED)
                    )
                    TimelineWriter(timelineDao).recordEvent(
                        envelopeId = fresh.id,
                        eventType = "EXPIRED",
                        canonicalPayload = TimelineChain.statusPayload(
                            EnvelopeLifecycle.EXPIRED,
                            "Expected end and grace passed without closing"
                        )
                    )
                }
            }
            val event = if (database != null) {
                database.withTransaction { write() }
            } else {
                write()
            } ?: return@runCatching false
            chainHeadAnchor?.put(event.envelopeId, event.sequence, event.eventHash)
            latest = latest.map {
                if (it.id == envelope.id && it.version == envelope.version) {
                    it.copy(status = EnvelopeLifecycle.EXPIRED)
                } else {
                    it
                }
            }
            true
        }.getOrDefault(false)
        if (expired && PracticeMode.usesFirestore(envelope.isPractice)) {
            val repo = buddyRepository
            if (repo != null) {
                runCatching {
                    val mirror = withTimeoutOrNull(3_000L) {
                        repo.observeMirror(envelope.id).first()
                    }
                    if (mirror != null) {
                        repo.updateMirror(
                            mirror.copy(
                                status = EnvelopeLifecycle.EXPIRED,
                                nextCheckInDueEpochMillis = null,
                                updatedAtEpochMillis = System.currentTimeMillis()
                            ),
                            clearLocation = true,
                            clearSos = true
                        )
                    }
                }
            }
        }
        return expired
    }

    private suspend fun refresh() {
        // Expiry sweep: an overdue LIVE plan expires on Home too, not
        // only when its detail screen is opened.
        latest.filter { it.status == EnvelopeLifecycle.LIVE }
            .forEach { expireEnvelope(it) }
        val envelopes = latest
        // Within each status tier a real plan wins over a practice
        // plan: Home must never present a rehearsal as the current
        // plan while a real one sits in the same tier.
        fun pick(status: String): EnvelopeEntity? =
            envelopes.firstOrNull { it.status == status && !it.isPractice }
                ?: envelopes.firstOrNull { it.status == status }
        val escalating = pick(EnvelopeLifecycle.ESCALATING)
        val live = pick(EnvelopeLifecycle.LIVE)
        val proposed = pick(EnvelopeLifecycle.PROPOSED)
        val current = escalating ?: live ?: proposed
        if (current == null) {
            val draftEnvelopes = envelopes.filter {
                it.status == EnvelopeLifecycle.DRAFT && !it.isPractice
            }
            _state.value = HomeUiState.NoEnvelope(
                draftCount = draftEnvelopes.size,
                draftId = draftEnvelopes.singleOrNull()?.id,
                hasPracticeDraft = envelopes.any {
                    it.status == EnvelopeLifecycle.DRAFT && it.isPractice
                }
            )
            return
        }
        val buddy = current.buddyId?.let { contactDao.getByIdOwned(it, current.ownerId) }
        observeProposalFor(current)
        // The live proposal wins when one exists (a resent request is
        // PENDING again even if an earlier attempt was declined); the
        // local acceptance rows are the fallback when there is none.
        val liveProposalStatus = proposalStatus
            ?.takeIf { proposalKey == (current.id to current.version) }
        val acceptance = when (liveProposalStatus) {
            ProposalStatus.ACCEPTED -> ProposalStatus.ACCEPTED
            ProposalStatus.DECLINED -> ProposalStatus.DECLINED
            ProposalStatus.PENDING -> null
            else -> acceptanceDao
                .getByEnvelopeVersion(current.id, current.version)
                .lastOrNull()?.decision
        }
        when {
            escalating != null -> _state.value = HomeUiState.Escalating(
                envelope = current,
                buddyName = buddy?.name,
                buddyPhone = buddy?.phone,
                acceptance = acceptance
            )
            live == null -> {
                _state.value = HomeUiState.Proposed(
                    envelope = current,
                    buddyName = buddy?.name,
                    buddyPhone = buddy?.phone,
                    acceptance = acceptance,
                    proposalPending = liveProposalStatus == ProposalStatus.PENDING
                )
            }
            else -> {
                val events = timelineDao.getAllList(current.id)
                val checkIns = events.filter { it.type == "CHECKED_IN" }
                val durationMinutes =
                    ((current.expectedEndEpochMillis - current.startEpochMillis) / 60_000L)
                        .coerceAtLeast(1L)
                val total = (durationMinutes / current.intervalMinutes.coerceAtLeast(1))
                    .toInt().coerceAtLeast(1)
                val now = System.currentTimeMillis()
                val remaining = (current.expectedEndEpochMillis - now).coerceAtLeast(0L)
                val lastCheckInAt = checkIns.maxOfOrNull { it.timestampEpochMillis }
                    ?: current.startEpochMillis
                val nextDue = lastCheckInAt + current.intervalMinutes * 60_000L
                _state.value = HomeUiState.Live(
                    envelope = current,
                    minutesLeft = (remaining / 60_000L).toInt(),
                    // Rounded up: 30 seconds left is "in 1 min", and a
                    // passed due time is overdue, never "in 0 min".
                    nextCheckInMinutes =
                        (((nextDue - now).coerceAtLeast(0L) + 59_999L) / 60_000L).toInt(),
                    nextCheckInOverdue = nextDue <= now,
                    checkInCurrent = checkIns.size.coerceAtMost(total),
                    checkInTotal = total,
                    buddyName = buddy?.name,
                    buddyPhone = buddy?.phone,
                    acceptance = acceptance
                )
            }
        }
    }

    private companion object {
        const val RECENT_LIMIT = 3
    }
}

class HomeViewModelFactory(
    private val container: AppContainer
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(HomeViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return HomeViewModel(
            container.envelopeDao,
            container.timelineDao,
            container.contactDao,
            container.acceptanceDao,
            container.checkInDao,
            container.userDao,
            container.authRepository,
            container.buddyRepository,
            container.settingsStore,
            container.database,
            container.chainHeadAnchor
        ) as T
    }
}
