package com.barsentinel.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import android.content.Context
import com.barsentinel.data.auth.AuthRepository
import com.barsentinel.data.buddy.AccountCleanup
import com.barsentinel.data.buddy.BuddyRepository
import com.barsentinel.data.local.ContactDao
import com.barsentinel.data.local.EnvelopeDao
import com.barsentinel.data.local.EnvelopeEntity
import com.barsentinel.data.local.EvidenceDao
import com.barsentinel.data.local.TimelineDao
import com.barsentinel.di.AppContainer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Home states from spec §11, from real Room data only: no envelope,
 * proposed-not-live, live. Escalating arrives with the escalation
 * engine (Phase 4).
 */
sealed interface HomeUiState {
    data object Loading : HomeUiState
    data class NoEnvelope(val draftCount: Int = 0) : HomeUiState
    data class Proposed(val envelope: EnvelopeEntity, val buddyLabel: String?) : HomeUiState
    data class Live(
        val envelope: EnvelopeEntity,
        val minutesLeft: Int,
        val fractionLeft: Float,
        val checkInCurrent: Int,
        val checkInTotal: Int,
        val buddyLabel: String?
    ) : HomeUiState
}

class HomeViewModel(
    private val envelopeDao: EnvelopeDao,
    private val timelineDao: TimelineDao,
    private val contactDao: ContactDao,
    private val evidenceDao: EvidenceDao,
    private val authRepository: AuthRepository? = null,
    private val buddyRepository: BuddyRepository? = null
) : ViewModel() {

    private val _state = MutableStateFlow<HomeUiState>(HomeUiState.Loading)
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    private val _vaultCount = MutableStateFlow(0)
    val vaultCount: StateFlow<Int> = _vaultCount.asStateFlow()

    private val _envelopeCount = MutableStateFlow(0)
    val envelopeCount: StateFlow<Int> = _envelopeCount.asStateFlow()

    private var latest: List<EnvelopeEntity> = emptyList()

    init {
        // Owner-scoped: a second account starts with an empty Home.
        val uid = authRepository?.currentUser()?.uid
        viewModelScope.launch {
            if (uid == null) {
                latest = emptyList()
                _envelopeCount.value = 0
                refresh()
            } else {
                envelopeDao.getLatestVersionsForOwner(uid).collect { envelopes ->
                    latest = envelopes
                    _envelopeCount.value = envelopes.size
                    refresh()
                }
            }
        }
        viewModelScope.launch {
            if (uid == null) {
                _vaultCount.value = 0
            } else {
                evidenceDao.getAllForOwner(uid).collect { items ->
                    _vaultCount.value = items.size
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

    /** Clears mirrors/sharing before the session ends, then signs out. */
    fun signOut(context: Context, onDone: () -> Unit) {
        viewModelScope.launch {
            runCatching {
                val uid = authRepository?.currentUser()?.uid
                val envelopeIds = if (uid == null) emptyList() else
                    envelopeDao.getAllVersionsForOwner(uid).map { it.id }.distinct()
                val repo = buddyRepository
                if (repo != null) {
                    AccountCleanup.beforeSignOutOrDelete(context, repo, uid, envelopeIds)
                }
            }
            onDone()
        }
    }

    private suspend fun refresh() {
        val envelopes = latest
        val live = envelopes.firstOrNull { it.status == "LIVE" }
        val proposed = envelopes.firstOrNull { it.status == "PROPOSED" }
        val current = live ?: proposed
        if (current == null) {
            val drafts = envelopes.count { it.status == "DRAFT" }
            _state.value = HomeUiState.NoEnvelope(draftCount = drafts)
            return
        }
        val buddyLabel = current.buddyId
            ?.let { contactDao.getById(it)?.name }
        if (live == null) {
            _state.value = HomeUiState.Proposed(current, buddyLabel)
            return
        }
        val events = timelineDao.getAllList(current.id)
        val done = events.count { it.type == "CHECKED_IN" }
        val durationMinutes = ((current.expectedEndEpochMillis - current.startEpochMillis) / 60_000L)
            .coerceAtLeast(1L)
        val total = (durationMinutes / current.intervalMinutes.coerceAtLeast(1)).toInt().coerceAtLeast(1)
        val now = System.currentTimeMillis()
        val remaining = (current.expectedEndEpochMillis - now).coerceAtLeast(0L)
        val span = (current.expectedEndEpochMillis - current.startEpochMillis).coerceAtLeast(1L)
        _state.value = HomeUiState.Live(
            envelope = current,
            minutesLeft = (remaining / 60_000L).toInt(),
            fractionLeft = (remaining.toFloat() / span.toFloat()).coerceIn(0f, 1f),
            checkInCurrent = done.coerceAtMost(total),
            checkInTotal = total,
            buddyLabel = buddyLabel
        )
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
            container.evidenceDao,
            container.authRepository,
            container.buddyRepository
        ) as T
    }
}
