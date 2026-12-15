package com.barsentinel.ui.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.barsentinel.data.auth.AuthRepository
import com.barsentinel.data.buddy.BuddyRepository
import com.barsentinel.data.buddy.WatchDeadlineScheduler
import com.barsentinel.data.local.AcceptanceDao
import com.barsentinel.data.local.AcceptanceEntity
import com.barsentinel.data.local.BarSentinelDatabase
import com.barsentinel.data.local.ChainHeadAnchor
import com.barsentinel.data.local.CheckInDao
import com.barsentinel.data.local.CheckInEntity
import com.barsentinel.data.local.ContactDao
import com.barsentinel.data.local.ContactEntity
import com.barsentinel.data.local.EnvelopeDao
import com.barsentinel.data.local.OutboxDao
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
import com.barsentinel.domain.settings.SosConfirmationMode
import com.barsentinel.domain.sos.SosHomeRules
import com.barsentinel.domain.sos.SosRecipient
import com.barsentinel.domain.timeline.TimelineChain
import java.util.UUID
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Home state after the SOS-first redesign, from real Room data only.
 * Priority for the hero: escalating (SOS in progress) first — Home must
 * never claim "protected, nothing running" while an SOS is active —
 * then a live check-in timer, then a proposed (legacy) plan, then none.
 * The circle list feeds the Protected pill, Broadcast and Watch me.
 */
