package com.barsentinel.ui.timeline

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.barsentinel.data.local.TimelineDao
import com.barsentinel.data.local.toChainEvent
import com.barsentinel.domain.chain.HashChain
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Timeline verify state (spec §10, Phase 3). The events flow in live from
 * Room, mapped to chain events and run through HashChain.verify() — the
 * same verifier the unit tests run, so the screen and the tests can never
 * disagree about a chain.
 */
data class TimelineVerifyUiState(
    val envelopeId: String,
    val verdict: HashChain.Verification = HashChain.Verification.Empty,
    val events: List<HashChain.ChainEvent> = emptyList(),
    val isLoading: Boolean = true
)

class TimelineVerifyViewModel(
    envelopeId: String,
    timelineDao: TimelineDao
) : ViewModel() {

    private val _state = MutableStateFlow(TimelineVerifyUiState(envelopeId = envelopeId))
    val state: StateFlow<TimelineVerifyUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            timelineDao.getByEnvelope(envelopeId).collect { entities ->
                val chain = entities.map { it.toChainEvent() }
                _state.update {
                    it.copy(
                        verdict = HashChain.verify(chain),
                        events = chain,
                        isLoading = false
                    )
                }
            }
        }
    }

    /** Re-runs the verifier over the events already loaded. */
    fun reverify() {
        _state.update { it.copy(verdict = HashChain.verify(it.events)) }
    }
}

class TimelineVerifyViewModelFactory(
    private val timelineDao: TimelineDao,
    private val envelopeId: String
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(TimelineVerifyViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return TimelineVerifyViewModel(envelopeId, timelineDao) as T
    }
}
