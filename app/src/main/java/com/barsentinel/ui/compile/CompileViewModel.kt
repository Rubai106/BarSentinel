package com.barsentinel.ui.compile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.barsentinel.data.auth.AuthRepository
import com.barsentinel.data.draft.CompileDraftStore
import com.barsentinel.data.draft.DraftAnswers
import com.barsentinel.data.draft.RevisionStore
import com.barsentinel.data.local.BarSentinelDatabase
import com.barsentinel.data.local.ChainHeadAnchor
import com.barsentinel.data.local.CompilerDao
import com.barsentinel.data.local.CompilerInputEntity
import com.barsentinel.data.local.EnvelopeDao
import com.barsentinel.data.local.EnvelopeEntity
import com.barsentinel.data.local.PrecautionEntity
import com.barsentinel.data.local.TimelineWriter
import com.barsentinel.data.settings.SettingsStore
import com.barsentinel.domain.compiler.CompileResult
import com.barsentinel.domain.compiler.CompilerInput
import com.barsentinel.domain.compiler.EngagementCompiler
import com.barsentinel.domain.envelope.EnvelopeVersionData
import com.barsentinel.domain.envelope.nextVersion
import com.barsentinel.domain.timeline.TimelineChain
import com.barsentinel.di.AppContainer
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Steps of the compile flow. REVIEW is the precautions review page. */
enum class CompileStep { TYPE, VENUE, TIME, PEOPLE, TRAVEL, REVIEW }

/**
 * The compile flow's state (spec §11, Flow A). One ViewModel owns the
 * wizard steps and the review page: answers survive Back, the draft is
 * autosaved on every change, and the compiled result is recomputed from
 * the answers whenever the review page is shown.
 */
data class CompileUiState(
    val answers: DraftAnswers = DraftAnswers(),
    val step: CompileStep = CompileStep.TYPE,
    /** Dismissed precautions: rule id -> one-tap reason. */
    val dismissals: Map<String, String> = emptyMap(),
    /** The compiled plan, set when the review page is entered. */
    val result: CompileResult? = null,
    /** The base interval the result was compiled from (the advocate's setting, or 30). */
    val baseIntervalMinutes: Int = EngagementCompiler.DEFAULT_INTERVAL_MINUTES,
    val isSaving: Boolean = false,
    val savedEnvelopeId: String? = null,
    val saveFailed: Boolean = false,
    /**
     * The new version number when this run saved a revision, null for a
     * fresh save. The review screen uses it for its confirmation line
     * ("Revised plan saved as version N") instead of the draft wording.
     */
    val savedRevisionVersion: Int? = null,
    /** True when a restored draft supplied the starting answers. */
    val restoredDraft: Boolean = false
)

