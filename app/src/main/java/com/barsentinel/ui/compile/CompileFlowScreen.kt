package com.barsentinel.ui.compile

import com.barsentinel.ui.formatAppDateTime
import com.barsentinel.ui.resolve
import com.barsentinel.ui.UiMessage
import com.barsentinel.R
import androidx.compose.ui.res.stringResource

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import com.barsentinel.ui.theme.BentoSurfaceMuted
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import com.barsentinel.data.draft.CompileDraftStore
import com.barsentinel.data.draft.DraftKind
import com.barsentinel.data.draft.RevisionStore
import com.barsentinel.domain.compiler.Company
import com.barsentinel.domain.compiler.Connectivity
import com.barsentinel.domain.compiler.Counterparty
import com.barsentinel.domain.compiler.EngagementType
import com.barsentinel.domain.compiler.Travel
import com.barsentinel.domain.compiler.VenueFamiliarity
import com.barsentinel.domain.envelope.PlanSchedule
import com.barsentinel.ui.components.BentoCard
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoPill
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.DisclosureRow
import com.barsentinel.ui.components.EyebrowLabel
import com.barsentinel.ui.components.MessageRow
import com.barsentinel.ui.components.PracticeBanner
import com.barsentinel.ui.theme.BentoBorder
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustard
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoSlate
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealSoft
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoOnTileMuted
import com.barsentinel.ui.theme.TextFaint
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary
import com.barsentinel.ui.theme.BarSentinelShapes
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * The compile wizard (spec §11, Flow A): five short steps that turn answers
 * into a compiled plan. Back preserves answers, the draft autosaves on
 * every change, and templates pre-fill without skipping any question. The
 * precautions review is the final page of this same flow.
 */
