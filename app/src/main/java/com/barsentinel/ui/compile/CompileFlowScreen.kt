package com.barsentinel.ui.compile
import com.barsentinel.ui.resolve
import com.barsentinel.ui.UiMessage
import com.barsentinel.R
import androidx.compose.ui.res.stringResource

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import com.barsentinel.data.draft.CompileDraftStore
import com.barsentinel.data.draft.RevisionStore
import com.barsentinel.domain.compiler.Company
import com.barsentinel.domain.compiler.Connectivity
import com.barsentinel.domain.compiler.Counterparty
import com.barsentinel.domain.compiler.EngagementType
import com.barsentinel.domain.compiler.Travel
import com.barsentinel.domain.compiler.VenueFamiliarity
import com.barsentinel.ui.components.GlassColumnCard
import com.barsentinel.ui.components.GoldButton
import com.barsentinel.ui.theme.BarSentinelShapes
import com.barsentinel.ui.theme.GlassBorder
import com.barsentinel.ui.theme.GlassSurface
import com.barsentinel.ui.theme.Gold
import com.barsentinel.ui.theme.GoldBorder
import com.barsentinel.ui.theme.GoldGlass
import com.barsentinel.ui.theme.Navy700
import com.barsentinel.ui.theme.Navy800
import com.barsentinel.ui.theme.Navy900
import com.barsentinel.ui.theme.TextFaint
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary

/**
 * The compile wizard (spec §11, Flow A): five short steps that turn answers
 * into a compiled plan. Back preserves answers, the draft autosaves on
 * every change, and templates pre-fill without skipping any question. The
 * precautions review is the final page of this same flow.
 */