class CompileViewModel(
    private val draftStore: CompileDraftStore,
    private val database: BarSentinelDatabase,
    private val envelopeDao: EnvelopeDao,
    private val compilerDao: CompilerDao,
    private val timelineWriter: TimelineWriter,
    private val authRepository: AuthRepository,
    private val chainHeadAnchor: ChainHeadAnchor? = null,
    private val revisionStore: RevisionStore? = null,
    /** The advocate's own check-in default from Settings; the compiler starts from it. */
    private val settingsStore: SettingsStore? = null
) : ViewModel() {

    private val _state = MutableStateFlow(CompileUiState())
    val state: StateFlow<CompileUiState> = _state.asStateFlow()

    /**
     * The envelope this wizard run is revising, if any. Read once from
     * the [RevisionStore] at construction: the diff screen records the
     * envelope id there (with the edited answers in the draft store)
     * before opening the wizard. Null means a fresh compile — the
     * fresh-save path below is unchanged in that case.
     */
    private val revisingEnvelopeId: String? = revisionStore?.get()

    init {
        val draft = draftStore.load()
        val hasAnything = draft != DraftAnswers()
        if (hasAnything) {
            _state.update { it.copy(answers = draft, restoredDraft = true) }
        }
    }

    override fun onCleared() {
        // A revise abandoned without saving must not linger: a later
        // fresh compile would otherwise be mistaken for a revise.
        if (revisingEnvelopeId != null && _state.value.savedEnvelopeId == null) {
            revisionStore?.clear()
        }
        super.onCleared()
    }

    /** Whether the current step has everything it needs to continue. */
    fun canContinue(state: CompileUiState): Boolean = when (state.step) {
        CompileStep.TYPE -> state.answers.type != null
        CompileStep.VENUE -> state.answers.venue != null
        CompileStep.TIME -> state.answers.afterDark != null && state.answers.durationMinutes != null
        CompileStep.PEOPLE -> state.answers.company != null && state.answers.counterpartySet
        CompileStep.TRAVEL -> state.answers.travel != null && state.answers.connectivity != null
        CompileStep.REVIEW -> true
    }

    fun applyTemplate(template: CompileTemplate) {
        val answers = DraftAnswers.from(template.input)
        draftStore.save(answers)
        _state.update { it.copy(answers = answers, step = CompileStep.VENUE, dismissals = emptyMap(), result = null) }
    }

    fun clearAnswers() {
        draftStore.clear()
        _state.update { it.copy(answers = DraftAnswers(), step = CompileStep.TYPE, dismissals = emptyMap(), result = null, restoredDraft = false) }
    }

    fun updateAnswers(transform: (DraftAnswers) -> DraftAnswers) {
        _state.update { current ->
            val next = transform(current.answers)
            draftStore.save(next)
            current.copy(answers = next, result = null, dismissals = emptyMap())
        }
    }

    fun goTo(step: CompileStep) {
        _state.update { it.copy(step = step) }
    }

    fun next() {
        val current = _state.value
        val nextStep = when (current.step) {
            CompileStep.TYPE -> CompileStep.VENUE
            CompileStep.VENUE -> CompileStep.TIME
            CompileStep.TIME -> CompileStep.PEOPLE
            CompileStep.PEOPLE -> CompileStep.TRAVEL
            CompileStep.TRAVEL -> CompileStep.REVIEW
            CompileStep.REVIEW -> CompileStep.REVIEW
        }
        if (nextStep == CompileStep.REVIEW) {
            compile()
        }
        _state.update { it.copy(step = nextStep) }
    }

    fun back(): Boolean {
        val current = _state.value
        val previous = when (current.step) {
            CompileStep.TYPE -> return false
            CompileStep.VENUE -> CompileStep.TYPE
            CompileStep.TIME -> CompileStep.VENUE
            CompileStep.PEOPLE -> CompileStep.TIME
            CompileStep.TRAVEL -> CompileStep.PEOPLE
            CompileStep.REVIEW -> CompileStep.TRAVEL
        }
        _state.update { it.copy(step = previous) }
        return true
    }

    /** Recompiles from the current answers. Only valid once all answers exist. */
    fun compile() {
        val input = _state.value.answers.toCompilerInput() ?: return
        val baseInterval = settingsStore?.defaultIntervalMinutes
            ?: EngagementCompiler.DEFAULT_INTERVAL_MINUTES
        _state.update {
            it.copy(
                result = EngagementCompiler.compile(input, baseInterval),
                baseIntervalMinutes = baseInterval
            )
        }
    }

    fun dismissPrecaution(ruleId: String, reason: String) {
        _state.update { it.copy(dismissals = it.dismissals + (ruleId to reason)) }
    }

    fun restorePrecaution(ruleId: String) {
        _state.update { it.copy(dismissals = it.dismissals - ruleId) }
    }

    /**
     * Saves the compiled plan as a DRAFT envelope with its compiler input
     * and precautions (including dismissals with reasons). A draft is a
     * plan, not a live envelope: no buddy is involved, nothing is sent.
     * Saving also records the draft's creation as the first event of the
     * envelope's hash-chained timeline (DRAFT_CREATED), so the Timeline
     * verify screen has a real chain to check from the first save.
     * Times are draft placeholders (now + duration), replaced with the
     * real schedule at propose time. The owner id is the signed-in
     * Firebase uid; saving without a signed-in user fails.
     *
     * All four writes run in one Room transaction: if any of them fails,
     * none of them is stored, so the "Saving failed. Nothing was stored"
     * message is true and a retry starts clean with a fresh envelope id.
     */
    fun savePlan() {
        val current = _state.value
        val input = current.answers.toCompilerInput() ?: return
        val result = current.result ?: return
        if (current.isSaving || current.savedEnvelopeId != null) return
        val revisingId = revisingEnvelopeId
        if (revisingId != null) {
            saveRevisedPlan(current, input, result, revisingId)
            return
        }
        _state.update { it.copy(isSaving = true, saveFailed = false) }
        viewModelScope.launch {
            runCatching {
                val ownerId = authRepository.currentUser()?.uid
                    ?: throw IllegalStateException("Nobody is signed in")
                val now = System.currentTimeMillis()
                val envelopeId = UUID.randomUUID().toString()
                val draftEvent = database.withTransaction {
                    envelopeDao.insert(
                        EnvelopeEntity(
                            id = envelopeId,
                            ownerId = ownerId,
                            version = 1,
                            status = "DRAFT",
                            type = input.engagementType.name,
                            venueCategory = input.venueFamiliarity.name,
                            areaLabel = "Area not set yet",
                            startEpochMillis = now,
                            expectedEndEpochMillis = now + input.durationMinutes * 60_000L,
                            intervalMinutes = result.intervalMinutes,
                            graceMinutes = 10,
                            tier = result.tier.name,
                            rulesetVersion = result.rulesetVersion,
                            buddyId = null,
                            secondContactId = null,
                            createdAtEpochMillis = now
                        )
                    )
                    compilerDao.insertInput(
                        CompilerInputEntity(
                            envelopeId = envelopeId,
                            envelopeVersion = 1,
                            engagementType = input.engagementType.name,
                            venueFamiliarity = input.venueFamiliarity.name,
                            finishesAfterDark = input.finishesAfterDark,
                            durationMinutes = input.durationMinutes,
                            company = input.company.name,
                            counterparty = input.counterparty?.name,
                            travel = input.travel.name,
                            connectivity = input.connectivity.name
                        )
                    )
                    compilerDao.insertPrecautions(
                        result.precautions.map { precaution ->
                            val reason = current.dismissals[precaution.ruleId]
                            PrecautionEntity(
                                envelopeId = envelopeId,
                                envelopeVersion = 1,
                                ruleId = precaution.ruleId,
                                level = precaution.level.name,
                                action = precaution.action,
                                triggerText = precaution.triggerText,
                                state = if (reason == null) "ACTIVE" else "DISMISSED",
                                stateReason = reason
                            )
                        }
                    )
                    timelineWriter.recordDraftCreated(
                        envelopeId = envelopeId,
                        tier = result.tier.name,
                        rulesetVersion = result.rulesetVersion,
                        intervalMinutes = result.intervalMinutes,
                        timestampEpochMillis = now
                    )
                }
                // The anchor is recorded only after the transaction has
                // committed (in onSuccess below): SharedPreferences is
                // not part of the Room transaction, so recording it
                // inside could leave it pointing at an event that was
                // rolled back.
                draftEvent to envelopeId
            }.onSuccess { (draftEvent, envelopeId) ->
                chainHeadAnchor?.put(draftEvent.envelopeId, draftEvent.sequence, draftEvent.eventHash)
                draftStore.clear()
                _state.update { it.copy(isSaving = false, savedEnvelopeId = envelopeId) }
            }.onFailure {
                _state.update { it.copy(isSaving = false, saveFailed = true) }
            }
        }
    }
    /**
     * Saves the wizard's result as a new PROPOSED version of the envelope
     * being revised — never a fresh envelope, and never an overwrite of
     * the old version. The new envelope row, its compiler input and
     * precautions, and the REVISED timeline event run in one Room
     * transaction, mirroring the fresh-save atomicity: if any write
     * fails, none of them is stored. The anchor is recorded only after
     * the transaction commits, from the returned event. On success the
     * revise target and the draft are cleared. If the envelope cannot
     * be loaded, the save fails and nothing is stored.
     *
     * Re-acceptance is recorded as pending only: the buddy accepted the
     * previous version, not this one. The buddy is not told
     * automatically — the advocate sends the revised plan to the buddy
     * again from the envelope screen.
     */
    private fun saveRevisedPlan(
        current: CompileUiState,
        input: CompilerInput,
        result: CompileResult,
        envelopeId: String
    ) {
        _state.update { it.copy(isSaving = true, saveFailed = false) }
        viewModelScope.launch {
            runCatching {
                val now = System.currentTimeMillis()
                val versions = envelopeDao.getAllVersions(envelopeId).first()
                val latest = versions.maxByOrNull { it.version }
                    ?: throw IllegalStateException("No versions for $envelopeId")
                val revised = nextVersion(latest.toVersionData(), input, result, now)
                val revisedEvent = database.withTransaction {
                    envelopeDao.insert(revised.toEnvelopeEntity())
                    compilerDao.insertInput(
                        CompilerInputEntity(
                            envelopeId = envelopeId,
                            envelopeVersion = revised.version,
                            engagementType = input.engagementType.name,
                            venueFamiliarity = input.venueFamiliarity.name,
                            finishesAfterDark = input.finishesAfterDark,
                            durationMinutes = input.durationMinutes,
                            company = input.company.name,
                            counterparty = input.counterparty?.name,
                            travel = input.travel.name,
                            connectivity = input.connectivity.name
                        )
                    )
                    compilerDao.insertPrecautions(
                        result.precautions.map { precaution ->
                            val reason = current.dismissals[precaution.ruleId]
                            PrecautionEntity(
                                envelopeId = envelopeId,
                                envelopeVersion = revised.version,
                                ruleId = precaution.ruleId,
                                level = precaution.level.name,
                                action = precaution.action,
                                triggerText = precaution.triggerText,
                                state = if (reason == null) "ACTIVE" else "DISMISSED",
                                stateReason = reason
                            )
                        }
                    )
                    timelineWriter.recordEvent(
                        envelopeId = envelopeId,
                        eventType = TimelineChain.REVISED,
                        canonicalPayload = TimelineChain.statusPayload(
                            "REVISED",
                            "Version ${revised.version} — revised plan, re-acceptance pending"
                        ),
                        timestampEpochMillis = now
                    )
                }
                // The anchor is recorded only after the transaction has
                // committed: SharedPreferences is not part of the Room
                // transaction, so recording it inside could leave it
                // pointing at an event that was rolled back.
                Triple(revisedEvent, envelopeId, revised.version)
            }.onSuccess { (revisedEvent, savedId, savedVersion) ->
                chainHeadAnchor?.put(revisedEvent.envelopeId, revisedEvent.sequence, revisedEvent.eventHash)
                revisionStore?.clear()
                draftStore.clear()
                _state.update {
                    it.copy(
                        isSaving = false,
                        savedEnvelopeId = savedId,
                        savedRevisionVersion = savedVersion
                    )
                }
            }.onFailure {
                _state.update { it.copy(isSaving = false, saveFailed = true) }
            }
        }
    }
}

