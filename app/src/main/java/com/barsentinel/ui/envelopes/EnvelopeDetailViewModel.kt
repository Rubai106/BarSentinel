package com.barsentinel.ui.envelopes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.barsentinel.data.local.AcceptanceDao
import com.barsentinel.data.local.BarSentinelDatabase
import com.barsentinel.data.local.ChainHeadAnchor
import com.barsentinel.data.local.CheckInDao
import com.barsentinel.data.local.CheckInEntity
import com.barsentinel.data.local.ContactDao
import com.barsentinel.data.local.EnvelopeDao
import com.barsentinel.data.local.EnvelopeEntity
import com.barsentinel.data.local.TimelineEventEntity
import com.barsentinel.data.local.TimelineWriter
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.envelope.EnvelopeLifecycle
import com.barsentinel.domain.timeline.TimelineChain
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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
    val confirmation: String? = null,
    /** Set when an action fails; the Room change and the timeline event are atomic, so nothing was stored. */
    val error: String? = null,
    /** True until the envelope versions first arrive; false after that, even when nothing was found. */
    val isLoading: Boolean = true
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
 * Nothing here sends anything to anyone: there is no server yet, so no
 * buddy is notified by any of these actions.
 */
class EnvelopeDetailViewModel(
    private val envelopeId: String,
    private val database: BarSentinelDatabase,
    private val envelopeDao: EnvelopeDao,
    private val timelineWriter: TimelineWriter,
    private val contactDao: ContactDao,
    private val checkInDao: CheckInDao,
    private val acceptanceDao: AcceptanceDao,
    private val chainHeadAnchor: ChainHeadAnchor? = null
) : ViewModel() {

    private val _state = MutableStateFlow(EnvelopeDetailUiState())
    val state: StateFlow<EnvelopeDetailUiState> = _state.asStateFlow()

    /** (id, version, buddyId) of the last envelope version buddy/acceptance were loaded for. */
    private var loadedBuddyKey: Triple<String, Int, String?>? = null

    init {
        viewModelScope.launch {
            envelopeDao.getAllVersions(envelopeId).collect { versions ->
                val latest = versions.firstOrNull()
                _state.update { it.copy(envelope = latest, isLoading = false) }
                if (latest != null) {
                    val key = Triple(latest.id, latest.version, latest.buddyId)
                    if (key != loadedBuddyKey) {
                        loadedBuddyKey = key
                        loadBuddyAndAcceptance(latest)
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

    /** DRAFT -> PROPOSED. */
    fun propose() {
        runAction("Plan proposed") {
            val envelope = currentEnvelope()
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
        }
    }

    /** PROPOSED -> LIVE. Shows no notification: there is no server yet, so no buddy is notified. */
    fun markLive() {
        runAction("Envelope is live") {
            val envelope = currentEnvelope()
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
        }
    }

    /** Records an app check-in. Allowed only while LIVE; the envelope status does not change. */
    fun checkIn() {
        runAction("Checked in") {
            val envelope = currentEnvelope()
            check(EnvelopeLifecycle.canCheckIn(envelope.status)) {
                "Cannot check in while the envelope is ${envelope.status}"
            }
            val now = System.currentTimeMillis()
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
        }
    }

    /** LIVE only: moves the expected end 30 minutes later, in place on the same version. */
    fun extend() {
        runAction("Extended by 30 minutes") {
            val envelope = currentEnvelope()
            check(EnvelopeLifecycle.canExtend(envelope.status)) {
                "Cannot extend an envelope in status ${envelope.status}"
            }
            val extended = envelope.copy(
                expectedEndEpochMillis = envelope.expectedEndEpochMillis + 30 * 60_000L
            )
            envelopeDao.update(extended)
            timelineWriter.recordEvent(
                envelopeId = envelope.id,
                eventType = TimelineChain.EXTENDED,
                canonicalPayload = TimelineChain.statusPayload(
                    EnvelopeLifecycle.LIVE, "Expected end extended by 30 minutes"
                )
            )
        }
    }

    /** PROPOSED or LIVE -> CLOSED_SAFE. */
    fun close() {
        runAction("Envelope closed") {
            val envelope = currentEnvelope()
            check(EnvelopeLifecycle.canClose(envelope.status)) {
                "Cannot close an envelope in status ${envelope.status}"
            }
            envelopeDao.update(envelope.copy(status = EnvelopeLifecycle.CLOSED_SAFE))
            timelineWriter.recordEvent(
                envelopeId = envelope.id,
                eventType = TimelineChain.CLOSED,
                canonicalPayload = TimelineChain.statusPayload(
                    EnvelopeLifecycle.CLOSED_SAFE, "Closed safely"
                )
            )
        }
    }

    private fun currentEnvelope(): EnvelopeEntity =
        _state.value.envelope ?: throw IllegalStateException("Envelope not loaded yet")

    /**
     * Runs [block] — Room change plus timeline event — in one transaction,
     * then records the anchor from the returned event once committed.
     */
    private fun runAction(confirmation: String, block: suspend () -> TimelineEventEntity) {
        if (_state.value.isBusy) return
        _state.update { it.copy(isBusy = true, error = null, confirmation = null) }
        viewModelScope.launch {
            runCatching {
                database.withTransaction { block() }
            }.onSuccess { event ->
                chainHeadAnchor?.put(event.envelopeId, event.sequence, event.eventHash)
                _state.update { it.copy(isBusy = false, confirmation = confirmation) }
            }.onFailure {
                _state.update {
                    it.copy(
                        isBusy = false,
                        error = "That didn't save. Nothing was changed — try again."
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
            chainHeadAnchor = container.chainHeadAnchor
        ) as T
    }
}
