package com.barsentinel.ui.sos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.barsentinel.data.auth.AuthRepository
import com.barsentinel.data.local.EnvelopeDao
import com.barsentinel.data.local.TimelineDao
import com.barsentinel.data.local.toChainEvent
import com.barsentinel.domain.timeline.SosHistoryFilter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * SOS history state (completion build, job-list #17). Read-only: the
 * screen lists SOS events from the hash-chained timeline and never
 * writes anything.
 */
data class SosHistoryUiState(
    val entries: List<SosHistoryFilter.SosHistoryEntry> = emptyList(),
    val isLoading: Boolean = true
)

class SosHistoryViewModel(
    private val timelineDao: TimelineDao,
    private val envelopeDao: EnvelopeDao,
    private val authRepository: AuthRepository? = null
) : ViewModel() {

    private val _state = MutableStateFlow(SosHistoryUiState())
    val state: StateFlow<SosHistoryUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            // TimelineDao has no "all envelopes" query, so the envelope
            // list supplies the ids and each envelope's chain is read
            // one-shot. Both reads are read-only.
            // Owner-scoped: SOS history only ever reads this account's plans.
            val uid = authRepository?.currentUser()?.uid
            if (uid == null) {
                _state.update { it.copy(entries = emptyList(), isLoading = false) }
                return@launch
            }
            envelopeDao.getLatestVersionsForOwner(uid).collect { envelopes ->
                val events = envelopes.flatMap { envelope ->
                    timelineDao.getAllList(envelope.id).map { it.toChainEvent() }
                }
                _state.update {
                    it.copy(
                        entries = SosHistoryFilter.filter(
                            events,
                            practiceEnvelopeIds = envelopes
                                .filter { envelope -> envelope.isPractice }
                                .map { envelope -> envelope.id }
                                .toSet()
                        ),
                        isLoading = false
                    )
                }
            }
        }
    }
}

class SosHistoryViewModelFactory(
    private val timelineDao: TimelineDao,
    private val envelopeDao: EnvelopeDao,
    private val authRepository: AuthRepository? = null
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(SosHistoryViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return SosHistoryViewModel(timelineDao, envelopeDao, authRepository) as T
    }
}