private fun EnvelopeEntity.toVersionData(): EnvelopeVersionData = EnvelopeVersionData(
    id = id,
    ownerId = ownerId,
    version = version,
    status = status,
    type = type,
    venueCategory = venueCategory,
    areaLabel = areaLabel,
    startEpochMillis = startEpochMillis,
    expectedEndEpochMillis = expectedEndEpochMillis,
    intervalMinutes = intervalMinutes,
    graceMinutes = graceMinutes,
    tier = tier,
    rulesetVersion = rulesetVersion,
    buddyId = buddyId,
    secondContactId = secondContactId,
    createdAtEpochMillis = createdAtEpochMillis
)

private fun EnvelopeVersionData.toEnvelopeEntity(): EnvelopeEntity = EnvelopeEntity(
    id = id,
    ownerId = ownerId,
    version = version,
    status = status,
    type = type,
    venueCategory = venueCategory,
    areaLabel = areaLabel,
    startEpochMillis = startEpochMillis,
    expectedEndEpochMillis = expectedEndEpochMillis,
    intervalMinutes = intervalMinutes,
    graceMinutes = graceMinutes,
    tier = tier,
    rulesetVersion = rulesetVersion,
    buddyId = buddyId,
    secondContactId = secondContactId,
    createdAtEpochMillis = createdAtEpochMillis
)

class CompileViewModelFactory(
    private val draftStore: CompileDraftStore,
    private val container: AppContainer,
    private val revisionStore: RevisionStore? = null
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(CompileViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return CompileViewModel(
            draftStore,
            container.database,
            container.envelopeDao,
            container.compilerDao,
            TimelineWriter(container.timelineDao),
            container.authRepository,
            container.chainHeadAnchor,
            revisionStore,
            container.settingsStore
        ) as T
    }
}