@Composable
fun CompileFlowScreen(onExit: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as BarSentinelApp
    val viewModel: CompileViewModel = viewModel(
        factory = CompileViewModelFactory(CompileDraftStore(context), app.container, RevisionStore(context))
    )
    val state by viewModel.state.collectAsState()
    var templateNotice by remember { mutableStateOf<UiMessage?>(null) }

    BackHandler(enabled = state.step != CompileStep.TYPE) {
        viewModel.back()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Navy700, Navy800, Navy900)))
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = {
                    if (!viewModel.back()) onExit()
                }
            ) {
                Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back), tint = TextPrimary)
            }
            Text(
                text = if (state.step == CompileStep.REVIEW) stringResource(R.string.compile_your_precautions) else stringResource(R.string.compile_new_envelope),
                color = TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                // Weighted so a long title (Bangla, large font scale) wraps
                // instead of pushing "Clear answers" off the screen.
                modifier = Modifier.weight(1f)
            )
            if (state.step != CompileStep.REVIEW) {
                TextButton(onClick = { viewModel.clearAnswers() }) {
                    Text(stringResource(R.string.compile_clear_answers), color = TextMuted, fontSize = 13.sp)
                }
            }
        }

        if (state.step != CompileStep.REVIEW) {
            val stepIndex = state.step.ordinal
            Row(
                modifier = Modifier.padding(horizontal = 22.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LinearProgressIndicator(
                    progress = { (stepIndex + 1) / 6f },
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(50)),
                    color = Gold,
                    trackColor = GlassSurface
                )
                Spacer(modifier = Modifier.size(12.dp))
                Text(
                    stringResource(R.string.compile_step, stepIndex + 1),
                    color = TextMuted,
                    fontSize = 13.sp
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        templateNotice?.let { notice ->
            Text(
                notice.resolve(),
                color = Gold,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 4.dp)
            )
        }
        if (state.restoredDraft && state.step == CompileStep.TYPE) {
            Text(
                stringResource(R.string.compile_draft_loaded),
                color = TextMuted,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 4.dp)
            )
        }

        if (state.step == CompileStep.REVIEW) {
            // The review screen scrolls, so it must take exactly the
            // remaining height: as a bare fillMaxSize() child of this Column
            // it measured a full screen tall and its bottom ~56dp of content
            // (the Save button) could never be scrolled into view.
            Box(modifier = Modifier.weight(1f)) {
                PrecautionsReviewScreen(
                    state = state,
                    onDismiss = viewModel::dismissPrecaution,
                    onRestore = viewModel::restorePrecaution,
                    onSave = viewModel::savePlan,
                    onEditAnswers = { viewModel.goTo(CompileStep.TRAVEL) },
                    onExit = onExit
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp)
            ) {
                when (state.step) {
                    CompileStep.TYPE -> TypeStep(
                        selected = state.answers.type,
                        onSelect = { selected -> viewModel.updateAnswers { it.copy(type = selected) } },
                        onTemplate = { template, templateLabel ->
                            viewModel.applyTemplate(template)
                            templateNotice = UiMessage.Res(
                                R.string.compile_template_applied,
                                listOf(templateLabel)
                            )
                        }
                    )
                    CompileStep.VENUE -> VenueStep(
                        selected = state.answers.venue,
                        onSelect = { selected -> viewModel.updateAnswers { it.copy(venue = selected) } }
                    )
                    CompileStep.TIME -> TimeStep(
                        afterDark = state.answers.afterDark,
                        duration = state.answers.durationMinutes,
                        onAfterDark = { value -> viewModel.updateAnswers { it.copy(afterDark = value) } },
                        onDuration = { value -> viewModel.updateAnswers { it.copy(durationMinutes = value) } }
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

            Column(modifier = Modifier.padding(horizontal = 22.dp, vertical = 16.dp)) {
                GoldButton(
                    text = if (state.step == CompileStep.TRAVEL) stringResource(R.string.compile_see_precautions) else stringResource(R.string.compile_continue),
                    enabled = viewModel.canContinue(state),
                    onClick = {
                        templateNotice = null
                        viewModel.next()
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    stringResource(R.string.compile_draft_autosaved),
                    color = TextFaint,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun StepHeading(title: String, help: String) {
    Text(title, color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
    Spacer(modifier = Modifier.height(6.dp))
    Text(help, color = TextSecondary, fontSize = 14.sp)
    Spacer(modifier = Modifier.height(18.dp))
}

@Composable
private fun <T> OptionList(
    options: List<Pair<T, String>>,
    selected: T?,
    onSelect: (T) -> Unit,
    descriptions: Map<T, String> = emptyMap()
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
    Surface(
        shape = BarSentinelShapes.medium,
        color = if (selected) GoldGlass else GlassSurface,
        border = BorderStroke(1.dp, if (selected) GoldBorder else GlassBorder),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(label, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                if (description != null) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(description, color = TextMuted, fontSize = 13.sp)
                }
            }
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (selected) Gold else GlassSurface,
                    border = BorderStroke(1.dp, if (selected) Gold else GlassBorder),
                    modifier = Modifier.size(22.dp)
                ) {}
                if (selected) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                    ) {
                        Surface(shape = CircleShape, color = TextPrimary, modifier = Modifier.fillMaxSize()) {}
                    }
                }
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
    StepHeading(
        stringResource(R.string.compile_type_title),
        stringResource(R.string.compile_type_help)
    )
    Text(stringResource(R.string.compile_start_template), color = TextMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    Spacer(modifier = Modifier.height(8.dp))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CompileTemplates.all.forEach { template ->
            val templateLabel = stringResource(template.labelRes)
            GlassColumnCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(templateLabel, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text(stringResource(template.descriptionRes), color = TextMuted, fontSize = 13.sp)
                    }
                    TextButton(onClick = { onTemplate(template, templateLabel) }) {
                        Text(stringResource(R.string.compile_use), color = Gold, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
    Spacer(modifier = Modifier.height(20.dp))
    Text(stringResource(R.string.compile_from_scratch), color = TextMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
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
private fun VenueStep(selected: VenueFamiliarity?, onSelect: (VenueFamiliarity) -> Unit) {
    StepHeading(
        stringResource(R.string.compile_venue_title),
        stringResource(R.string.compile_venue_help)
    )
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
    afterDark: Boolean?,
    duration: Int?,
    onAfterDark: (Boolean) -> Unit,
    onDuration: (Int) -> Unit
) {
    StepHeading(
        stringResource(R.string.compile_time_title),
        stringResource(R.string.compile_time_help)
    )
    Text(stringResource(R.string.compile_finish_time), color = TextMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    Spacer(modifier = Modifier.height(8.dp))
    OptionList(
        options = listOf(false to stringResource(R.string.compile_before_dark), true to stringResource(R.string.compile_after_dark)),
        selected = afterDark,
        onSelect = onAfterDark
    )
    Spacer(modifier = Modifier.height(20.dp))
    Text(stringResource(R.string.compile_duration), color = TextMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    Spacer(modifier = Modifier.height(8.dp))
    val durations = listOf(30, 60, 90, 120, 180, 240)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Two across, not three: the 90-minute label ("1 hour 30 minutes" /
        // "১ ঘণ্টা ৩০ মিনিট") wraps to two lines in a three-across chip at
        // 360dp, leaving one chip taller than its row-mates.
        durations.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { minutes ->
                    val label = if (minutes >= 60) {
                        val hours = minutes / 60
                        val remainder = minutes % 60
                        if (remainder == 0) stringResource(R.string.common_hours, hours)
                        else stringResource(R.string.common_hours_minutes, hours, remainder)
                    } else {
                        stringResource(R.string.common_minutes, minutes)
                    }
                    Surface(
                        shape = BarSentinelShapes.medium,
                        color = if (duration == minutes) GoldGlass else GlassSurface,
                        border = BorderStroke(1.dp, if (duration == minutes) GoldBorder else GlassBorder),
                        onClick = { onDuration(minutes) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            label,
                            color = TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(vertical = 14.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }
        }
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
        stringResource(R.string.compile_people_help)
    )
    Text(stringResource(R.string.compile_with_whom), color = TextMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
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
    Text(stringResource(R.string.compile_other_side), color = TextMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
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
    StepHeading(
        stringResource(R.string.compile_travel_title),
        stringResource(R.string.compile_travel_help)
    )
    Text(stringResource(R.string.compile_travel), color = TextMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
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
    Text(stringResource(R.string.compile_signal), color = TextMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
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
