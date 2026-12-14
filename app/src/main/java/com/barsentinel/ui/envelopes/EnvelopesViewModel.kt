package com.barsentinel.ui.envelopes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.barsentinel.data.auth.AuthRepository
import com.barsentinel.data.local.AcceptanceDao
import com.barsentinel.data.local.CheckInDao
import com.barsentinel.data.local.ContactDao
import com.barsentinel.data.local.EnvelopeDao
import com.barsentinel.data.local.EnvelopeEntity
import com.barsentinel.data.local.TimelineDao
import com.barsentinel.data.settings.SettingsStore
import com.barsentinel.domain.envelope.EnvelopeLifecycle
import com.barsentinel.domain.practice.PracticeMode
import com.barsentinel.di.AppContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Where a plan stands with its buddy, from records on this phone. */
enum class PlanSendState {
    /** Draft, or a proposed version with no proposal recorded: never sent. */
    NOT_SENT,

    /** A proposal was sent for this version; no decision recorded yet. */
    SENT_WAITING,

    /** A buddy accepted this exact version (recorded on this phone). */
    ACCEPTED,

    /** The latest recorded decision for this version is a decline. */
    DECLINED,

    /** No send state to report (e.g. a past plan, or live with no buddy). */
    NONE
}

/** Per-plan facts the list card shows beside the envelope row itself. */
data class PlanCardDetail(
    val buddyName: String? = null,
    val sendState: PlanSendState = PlanSendState.NONE,
    val checkInCount: Int = 0,
    val lastCheckInEpochMillis: Long? = null
)

data class EnvelopesUiState(
    val envelopes: List<EnvelopeEntity> = emptyList(),
    val isLoading: Boolean = true,
    /** Plans never sent to a buddy: every draft, plus a proposed
     *  version with no proposal recorded for it. */
    val unsentIds: Set<String> = emptySet(),
    /** Buddy, send state and check-ins per envelope id, read from the
     *  existing contact / acceptance / check-in tables. Acceptance is
     *  the decision recorded on this phone for the exact version (the
     *  Home and detail screens record it when they observe the
     *  proposal); the list itself opens no Firestore listeners. */
    val details: Map<String, PlanCardDetail> = emptyMap()
)

