package com.barsentinel.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.barsentinel.data.auth.AuthRepository
import com.barsentinel.data.buddy.BuddyRepository
import com.barsentinel.data.local.AcceptanceDao
import com.barsentinel.data.local.CheckInDao
import com.barsentinel.data.local.CheckInEntity
import com.barsentinel.data.local.ContactDao
import com.barsentinel.data.local.EnvelopeDao
import com.barsentinel.data.local.EnvelopeEntity
import com.barsentinel.data.local.TimelineDao
import com.barsentinel.data.local.TimelineEventEntity
import com.barsentinel.data.local.TimelineWriter
import com.barsentinel.data.local.UserDao
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.envelope.EnvelopeLifecycle
import com.barsentinel.domain.timeline.TimelineChain
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Home dashboard state, from real Room data only. Priority order for the
 * hero: escalating (SOS in progress) first — Home must never claim "no
 * live plan" while an SOS is active — then live, then proposed, then
 * none. The buddy card and recent activity read the same real rows.
 */
sealed interface HomeUiState {
    data object Loading : HomeUiState
    data class NoEnvelope(val draftCount: Int = 0) : HomeUiState
    data class Proposed(
        val envelope: EnvelopeEntity,
        val buddyName: String?,
        val buddyPhone: String?,
        /** Real acceptance for this exact version; null = no decision yet. */
        val acceptance: String?
    ) : HomeUiState
    data class Live(
        val envelope: EnvelopeEntity,
        val minutesLeft: Int,
        val nextCheckInMinutes: Int,
        val checkInCurrent: Int,
        val checkInTotal: Int,
        val buddyName: String?,
        val buddyPhone: String?
    ) : HomeUiState
    data class Escalating(
        val envelope: EnvelopeEntity,
        val buddyName: String?,
        val buddyPhone: String?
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
    private val buddyRepository: BuddyRepository? = null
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

    /** True briefly after a Home check-in so the button can confirm. */
    private val _justCheckedIn = MutableStateFlow(false)
    val justCheckedIn: StateFlow<Boolean> = _justCheckedIn.asStateFlow()

    private var latest: List<EnvelopeEntity> = emptyList()
    private var checkingIn = false

    init {
        // Owner-scoped: a second account starts with an empty Home.
        val uid = authRepository?.currentUser()?.uid
        viewModelScope.launch {
            if (uid == null) {
                latest = emptyList()
                refresh()
            } else {
                val profile = runCatching { userDao.getById(uid) }.getOrNull()
                _advocateName.value = profile?.displayName
                    ?.takeIf { it.isNotBlank() }
                    ?: authRepository?.currentUser()?.displayName.orEmpty()
                _photoPath.value = profile?.photoPath.orEmpty()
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
        val envelope = live.envelope
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            runCatching {
                val fresh = envelopeDao.getLatestVersion(envelope.id) ?: envelope
                check(EnvelopeLifecycle.canCheckIn(fresh.status)) {
                    "Cannot check in while the envelope is ${fresh.status}"
                }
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
                val repo = buddyRepository
                if (repo != null) {
                    val mirror = runCatching { repo.observeMirror(fresh.id).first() }
                        .getOrNull()
                    if (mirror != null) {
                        runCatching {
                            repo.updateMirror(
                                mirror.copy(
                                    status = EnvelopeLifecycle.LIVE,
                                    lastCheckInAtEpochMillis = now,
                                    nextCheckInDueEpochMillis =
                                        now + fresh.intervalMinutes * 60_000L,
                                    updatedAtEpochMillis = now
                                ),
                                includeLocation = false
                            )
                        }
                    }
                }
            }.onSuccess {
                _justCheckedIn.value = true
                refresh()
                delay(2_500)
                _justCheckedIn.value = false
            }
            checkingIn = false
        }
    }

    private suspend fun refresh() {
        val envelopes = latest
        val escalating = envelopes.firstOrNull { it.status == "ESCALATING" }
        val live = envelopes.firstOrNull { it.status == "LIVE" }
        val proposed = envelopes.firstOrNull { it.status == "PROPOSED" }
        val current = escalating ?: live ?: proposed
        if (current == null) {
            val drafts = envelopes.count { it.status == "DRAFT" }
            _state.value = HomeUiState.NoEnvelope(draftCount = drafts)
            return
        }
        val buddy = current.buddyId?.let { contactDao.getById(it) }
        when {
            escalating != null -> _state.value = HomeUiState.Escalating(
                envelope = current,
                buddyName = buddy?.name,
                buddyPhone = buddy?.phone
            )
            live == null -> {
                val acceptance = acceptanceDao
                    .getByEnvelopeVersion(current.id, current.version)
                    .lastOrNull()?.decision
                _state.value = HomeUiState.Proposed(
                    envelope = current,
                    buddyName = buddy?.name,
                    buddyPhone = buddy?.phone,
                    acceptance = acceptance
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
                    nextCheckInMinutes =
                        ((nextDue - now).coerceAtLeast(0L) / 60_000L).toInt(),
                    checkInCurrent = checkIns.size.coerceAtMost(total),
                    checkInTotal = total,
                    buddyName = buddy?.name,
                    buddyPhone = buddy?.phone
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
            container.buddyRepository
        ) as T
    }
}
