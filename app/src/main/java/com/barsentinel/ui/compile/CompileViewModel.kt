package com.barsentinel.ui.compile

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.barsentinel.data.auth.AuthRepository
import com.barsentinel.data.draft.CompileDraftStore
import com.barsentinel.data.draft.DraftAnswers
import com.barsentinel.data.draft.DraftKind
import com.barsentinel.data.draft.RevisionStore
import com.barsentinel.data.local.BarSentinelDatabase
import com.barsentinel.data.local.ChainHeadAnchor
import com.barsentinel.data.local.ContactDao
import com.barsentinel.data.local.ContactEntity
import com.barsentinel.data.local.CompilerDao
import com.barsentinel.data.local.CompilerInputEntity
import com.barsentinel.data.local.EnvelopeDao
import com.barsentinel.data.local.EnvelopeEntity
import com.barsentinel.data.local.LocationSharingStore
import com.barsentinel.data.local.PrecautionEntity
import com.barsentinel.data.local.TimelineWriter
import com.barsentinel.data.buddy.BuddyRepository
import com.barsentinel.data.settings.SettingsStore
import com.barsentinel.domain.buddy.EnvelopeMirror
import com.barsentinel.domain.compiler.PrecautionLevel
import com.barsentinel.domain.compiler.CompileResult
import com.barsentinel.domain.compiler.CompilerInput
import com.barsentinel.data.location.LocationSharingServiceController
import com.barsentinel.domain.compiler.Company
import com.barsentinel.domain.compiler.Connectivity
import com.barsentinel.domain.compiler.Counterparty
import com.barsentinel.domain.compiler.EngagementCompiler
import com.barsentinel.domain.compiler.EngagementType
import com.barsentinel.domain.compiler.Invalidation
import com.barsentinel.domain.compiler.Precaution
import com.barsentinel.domain.compiler.RiskTier
import com.barsentinel.domain.compiler.Travel
import com.barsentinel.domain.compiler.VenueFamiliarity
import com.barsentinel.domain.envelope.EnvelopeVersionData
import com.barsentinel.domain.envelope.EnvelopeLifecycle
import com.barsentinel.domain.envelope.PlanSchedule
import com.barsentinel.domain.practice.PracticeMode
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
    val restoredDraft: Boolean = false,
    /** Which kind of run the restored draft belongs to, for its banner. */
    val restoredDraftKind: DraftKind? = null,
    /** Banner shown until the advocate moves off the restored step. */
    val showRestoredDraftBanner: Boolean = false,
    /** True when this run is revising an existing envelope. */
    val isRevision: Boolean = false,
    /**
     * True while the revision target's metadata (interval, practice-ness,
     * second contact, original answers) is still loading. Compile and
     * save are gated until it arrives, so neither runs on guessed values.
     */
    val revisionMetadataLoading: Boolean = false,
    /** Set when the revision target can no longer be revised (closed/escalating). */
    val revisionBlocked: Boolean = false,
    /** This account's trusted contacts, for the R-05 second-contact picker. */
    val contacts: List<ContactEntity> = emptyList(),
    /** Designated second contact (R-05), chosen on the review page. */
    val secondContactId: String? = null,
    /** Schedule validation failure for the current answers, if any. */
    val scheduleError: PlanSchedule.Error? = null,
    /**
     * The picked start is already past (beyond a small tolerance for
     * picking "now"). Kept beside [scheduleError] because PlanSchedule
     * has no such case; a revision keeping its original, already-started
     * start time is exempt.
     */
    val scheduleStartInPast: Boolean = false,
    /**
     * Practice run: the saved plan is practice (sentinel buddy, stays
     * on this phone). From the route for a fresh run, or from the
     * envelope being revised — a revision never converts either way.
     */
    val isPractice: Boolean = false
) {
    /** R-05 fired and no second contact is designated yet: save is blocked. Practice needs none. */
    val secondContactRequired: Boolean
        get() = PracticeMode.secondContactRequired(
            isPractice = isPractice,
            hasSecondContactRule =
                result?.precautions?.any { it.ruleId == "R-05" } == true,
            secondContactDesignated = secondContactId != null
        )
}

/** Why a revision save was refused, as a typed code — never string-matched. */
private enum class RevisionRefusal {
    BLOCKED_STATUS, NOT_OWNER, NOT_FOUND, SECOND_CONTACT_IS_BUDDY
}