class EnvelopesViewModel(
    envelopeDao: EnvelopeDao,
    authRepository: AuthRepository? = null,
    private val settingsStore: SettingsStore? = null,
    private val contactDao: ContactDao? = null,
    private val checkInDao: CheckInDao? = null,
    private val acceptanceDao: AcceptanceDao? = null,
    private val timelineDao: TimelineDao? = null
) : ViewModel() {

    private val _state = MutableStateFlow(EnvelopesUiState())
    val state: StateFlow<EnvelopesUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val uid = authRepository?.currentUser()?.uid
            if (uid == null) {
                _state.update { it.copy(envelopes = emptyList(), isLoading = false) }
            } else {
                envelopeDao.getLatestVersionsForOwner(uid).collect { envelopes ->
                    val unsent = envelopes.filter { envelope ->
                        envelope.status == EnvelopeLifecycle.DRAFT ||
                            // A practice plan is sent locally; it has
                            // no proposal id and is never "unsent"
                            // once proposed.
                            (!envelope.isPractice &&
                                envelope.status == EnvelopeLifecycle.PROPOSED &&
                                settingsStore?.proposalId(
                                    envelope.id, envelope.version
                                ) == null)
                    }.map { it.id }.toSet()
                    val details = loadDetails(uid, envelopes, unsent)
                    _state.update {
                        it.copy(
                            envelopes = envelopes,
                            isLoading = false,
                            unsentIds = unsent,
                            details = details
                        )
                    }
                }
            }
        }
    }

    /**
     * Buddy names, send states and check-ins for the listed plans.
     * Read-only over the existing DAOs; a failure here degrades the
     * cards to envelope-only facts instead of blanking the list.
     */
    private suspend fun loadDetails(
        uid: String,
        envelopes: List<EnvelopeEntity>,
        unsentIds: Set<String>
    ): Map<String, PlanCardDetail> {
        if (envelopes.isEmpty()) return emptyMap()
        return try {
            val ids = envelopes.map { it.id }
            val contacts = contactDao?.getAllForOwnerList(uid)
                ?.associateBy { it.id } ?: emptyMap()
            val checkIns = checkInDao?.getForEnvelopes(ids) ?: emptyList()
            val acceptances = acceptanceDao?.getForEnvelopes(ids) ?: emptyList()
            envelopes.associate { envelope ->
                val ownCheckIns = checkIns.filter { it.envelopeId == envelope.id }
                // Identity-checked acceptance: a decision counts only
                // for the plan's CURRENT buddy, who must still exist
                // as a contact. Contact-id rows match exactly; uid
                // rows count only while a proposal is recorded for
                // this version and no buddy change followed them.
                val buddyContact = envelope.buddyId?.let { contacts[it] }
                val proposalRecorded =
                    settingsStore?.proposalId(envelope.id, envelope.version) != null
                val events = timelineDao?.let { dao ->
                    runCatching { dao.getAllList(envelope.id) }.getOrDefault(emptyList())
                } ?: emptyList()
                val lastSendAt = events
                    .filter { it.type == "PROPOSED" || it.type == "BUDDY_CHANGED" }
                    .maxOfOrNull { it.timestampEpochMillis }
                val lastBuddyChangeAt = events
                    .filter { it.type == "BUDDY_CHANGED" }
                    .maxOfOrNull { it.timestampEpochMillis }
                fun decisionRow(decision: String) = acceptances
                    .filter {
                        it.envelopeId == envelope.id &&
                            it.envelopeVersion == envelope.version &&
                            it.decision == decision
                    }
                    .filter { row ->
                        when {
                            envelope.isPractice ->
                                PracticeMode.isPracticeAcceptance(
                                    isPractice = true,
                                    envelopeBuddyId = envelope.buddyId,
                                    acceptanceBuddyId = row.buddyId,
                                    decision = row.decision
                                )
                            buddyContact == null -> false
                            row.buddyId == envelope.buddyId ||
                                row.buddyId == "${envelope.buddyId}#DECLINED" -> true
                            // Uid-keyed row from the recorded proposal.
                            proposalRecorded &&
                                (lastBuddyChangeAt == null ||
                                    row.timestampEpochMillis >= lastBuddyChangeAt) -> true
                            else -> false
                        }
                    }
                    .maxByOrNull { it.timestampEpochMillis }
                val acceptedRow = decisionRow("ACCEPTED")
                val declinedRow = decisionRow("DECLINED")
                val sendState = when {
                    acceptedRow != null &&
                        (declinedRow == null ||
                            acceptedRow.timestampEpochMillis >=
                            declinedRow.timestampEpochMillis) ->
                        PlanSendState.ACCEPTED
                    // A resend after the decline is pending again:
                    // the old decline no longer describes this plan.
                    declinedRow != null && lastSendAt != null &&
                        lastSendAt > declinedRow.timestampEpochMillis ->
                        PlanSendState.SENT_WAITING
                    declinedRow != null -> PlanSendState.DECLINED
                    // Sent to the practice buddy, waiting on this phone.
                    envelope.isPractice &&
                        envelope.status == EnvelopeLifecycle.PROPOSED &&
                        PracticeMode.isPracticeBuddy(envelope.buddyId) ->
                        PlanSendState.SENT_WAITING
                    envelope.id in unsentIds -> PlanSendState.NOT_SENT
                    // Buddy contact deleted/unknown: no waiting claim.
                    !envelope.isPractice && envelope.buddyId != null &&
                        buddyContact == null -> PlanSendState.NONE
                    proposalRecorded -> PlanSendState.SENT_WAITING
                    else -> PlanSendState.NONE
                }
                envelope.id to PlanCardDetail(
                    // The practice sentinel is not a contact; the
                    // card labels it practice instead of naming it.
                    buddyName = if (envelope.isPractice) {
                        null
                    } else {
                        buddyContact?.name
                    },
                    sendState = sendState,
                    checkInCount = ownCheckIns.size,
                    lastCheckInEpochMillis =
                        ownCheckIns.maxOfOrNull { it.timestampEpochMillis }
                )
            }
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            emptyMap()
        }
    }
}

class EnvelopesViewModelFactory(
    private val container: AppContainer
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(EnvelopesViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return EnvelopesViewModel(
            container.database.envelopeDao(),
            container.authRepository,
            container.settingsStore,
            container.contactDao,
            container.checkInDao,
            container.acceptanceDao,
            container.timelineDao
        ) as T
    }
}
