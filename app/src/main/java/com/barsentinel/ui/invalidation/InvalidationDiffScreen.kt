package com.barsentinel.ui.invalidation
import com.barsentinel.ui.formatAppDateTime
import com.barsentinel.ui.tierLabel
import com.barsentinel.ui.precautionLevelLabel
import com.barsentinel.ui.changedFieldLabel
import com.barsentinel.ui.precautionActionLabel
import com.barsentinel.ui.precautionTriggerLabel
import com.barsentinel.R
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import com.barsentinel.ui.theme.BentoSurfaceMuted
import com.barsentinel.ui.theme.BarSentinelShapes
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.barsentinel.data.auth.AuthRepository
import com.barsentinel.data.draft.CompileDraftStore
import com.barsentinel.data.draft.DraftAnswers
import com.barsentinel.data.draft.DraftKind
import com.barsentinel.data.draft.RevisionStore
import com.barsentinel.data.local.CompilerDao
import com.barsentinel.data.local.EnvelopeDao
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.compiler.Company
import com.barsentinel.domain.compiler.CompileResult
import com.barsentinel.domain.compiler.CompilerInput
import com.barsentinel.domain.compiler.Connectivity
import com.barsentinel.domain.compiler.Counterparty
import com.barsentinel.domain.compiler.EngagementCompiler
import com.barsentinel.domain.compiler.EngagementType
import com.barsentinel.domain.compiler.Invalidation
import com.barsentinel.domain.compiler.Precaution
import com.barsentinel.domain.compiler.PrecautionLevel
import com.barsentinel.domain.compiler.RiskTier
import com.barsentinel.domain.compiler.Travel
import com.barsentinel.domain.compiler.VenueFamiliarity
import com.barsentinel.domain.envelope.PlanSchedule
import com.barsentinel.ui.components.BentoCard
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustard
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoSlate
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoBorder
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealSoft
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.TextFaint
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary
import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoOnTileMuted
import com.barsentinel.ui.components.LoadingRow
import com.barsentinel.ui.components.MessageRow
import com.barsentinel.ui.components.EyebrowLabel
import com.barsentinel.ui.components.BentoPill
import com.barsentinel.ui.components.DisclosureRow
import com.barsentinel.ui.components.FactRow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Context-change impact analysis (spec §7, Feature 2). Loads the latest
 * version of one envelope, shows its eight stored context answers
 * editable in place, and live-diffs every edit against the original
 * compile: which fields changed, which precautions fell, which are
 * newly required, and whether the tier or interval moved. A material
 * change needs re-acceptance — recorded as pending only. The buddy is
 * not told automatically: the advocate sends the revised plan to the
 * buddy again from the envelope screen.
 *
 * "Revise plan" writes the edited answers into the wizard's draft
 * store, records this envelope as the revise target, and opens the
 * compile wizard, which saves the result as a new PROPOSED version.
 */
data class InvalidationDiffUiState(
    val envelopeId: String,
    val version: Int? = null,
    /** Stored status of the latest version; only DRAFT/PROPOSED/LIVE may revise. */
    val status: String? = null,
    val original: CompilerInput? = null,
    val edited: CompilerInput? = null,
    val originalResult: CompileResult? = null,
    val editedResult: CompileResult? = null,
    val diff: Invalidation.Diff? = null,
    val isLoading: Boolean = true,
    val loadFailed: Boolean = false,
    /** Area/schedule are accepted terms too: editing them is material. */
    val originalArea: String = "",
    val editedArea: String = "",
    val originalStartEpochMillis: Long = 0L,
    val editedStartEpochMillis: Long = 0L,
    val originalEndEpochMillis: Long = 0L,
    val editedEndEpochMillis: Long = 0L,
    /** Stored dismissals (rule id -> reason), carried into the revision. */
    val dismissedReasons: Map<String, String> = emptyMap()
)

