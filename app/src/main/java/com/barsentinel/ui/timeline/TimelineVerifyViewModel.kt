package com.barsentinel.ui.timeline

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.barsentinel.data.auth.AuthRepository
import com.barsentinel.data.local.ChainHeadAnchor
import com.barsentinel.data.local.EnvelopeDao
import com.barsentinel.data.local.TimelineDao
import com.barsentinel.data.local.toChainEvent
import com.barsentinel.domain.chain.HashChain
import com.barsentinel.domain.timeline.TimelineChain
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Timeline verify state (spec §10, Phase 3). The events flow in live from
 * Room, mapped to chain events and run through HashChain.verify() — the
 * same verifier the unit tests run, so the screen and the tests can never
 * disagree about a chain. The verdict is then checked against the
 * chain-head anchor (the last event's hash, kept apart from the database),
 * which is what catches events cut off the end: the remaining prefix
 * would verify on its own. A missing anchor is not a failure: records
 * written before anchors existed, and records whose first anchor write
 * was lost when the app was killed between the Room commit and the anchor
 * write, both record their first anchor from the verified head on first
 * verification. The anchor cannot rule out someone rewriting
 * the database and the anchor together, and the screen says so.
 */
data class TimelineVerifyUiState(
    val envelopeId: String,
    val verdict: HashChain.Verification = HashChain.Verification.Empty,
    val events: List<HashChain.ChainEvent> = emptyList(),
    val isLoading: Boolean = true,
    /** True when the envelope is not this account's: nothing is shown or anchored. */
    val notFound: Boolean = false
)

class TimelineVerifyViewModel(
    private val envelopeId: String,
    private val timelineDao: TimelineDao,
    private val anchor: ChainHeadAnchor? = null,
    private val envelopeDao: EnvelopeDao? = null,
    private val authRepository: AuthRepository? = null
) : ViewModel() {

    private val _state = MutableStateFlow(TimelineVerifyUiState(envelopeId = envelopeId))
    val state: StateFlow<TimelineVerifyUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            // Owner check first: another account's envelope reads as
            // not found, its events are never loaded, and its anchor
            // is never adopted/advanced by this account.
            if (envelopeDao != null && authRepository != null) {
                val uid = authRepository.currentUser()?.uid
                val envelope = envelopeDao.getLatestVersion(envelopeId)
                if (uid == null || envelope == null || envelope.ownerId != uid) {
                    _state.update {
                        it.copy(isLoading = false, notFound = true, events = emptyList())
                    }
                    return@launch
                }
            }
            timelineDao.getByEnvelope(envelopeId).collect { entities ->
                val chain = entities.map { it.toChainEvent() }
                _state.update {
                    it.copy(
                        verdict = verdictFor(chain),
                        events = chain,
                        isLoading = false
                    )
                }
            }
        }
    }

    /**
     * Runs the chain verifier, then the anchor check. When the chain
     * verifies and the anchor lags the verified head (the app was killed
     * between committing an event and recording the anchor), the anchor
     * is advanced to the head — otherwise a later deletion of the newest
     * events would still match the stale anchor and go undetected. The
     * anchor is never moved on a broken or mismatched chain.
     *
     * A missing anchor is handled deliberately, not skipped. Two kinds
     * of record can have none: records written before anchors existed
     * (legacy), and records whose first anchor write was lost when the
     * app was killed between the Room commit and the anchor write. Both
     * are treated the same way — when the chain verifies, the first
     * anchor is recorded from the verified head, so a later deletion of
     * the newest events is detectable from now on. A missing anchor is
     * never read as tampering for either kind of record. An empty chain
     * has nothing to anchor to, and a broken chain never gets an anchor.
     */
    private fun verdictFor(chain: List<HashChain.ChainEvent>): HashChain.Verification {
        val chainVerdict = HashChain.verify(chain)
        if (chainVerdict !is HashChain.Verification.Valid &&
            chainVerdict !is HashChain.Verification.Empty
        ) {
            return chainVerdict
        }
        val anchorStore = anchor
        val head = anchorStore?.get(_state.value.envelopeId)
        if (head == null) {
            if (chainVerdict is HashChain.Verification.Valid) {
                TimelineChain.reconciledAnchor(chain, null, null)?.let { (sequence, hash) ->
                    anchorStore?.put(_state.value.envelopeId, sequence, hash)
                }
            }
            return chainVerdict
        }
        return when (val anchorCheck = TimelineChain.checkAnchor(chain, head.sequence, head.hash)) {
            TimelineChain.AnchorCheck.Ok -> {
                if (chainVerdict is HashChain.Verification.Valid) {
                    TimelineChain.reconciledAnchor(chain, head.sequence, head.hash)?.let { (sequence, hash) ->
                        anchorStore.put(_state.value.envelopeId, sequence, hash)
                    }
                }
                chainVerdict
            }
            is TimelineChain.AnchorCheck.Mismatch ->
                HashChain.Verification.AnchorMismatch(
                    anchorCheck.reason,
                    anchorCheck.anchorSequence,
                    anchorCheck.headSequence
                )
        }
    }

    /** Re-reads the events fresh from Room, then re-runs the verifier. */
    fun reverify() {
        if (_state.value.notFound) return
        viewModelScope.launch {
            val entities = timelineDao.getByEnvelope(envelopeId).first()
            val chain = entities.map { it.toChainEvent() }
            _state.update {
                it.copy(verdict = verdictFor(chain), events = chain, isLoading = false)
            }
        }
    }
}

class TimelineVerifyViewModelFactory(
    private val timelineDao: TimelineDao,
    private val envelopeId: String,
    private val anchor: ChainHeadAnchor? = null,
    private val envelopeDao: EnvelopeDao? = null,
    private val authRepository: AuthRepository? = null
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(TimelineVerifyViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return TimelineVerifyViewModel(envelopeId, timelineDao, anchor, envelopeDao, authRepository) as T
    }
}