sealed interface HomeUiState {
    data object Loading : HomeUiState
    data object NoEnvelope : HomeUiState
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
        /** True once the end time has passed (grace may remain). */
        val overdue: Boolean = false,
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
    private val chainHeadAnchor: ChainHeadAnchor? = null,
    private val appContext: Context? = null,
    private val outboxDao: OutboxDao? = null
) : ViewModel() {

    private val _state = MutableStateFlow<HomeUiState>(HomeUiState.Loading)
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    /** Advocate's display name for the header avatar; empty until loaded. */
    private val _advocateName = MutableStateFlow("")
    val advocateName: StateFlow<String> = _advocateName.asStateFlow()

    /** Profile photo path for the header avatar; empty = initials. */
    private val _photoPath = MutableStateFlow("")
    val photoPath: StateFlow<String> = _photoPath.asStateFlow()

    /** The trusted circle, owner-scoped. Empty until loaded / when none. */
    private val _contacts = MutableStateFlow<List<ContactEntity>>(emptyList())
    val contacts: StateFlow<List<ContactEntity>> = _contacts.asStateFlow()

    /** Newest envelope id, for Records' timer/timeline rows; null when none. */
    private val _latestEnvelopeId = MutableStateFlow<String?>(null)
    val latestEnvelopeId: StateFlow<String?> = _latestEnvelopeId.asStateFlow()

    /** True briefly after a check-in so the button can confirm. */
    private val _justCheckedIn = MutableStateFlow(false)
    val justCheckedIn: StateFlow<Boolean> = _justCheckedIn.asStateFlow()

    /** True when the last check-in could not be saved. */
    private val _checkInFailed = MutableStateFlow(false)
    val checkInFailed: StateFlow<Boolean> = _checkInFailed.asStateFlow()

    /** False until the circle has loaded once (loading != empty). */
    private val _contactsLoaded = MutableStateFlow(false)
    val contactsLoaded: StateFlow<Boolean> = _contactsLoaded.asStateFlow()

    /**
     * Valid SOS recipients in the circle (blocked numbers excluded),
     * null until contacts + own phone are known. The Protected pill
     * and Broadcast count read this, never the raw contact count.
     */
    private val _validRecipientCount = MutableStateFlow<Int?>(null)
    val validRecipientCount: StateFlow<Int?> = _validRecipientCount.asStateFlow()

    /** Advocate's own number, for blocked-contact marking; null unknown. */
    private val _ownPhone = MutableStateFlow<String?>(null)
    val ownPhone: StateFlow<String?> = _ownPhone.asStateFlow()

    /**
     * Independent facts (M10): a live Watch-me timer and an active
     * SOS can exist at once (different envelopes); Home shows both,
     * never one hiding the other.
     */
    private val _liveEnvelope = MutableStateFlow<EnvelopeEntity?>(null)
    val liveEnvelope: StateFlow<EnvelopeEntity?> = _liveEnvelope.asStateFlow()
    private val _escalatingEnvelope = MutableStateFlow<EnvelopeEntity?>(null)
    val escalatingEnvelope: StateFlow<EnvelopeEntity?> =
        _escalatingEnvelope.asStateFlow()

    /** SOS cancel window + confirmation mode, for honest Home copy. */
    private val _sosWindowSeconds = MutableStateFlow(5)
    val sosWindowSeconds: StateFlow<Int> = _sosWindowSeconds.asStateFlow()
    private val _sosConfirmationMode = MutableStateFlow(SosConfirmationMode.TAP)
    val sosConfirmationMode: StateFlow<String> = _sosConfirmationMode.asStateFlow()

    private var latest: List<EnvelopeEntity> = emptyList()
    private var checkingIn = false
    private var endingWatch = false
    private var startingWatch = false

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
                    _latestEnvelopeId.value = envelopes
                        .maxByOrNull { it.createdAtEpochMillis }?.id
                    refresh()
                }
            }
        }
        viewModelScope.launch {
            if (uid != null) {
                contactDao.getAllForOwner(uid).collect { rows ->
                    _contacts.value = rows
                    _contactsLoaded.value = true
                    recomputeValidRecipients(uid)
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
        refreshSosSettings(uid)
        val profile = runCatching { userDao.getById(uid) }.getOrNull()
        _ownPhone.value = profile?.phone?.takeIf { it.isNotBlank() }
            ?: settingsStore?.ownPhone(uid)?.takeIf { it.isNotBlank() }
        recomputeValidRecipients(uid)
        _advocateName.value = profile?.displayName
            ?.takeIf { it.isNotBlank() }
            ?: authRepository?.currentUser()?.displayName.orEmpty()
        _photoPath.value = profile?.photoPath.orEmpty()
    }

    /**
     * Re-read on entry/resume: the header (a profile edit may have
     * landed since this ViewModel was created — tab ViewModels are
     * kept) and the buddy acceptance for the current plan.
     */
    fun onResume() {
        viewModelScope.launch {
            authRepository?.currentUser()?.uid?.let { loadProfile(it) }
            refresh()
        }
    }

    private fun recomputeValidRecipients(uid: String) {
        if (!_contactsLoaded.value) return
        _validRecipientCount.value = SosHomeRules.validRecipients(
            _contacts.value.map { SosRecipient(it.name, it.phone) },
            _ownPhone.value
        ).size
    }

    /** Cancel window/mode from Settings (tap is the redesign default). */
    private fun refreshSosSettings(uid: String) {
        val store = settingsStore ?: return
        _sosWindowSeconds.value = store.sosWindowSeconds
        val prefs = appContext?.getSharedPreferences(
            "barsentinel_settings", Context.MODE_PRIVATE
        )
        _sosConfirmationMode.value =
            if (prefs?.contains("sos_confirmation_mode:$uid") == true) {
                store.sosConfirmationMode
            } else {
                SosConfirmationMode.TAP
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
     * Starts a Watch-me check-in timer: one LIVE envelope of type
     * WATCH_ME, buddy = first valid circle contact (second kept as
     * the second pair of eyes), a hash-chained LIVE timeline event,
     * a best-effort status mirror, and the local deadline worker
     * that texts the circle if the end passes without a check-in.
     * The interval equals the chosen duration, so "next check-in
     * due" is the end time itself.
     *
     * Refuses while a timer or a non-stale SOS is already running —
     * checked against fresh Room rows, not just UI state. A stale
     * ESCALATING envelope (past session end + grace) is expired
     * first, so a left-over SOS can never brick Watch me.
     * [onResult] always runs, with the stored end time or null.
     */
    fun startWatch(durationMinutes: Int, onResult: (Long?) -> Unit) {
        if (startingWatch) {
            onResult(null)
            return
        }
        startingWatch = true
        viewModelScope.launch {
            val started = runCatching {
                val uid = authRepository?.currentUser()?.uid
                    ?: error("Nobody is signed in")
                val now = System.currentTimeMillis()
                val existing = envelopeDao.getLatestVersionsForOwner(uid).first()
                existing.filter {
                    SosHomeRules.isExpirable(
                        it.status, it.expectedEndEpochMillis,
                        it.graceMinutes, now
                    )
                }.forEach { expireEnvelope(it) }
                val stillRunning = envelopeDao.getLatestVersionsForOwner(uid)
                    .first().any {
                        it.status == EnvelopeLifecycle.LIVE ||
                            it.status == EnvelopeLifecycle.ESCALATING
                    }
                check(!stillRunning) { "A timer or SOS is already running" }
                val circle = contactDao.getAllForOwnerList(uid)
                val own = userDao.getById(uid)?.phone?.takeIf { it.isNotBlank() }
                    ?: settingsStore?.ownPhone(uid)?.takeIf { it.isNotBlank() }
                val validNumbers = SosHomeRules.validRecipients(
                    circle.map { SosRecipient(it.name, it.phone) }, own
                ).map { it.phoneNormalized }.toSet()
                val seenNumbers = mutableSetOf<String>()
                val validCircle = circle.filter { contact ->
                    val normalized = com.barsentinel.domain.buddy
                        .PhoneNormalization.normalize(contact.phone)
                    normalized in validNumbers && seenNumbers.add(normalized)
                }
                check(validCircle.isNotEmpty()) { "Watch me needs a circle" }
                val envelope = EnvelopeEntity(
                    id = UUID.randomUUID().toString(),
                    ownerId = uid,
                    version = 1,
                    status = EnvelopeLifecycle.LIVE,
                    type = WATCH_ME_TYPE,
                    venueCategory = "OTHER",
                    areaLabel = "",
                    startEpochMillis = now,
                    expectedEndEpochMillis = now + durationMinutes * 60_000L,
                    intervalMinutes = durationMinutes,
                    graceMinutes = WATCH_GRACE_MINUTES,
                    tier = "STANDARD",
                    rulesetVersion = WATCH_RULESET,
                    buddyId = validCircle.first().id,
                    secondContactId = validCircle.getOrNull(1)?.id,
                    createdAtEpochMillis = now
                )
                val write: suspend () -> TimelineEventEntity = {
                    envelopeDao.insert(envelope)
                    TimelineWriter(timelineDao).recordEvent(
                        envelopeId = envelope.id,
                        eventType = TimelineChain.LIVE,
                        canonicalPayload = TimelineChain.statusPayload(
                            EnvelopeLifecycle.LIVE, "Watch-me timer started"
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
                envelope
            }.getOrNull()
            if (started != null) {
                appContext?.let { context ->
                    WatchDeadlineScheduler.schedule(
                        context, started.id, started.expectedEndEpochMillis
                    )
                }
                pushMirror(
                    envelope = started,
                    status = EnvelopeLifecycle.LIVE,
                    lastCheckInAt = started.startEpochMillis,
                    nextCheckInDue = started.expectedEndEpochMillis,
                    isNewEnvelope = true
                )
            }
            startingWatch = false
            onResult(started?.expectedEndEpochMillis)
        }
    }

    /**
     * Records a check-in. For a Watch-me timer the end time moves
     * out by the interval from max(now, current end) — checking in
     * overdue extends from now, never landing still in the past —
     * in the same transaction as the check-in row and the
     * hash-chained event. The deadline worker is rescheduled to the
     * new end and a best-effort mirror merge moves the buddy's
     * next-check-in time too (existing mirror copied, so buddy
     * binding, phones and live location are preserved; a mirror-read
     * timeout aborts the LIVE push rather than overwriting a
     * possible ESCALATING mirror).
     *
     * Debounced: a second tap while one is in flight does nothing.
     * [onResult] always runs — with the new end time on success,
     * null on refusal/failure — so callers can SMS the new end time
     * or plainly say it was not sent.
     */
    fun checkIn(onResult: (Long?) -> Unit = {}) {
        val envelope = _liveEnvelope.value ?: run {
            onResult(null)
            return
        }
        if (checkingIn) {
            onResult(null)
            return
        }
        checkingIn = true
        _checkInFailed.value = false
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
                val extended = if (fresh.type == WATCH_ME_TYPE) {
                    fresh.copy(
                        expectedEndEpochMillis = SosHomeRules.extendedEndMillis(
                            now, fresh.expectedEndEpochMillis,
                            fresh.intervalMinutes
                        )
                    )
                } else {
                    fresh
                }
                val write: suspend () -> TimelineEventEntity = {
                    if (extended != fresh) envelopeDao.update(extended)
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
                extended
            }
            val fresh = result.getOrNull()
            if (fresh == null) {
                _checkInFailed.value = true
            } else {
                _justCheckedIn.value = true
                refresh()
                appContext?.let { context ->
                    WatchDeadlineScheduler.schedule(
                        context, fresh.id, fresh.expectedEndEpochMillis
                    )
                }
                pushMirror(
                    envelope = fresh,
                    status = EnvelopeLifecycle.LIVE,
                    lastCheckInAt = now,
                    nextCheckInDue = fresh.expectedEndEpochMillis
                )
            }
            checkingIn = false
            onResult(fresh?.expectedEndEpochMillis)
            if (fresh != null) {
                delay(2_500)
                _justCheckedIn.value = false
            }
        }
    }

    /**
     * Ends the running Watch-me timer safely ("I'm safe"): status
     * CLOSED_SAFE + hash-chained CLOSED event in one transaction,
     * deadline worker cancelled, then a best-effort mirror clear so
     * sharing stops with the status change. Works while an SOS is
     * also active (independent envelopes). [onResult] always runs.
     * The shared Home/Watch UI flow texts the circle afterwards and
     * reports the SMS outcome honestly.
     */
    fun endWatch(onResult: (Boolean) -> Unit = {}) {
        val envelope = _liveEnvelope.value ?: run {
            onResult(false)
            return
        }
        if (endingWatch) {
            onResult(false)
            return
        }
        endingWatch = true
        viewModelScope.launch {
            val closed = runCatching {
                val write: suspend () -> TimelineEventEntity = {
                    val fresh = envelopeDao.getLatestVersion(envelope.id)
                        ?: error("Envelope not found")
                    check(fresh.ownerId == envelope.ownerId &&
                        fresh.version == envelope.version) { "Plan changed" }
                    check(EnvelopeLifecycle.canClose(fresh.status)) {
                        "Cannot close an envelope in status ${fresh.status}"
                    }
                    envelopeDao.update(
                        fresh.copy(status = EnvelopeLifecycle.CLOSED_SAFE)
                    )
                    TimelineWriter(timelineDao).recordEvent(
                        envelopeId = fresh.id,
                        eventType = TimelineChain.CLOSED,
                        canonicalPayload = TimelineChain.statusPayload(
                            EnvelopeLifecycle.CLOSED_SAFE, "Watch-me timer ended safely"
                        )
                    )
                }
                val event = if (database != null) {
                    database.withTransaction { write() }
                } else {
                    write()
                }
                chainHeadAnchor?.put(event.envelopeId, event.sequence, event.eventHash)
                envelope
            }.getOrNull()
            if (closed != null) {
                appContext?.let { context ->
                    WatchDeadlineScheduler.cancel(context, closed.id)
                }
                refresh()
                pushMirror(
                    envelope = closed,
                    status = EnvelopeLifecycle.CLOSED_SAFE,
                    lastCheckInAt = null,
                    nextCheckInDue = null,
                    clear = true
                )
            }
            endingWatch = false
            onResult(closed != null)
        }
    }

    /**
     * "I'm safe — end SOS" from Home (C1): closes the ESCALATING
     * envelope ESCALATING -> CLOSED_SOS with a timeline event,
     * cancels its still-queued SOS texts, and clears the mirror
     * (SOS fields, location, next check-in). Surfaced whenever an
     * ESCALATING envelope exists, so a left-over SOS never bricks
     * Watch me. [onResult] always runs.
     */
    fun endEscalatingSos(onResult: (Boolean) -> Unit = {}) {
        val envelope = _escalatingEnvelope.value ?: run {
            onResult(false)
            return
        }
        if (endingWatch) {
            onResult(false)
            return
        }
        endingWatch = true
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val closed = runCatching {
                val write: suspend () -> TimelineEventEntity = {
                    val fresh = envelopeDao.getLatestVersion(envelope.id)
                        ?: error("Envelope not found")
                    check(fresh.ownerId == envelope.ownerId &&
                        fresh.version == envelope.version &&
                        fresh.status == EnvelopeLifecycle.ESCALATING) {
                        "SOS already ended"
                    }
                    envelopeDao.update(
                        fresh.copy(status = EnvelopeLifecycle.CLOSED_SOS)
                    )
                    TimelineWriter(timelineDao).recordEvent(
                        envelopeId = fresh.id,
                        eventType = TimelineChain.CLOSED,
                        canonicalPayload = TimelineChain.statusPayload(
                            EnvelopeLifecycle.CLOSED_SOS,
                            "SOS ended — advocate marked safe"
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
                envelope
            }.getOrNull()
            if (closed != null) {
                runCatching { outboxDao?.cancelQueuedForEnvelope(closed.id) }
                appContext?.let { context ->
                    WatchDeadlineScheduler.cancel(context, closed.id)
                }
                refresh()
                pushMirror(
                    envelope = closed,
                    status = EnvelopeLifecycle.CLOSED_SOS,
                    lastCheckInAt = null,
                    nextCheckInDue = null,
                    clear = true
                )
            }
            endingWatch = false
            onResult(closed != null)
        }
    }

    /**
     * Best-effort status mirror write, merging with the mirror already
     * in Firestore so a status write never wipes buddy binding, SOS or
     * location fields. A mirror that is escalating/SOS is never
     * overwritten back to LIVE by a check-in.
     *
     * Mirror-read timeout (M9): the read is sentinel-wrapped so a
     * timeout is distinguishable from "no mirror document". On
     * timeout a LIVE push aborts (the unread mirror may be
     * ESCALATING); clear/close pushes still go out as a minimal
     * field-delete write, which is safe blind; a brand-new envelope
     * cannot have a mirror, so its first push proceeds.
     */
    private suspend fun pushMirror(
        envelope: EnvelopeEntity,
        status: String,
        lastCheckInAt: Long?,
        nextCheckInDue: Long?,
        clear: Boolean = false,
        isNewEnvelope: Boolean = false
    ) {
        val repo = buddyRepository ?: return
        val now = System.currentTimeMillis()
        try {
            // Sentinel: null wrapper = read timed out; wrapper(null)
            // = genuinely no mirror document.
            val read = withTimeoutOrNull(3_000L) {
                MirrorRead(repo.observeMirror(envelope.id).first())
            }
            if (!SosHomeRules.mirrorPushAllowed(
                    status,
                    mirrorReadTimedOut = read == null,
                    isNewEnvelope = isNewEnvelope
                )
            ) {
                return
            }
            val mirror = read?.mirror
            val advocatePhone = runCatching {
                userDao.getById(envelope.ownerId)?.phone?.takeIf { it.isNotBlank() }
            }.getOrNull()
            val updated = if (mirror != null) {
                mirror.copy(
                    status = if (status == EnvelopeLifecycle.LIVE &&
                        (mirror.status == EnvelopeLifecycle.ESCALATING ||
                            mirror.sosAtEpochMillis != null)
                    ) {
                        mirror.status
                    } else {
                        status
                    },
                    // Closing/expiring clears SOS + next check-in on
                    // the mirror copy too (the repository also sends
                    // explicit deletes for terminal statuses).
                    sosAtEpochMillis = if (clear) null else mirror.sosAtEpochMillis,
                    sosCategory = if (clear) null else mirror.sosCategory,
                    lastKnownLat = if (clear) null else mirror.lastKnownLat,
                    lastKnownLng = if (clear) null else mirror.lastKnownLng,
                    locationUpdatedAtEpochMillis =
                        if (clear) null else mirror.locationUpdatedAtEpochMillis,
                    locationAccuracyMeters =
                        if (clear) null else mirror.locationAccuracyMeters,
                    sharingOn = if (clear) false else mirror.sharingOn,
                    lastCheckInAtEpochMillis =
                        lastCheckInAt ?: mirror.lastCheckInAtEpochMillis,
                    nextCheckInDueEpochMillis =
                        if (clear) null else nextCheckInDue,
                    graceMinutes = envelope.graceMinutes,
                    expectedEndEpochMillis = envelope.expectedEndEpochMillis,
                    advocatePhone = advocatePhone ?: mirror.advocatePhone,
                    updatedAtEpochMillis = now
                )
            } else {
                EnvelopeMirror(
                    envelopeId = envelope.id,
                    advocateUid = envelope.ownerId,
                    status = status,
                    lastCheckInAtEpochMillis = lastCheckInAt,
                    nextCheckInDueEpochMillis = if (clear) null else nextCheckInDue,
                    graceMinutes = envelope.graceMinutes,
                    expectedEndEpochMillis = envelope.expectedEndEpochMillis,
                    advocatePhone = advocatePhone,
                    updatedAtEpochMillis = now
                )
            }
            repo.updateMirror(
                updated,
                includeLocation = false,
                clearLocation = clear,
                clearSos = clear
            )
        } catch (failure: Exception) {
            // Mirror is best-effort; the local record stands.
            if (failure is kotlinx.coroutines.CancellationException) throw failure
        }
    }

    /** Sentinel distinguishing mirror-read timeout from no document. */
    private data class MirrorRead(val mirror: EnvelopeMirror?)

    /**
     * Expires one overdue envelope: a LIVE plan past end+grace, or a
     * stale ESCALATING SOS past its session end+grace (C1 — a
     * left-over SOS must not brick Watch me forever). Re-read inside
     * the transaction, status + hash-chained EXPIRED event together,
     * anchor after commit, deadline worker + queued SOS texts
     * cancelled, then a best-effort mirror clear (SOS, location and
     * next check-in deleted) so sharing/alerting stops with the
     * status change. True when this call expired it.
     */
    private suspend fun expireEnvelope(envelope: EnvelopeEntity): Boolean {
        val now = System.currentTimeMillis()
        if (!SosHomeRules.isExpirable(
                envelope.status, envelope.expectedEndEpochMillis,
                envelope.graceMinutes, now
            )
        ) return false
        val expired = runCatching {
            val write: suspend () -> TimelineEventEntity? = {
                val fresh = envelopeDao.getLatestVersion(envelope.id)
                if (fresh == null || fresh.ownerId != envelope.ownerId ||
                    fresh.version != envelope.version ||
                    !SosHomeRules.isExpirable(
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
                            if (fresh.status == EnvelopeLifecycle.ESCALATING) {
                                "SOS session end passed without ending; expired"
                            } else {
                                "Expected end and grace passed without closing"
                            }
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
        if (expired) {
            appContext?.let { context ->
                WatchDeadlineScheduler.cancel(context, envelope.id)
            }
            runCatching { outboxDao?.cancelQueuedForEnvelope(envelope.id) }
            pushMirror(
                envelope = envelope,
                status = EnvelopeLifecycle.EXPIRED,
                lastCheckInAt = null,
                nextCheckInDue = null,
                clear = true
            )
        }
        return expired
    }

    private suspend fun refresh() {
        // Expiry sweep: an overdue LIVE plan and a stale ESCALATING
        // SOS expire on Home too, not only when a detail screen is
        // opened — a left-over SOS must never brick Watch me (C1).
        val sweepNow = System.currentTimeMillis()
        latest.filter {
            SosHomeRules.isExpirable(
                it.status, it.expectedEndEpochMillis, it.graceMinutes, sweepNow
            )
        }.forEach { expireEnvelope(it) }
        val envelopes = latest
        // Independent facts (M10): live timer and active SOS are
        // tracked separately even though the hero state prioritises.
        _liveEnvelope.value =
            envelopes.firstOrNull { it.status == EnvelopeLifecycle.LIVE }
        _escalatingEnvelope.value =
            envelopes.firstOrNull { it.status == EnvelopeLifecycle.ESCALATING }
        fun pick(status: String): EnvelopeEntity? =
            envelopes.firstOrNull { it.status == status }
        val escalating = pick(EnvelopeLifecycle.ESCALATING)
        val live = pick(EnvelopeLifecycle.LIVE)
        val proposed = pick(EnvelopeLifecycle.PROPOSED)
        val current = escalating ?: live ?: proposed
        if (current == null) {
            _state.value = HomeUiState.NoEnvelope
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
                val lastCheckInAt = checkIns.maxOfOrNull { it.timestampEpochMillis }
                    ?: current.startEpochMillis
                val nextDue = lastCheckInAt + current.intervalMinutes * 60_000L
                _state.value = HomeUiState.Live(
                    envelope = current,
                    // Rounded up: 30 seconds left is "1m", never "0m";
                    // past the end, overdue says so explicitly.
                    minutesLeft = SosHomeRules.minutesLeftCeil(
                        now, current.expectedEndEpochMillis
                    ),
                    overdue = SosHomeRules.isOverdue(
                        now, current.expectedEndEpochMillis
                    ),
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

    companion object {
        /** Envelope type stored for Watch-me check-in timers. */
        const val WATCH_ME_TYPE = "WATCH_ME"
        private const val WATCH_RULESET = "watch-me-1"
        private const val WATCH_GRACE_MINUTES = 10
    }
}

class HomeViewModelFactory(
    private val container: AppContainer,
    private val appContext: Context? = null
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
            container.chainHeadAnchor,
            appContext,
            container.outboxDao
        ) as T
    }
}