class InvalidationDiffViewModel(
    envelopeId: String,
    private val envelopeDao: EnvelopeDao,
    private val compilerDao: CompilerDao,
    private val baseIntervalMinutes: Int = EngagementCompiler.DEFAULT_INTERVAL_MINUTES,
    private val authRepository: AuthRepository? = null
) : ViewModel() {

    /** Rule ids the advocate dismissed on the stored version. */
    private var dismissedRuleIds: Set<String> = emptySet()

    /** Accepted interval: revisions compile from it, not today's setting. */
    private var acceptedIntervalMinutes: Int =
        EngagementCompiler.DEFAULT_INTERVAL_MINUTES

    private val _state = MutableStateFlow(InvalidationDiffUiState(envelopeId = envelopeId))
    val state: StateFlow<InvalidationDiffUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            runCatching {
                val versions = envelopeDao.getAllVersions(envelopeId).first()
                val latest = versions.maxByOrNull { it.version }
                    ?: throw IllegalStateException("No versions for $envelopeId")
                // Owner check: another account's plan reads as not found.
                val uid = authRepository?.currentUser()?.uid
                check(uid != null && latest.ownerId == uid) {
                    "Envelope belongs to another account"
                }
                val stored = compilerDao.getInput(envelopeId, latest.version)
                    ?: throw IllegalStateException("No stored input for $envelopeId v${latest.version}")
                val original = stored.toCompilerInput()
                // Baseline is what was actually stored for this version —
                // its tier, its interval, its ACTIVE precautions — not a
                // fresh compile, which would resurrect dismissed
                // precautions and hide a since-changed default interval.
                val storedPrecautions =
                    compilerDao.getPrecautionsList(envelopeId, latest.version)
                dismissedRuleIds = storedPrecautions
                    .filter { it.state != "ACTIVE" }
                    .map { it.ruleId }
                    .toSet()
                acceptedIntervalMinutes = latest.intervalMinutes
                val baseline = CompileResult(
                    precautions = storedPrecautions
                        .filter { it.state == "ACTIVE" }
                        .map { storedPrecaution ->
                            Precaution(
                                ruleId = storedPrecaution.ruleId,
                                level = runCatching {
                                    PrecautionLevel.valueOf(storedPrecaution.level)
                                }.getOrDefault(PrecautionLevel.RECOMMENDED),
                                action = storedPrecaution.action,
                                triggerText = storedPrecaution.triggerText,
                                // R-08's connectivity arg is not stored;
                                // the stored answers carry it.
                                args = if (storedPrecaution.ruleId == "R-08") {
                                    listOf(original.connectivity.name)
                                } else {
                                    emptyList()
                                }
                            )
                        },
                    tier = runCatching { RiskTier.valueOf(latest.tier) }
                        .getOrDefault(RiskTier.STANDARD),
                    rulesetVersion = latest.rulesetVersion,
                    intervalMinutes = latest.intervalMinutes,
                    conflictNotes = emptyList()
                )
                val dismissedReasons = storedPrecautions
                    .filter { it.state == "DISMISSED" && it.stateReason != null }
                    .associate { it.ruleId to it.stateReason!! }
                listOf(original, latest, baseline, dismissedReasons)
            }.onSuccess { parts ->
                @Suppress("UNCHECKED_CAST")
                val original = parts[0] as CompilerInput
                val latest = parts[1] as com.barsentinel.data.local.EnvelopeEntity
                val baseline = parts[2] as CompileResult
                @Suppress("UNCHECKED_CAST")
                val dismissedReasons = parts[3] as Map<String, String>
                // Compiled from the accepted interval: a since-changed
                // Settings default must not show a phantom interval
                // diff (and material demotion) with no answer changed.
                val editedResult = EngagementCompiler.compile(
                    original, acceptedIntervalMinutes
                )
                _state.update {
                    it.copy(
                        version = latest.version,
                        status = latest.status,
                        original = original,
                        edited = original,
                        originalResult = baseline,
                        editedResult = editedResult,
                        diff = diffAgainstBaseline(
                            original, original, baseline,
                            areaChanged = false, scheduleChanged = false
                        ),
                        isLoading = false,
                        originalArea = latest.areaLabel,
                        editedArea = latest.areaLabel,
                        originalStartEpochMillis = latest.startEpochMillis,
                        editedStartEpochMillis = latest.startEpochMillis,
                        originalEndEpochMillis = latest.expectedEndEpochMillis,
                        editedEndEpochMillis = latest.expectedEndEpochMillis,
                        dismissedReasons = dismissedReasons
                    )
                }
            }.onFailure {
                _state.update { it.copy(isLoading = false, loadFailed = true) }
            }
        }
    }

    /** Replaces the edited input and recomputes the diff against the original. */
    fun updateEdited(transform: (CompilerInput) -> CompilerInput) {
        _state.update { current ->
            val original = current.original ?: return@update current
            val originalResult = current.originalResult ?: return@update current
            val edited = transform(current.edited ?: original)
            current.copy(
                edited = edited,
                editedResult = EngagementCompiler.compile(
                    edited, acceptedIntervalMinutes
                ),
                diff = diffAgainstBaseline(
                    original, edited, originalResult,
                    areaChanged = current.editedArea.trim() !=
                        current.originalArea.trim(),
                    scheduleChanged = current.editedStartEpochMillis !=
                        current.originalStartEpochMillis ||
                        current.editedEndEpochMillis !=
                        current.originalEndEpochMillis
                )
            )
        }
    }

    /** Area edit: part of the accepted terms, so material (see diff). */
    fun updateArea(area: String) {
        _state.update { current ->
            val original = current.original ?: return@update current
            val originalResult = current.originalResult ?: return@update current
            val edited = current.edited ?: original
            current.copy(
                editedArea = area,
                diff = diffAgainstBaseline(
                    original, edited, originalResult,
                    areaChanged = area.trim() != current.originalArea.trim(),
                    scheduleChanged = current.editedStartEpochMillis !=
                        current.originalStartEpochMillis ||
                        current.editedEndEpochMillis !=
                        current.originalEndEpochMillis
                )
            )
        }
    }

    /**
     * Schedule edit in 30-minute steps. Duration/after-dark re-derive
     * from the new times so the edited answers cannot contradict them.
     */
    fun shiftSchedule(startDeltaMinutes: Long, endDeltaMinutes: Long) {
        _state.update { current ->
            val original = current.original ?: return@update current
            val originalResult = current.originalResult ?: return@update current
            val newStart = current.editedStartEpochMillis +
                startDeltaMinutes * 60_000L
            val newEnd = current.editedEndEpochMillis +
                endDeltaMinutes * 60_000L
            if (newEnd <= newStart) return@update current
            val edited = (current.edited ?: original).copy(
                durationMinutes = PlanSchedule.durationMinutes(newStart, newEnd),
                finishesAfterDark = PlanSchedule.finishesAfterDark(newEnd)
            )
            current.copy(
                edited = edited,
                editedStartEpochMillis = newStart,
                editedEndEpochMillis = newEnd,
                editedResult = EngagementCompiler.compile(
                    edited, acceptedIntervalMinutes
                ),
                diff = diffAgainstBaseline(
                    original, edited, originalResult,
                    areaChanged = current.editedArea.trim() !=
                        current.originalArea.trim(),
                    scheduleChanged = newStart !=
                        current.originalStartEpochMillis ||
                        newEnd != current.originalEndEpochMillis
                )
            )
        }
    }

    /**
     * Diffs against the stored baseline. A precaution the advocate
     * already dismissed on this version is not "newly required" just
     * because the edited answers still trigger it — dismissing it was
     * already decided for this plan — so dismissed rule ids are
     * filtered out and materiality is recomputed without them. The
     * buddy is never edited in this flow (it carries over to the new
     * version), so buddyChanged is always false here. The compile
     * base is the accepted interval, so a Settings change alone
     * produces no phantom interval diff.
     */
    private fun diffAgainstBaseline(
        original: CompilerInput,
        edited: CompilerInput,
        baseline: CompileResult,
        areaChanged: Boolean,
        scheduleChanged: Boolean
    ): Invalidation.Diff {
        val raw = Invalidation.diff(
            original, edited, baseline,
            buddyChanged = false,
            baseIntervalMinutes = acceptedIntervalMinutes,
            areaChanged = areaChanged,
            scheduleChanged = scheduleChanged
        )
        val newlyRequired = raw.newlyRequired.filter { it.ruleId !in dismissedRuleIds }
        val material = areaChanged || scheduleChanged ||
            raw.tierChanged || raw.intervalChanged ||
            raw.invalidated.any { it.level == PrecautionLevel.REQUIRED } ||
            newlyRequired.any { it.level == PrecautionLevel.REQUIRED }
        return raw.copy(
            newlyRequired = newlyRequired,
            isMaterial = material,
            reacceptanceRequired = material
        )
    }

    private fun com.barsentinel.data.local.CompilerInputEntity.toCompilerInput(): CompilerInput =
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