private class RevisionRefusedException(val refusal: RevisionRefusal) : Exception()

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
    private val settingsStore: SettingsStore? = null,
    private val buddyRepository: BuddyRepository? = null,
    private val contactDao: ContactDao? = null,
    private val appContext: Context? = null,
    /** True when this run was opened as a practice run (Home's one door). */
    private val practiceRun: Boolean = false
) : ViewModel() {

    private val _state = MutableStateFlow(CompileUiState())
    val state: StateFlow<CompileUiState> = _state.asStateFlow()

    /**
     * The envelope this wizard run is revising, if any. Read once from
     * the [RevisionStore] at construction: the diff screen records the
     * envelope id there (with the edited answers in the draft store)
     * before opening the wizard. Null means a fresh compile — the
     * fresh-save path below is unchanged in that case.
     *
     * A practice run never revises: a stored revision target is ignored
     * and cleared, so an abandoned revision cannot hijack the practice
     * wizard and save its answers as a new version of a real plan.
     * Mutable because clearing the answers abandons the revision too.
     */
    private var revisingEnvelopeId: String? = if (practiceRun) {
        revisionStore?.clear()
        null
    } else {
        revisionStore?.get()
    }

    /**
     * Which fresh slot this run drafts into once it is not revising.
     * Starts from the route; revising a practice plan makes it PRACTICE
     * so clearing that revision starts a practice draft, not a real one.
     */
    private var freshDraftKind: DraftKind =
        if (practiceRun) DraftKind.PRACTICE else DraftKind.REAL

    /** The draft slot this run currently reads and writes. */
    private val draftKind: DraftKind
        get() = if (revisingEnvelopeId != null) {
            DraftKind.REVISION
        } else {
            freshDraftKind
        }

    /**
     * Interval a revision compiles from: the accepted plan's interval,
     * not today's Settings default. A settings change alone must not
     * manufacture a material interval diff (phantom demotion); the
     * new default applies to new plans. Null for a fresh compile.
     */
    private var revisionBaseIntervalMinutes: Int? = null

    /** The revised plan's original start, exempt from start-in-past. */
    private var revisionOriginalStartEpochMillis: Long? = null

    /** The revised plan's original company, for the R-11 alone check. */
    private var revisionOriginalCompany: Company? = null

    /**
     * True when a revision draft was restored: its dismissals (including
     * an empty map, after every dismissal was undone) are authoritative
     * and the stored version's dismissals must not be merged back in.
     */
    private var revisionDraftRestored: Boolean = false

    /** True once dismissals are edited in this run; same authority rule. */
    private var dismissalsTouched: Boolean = false

    /** True once the trusted-contact list has emitted at least once. */
    private var contactsLoaded: Boolean = false

    init {
        // Only this run's slot is read: a draft of another kind (or
        // another account) is absent here and left untouched.
        val snapshot = draftStore.load(draftKind, revisingEnvelopeId)
        val hasAnything = snapshot.hasContent
        revisionDraftRestored =
            revisingEnvelopeId != null && hasAnything
        _state.update {
            val answers = deriveScheduleAnswers(
                if (hasAnything) snapshot.answers else it.answers
            )
            val step = restoredStep(snapshot.stepName, answers)
            it.copy(
                answers = answers,
                step = step,
                restoredDraft = hasAnything,
                restoredDraftKind = if (hasAnything) draftKind else null,
                showRestoredDraftBanner = hasAnything,
                dismissals = snapshot.dismissals,
                secondContactId = snapshot.secondContactId,
                isRevision = revisingEnvelopeId != null,
                revisionMetadataLoading = revisingEnvelopeId != null,
                // A revision takes practice-ness from its envelope
                // (loaded below), never from the route.
                isPractice = practiceRun && revisingEnvelopeId == null,
                scheduleError = scheduleErrorFor(answers),
                scheduleStartInPast = startInPastFor(answers)
            )
        }
        // Resuming on the review page recompiles at once, unless the
        // revision metadata is still loading (it recompiles on arrival).
        if (_state.value.step == CompileStep.REVIEW &&
            !_state.value.revisionMetadataLoading
        ) {
            compile()
        }
        // Trusted contacts for the R-05 second-contact picker,
        // owner-scoped like every other contact read.
        val contacts = contactDao
        if (contacts != null) {
            viewModelScope.launch {
                val uid = authRepository.currentUser()?.uid ?: return@launch
                contacts.getAllForOwner(uid).collect { owned ->
                    contactsLoaded = true
                    // A designated second contact that no longer
                    // exists (deleted since the draft/envelope named
                    // it) must not silently satisfy R-05: clear the
                    // designation so the picker asks again.
                    val designated = _state.value.secondContactId
                    if (designated != null &&
                        owned.none { it.id == designated }
                    ) {
                        draftStore.saveSecondContact(
                            draftKind, null, revisingEnvelopeId
                        )
                    }
                    _state.update { current ->
                        current.copy(
                            contacts = owned,
                            secondContactId = current.secondContactId
                                ?.takeIf { id -> owned.any { it.id == id } }
                        )
                    }
                }
            }
        }
        val revisingId = revisingEnvelopeId
        if (revisingId != null) {
            // Prefill area/schedule/second contact from the envelope
            // being revised and block the run early when it is closed
            // or escalating. Owner-checked: another account's plan
            // prefills nothing and blocks the revision.
            viewModelScope.launch {
                val uid = authRepository.currentUser()?.uid
                val latest = runCatching {
                    envelopeDao.getAllVersions(revisingId).first()
                        .maxByOrNull { it.version }
                }.getOrNull()
                // The revision may have been abandoned (answers
                // cleared) while this load was in flight; a stale
                // arrival must not resurrect it.
                if (revisingEnvelopeId != revisingId) return@launch
                if (latest == null || uid == null || latest.ownerId != uid) {
                    _state.update {
                        it.copy(
                            revisionBlocked = true,
                            revisionMetadataLoading = false
                        )
                    }
                    return@launch
                }
                revisionBaseIntervalMinutes = latest.intervalMinutes
                revisionOriginalStartEpochMillis = latest.startEpochMillis
                revisionOriginalCompany = runCatching {
                    compilerDao.getInput(latest.id, latest.version)?.company
                        ?.let { enumValueOf<Company>(it) }
                }.getOrNull()
                freshDraftKind = if (latest.isPractice) {
                    DraftKind.PRACTICE
                } else {
                    DraftKind.REAL
                }
                // Stored dismissals carry into the revision only when
                // no revision draft was restored and none were edited
                // in this run. Otherwise the current dismissals are
                // authoritative — a precaution the advocate restored
                // (undo dismissal) stays restored, even when that
                // leaves the map empty.
                val storedDismissals = if (
                    revisionDraftRestored || dismissalsTouched
                ) {
                    null
                } else {
                    runCatching {
                        compilerDao.getPrecautionsList(latest.id, latest.version)
                    }.getOrDefault(emptyList())
                        .filter { it.state == "DISMISSED" && it.stateReason != null }
                        .associate { it.ruleId to it.stateReason!! }
                }
                _state.update { current ->
                    val answers = deriveScheduleAnswers(
                        current.answers.copy(
                            areaLabel = current.answers.areaLabel.ifBlank {
                                latest.areaLabel
                                    .takeUnless { it == LEGACY_AREA_PLACEHOLDER }
                                    .orEmpty()
                            },
                            startEpochMillis = current.answers.startEpochMillis
                                ?: latest.startEpochMillis,
                            endEpochMillis = current.answers.endEpochMillis
                                ?: latest.expectedEndEpochMillis
                        )
                    )
                    current.copy(
                        isPractice = latest.isPractice,
                        revisionBlocked = latest.status !in REVISABLE_STATUSES,
                        revisionMetadataLoading = false,
                        answers = answers,
                        scheduleError = scheduleErrorFor(answers),
                        scheduleStartInPast = startInPastFor(answers),
                        secondContactId = if (latest.isPractice) {
                            null
                        } else {
                            (current.secondContactId
                                ?: latest.secondContactId)
                                ?.takeIf { id ->
                                    !contactsLoaded ||
                                        current.contacts.any { it.id == id }
                                }
                        },
                        dismissals = storedDismissals ?: current.dismissals
                    )
                }
                // Metadata arrived: interval, practice-ness and second
                // contact are now the envelope's, so a review page
                // reached while loading recompiles from correct values.
                if (_state.value.step == CompileStep.REVIEW ||
                    _state.value.result != null
                ) {
                    compile()
                }
            }
        }
    }

    /**
     * The step a restored draft resumes on, clamped to the first step
     * whose answers are still missing so a stale or partial draft
     * cannot land past a question it never answered.
     */
    private fun restoredStep(
        stepName: String?,
        answers: DraftAnswers
    ): CompileStep {
        val restored = CompileStep.entries
            .firstOrNull { it.name == stepName }
            ?: return CompileStep.TYPE
        val probe = CompileUiState(
            answers = answers,
            scheduleError = scheduleErrorFor(answers),
            scheduleStartInPast = startInPastFor(answers)
        )
        val firstIncomplete = CompileStep.entries
            .filter { it != CompileStep.REVIEW }
            .firstOrNull { !canContinue(probe.copy(step = it)) }
            ?: CompileStep.REVIEW
        return if (restored.ordinal <= firstIncomplete.ordinal) {
            restored
        } else {
            firstIncomplete
        }
    }

    /**
     * Duration and after-dark are derived from the picked schedule,
     * never asked separately where they could contradict it. Without
     * a full schedule the answers keep whatever they had (templates).
     */
    private fun deriveScheduleAnswers(answers: DraftAnswers): DraftAnswers {
        val start = answers.startEpochMillis ?: return answers
        val end = answers.endEpochMillis ?: return answers
        if (end <= start) return answers
        return answers.copy(
            durationMinutes = PlanSchedule.durationMinutes(start, end),
            afterDark = PlanSchedule.finishesAfterDark(end)
        )
    }

    private fun scheduleErrorFor(answers: DraftAnswers): PlanSchedule.Error? {
        // Only complain once the advocate has started the schedule;
        // an untouched step shows its hint, not an error.
        if (answers.areaLabel.isBlank() &&
            answers.startEpochMillis == null &&
            answers.endEpochMillis == null
        ) {
            return null
        }
        return PlanSchedule.validate(
            answers.areaLabel,
            answers.startEpochMillis,
            answers.endEpochMillis,
            System.currentTimeMillis()
        )
    }

    /**
     * True when the picked start is already past, beyond a small
     * tolerance so picking "now" (minute precision, a slow tap through
     * the wizard) is not rejected. A revision that keeps the plan's
     * original start is exempt — a live plan has legitimately started —
     * and while that original is still loading nothing is flagged.
     */
    private fun startInPastFor(
        answers: DraftAnswers,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val start = answers.startEpochMillis ?: return false
        if (revisingEnvelopeId != null) {
            val original = revisionOriginalStartEpochMillis ?: return false
            if (start == original) return false
        }
        return start < nowEpochMillis - START_PAST_TOLERANCE_MILLIS
    }

    /** Designates the R-05 second contact (review page picker). */
    fun selectSecondContact(contactId: String?) {
        // Practice designates nobody; the picker is not shown there.
        if (_state.value.isPractice) return
        draftStore.saveSecondContact(draftKind, contactId, revisingEnvelopeId)
        _state.update { it.copy(secondContactId = contactId) }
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
        CompileStep.TIME -> state.scheduleError == null &&
            !state.scheduleStartInPast &&
            state.answers.hasSchedule &&
            state.answers.afterDark != null &&
            state.answers.durationMinutes != null
        CompileStep.PEOPLE -> state.answers.company != null && state.answers.counterpartySet
        CompileStep.TRAVEL -> state.answers.travel != null && state.answers.connectivity != null
        CompileStep.REVIEW -> true
    }

    /** True when a template would overwrite answers the advocate already gave. */
    fun templateNeedsConfirm(): Boolean {
        val current = _state.value
        return current.restoredDraft || current.isRevision ||
            current.answers != DraftAnswers() || current.dismissals.isNotEmpty()
    }

    fun applyTemplate(template: CompileTemplate) {
        // Keep the advocate's own area/schedule: a template fills the
        // compiler answers, never invents a place or a time.
        val kept = _state.value.answers
        val answers = DraftAnswers.from(template.input).copy(
            areaLabel = kept.areaLabel,
            startEpochMillis = kept.startEpochMillis,
            endEpochMillis = kept.endEpochMillis
        )
        val derived = deriveScheduleAnswers(answers)
        dismissalsTouched = true
        draftStore.saveAndFlush(
            draftKind, derived, emptyMap(),
            secondContactId = _state.value.secondContactId,
            stepName = CompileStep.VENUE.name,
            revisionEnvelopeId = revisingEnvelopeId
        )
        _state.update {
            it.copy(
                answers = derived, step = CompileStep.VENUE,
                dismissals = emptyMap(), result = null,
                restoredDraft = false, restoredDraftKind = null,
                showRestoredDraftBanner = false,
                scheduleError = scheduleErrorFor(derived),
                scheduleStartInPast = startInPastFor(derived)
            )
        }
    }

    fun clearAnswers() {
        // Only this run's slot is cleared; a draft of another kind
        // (practice vs real vs another revision) is left untouched.
        draftStore.clear(draftKind, revisingEnvelopeId)
        // Clearing answers also abandons any revision target, so a
        // later fresh save is never written as a revision. The target
        // is nulled here, not just in the store: this run itself must
        // stop being a revision.
        revisionStore?.clear()
        revisingEnvelopeId = null
        revisionBaseIntervalMinutes = null
        revisionOriginalStartEpochMillis = null
        revisionOriginalCompany = null
        revisionDraftRestored = false
        dismissalsTouched = false
        _state.update {
            it.copy(
                answers = DraftAnswers(), step = CompileStep.TYPE,
                dismissals = emptyMap(), result = null,
                restoredDraft = false, restoredDraftKind = null,
                showRestoredDraftBanner = false,
                isRevision = false, revisionMetadataLoading = false,
                revisionBlocked = false, secondContactId = null,
                isPractice = freshDraftKind == DraftKind.PRACTICE,
                scheduleError = null, scheduleStartInPast = false
            )
        }
    }

    fun updateAnswers(transform: (DraftAnswers) -> DraftAnswers) {
        _state.update { current ->
            // Schedule edits re-derive duration/after-dark at once, so
            // the stored answers can never contradict the times.
            val next = deriveScheduleAnswers(transform(current.answers))
            draftStore.save(draftKind, next, revisingEnvelopeId)
            // Dismissals survive answer edits, even ones that stop a
            // rule triggering for now; only an explicit restore,
            // template, clear or save removes them.
            current.copy(
                answers = next, result = null,
                scheduleError = scheduleErrorFor(next),
                scheduleStartInPast = startInPastFor(next)
            )
        }
    }

    fun goTo(step: CompileStep) {
        val current = _state.value
        // Forward jumps must satisfy every step up to the target;
        // backward jumps are always allowed.
        if (step.ordinal > current.step.ordinal) {
            val probe = CompileStep.entries
                .filter { it.ordinal < step.ordinal && it != CompileStep.REVIEW }
                .all { canContinue(current.copy(step = it)) }
            if (!probe) return
            if (step == CompileStep.REVIEW) compile()
        }
        draftStore.saveAndFlush(
            draftKind, current.answers, _state.value.dismissals,
            secondContactId = _state.value.secondContactId,
            stepName = step.name,
            revisionEnvelopeId = revisingEnvelopeId
        )
        _state.update {
            it.copy(step = step, showRestoredDraftBanner = false)
        }
    }

    fun next() {
        val current = _state.value
        if (!canContinue(current)) return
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
        draftStore.saveAndFlush(
            draftKind, current.answers, _state.value.dismissals,
            secondContactId = _state.value.secondContactId,
            stepName = nextStep.name,
            revisionEnvelopeId = revisingEnvelopeId
        )
        _state.update {
            it.copy(step = nextStep, showRestoredDraftBanner = false)
        }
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
        draftStore.saveStep(draftKind, previous.name, revisingEnvelopeId)
        _state.update {
            it.copy(step = previous, showRestoredDraftBanner = false)
        }
        return true
    }

    /**
     * Recompiles from the current answers. Only valid once all answers
     * exist, and never while the revision metadata is still loading:
     * compiling then would use the Settings interval and the route's
     * practice-ness instead of the envelope's. The metadata arrival
     * recompiles.
     */
    fun compile() {
        if (_state.value.revisionMetadataLoading) return
        val input = _state.value.answers.toCompilerInput() ?: return
        // A revision compiles from the accepted plan's interval (see
        // revisionBaseIntervalMinutes); a fresh plan from Settings.
        val baseInterval = revisionBaseIntervalMinutes
            ?: settingsStore?.defaultIntervalMinutes
            ?: EngagementCompiler.DEFAULT_INTERVAL_MINUTES
        val compiled = EngagementCompiler.compile(input, baseInterval)
        // R-11 is an invalidation rule, not a compile rule: company
        // changed to alone since the accepted version. The diff screen
        // shows it as newly required, so the review page shows it too —
        // the same precaution the revision save stores — instead of it
        // appearing only in the saved record.
        val withR11 = if (
            revisingEnvelopeId != null &&
            revisionOriginalCompany != null &&
            revisionOriginalCompany != Company.ALONE &&
            input.company == Company.ALONE &&
            compiled.precautions.none { it.ruleId == "R-11" }
        ) {
            compiled.copy(
                precautions = (
                    compiled.precautions + Precaution(
                        ruleId = "R-11",
                        level = PrecautionLevel.REQUIRED
                    )
                    ).sortedBy { it.ruleId }
            )
        } else {
            compiled
        }
        _state.update {
            // Dismissals are kept even for rules that no longer
            // trigger: editing answers away and back must not silently
            // undo a recorded dismissal. The review page only shows a
            // dismissal beside its rule, and the save only stores
            // dismissals for precautions actually present.
            it.copy(
                result = withR11,
                baseIntervalMinutes = baseInterval
            )
        }
    }

    fun dismissPrecaution(ruleId: String, reason: String) {
        // REQUIRED precautions are not dismissible, even programmatically.
        val precaution = _state.value.result?.precautions?.firstOrNull { it.ruleId == ruleId }
        if (precaution == null || precaution.level == PrecautionLevel.REQUIRED) return
        dismissalsTouched = true
        _state.update { current ->
            val next = current.dismissals + (ruleId to reason)
            draftStore.saveDismissals(draftKind, next, revisingEnvelopeId)
            current.copy(dismissals = next)
        }
    }

    fun restorePrecaution(ruleId: String) {
        dismissalsTouched = true
        _state.update { current ->
            val next = current.dismissals - ruleId
            draftStore.saveDismissals(draftKind, next, revisingEnvelopeId)
            current.copy(dismissals = next)
        }
    }

    /**
     * Saves the compiled plan as a DRAFT envelope with its compiler input
     * and precautions (including dismissals with reasons). A draft is a
     * plan, not a live envelope: no buddy is involved, nothing is sent.
     * Saving also records the draft's creation as the first event of the
     * envelope's hash-chained timeline (DRAFT_CREATED), so the Timeline
     * verify screen has a real chain to check from the first save.
     * Area and start/end are the real values picked in the wizard —
     * saving is refused without them. The owner id is the signed-in
     * Firebase uid; saving without a signed-in user fails.
     *
     * All four writes run in one Room transaction: if any of them fails,
     * none of them is stored, so the "Saving failed. Nothing was stored"
     * message is true and a retry starts clean with a fresh envelope id.
     */
    fun savePlan() {
        val current = _state.value
        val input = current.answers.toCompilerInput() ?: return
        if (current.revisionBlocked) return
        // Never save a revision before its metadata arrived: interval,
        // practice-ness and second contact would be guesses.
        if (current.revisionMetadataLoading) return
        // Schedule re-validated at save time: start not already past,
        // end after start, end not already past, span and area caps —
        // a restored draft or a long-open wizard cannot store an
        // invalid schedule.
        val now = System.currentTimeMillis()
        val scheduleError = PlanSchedule.validate(
            current.answers.areaLabel,
            current.answers.startEpochMillis,
            current.answers.endEpochMillis,
            now
        )
        val startInPast = startInPastFor(current.answers, now)
        if (scheduleError != null || startInPast) {
            _state.update {
                it.copy(
                    scheduleError = scheduleError,
                    scheduleStartInPast = startInPast
                )
            }
            return
        }
        val result = current.result ?: return
        // R-05 is Required: no designated second contact, no save.
        if (current.secondContactRequired) return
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
                            areaLabel = current.answers.areaLabel.trim(),
                            startEpochMillis = current.answers.startEpochMillis!!,
                            expectedEndEpochMillis = current.answers.endEpochMillis!!,
                            intervalMinutes = result.intervalMinutes,
                            graceMinutes = 10,
                            tier = result.tier.name,
                            rulesetVersion = result.rulesetVersion,
                            // Practice plans carry the sentinel buddy
                            // from creation, so the data itself says
                            // nobody real is involved. No second
                            // contact is designated for practice.
                            buddyId = if (current.isPractice) {
                                PracticeMode.BUDDY_ID
                            } else {
                                null
                            },
                            secondContactId = if (
                                !current.isPractice &&
                                result.precautions.any { it.ruleId == "R-05" }
                            ) {
                                current.secondContactId
                            } else {
                                null
                            },
                            createdAtEpochMillis = now,
                            isPractice = current.isPractice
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
                    if (current.isPractice) {
                        timelineWriter.recordEvent(
                            envelopeId = envelopeId,
                            eventType = TimelineChain.DRAFT_CREATED,
                            canonicalPayload = TimelineChain.statusPayload(
                                "DRAFT",
                                "Practice plan created — nobody is watching"
                            ),
                            timestampEpochMillis = now
                        )
                    } else {
                        timelineWriter.recordDraftCreated(
                            envelopeId = envelopeId,
                            tier = result.tier.name,
                            rulesetVersion = result.rulesetVersion,
                            intervalMinutes = result.intervalMinutes,
                            timestampEpochMillis = now
                        )
                    }
                }
                // The anchor is recorded only after the transaction has
                // committed (in onSuccess below): SharedPreferences is
                // not part of the Room transaction, so recording it
                // inside could leave it pointing at an event that was
                // rolled back.
                draftEvent to envelopeId
            }.onSuccess { (draftEvent, envelopeId) ->
                chainHeadAnchor?.put(draftEvent.envelopeId, draftEvent.sequence, draftEvent.eventHash)
                draftStore.clear(draftKind, revisingEnvelopeId)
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
                val uid = authRepository.currentUser()?.uid
                    ?: throw IllegalStateException("Nobody is signed in")
                var wasLive = false
                var wasProposed = false
                var material = false
                var revisedVersion = 0
                var revisedEnd = 0L
                var revisedGrace = 0
                var wasPractice = false
                // Re-read the latest version inside the transaction and
                // guard on it: owner must be the signed-in advocate and
                // only DRAFT/PROPOSED/LIVE may be revised. Refusals are
                // typed codes, never matched on exception text.
                val revisedEvent = database.withTransaction {
                    val latest = envelopeDao.getLatestVersion(envelopeId)
                        ?: throw RevisionRefusedException(RevisionRefusal.NOT_FOUND)
                    if (latest.ownerId != uid) {
                        throw RevisionRefusedException(RevisionRefusal.NOT_OWNER)
                    }
                    if (latest.status !in REVISABLE_STATUSES) {
                        throw RevisionRefusedException(
                            RevisionRefusal.BLOCKED_STATUS
                        )
                    }
                    wasLive = latest.status == EnvelopeLifecycle.LIVE
                    wasProposed = latest.status == EnvelopeLifecycle.PROPOSED
                    revisedGrace = latest.graceMinutes
                    wasPractice = latest.isPractice

                    val newArea = current.answers.areaLabel.trim()
                    val newStart = current.answers.startEpochMillis!!
                    val newEnd = current.answers.endEpochMillis!!
                    revisedEnd = newEnd
                    // Practice designates nobody: no second contact
                    // is carried into a revised practice version.
                    val secondContactId = if (latest.isPractice) {
                        null
                    } else {
                        current.secondContactId ?: latest.secondContactId
                    }
                    if (!latest.isPractice &&
                        result.precautions.any { it.ruleId == "R-05" } &&
                        secondContactId != null &&
                        secondContactId == latest.buddyId
                    ) {
                        throw RevisionRefusedException(
                            RevisionRefusal.SECOND_CONTACT_IS_BUDDY
                        )
                    }

                    // Materiality against the stored baseline, compiled
                    // from the accepted interval so a Settings change
                    // alone cannot manufacture an interval diff. Area
                    // and schedule edits are material: they are part of
                    // the terms the buddy accepted, and the old
                    // proposal document cannot be edited to match.
                    val storedInput = compilerDao.getInput(
                        envelopeId, latest.version
                    )?.toCompilerInput()
                    val storedPrecautions = compilerDao.getPrecautionsList(
                        envelopeId, latest.version
                    )
                    val baseline = CompileResult(
                        precautions = storedPrecautions
                            .filter { it.state == "ACTIVE" }
                            .map { stored ->
                                Precaution(
                                    ruleId = stored.ruleId,
                                    level = runCatching {
                                        PrecautionLevel.valueOf(stored.level)
                                    }.getOrDefault(PrecautionLevel.RECOMMENDED),
                                    action = stored.action,
                                    triggerText = stored.triggerText
                                )
                            },
                        tier = runCatching { RiskTier.valueOf(latest.tier) }
                            .getOrDefault(RiskTier.STANDARD),
                        rulesetVersion = latest.rulesetVersion,
                        intervalMinutes = latest.intervalMinutes,
                        conflictNotes = emptyList()
                    )
                    val diff = storedInput?.let { original ->
                        Invalidation.diff(
                            original = original,
                            changed = input,
                            originalResult = baseline,
                            buddyChanged = false,
                            baseIntervalMinutes = latest.intervalMinutes,
                            areaChanged = newArea != latest.areaLabel,
                            scheduleChanged = newStart != latest.startEpochMillis ||
                                newEnd != latest.expectedEndEpochMillis
                        )
                    }
                    material = diff?.isMaterial
                        ?: (newArea != latest.areaLabel ||
                            newStart != latest.startEpochMillis ||
                            newEnd != latest.expectedEndEpochMillis)
                    if (!latest.isPractice &&
                        secondContactId != latest.secondContactId
                    ) {
                        material = true
                    }

                    // DRAFT stays DRAFT; a non-material LIVE revision
                    // of a real plan stays LIVE; only a material
                    // revision demotes to PROPOSED for re-acceptance.
                    // Practice is the exception: revising a LIVE
                    // practice plan always demotes to PROPOSED, even
                    // when nothing material moved, so the re-acceptance
                    // step itself is rehearsed. Nobody real is watching
                    // a practice plan, so demoting it strands no buddy.
                    val practiceLiveDemotion = wasLive && latest.isPractice
                    val newStatus = when {
                        latest.status == EnvelopeLifecycle.DRAFT ->
                            EnvelopeLifecycle.DRAFT
                        wasLive && !material && !practiceLiveDemotion ->
                            EnvelopeLifecycle.LIVE
                        else -> EnvelopeLifecycle.PROPOSED
                    }
                    val revised = nextVersion(
                        previous = latest.toVersionData(),
                        input = input,
                        result = result,
                        now = now,
                        status = newStatus,
                        areaLabel = newArea,
                        startEpochMillis = newStart,
                        expectedEndEpochMillis = newEnd,
                        secondContactId = if (latest.isPractice) {
                            null
                        } else if (
                            result.precautions.any { it.ruleId == "R-05" }
                        ) {
                            secondContactId
                        } else {
                            latest.secondContactId
                        }
                    )
                    revisedVersion = revised.version
                    envelopeDao.insert(revised.toEnvelopeEntity())
                    compilerDao.insertInput(
                        CompilerInputEntity(
                            envelopeId = envelopeId,
                            envelopeVersion = revisedVersion,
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
                    // R-11 (company changed to alone) is an invalidation
                    // rule, not a compile rule: store it on the revised
                    // version or it vanishes from the plan's record.
                    // (The review page already lists it; the filter
                    // below keeps it stored exactly once.)
                    //
                    // The current dismissals are authoritative: stored
                    // dismissals were carried into this run at load, so
                    // merging them again here would resurrect a
                    // precaution the advocate restored in the wizard.
                    val dismissals = current.dismissals
                    val extraPrecautions = diff?.newlyRequired.orEmpty()
                        .filter { extra ->
                            result.precautions.none { it.ruleId == extra.ruleId }
                        }
                    compilerDao.insertPrecautions(
                        (result.precautions + extraPrecautions).map { precaution ->
                            val reason = if (
                                precaution.level == PrecautionLevel.REQUIRED
                            ) {
                                null
                            } else {
                                dismissals[precaution.ruleId]
                            }
                            PrecautionEntity(
                                envelopeId = envelopeId,
                                envelopeVersion = revisedVersion,
                                ruleId = precaution.ruleId,
                                level = precaution.level.name,
                                action = precaution.action,
                                triggerText = precaution.triggerText,
                                state = if (reason == null) {
                                    "ACTIVE"
                                } else {
                                    "DISMISSED"
                                },
                                stateReason = reason
                            )
                        }
                    )
                    timelineWriter.recordEvent(
                        envelopeId = envelopeId,
                        eventType = TimelineChain.REVISED,
                        canonicalPayload = TimelineChain.statusPayload(
                            "REVISED",
                            if (material || practiceLiveDemotion) {
                                "Version $revisedVersion — revised plan, " +
                                    "re-acceptance pending"
                            } else {
                                "Version $revisedVersion — revised plan, " +
                                    "accepted terms unchanged"
                            }
                        ),
                        timestampEpochMillis = now
                    )
                }
                // The anchor is recorded only after the transaction has
                // committed: SharedPreferences is not part of the Room
                // transaction, so recording it inside could leave it
                // pointing at an event that was rolled back.
                // Practice never touches Firestore: no mirror to
                // clear or update, and no location was ever shared.
                if (!wasPractice && wasLive && material) {
                    // Demoted to PROPOSED: the mirror must clear its
                    // location fields explicitly or the rules reject a
                    // PROPOSED mirror carrying coordinates, and sharing
                    // stops locally (store + service) at once. A failed
                    // clear leaves a pending-clear marker for the sweep.
                    val mirrorResult = runCatching {
                        buddyRepository?.updateMirror(
                            EnvelopeMirror(
                                envelopeId = envelopeId,
                                advocateUid = uid,
                                buddyUid = null,
                                status = EnvelopeLifecycle.PROPOSED,
                                graceMinutes = revisedGrace,
                                expectedEndEpochMillis = revisedEnd,
                                updatedAtEpochMillis = System.currentTimeMillis()
                            ),
                            includeLocation = false,
                            clearLocation = true,
                            clearSos = true
                        )
                    }.getOrNull()
                    val store = appContext?.let { LocationSharingStore(it) }
                    if (mirrorResult is com.barsentinel.data.buddy.BuddyResult.Ok) {
                        store?.remove(envelopeId)
                    } else {
                        store?.markPendingClear(envelopeId, uid)
                    }
                    appContext?.let { context ->
                        LocationSharingServiceController.stopIfNoOtherSharing(
                            context, envelopeId
                        )
                    }
                } else if (!wasPractice &&
                    (wasLive || (wasProposed && material))
                ) {
                    // Non-material LIVE: buddy keeps watching, expected
                    // end moves, location fields omitted so sharing is
                    // untouched. Material PROPOSED: status stays
                    // PROPOSED, old buddy binding dropped (clearing it
                    // in Firestore needs the repository to delete the
                    // field — null is currently omitted from payloads).
                    runCatching {
                        buddyRepository?.updateMirror(
                            EnvelopeMirror(
                                envelopeId = envelopeId,
                                advocateUid = uid,
                                buddyUid = null,
                                status = if (wasLive) {
                                    EnvelopeLifecycle.LIVE
                                } else {
                                    EnvelopeLifecycle.PROPOSED
                                },
                                graceMinutes = revisedGrace,
                                expectedEndEpochMillis = revisedEnd,
                                updatedAtEpochMillis = System.currentTimeMillis()
                            ),
                            includeLocation = false,
                            clearLocation = wasProposed && material,
                            clearSos = wasProposed && material
                        )
                    }
                }
                Triple(revisedEvent, envelopeId, revisedVersion)
            }.onSuccess { (revisedEvent, savedId, savedVersion) ->
                chainHeadAnchor?.put(
                    revisedEvent.envelopeId,
                    revisedEvent.sequence,
                    revisedEvent.eventHash
                )
                revisionStore?.clear()
                draftStore.clear(DraftKind.REVISION, savedId)
                // This run is no longer revising; the saved card keeps
                // its revision wording from state alone.
                revisingEnvelopeId = null
                _state.update {
                    it.copy(
                        isSaving = false,
                        savedEnvelopeId = savedId,
                        savedRevisionVersion = savedVersion
                    )
                }
            }.onFailure { failure ->
                val refusal = (failure as? RevisionRefusedException)?.refusal
                if (refusal == RevisionRefusal.SECOND_CONTACT_IS_BUDDY) {
                    draftStore.saveSecondContact(
                        DraftKind.REVISION, null, envelopeId
                    )
                }
                _state.update {
                    it.copy(
                        isSaving = false,
                        saveFailed = refusal != RevisionRefusal.BLOCKED_STATUS &&
                            refusal != RevisionRefusal.NOT_OWNER,
                        revisionBlocked = refusal == RevisionRefusal.BLOCKED_STATUS ||
                            refusal == RevisionRefusal.NOT_OWNER ||
                            it.revisionBlocked,
                        // The picker must choose someone else.
                        secondContactId = if (
                            refusal == RevisionRefusal.SECOND_CONTACT_IS_BUDDY
                        ) {
                            null
                        } else {
                            it.secondContactId
                        }
                    )
                }
            }
        }
    }

    private fun CompilerInputEntity.toCompilerInput(): CompilerInput =
        CompilerInput(
            engagementType = enumValueOf<EngagementType>(engagementType),
            venueFamiliarity = enumValueOf<VenueFamiliarity>(venueFamiliarity),
            finishesAfterDark = finishesAfterDark,
            durationMinutes = durationMinutes,
            company = enumValueOf<Company>(company),
            counterparty = counterparty?.let { enumValueOf<Counterparty>(it) },
            travel = enumValueOf<Travel>(travel),
            connectivity = enumValueOf<Connectivity>(connectivity)
        )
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
    createdAtEpochMillis = createdAtEpochMillis,
    isPractice = isPractice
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
    createdAtEpochMillis = createdAtEpochMillis,
    isPractice = isPractice
)

private val REVISABLE_STATUSES = setOf("DRAFT", "PROPOSED", "LIVE")

/** How far past "now" a picked start may be before it is rejected. */
private const val START_PAST_TOLERANCE_MILLIS = 5 * 60_000L
private const val LEGACY_AREA_PLACEHOLDER = "Area not set yet"

class CompileViewModelFactory(
    private val draftStore: CompileDraftStore,
    private val container: AppContainer,
    private val revisionStore: RevisionStore? = null,
    private val appContext: Context? = null,
    private val practiceRun: Boolean = false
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
            container.settingsStore,
            container.buddyRepository,
            container.contactDao,
            appContext,
            practiceRun
        ) as T
    }
}