@Composable
fun CompileFlowScreen(
    onExit: () -> Unit,
    onOpenSavedPlan: (String) -> Unit,
    practice: Boolean = false
) {
    val context = LocalContext.current
    val app = context.applicationContext as BarSentinelApp
    val viewModel: CompileViewModel = viewModel(
        factory = CompileViewModelFactory(CompileDraftStore(context), app.container, RevisionStore(context), context.applicationContext, practice)
    )
    val state by viewModel.state.collectAsState()
    var templateNotice by remember { mutableStateOf<UiMessage?>(null) }
    var pendingTemplate by remember { mutableStateOf<Pair<CompileTemplate, String>?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }

    BackHandler(enabled = state.step != CompileStep.TYPE) {
        viewModel.back()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground)
            // Keep the step content and Continue button above the
            // keyboard (the counterparty step has a text field).
            .imePadding()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
        ) {
            IconButton(
                onClick = {
                    if (!viewModel.back()) onExit()
                },
                modifier = Modifier.padding(start = 10.dp)
            ) {
                Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back), tint = TextPrimary)
            }
            Text(
                text = if (state.step == CompileStep.REVIEW) stringResource(R.string.compile_your_precautions) else stringResource(R.string.compile_new_envelope),
                color = TextPrimary,
                fontSize = 20.sp,
                lineHeight = 25.sp,
                fontWeight = FontWeight.ExtraBold,
                // Weighted so a long title (Bangla, large font scale) wraps
                // instead of pushing "Clear answers" off the screen.
                modifier = Modifier.weight(1f)
            )
            if (state.step != CompileStep.REVIEW) {
                TextButton(
                    onClick = { showClearConfirm = true },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        stringResource(R.string.compile_clear_answers),
                        color = TextMuted,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (state.step != CompileStep.REVIEW) {
            val stepIndex = state.step.ordinal
            Row(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Spacer(modifier = Modifier.weight(1f))
                BentoPill(
                    text = stringResource(R.string.compile_step, stepIndex + 1),
                    containerColor = BentoTealSoft,
                    contentColor = BentoTeal,
                    showDot = false
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        templateNotice?.let { notice ->
MessageRow(
                icon = Icons.Filled.Info,
                title = notice.resolve(),
                modifier = Modifier.align(Alignment.CenterHorizontally).widthIn(max = 560.dp).padding(horizontal = 22.dp, vertical = 4.dp)
            )
        }
        if (state.showRestoredDraftBanner) {
            // The banner names the kind of draft that was restored, so
            // a practice draft is never mistaken for a real plan's (or
            // a revision's) answers.
MessageRow(
                icon = Icons.Filled.Info,
                title = stringResource(
                    when (state.restoredDraftKind) {
                        DraftKind.PRACTICE ->
                            R.string.compile_draft_loaded_practice
                        DraftKind.REAL -> R.string.compile_draft_loaded_real
                        DraftKind.REVISION ->
                            R.string.compile_draft_loaded_revision
                        null -> R.string.compile_draft_loaded
                    }
                ),
                modifier = Modifier.align(Alignment.CenterHorizontally).widthIn(max = 560.dp).padding(horizontal = 22.dp, vertical = 4.dp)
            )
        }

        if (state.revisionBlocked) {
MessageRow(
                icon = Icons.Filled.Info,
                title = stringResource(R.string.flows_revision_blocked),
                modifier = Modifier.align(Alignment.CenterHorizontally).widthIn(max = 560.dp).padding(horizontal = 22.dp, vertical = 4.dp)
            )
        }
        if (state.isPractice) {
            PracticeBanner(
                detail = stringResource(R.string.practice_wizard_hint),
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 4.dp)
            )
        }
        if (showClearConfirm) {
            // Clearing is destructive (and abandons any revision), so
            // it asks first instead of wiping the draft on one tap.
            AlertDialog(
                modifier = Modifier.safeDrawingPadding().imePadding(),
                properties = DialogProperties(decorFitsSystemWindows = false),
                onDismissRequest = { showClearConfirm = false },
                containerColor = BentoSurface,
                shape = RoundedCornerShape(24.dp),
                title = { Text(stringResource(R.string.compile_clear_confirm_title), color = TextPrimary) },
                text = { Text(stringResource(R.string.compile_clear_confirm_body), color = TextSecondary) },
                confirmButton = {
                    TextButton(onClick = {
                        showClearConfirm = false
                        templateNotice = null
                        viewModel.clearAnswers()
                    }) { Text(stringResource(R.string.compile_clear_answers), color = BentoBrick, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold) }
                },
                dismissButton = {
                    TextButton(onClick = { showClearConfirm = false }) {
                        Text(stringResource(R.string.common_cancel), color = TextSecondary, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
                    }
                }
            )
        }
        pendingTemplate?.let { (template, templateLabel) ->
            AlertDialog(
                modifier = Modifier.safeDrawingPadding().imePadding(),
                properties = DialogProperties(decorFitsSystemWindows = false),
                onDismissRequest = { pendingTemplate = null },
                containerColor = BentoSurface,
                shape = RoundedCornerShape(24.dp),
                title = { Text(stringResource(R.string.flows_template_replace_title), color = TextPrimary) },
                text = { Text(stringResource(R.string.flows_template_replace_body), color = TextSecondary) },
                confirmButton = {
                    TextButton(onClick = {
                        pendingTemplate = null
                        viewModel.applyTemplate(template)
                        templateNotice = UiMessage.Res(
                            R.string.compile_template_applied,
                            listOf(templateLabel)
                        )
                    }) { Text(stringResource(R.string.flows_template_replace_confirm), color = BentoTeal, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold) }
                },
                dismissButton = {
                    TextButton(onClick = { pendingTemplate = null }) {
                        Text(stringResource(R.string.flows_template_replace_keep), color = TextSecondary, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
                    }
                }
            )
        }

        if (state.step == CompileStep.REVIEW) {
            // The review screen scrolls, so it must take exactly the
            // remaining height: as a bare fillMaxSize() child of this Column
            // it measured a full screen tall and its bottom ~56dp of content
            // (the Save button) could never be scrolled into view.
            Box(
                modifier = Modifier
                    .weight(1f)
                    .align(Alignment.CenterHorizontally)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
            ) {
                PrecautionsReviewScreen(
                    state = state,
                    onDismiss = viewModel::dismissPrecaution,
                    onRestore = viewModel::restorePrecaution,
                    onSave = viewModel::savePlan,
                    onSelectSecondContact = viewModel::selectSecondContact,
                    onEditAnswers = { viewModel.goTo(CompileStep.TRAVEL) },
                    onExit = onExit,
                    onSendToBuddy = onOpenSavedPlan
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .align(Alignment.CenterHorizontally)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp)
            ) {
                when (state.step) {
                    CompileStep.TYPE -> TypeStep(
                        selected = state.answers.type,
                        onSelect = { selected -> viewModel.updateAnswers { it.copy(type = selected) } },
                        onTemplate = { template, templateLabel ->
                            if (viewModel.templateNeedsConfirm()) {
                                pendingTemplate = template to templateLabel
                            } else {
                                viewModel.applyTemplate(template)
                                templateNotice = UiMessage.Res(
                                    R.string.compile_template_applied,
                                    listOf(templateLabel)
                                )
                            }
                        }
                    )
                    CompileStep.VENUE -> VenueStep(
                        selected = state.answers.venue,
                        onSelect = { selected -> viewModel.updateAnswers { it.copy(venue = selected) } }
                    )
                    CompileStep.TIME -> TimeStep(
                        areaLabel = state.answers.areaLabel,
                        startEpochMillis = state.answers.startEpochMillis,
                        endEpochMillis = state.answers.endEpochMillis,
                        scheduleError = state.scheduleError,
                        startInPast = state.scheduleStartInPast,
                        onArea = { value -> viewModel.updateAnswers { it.copy(areaLabel = value) } },
                        onStart = { value -> viewModel.updateAnswers { it.copy(startEpochMillis = value) } },
                        onEnd = { value -> viewModel.updateAnswers { it.copy(endEpochMillis = value) } }
                    )
                    CompileStep.PEOPLE -> PeopleStep(
                        company = state.answers.company,
                        counterparty = state.answers.counterparty,
                        counterpartySet = state.answers.counterpartySet,
                        onCompany = { selected -> viewModel.updateAnswers { it.copy(company = selected) } },
                        onCounterparty = { value ->
                            viewModel.updateAnswers { it.copy(counterparty = value, counterpartySet = true) }
                        }
                    )
                    CompileStep.TRAVEL -> TravelStep(
                        travel = state.answers.travel,
                        connectivity = state.answers.connectivity,
                        onTravel = { selected -> viewModel.updateAnswers { it.copy(travel = selected) } },
                        onConnectivity = { selected -> viewModel.updateAnswers { it.copy(connectivity = selected) } }
                    )
                    CompileStep.REVIEW -> Unit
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
                BentoButton(
                    text = if (state.step == CompileStep.TRAVEL) stringResource(R.string.compile_see_precautions) else stringResource(R.string.compile_continue),
                    enabled = viewModel.canContinue(state),
                    containerColor = BentoMustard,
                    contentColor = BentoMustardInk,
                    onClick = {
                        templateNotice = null
                        viewModel.next()
                    }
                )
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = BentoTealSoft,
                    contentColor = BentoInk,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Icon(Icons.Filled.Lock, contentDescription = null, tint = BentoTeal, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            stringResource(R.string.compile_draft_autosaved),
                            color = BentoInk,
                            fontSize = 13.sp,
                            lineHeight = 17.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StepHeading(title: String, pill: String? = null) {
    // The one focal tile of the step: the question itself, in teal.
    BentoColumnCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = BentoTeal,
        contentColor = BentoOnTile
    ) {
        Text(title, color = BentoOnTile, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.ExtraBold)
        if (pill != null) {
            Spacer(modifier = Modifier.height(10.dp))
            BentoPill(text = pill, containerColor = BentoMustardSoft, contentColor = BentoMustardInk, showDot = false)
        }
    }
    Spacer(modifier = Modifier.height(16.dp))
}

@Composable
private fun <T> OptionList(
    options: List<Pair<T, String>>,
    selected: T?,
    onSelect: (T) -> Unit,
    descriptions: Map<T, String> = emptyMap()
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.selectableGroup()
    ) {
        options.forEach { (value, label) ->
            SelectableOption(
                label = label,
                description = descriptions[value],
                selected = value == selected,
                onClick = { onSelect(value) }
            )
        }
    }
}

@Composable
private fun SelectableOption(
    label: String,
    description: String?,
    selected: Boolean,
    onClick: () -> Unit
) {
    // One selection system everywhere: white tile, teal tile when chosen.
    BentoCard(
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                role = Role.RadioButton
                this.selected = selected
            },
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
private fun TypeStep(
    selected: EngagementType?,
    onSelect: (EngagementType) -> Unit,
    onTemplate: (CompileTemplate, String) -> Unit
) {
    StepHeading(stringResource(R.string.compile_type_title))
    EyebrowLabel(stringResource(R.string.compile_start_template))
    Spacer(modifier = Modifier.height(8.dp))
    // Unequal bento tiles: the first template spans the row in teal, the
    // rest share rows in mustard, white and slate. The whole tile is the
    // one door; the pill only names the action.
    val templates = CompileTemplates.all
    templates.firstOrNull()?.let { template ->
        TemplateTile(template, index = 0, modifier = Modifier.fillMaxWidth(), onTemplate = onTemplate)
    }
    templates.drop(1).chunked(2).forEachIndexed { rowIndex, row ->
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            row.forEachIndexed { columnIndex, template ->
                TemplateTile(
                    template,
                    index = 1 + rowIndex * 2 + columnIndex,
                    modifier = Modifier
                        .weight(if (columnIndex == 0) 1.15f else 1f)
                        .fillMaxHeight(),
                    equalHeight = true,
                    onTemplate = onTemplate
                )
            }
            if (row.size == 1) {
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
    Spacer(modifier = Modifier.height(20.dp))
    EyebrowLabel(stringResource(R.string.compile_from_scratch))
    Spacer(modifier = Modifier.height(8.dp))
    OptionList(
        options = listOf(
            EngagementType.COURT_HEARING to stringResource(R.string.engagement_court_hearing),
            EngagementType.CLIENT_MEETING to stringResource(R.string.engagement_client_meeting),
            EngagementType.HOME_VISIT to stringResource(R.string.engagement_home_visit),
            EngagementType.CHAMBER_MEETING to stringResource(R.string.engagement_chamber_meeting),
            EngagementType.SITE_VISIT to stringResource(R.string.engagement_site_visit),
            EngagementType.OTHER to stringResource(R.string.engagement_other)
        ),
        selected = selected,
        onSelect = onSelect
    )
}

@Composable
private fun TemplateTile(
    template: CompileTemplate,
    index: Int,
    modifier: Modifier,
    equalHeight: Boolean = false,
    onTemplate: (CompileTemplate, String) -> Unit
) {
    val templateLabel = stringResource(template.labelRes)
    val containerColor = when (index % 4) {
        0 -> BentoTeal
        1 -> BentoMustard
        2 -> BentoSurface
        else -> BentoSlate
    }
    val contentColor = when (index % 4) {
        1 -> BentoMustardInk
        2 -> BentoInk
        else -> BentoOnTile
    }
    BentoColumnCard(
        modifier = modifier,
        onClick = { onTemplate(template, templateLabel) },
        containerColor = containerColor,
        contentColor = contentColor
    ) {
        Text(templateLabel, color = contentColor, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            stringResource(template.descriptionRes),
            color = contentColor.copy(alpha = 0.85f),
            fontSize = 13.sp,
            lineHeight = 17.sp
        )
        if (equalHeight) {
            // Pills bottom-align across the equal-height row.
            Spacer(modifier = Modifier.weight(1f))
            Spacer(modifier = Modifier.height(12.dp))
        } else {
            Spacer(modifier = Modifier.height(12.dp))
        }
        BentoPill(
            text = stringResource(R.string.compile_use),
            containerColor = when (index % 4) {
                1 -> BentoSurface
                2 -> BentoTeal
                else -> BentoMustard
            },
            contentColor = when (index % 4) {
                1 -> BentoInk
                2 -> BentoOnTile
                else -> BentoMustardInk
            },
            showDot = false
        )
    }
}

@Composable
private fun VenueStep(selected: VenueFamiliarity?, onSelect: (VenueFamiliarity) -> Unit) {
    StepHeading(stringResource(R.string.compile_venue_title))
    OptionList(
        options = listOf(
            VenueFamiliarity.OWN_CHAMBER to stringResource(R.string.venue_own_chamber),
            VenueFamiliarity.KNOWN_VENUE to stringResource(R.string.venue_known),
            VenueFamiliarity.FIRST_VISIT to stringResource(R.string.venue_first_visit),
            VenueFamiliarity.OTHER_PREMISES to stringResource(R.string.venue_other_premises)
        ),
        selected = selected,
        onSelect = onSelect
    )
}

@Composable
private fun TimeStep(
    areaLabel: String,
    startEpochMillis: Long?,
    endEpochMillis: Long?,
    scheduleError: PlanSchedule.Error?,
    startInPast: Boolean,
    onArea: (String) -> Unit,
    onStart: (Long) -> Unit,
    onEnd: (Long) -> Unit
) {
    StepHeading(stringResource(R.string.compile_time_title))
    EyebrowLabel(stringResource(R.string.flows_schedule_area_label))
    Spacer(modifier = Modifier.height(8.dp))
    OutlinedTextField(
        value = areaLabel,
        onValueChange = onArea,
        placeholder = { Text(stringResource(R.string.flows_schedule_area_hint), color = TextFaint, fontSize = 14.sp, lineHeight = 20.sp) },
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
    // The buddy sees this exact text on the proposal: broad area only.
    DisclosureRow(
        icon = Icons.Filled.WarningAmber,
        text = stringResource(R.string.schedule_area_shared_warning),
        containerColor = BentoMustardSoft,
        contentColor = BentoMustardInk
    )
    Spacer(modifier = Modifier.height(16.dp))
    SchedulePickerRow(
        label = stringResource(R.string.flows_schedule_start),
        pickLabel = stringResource(R.string.flows_schedule_pick_start),
        epochMillis = startEpochMillis,
        onPicked = onStart
    )
    Spacer(modifier = Modifier.height(12.dp))
    SchedulePickerRow(
        label = stringResource(R.string.flows_schedule_end),
        pickLabel = stringResource(R.string.flows_schedule_pick_end),
        epochMillis = endEpochMillis,
        onPicked = onEnd
    )
    Spacer(modifier = Modifier.height(12.dp))
    // Duration and after-dark are derived from the times, never asked
    // separately where the answers could contradict the schedule.
    if (startEpochMillis != null && endEpochMillis != null &&
        endEpochMillis > startEpochMillis
    ) {
        DisclosureRow(
            icon = Icons.Filled.Schedule,
            text = stringResource(
                R.string.schedule_derived,
                PlanSchedule.durationMinutes(startEpochMillis, endEpochMillis),
                stringResource(
                    if (PlanSchedule.finishesAfterDark(endEpochMillis)) {
                        R.string.schedule_after_dark
                    } else {
                        R.string.schedule_before_dark
                    }
                )
            )
        )
    }
    val errorText = when (scheduleError) {
        PlanSchedule.Error.AREA_BLANK, PlanSchedule.Error.MISSING_TIME ->
            stringResource(R.string.flows_schedule_required)
        PlanSchedule.Error.AREA_TOO_LONG -> stringResource(
            R.string.schedule_area_too_long, PlanSchedule.MAX_AREA_LENGTH
        )
        PlanSchedule.Error.END_NOT_AFTER_START ->
            stringResource(R.string.flows_schedule_end_before_start)
        PlanSchedule.Error.END_IN_PAST ->
            stringResource(R.string.schedule_end_in_past)
        PlanSchedule.Error.SPAN_TOO_SHORT -> stringResource(
            R.string.schedule_span_too_short, PlanSchedule.MIN_SPAN_MINUTES
        )
        PlanSchedule.Error.SPAN_TOO_LONG -> stringResource(
            R.string.schedule_span_too_long, PlanSchedule.MAX_SPAN_MINUTES / 60
        )
        null -> if (startInPast) {
            stringResource(R.string.schedule_start_in_past)
        } else {
            null
        }
    }
    if (errorText != null) {
        Spacer(modifier = Modifier.height(12.dp))
        MessageRow(
            icon = Icons.Filled.WarningAmber,
            title = errorText,
            containerColor = BentoBrickSoft,
            contentColor = BentoBrick
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SchedulePickerRow(
    label: String,
    pickLabel: String,
    epochMillis: Long?,
    onPicked: (Long) -> Unit
) {
    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }
    var pickedDateUtcMillis by remember { mutableStateOf<Long?>(null) }
    val display = epochMillis?.let {
        formatAppDateTime(it, "d MMM yyyy, h:mm a")
    } ?: stringResource(R.string.flows_schedule_not_set)
    BentoCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = { showDate = true },
        containerColor = BentoSurface,
        contentColor = BentoInk
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, color = TextMuted, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(2.dp))
            Text(display, color = TextPrimary, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(modifier = Modifier.width(12.dp))
        BentoPill(
            text = stringResource(R.string.common_pick),
            containerColor = BentoTeal,
            contentColor = BentoOnTile,
            showDot = false
        )
    }
    if (showDate) {
        val initial = epochMillis?.let {
            Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate()
                .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        }
        val dateState = rememberDatePickerState(initialSelectedDateMillis = initial)
        DatePickerDialog(
            modifier = Modifier.safeDrawingPadding().imePadding(),
            properties = DialogProperties(decorFitsSystemWindows = false),
            onDismissRequest = { showDate = false },
            shape = RoundedCornerShape(24.dp),
            confirmButton = {
                TextButton(onClick = {
                    pickedDateUtcMillis = dateState.selectedDateMillis
                    showDate = false
                    if (pickedDateUtcMillis != null) showTime = true
                }) { Text(stringResource(R.string.common_ok), color = BentoTeal, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showDate = false }) {
                    Text(stringResource(R.string.common_cancel), color = TextSecondary, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
                }
            }
        ) {
            DatePicker(state = dateState, showModeToggle = false)
        }
    }
    if (showTime) {
        val initialTime = epochMillis?.let {
            Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalTime()
        }
        val timeState = rememberTimePickerState(
            initialHour = initialTime?.hour ?: 10,
            initialMinute = initialTime?.minute ?: 0
        )
        AlertDialog(
            modifier = Modifier.safeDrawingPadding().imePadding(),
            properties = DialogProperties(decorFitsSystemWindows = false),
            onDismissRequest = { showTime = false },
            containerColor = BentoSurface,
            shape = RoundedCornerShape(24.dp),
            title = { Text(pickLabel, color = TextPrimary) },
            text = { TimePicker(state = timeState) },
            confirmButton = {
                TextButton(onClick = {
                    val dateUtc = pickedDateUtcMillis
                    showTime = false
                    if (dateUtc != null) {
                        val date = Instant.ofEpochMilli(dateUtc).atZone(ZoneOffset.UTC).toLocalDate()
                        val local = LocalDateTime.of(date, java.time.LocalTime.of(timeState.hour, timeState.minute))
                        onPicked(local.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
                    }
                }) { Text(stringResource(R.string.common_ok), color = BentoTeal, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showTime = false }) {
                    Text(stringResource(R.string.common_cancel), color = TextSecondary, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun PeopleStep(
    company: Company?,
    counterparty: Counterparty?,
    counterpartySet: Boolean,
    onCompany: (Company) -> Unit,
    onCounterparty: (Counterparty?) -> Unit
) {
    StepHeading(
        stringResource(R.string.compile_people_title),
        pill = stringResource(R.string.compile_people_help)
    )
    EyebrowLabel(stringResource(R.string.compile_with_whom))
    Spacer(modifier = Modifier.height(8.dp))
    OptionList(
        options = listOf(
            Company.ALONE to stringResource(R.string.company_alone),
            Company.WITH_COLLEAGUE to stringResource(R.string.company_with_colleague),
            Company.WITH_CLIENT_ONLY to stringResource(R.string.company_with_client),
            Company.GROUP to stringResource(R.string.company_group)
        ),
        selected = company,
        onSelect = onCompany
    )
    Spacer(modifier = Modifier.height(20.dp))
    EyebrowLabel(stringResource(R.string.compile_other_side))
    Spacer(modifier = Modifier.height(8.dp))
    OptionList(
        options = listOf(
            Counterparty.KNOWN to stringResource(R.string.counterparty_known),
            Counterparty.REFERRED to stringResource(R.string.counterparty_referred),
            Counterparty.FIRST_CONTACT to stringResource(R.string.counterparty_first_contact),
            Counterparty.PREVIOUSLY_DIFFICULT to stringResource(R.string.counterparty_difficult)
        ),
        selected = if (counterpartySet) counterparty else null,
        onSelect = onCounterparty
    )
    Spacer(modifier = Modifier.height(10.dp))
    SelectableOption(
        label = stringResource(R.string.compile_prefer_not_say),
        description = stringResource(R.string.compile_plan_without_answer),
        selected = counterpartySet && counterparty == null,
        onClick = { onCounterparty(null) }
    )
}

@Composable
private fun TravelStep(
    travel: Travel?,
    connectivity: Connectivity?,
    onTravel: (Travel) -> Unit,
    onConnectivity: (Connectivity) -> Unit
) {
    StepHeading(stringResource(R.string.compile_travel_title))
    EyebrowLabel(stringResource(R.string.compile_travel))
    Spacer(modifier = Modifier.height(8.dp))
    OptionList(
        options = listOf(
            Travel.OWN_TRANSPORT to stringResource(R.string.travel_own),
            Travel.RIDE_HAILING to stringResource(R.string.travel_ride),
            Travel.PUBLIC_TRANSPORT to stringResource(R.string.travel_public),
            Travel.ON_FOOT to stringResource(R.string.travel_on_foot),
            Travel.ARRANGED_BY_COUNTERPARTY to stringResource(R.string.travel_arranged)
        ),
        selected = travel,
        onSelect = onTravel
    )
    Spacer(modifier = Modifier.height(20.dp))
    EyebrowLabel(stringResource(R.string.compile_signal))
    Spacer(modifier = Modifier.height(8.dp))
    OptionList(
        options = listOf(
            Connectivity.GOOD to stringResource(R.string.connectivity_good),
            Connectivity.POOR to stringResource(R.string.connectivity_poor),
            Connectivity.UNKNOWN to stringResource(R.string.connectivity_unknown)
        ),
        selected = connectivity,
        onSelect = onConnectivity
    )
}