class InvalidationDiffViewModelFactory(
    private val container: AppContainer,
    private val envelopeId: String
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(InvalidationDiffViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return InvalidationDiffViewModel(
            envelopeId,
            container.envelopeDao,
            container.compilerDao,
            container.settingsStore.defaultIntervalMinutes,
            container.authRepository
        ) as T
    }
}

@Composable
fun InvalidationDiffScreen(
    envelopeId: String,
    onBack: () -> Unit,
    onOpenCompile: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as com.barsentinel.BarSentinelApp
    val viewModel: InvalidationDiffViewModel = androidx.lifecycle.viewmodel.compose.viewModel(
        factory = InvalidationDiffViewModelFactory(app.container, envelopeId)
    )
    val state = viewModel.state.collectAsState().value

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground)
            // The area field is typed into: keep the scroll area and
            // the Revise button above the keyboard instead of letting
            // it cover them (same pattern as the compile wizard).
            .imePadding()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                // widthIn BEFORE fillMaxWidth, or the cap is a no-op.
                .align(Alignment.CenterHorizontally)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
        ) {
            IconButton(onClick = onBack, modifier = Modifier.padding(start = 10.dp)) {
                Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back), tint = TextPrimary)
            }
            Text(
                text = stringResource(R.string.invalidation_title),
                color = TextPrimary,
                fontSize = 20.sp,
                lineHeight = 25.sp,
                fontWeight = FontWeight.ExtraBold,
                // The title takes the flexible share so it wraps inside
                // its own space at large font scales instead of pushing
                // the version label off the right edge.
                modifier = Modifier.weight(1f)
            )
            state.version?.let { version ->
                BentoPill(
                    text = stringResource(R.string.invalidation_version, version),
                    containerColor = BentoSurfaceMuted,
                    contentColor = BentoInk,
                    modifier = Modifier.padding(end = 16.dp),
                    showDot = false
                )
            }
        }

        when {
            state.isLoading -> {
                LoadingRow(stringResource(R.string.invalidation_loading), modifier = Modifier.padding(horizontal = 22.dp, vertical = 8.dp))
            }
            state.loadFailed || state.original == null || state.edited == null -> {
                MessageRow(
                    icon = Icons.Filled.WarningAmber,
                    title = stringResource(R.string.invalidation_load_failed),
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 8.dp),
                    containerColor = BentoBrickSoft,
                    contentColor = BentoBrick
                )
            }
            state.status != null && state.status !in setOf("DRAFT", "PROPOSED", "LIVE") -> {
                MessageRow(
                    icon = Icons.Filled.Info,
                    title = stringResource(R.string.invalidation_status_not_revisable),
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 8.dp)
                )
            }
            else -> {
                val edited = state.edited
                val diff = state.diff
                val originalResult = state.originalResult
                val editedResult = state.editedResult
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .align(Alignment.CenterHorizontally)
                        .widthIn(max = 560.dp)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 22.dp)
                ) {
                    DisclosureRow(icon = Icons.Filled.Edit, text = stringResource(R.string.invalidation_edit_hint))
                    Spacer(modifier = Modifier.height(20.dp))

                    DiffFieldSection(
                        title = stringResource(R.string.invalidation_engagement),
                        options = listOf(
                            EngagementType.COURT_HEARING to stringResource(R.string.engagement_court_hearing),
                            EngagementType.CLIENT_MEETING to stringResource(R.string.engagement_client_meeting),
                            EngagementType.HOME_VISIT to stringResource(R.string.engagement_home_visit),
                            EngagementType.CHAMBER_MEETING to stringResource(R.string.engagement_chamber_meeting),
                            EngagementType.SITE_VISIT to stringResource(R.string.engagement_site_visit),
                            EngagementType.OTHER to stringResource(R.string.engagement_other)
                        ),
                        selected = edited.engagementType,
                        onSelect = { selected -> viewModel.updateEdited { input -> input.copy(engagementType = selected) } }
                    )
                    DiffFieldSection(
                        title = stringResource(R.string.invalidation_venue),
                        options = listOf(
                            VenueFamiliarity.OWN_CHAMBER to stringResource(R.string.venue_own_chamber),
                            VenueFamiliarity.KNOWN_VENUE to stringResource(R.string.venue_known),
                            VenueFamiliarity.FIRST_VISIT to stringResource(R.string.venue_first_visit),
                            VenueFamiliarity.OTHER_PREMISES to stringResource(R.string.venue_other_premises)
                        ),
                        selected = edited.venueFamiliarity,
                        onSelect = { selected -> viewModel.updateEdited { input -> input.copy(venueFamiliarity = selected) } }
                    )
                    DiffFieldSection(
                        title = stringResource(R.string.compile_finish_time),
                        options = listOf(
                            false to stringResource(R.string.compile_before_dark),
                            true to stringResource(R.string.compile_after_dark)
                        ),
                        selected = edited.finishesAfterDark,
                        onSelect = { selected -> viewModel.updateEdited { input -> input.copy(finishesAfterDark = selected) } }
                    )
                    EyebrowLabel(stringResource(R.string.compile_duration))
                    Spacer(modifier = Modifier.height(8.dp))
                    val durations = listOf(30, 60, 90, 120, 180, 240)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        durations.chunked(3).forEach { row ->
                            Row(
                                modifier = Modifier.height(IntrinsicSize.Max),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                row.forEach { minutes ->
                                    val label = if (minutes >= 60) {
                                        val hours = minutes / 60
                                        val remainder = minutes % 60
                                        if (remainder == 0) stringResource(R.string.common_hours, hours)
                                        else stringResource(R.string.common_hours_minutes, hours, remainder)
                                    } else {
                                        stringResource(R.string.common_minutes, minutes)
                                    }
                                    BentoCard(
                                        onClick = { viewModel.updateEdited { it.copy(durationMinutes = minutes) } },
                                        modifier = Modifier.weight(1f).fillMaxHeight(),
                                        containerColor = if (edited.durationMinutes == minutes) BentoTeal else BentoSurface,
                                        contentColor = if (edited.durationMinutes == minutes) BentoOnTile else BentoInk
                                    ) {
                                        Text(
                                            label,
                                            color = if (edited.durationMinutes == minutes) BentoOnTile else TextPrimary,
                                            fontSize = 15.sp,
                                            lineHeight = 20.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.weight(1f),
                                            textAlign = TextAlign.Center,
                                            minLines = 2,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(20.dp))
                    DiffFieldSection(
                        title = stringResource(R.string.compile_with_whom),
                        options = listOf(
                            Company.ALONE to stringResource(R.string.company_alone),
                            Company.WITH_COLLEAGUE to stringResource(R.string.company_with_colleague),
                            Company.WITH_CLIENT_ONLY to stringResource(R.string.company_with_client),
                            Company.GROUP to stringResource(R.string.company_group)
                        ),
                        selected = edited.company,
                        onSelect = { selected -> viewModel.updateEdited { input -> input.copy(company = selected) } }
                    )
                    DiffFieldSection(
                        title = stringResource(R.string.compile_other_side),
                        options = listOf(
                            Counterparty.KNOWN to stringResource(R.string.counterparty_known),
                            Counterparty.REFERRED to stringResource(R.string.counterparty_referred),
                            Counterparty.FIRST_CONTACT to stringResource(R.string.counterparty_first_contact),
                            Counterparty.PREVIOUSLY_DIFFICULT to stringResource(R.string.counterparty_difficult)
                        ),
                        selected = edited.counterparty,
                        onSelect = { selected -> viewModel.updateEdited { input -> input.copy(counterparty = selected) } }
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    DiffSelectableOption(
                        label = stringResource(R.string.compile_prefer_not_say),
                        description = stringResource(R.string.compile_plan_without_answer),
                        selected = edited.counterparty == null,
                        onClick = { viewModel.updateEdited { it.copy(counterparty = null) } }
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    DiffFieldSection(
                        title = stringResource(R.string.compile_travel),
                        options = listOf(
                            Travel.OWN_TRANSPORT to stringResource(R.string.travel_own),
                            Travel.RIDE_HAILING to stringResource(R.string.travel_ride),
                            Travel.PUBLIC_TRANSPORT to stringResource(R.string.travel_public),
                            Travel.ON_FOOT to stringResource(R.string.travel_on_foot),
                            Travel.ARRANGED_BY_COUNTERPARTY to stringResource(R.string.travel_arranged)
                        ),
                        selected = edited.travel,
                        onSelect = { selected -> viewModel.updateEdited { input -> input.copy(travel = selected) } }
                    )
                    DiffFieldSection(
                        title = stringResource(R.string.compile_signal),
                        options = listOf(
                            Connectivity.GOOD to stringResource(R.string.connectivity_good),
                            Connectivity.POOR to stringResource(R.string.connectivity_poor),
                            Connectivity.UNKNOWN to stringResource(R.string.connectivity_unknown)
                        ),
                        selected = edited.connectivity,
                        onSelect = { selected -> viewModel.updateEdited { input -> input.copy(connectivity = selected) } }
                    )

                    // Area and schedule are accepted terms: editing
                    // them here goes through the same diff/materiality
                    // as answer edits, not around it.
                    EyebrowLabel(stringResource(R.string.invalidation_area))
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = state.editedArea,
                        onValueChange = { viewModel.updateArea(it) },
                        placeholder = {
                            Text(
                                stringResource(R.string.flows_schedule_area_hint),
                                color = TextFaint,
                                fontSize = 14.sp,
                                lineHeight = 20.sp
                            )
                        },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedContainerColor = BentoSurface,
                            unfocusedContainerColor = BentoSurfaceMuted,
                            focusedBorderColor = BentoTeal,
                            unfocusedBorderColor = BentoBorder,
                            focusedLabelColor = BentoTeal,
                            unfocusedLabelColor = TextMuted,
                            cursorColor = BentoTeal
                        ),
                        shape = BarSentinelShapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    DisclosureRow(
                        icon = Icons.Filled.WarningAmber,
                        text = stringResource(R.string.schedule_area_shared_warning),
                        containerColor = BentoMustardSoft,
                        contentColor = BentoMustardInk
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                        FactRow(
                            icon = Icons.Filled.Schedule,
                            title = stringResource(R.string.flows_schedule_start),
                            subtitle = formatAppDateTime(state.editedStartEpochMillis)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TextButton(
                                onClick = { viewModel.shiftSchedule(-30, 0) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    stringResource(R.string.invalidation_start_earlier),
                                    color = BentoTeal,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TextButton(
                                onClick = { viewModel.shiftSchedule(30, 0) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    stringResource(R.string.invalidation_start_later),
                                    color = BentoTeal,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        FactRow(
                            icon = Icons.Filled.Schedule,
                            title = stringResource(R.string.flows_schedule_end),
                            subtitle = formatAppDateTime(state.editedEndEpochMillis)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TextButton(
                                onClick = { viewModel.shiftSchedule(0, -30) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    stringResource(R.string.invalidation_end_earlier),
                                    color = BentoTeal,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TextButton(
                                onClick = { viewModel.shiftSchedule(0, 30) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    stringResource(R.string.invalidation_end_later),
                                    color = BentoTeal,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    DisclosureRow(icon = Icons.Filled.Info, text = stringResource(R.string.invalidation_schedule_hint))

                    Spacer(modifier = Modifier.height(20.dp))
                    EyebrowLabel(stringResource(R.string.invalidation_impact))
                    Spacer(modifier = Modifier.height(8.dp))

                    if (diff != null && diff.changedFields.isNotEmpty()) {
                        val changedLabels = mutableListOf<String>()
                        for (field in diff.changedFields) {
                            changedLabels.add(changedFieldLabel(field))
                        }
                        BentoColumnCard(
                            modifier = Modifier.fillMaxWidth(),
                            containerColor = BentoMustardSoft,
                            contentColor = BentoMustardInk
                        ) {
                            Text(
                                stringResource(
                                    R.string.invalidation_changed,
                                    changedLabels.joinToString(", ")
                                ),
                                color = BentoMustardInk,
                                fontSize = 15.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            if (diff.unchanged.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    if (diff.unchanged.size == 1) {
                                        stringResource(R.string.invalidation_unchanged_one, diff.unchanged.size)
                                    } else {
                                        stringResource(R.string.invalidation_unchanged_many, diff.unchanged.size)
                                    },
                                    color = BentoMustardInk.copy(alpha = 0.8f),
                                    fontSize = 13.sp, lineHeight = 17.sp
                                )
                            }
                        }
                        val showTier = diff.tierChanged && originalResult != null && editedResult != null
                        val showInterval = diff.intervalChanged && originalResult != null && editedResult != null
                        if (showTier || showInterval) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.height(IntrinsicSize.Max),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (showTier && originalResult != null && editedResult != null) {
                                    BentoColumnCard(
                                        modifier = Modifier.weight(1.2f).fillMaxHeight(),
                                        containerColor = BentoSlate,
                                        contentColor = BentoOnTile
                                    ) {
                                        Text(
                                            stringResource(R.string.invalidation_tier, tierLabel(originalResult.tier.name), tierLabel(editedResult.tier.name)),
                                            color = BentoOnTile,
                                            fontSize = 15.sp,
                                            lineHeight = 20.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                }
                                if (showInterval && originalResult != null && editedResult != null) {
                                    BentoColumnCard(
                                        modifier = Modifier.weight(1f).fillMaxHeight(),
                                        containerColor = BentoTeal,
                                        contentColor = BentoOnTile
                                    ) {
                                        Text(
                                            stringResource(R.string.invalidation_interval, originalResult.intervalMinutes, editedResult.intervalMinutes),
                                            color = BentoOnTile,
                                            fontSize = 15.sp,
                                            lineHeight = 20.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        if (diff.invalidated.isNotEmpty()) {
                            EyebrowLabel(stringResource(R.string.invalidation_no_longer))
                            Spacer(modifier = Modifier.height(8.dp))
                            diff.invalidated.forEach { precaution ->
                                PrecautionRow(precaution, containerColor = BentoBrickSoft, accentColor = BentoBrick)
                                Spacer(modifier = Modifier.height(12.dp))
                            }
                        }
                        if (diff.newlyRequired.isNotEmpty()) {
                            EyebrowLabel(stringResource(R.string.invalidation_newly_required))
                            Spacer(modifier = Modifier.height(8.dp))
                            diff.newlyRequired.forEach { precaution ->
                                PrecautionRow(precaution, containerColor = BentoTealSoft, accentColor = BentoTeal)
                                Spacer(modifier = Modifier.height(12.dp))
                            }
                        }
                        // A precaution dismissed on the stored version
                        // that the edited answers still trigger is not
                        // newly required — the dismissal was already
                        // decided — so it is shown as still dismissed,
                        // matching how the wizard review will list it,
                        // instead of vanishing from the diff entirely.
                        val dismissedStillApplying =
                            editedResult?.precautions.orEmpty().filter { precaution ->
                                precaution.ruleId in state.dismissedReasons &&
                                    originalResult?.precautions?.none {
                                        it.ruleId == precaution.ruleId
                                    } == true
                            }
                        if (dismissedStillApplying.isNotEmpty()) {
                            EyebrowLabel(stringResource(R.string.invalidation_still_dismissed))
                            Spacer(modifier = Modifier.height(8.dp))
                            dismissedStillApplying.forEach { precaution ->
                                PrecautionRow(
                                    precaution,
                                    containerColor = BentoSurfaceMuted,
                                    accentColor = TextMuted,
                                    note = stringResource(
                                        R.string.invalidation_dismissed_note
                                    )
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                            }
                        }
                        if (diff.isMaterial) {
                            Spacer(modifier = Modifier.height(12.dp))
                            MessageRow(icon = Icons.Filled.WarningAmber, title = stringResource(R.string.precautions_reacceptance_pending), containerColor = BentoBrick, contentColor = BentoOnTile)
                        } else {
                            Spacer(modifier = Modifier.height(12.dp))
                            DisclosureRow(icon = Icons.Filled.Info, text = stringResource(R.string.invalidation_not_material))
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        DisclosureRow(icon = Icons.Filled.Info, text = stringResource(R.string.invalidation_interval_kept))
                    }
                    Spacer(modifier = Modifier.height(24.dp))
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .widthIn(max = 560.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 16.dp)
                ) {
                    var showDraftReplace by remember { mutableStateOf(false) }
                    fun startRevise() {
                        val editedInput = state.edited ?: return
                        // Edited area/schedule and the stored dismissals
                        // travel with the revision; nothing is dropped
                        // or silently reset on the way to the wizard.
                        // They go into this envelope's revision slot, so
                        // a practice or real fresh draft is untouched.
                        CompileDraftStore(context).saveAndFlush(
                            DraftKind.REVISION,
                            DraftAnswers.from(editedInput).copy(
                                areaLabel = state.editedArea,
                                startEpochMillis = state.editedStartEpochMillis,
                                endEpochMillis = state.editedEndEpochMillis
                            ),
                            state.dismissedReasons,
                            revisionEnvelopeId = envelopeId
                        )
                        RevisionStore(context).put(envelopeId)
                        onOpenCompile()
                    }
                    if (showDraftReplace) {
                        AlertDialog(
                            modifier = Modifier.safeDrawingPadding().imePadding(),
                            properties = DialogProperties(decorFitsSystemWindows = false),
                            onDismissRequest = { showDraftReplace = false },
                            containerColor = BentoSurface,
                            shape = RoundedCornerShape(24.dp),
                            title = {
                                Text(
                                    stringResource(
                                        R.string.invalidation_draft_replace_title
                                    ),
                                    color = TextPrimary
                                )
                            },
                            text = {
                                Text(
                                    stringResource(
                                        R.string.invalidation_draft_replace_body
                                    ),
                                    color = TextSecondary
                                )
                            },
                            confirmButton = {
                                TextButton(onClick = {
                                    showDraftReplace = false
                                    startRevise()
                                }) {
                                    Text(
                                        stringResource(
                                            R.string.invalidation_draft_replace_confirm
                                        ),
                                        color = BentoTeal,
                                        fontSize = 14.sp,
                                        lineHeight = 20.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            },
                            dismissButton = {
                                TextButton(
                                    onClick = { showDraftReplace = false }
                                ) {
                                    Text(stringResource(R.string.common_cancel), color = TextSecondary, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        )
                    }
                    BentoButton(
                        text = stringResource(R.string.invalidation_revise),
                        enabled = diff?.changedFields?.isNotEmpty() == true,
                        containerColor = BentoMustard,
                        contentColor = BentoMustardInk,
                        onClick = {
                            // Fresh practice/real drafts live in their
                            // own slots and are never clobbered here.
                            // Only an earlier unsaved revision of this
                            // same plan would be replaced, so warn
                            // before overwriting that one.
                            val existingRevision = CompileDraftStore(context)
                                .load(DraftKind.REVISION, envelopeId)
                            if (existingRevision.hasContent) {
                                showDraftReplace = true
                            } else {
                                startRevise()
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun <T> DiffFieldSection(
    title: String,
    options: List<Pair<T, String>>,
    selected: T?,
    onSelect: (T) -> Unit
) {
    EyebrowLabel(title)
    Spacer(modifier = Modifier.height(8.dp))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        options.forEach { (value, label) ->
            DiffSelectableOption(
                label = label,
                description = null,
                selected = value == selected,
                onClick = { onSelect(value) }
            )
        }
    }
    Spacer(modifier = Modifier.height(20.dp))
}

@Composable
private fun DiffSelectableOption(
    label: String,
    description: String?,
    selected: Boolean,
    onClick: () -> Unit
) {
    // Same selection system as the compile wizard: white tile, teal when chosen.
    BentoCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        containerColor = if (selected) BentoTeal else BentoSurface,
        contentColor = if (selected) BentoOnTile else BentoInk
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                label,
                color = if (selected) BentoOnTile else TextPrimary,
                fontSize = 16.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.Bold
            )
            if (description != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    description,
                    color = if (selected) BentoOnTileMuted else TextMuted,
                    fontSize = 13.sp, lineHeight = 17.sp
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .size(22.dp)
                .border(2.dp, if (selected) BentoOnTile else BentoBorder, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(BentoMustard)
                )
            }
        }
    }
}

@Composable
private fun PrecautionRow(
    precaution: Precaution,
    containerColor: Color,
    accentColor: Color,
    note: String? = null
) {
    BentoColumnCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = containerColor,
        contentColor = BentoInk
    ) {
        Text(
            "${precaution.ruleId} · ${precautionLevelLabel(precaution.level.name)}",
            color = accentColor,
            fontSize = 13.sp,
            lineHeight = 17.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(precautionActionLabel(precaution), color = TextPrimary, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(2.dp))
        Text(precautionTriggerLabel(precaution), color = TextSecondary, fontSize = 13.sp, lineHeight = 17.sp)
        if (note != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(note, color = TextSecondary, fontSize = 13.sp, lineHeight = 17.sp)
        }
    }
}
