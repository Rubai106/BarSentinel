package com.barsentinel.ui.envelopes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import com.barsentinel.R
import com.barsentinel.data.local.EnvelopeEntity
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoIconChip
import com.barsentinel.ui.components.BentoPill
import com.barsentinel.ui.components.EyebrowLabel
import com.barsentinel.ui.components.LoadingRow
import com.barsentinel.ui.components.PracticePill
import com.barsentinel.ui.engagementLabel
import com.barsentinel.ui.formatAppDateTime
import com.barsentinel.ui.statusLabel
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoBorder
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustard
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoOnTileMuted
import com.barsentinel.ui.theme.BentoSlate
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoSurfaceMuted
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealDeep
import com.barsentinel.ui.theme.BentoTealSoft
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.tierLabel
import com.barsentinel.ui.venueLabel
import kotlinx.coroutines.delay

/**
 * Plans list. Plans are grouped by where they stand — live now,
 * upcoming, drafts, past — and each group appears only when it holds a
 * real plan. Every card is a Bento colour block carrying the status,
 * with the schedule, check-in rhythm and buddy state as structured
 * rows and chips, never bare text. Tapping a card opens its detail,
 * which is where sending, check-ins and closing happen.
 */
@Composable
fun EnvelopesScreen(
    onOpenEnvelope: (String) -> Unit,
    onStartEnvelope: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as BarSentinelApp
    val viewModel: EnvelopesViewModel = viewModel(
        factory = EnvelopesViewModelFactory(app.container)
    )
    val state by viewModel.state.collectAsState()

    // Keeps a live card's next-check-in countdown and progress honest
    // while the tab stays open.
    var nowMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            nowMillis = System.currentTimeMillis()
        }
    }

    val livePlans = state.envelopes
        .filter { it.status == "LIVE" || it.status == "ACTIVE" || it.status == "ESCALATING" }
        .sortedWith(
            compareBy<EnvelopeEntity> { if (it.status == "ESCALATING") 0 else 1 }
                .thenBy { it.expectedEndEpochMillis }
        )
    val upcomingPlans = state.envelopes
        .filter { it.status == "PROPOSED" }
        .sortedBy { it.startEpochMillis }
    val pastPlans = state.envelopes
        .filter {
            it.status == "CLOSED_SAFE" || it.status == "CLOSED_SOS" || it.status == "EXPIRED"
        }
        .sortedByDescending { it.expectedEndEpochMillis }
    val groupedIds = (livePlans + upcomingPlans + pastPlans).map { it.id }.toSet()
    val draftPlans = state.envelopes.filter { it.id !in groupedIds }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground)
    ) {
        Column(
            modifier = Modifier
                // widthIn BEFORE fillMaxSize: after it, the cap is a
                // no-op and tiles stretch edge to edge on wide screens.
                .align(Alignment.TopCenter)
                .widthIn(max = 560.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(top = 14.dp, bottom = 24.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.envelopes_title),
                        color = BentoInk,
                        fontSize = 30.sp,
                        lineHeight = 34.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    if (!state.isLoading && state.envelopes.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            stringResource(R.string.plans14_subtitle),
                            color = TextMuted,
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        )
                    }
                }
                if (!state.isLoading && state.envelopes.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(12.dp))
                    NewPlanPill(onClick = onStartEnvelope)
                }
            }
            Spacer(modifier = Modifier.height(18.dp))

            when {
                state.isLoading -> LoadingRow(stringResource(R.string.common_loading))
                state.envelopes.isEmpty() -> EmptyPlans(onStartEnvelope = onStartEnvelope)
                else -> {
                    var firstSection = true
                    if (livePlans.isNotEmpty()) {
                        PlanSection(
                            title = stringResource(R.string.plans14_section_live),
                            dotColor = BentoTeal,
                            plans = livePlans,
                            details = state.details,
                            nowMillis = nowMillis,
                            onOpenEnvelope = onOpenEnvelope
                        )
                        firstSection = false
                    }
                    if (upcomingPlans.isNotEmpty()) {
                        if (!firstSection) Spacer(modifier = Modifier.height(22.dp))
                        PlanSection(
                            title = stringResource(R.string.plans14_section_upcoming),
                            dotColor = BentoMustard,
                            plans = upcomingPlans,
                            details = state.details,
                            nowMillis = nowMillis,
                            onOpenEnvelope = onOpenEnvelope
                        )
                        firstSection = false
                    }
                    if (draftPlans.isNotEmpty()) {
                        if (!firstSection) Spacer(modifier = Modifier.height(22.dp))
                        PlanSection(
                            title = stringResource(R.string.plans14_section_drafts),
                            dotColor = BentoSlate,
                            plans = draftPlans,
                            details = state.details,
                            nowMillis = nowMillis,
                            onOpenEnvelope = onOpenEnvelope
                        )
                        firstSection = false
                    }
                    if (pastPlans.isNotEmpty()) {
                        if (!firstSection) Spacer(modifier = Modifier.height(22.dp))
                        PlanSection(
                            title = stringResource(R.string.plans14_section_past),
                            dotColor = BentoSlate,
                            plans = pastPlans,
                            details = state.details,
                            nowMillis = nowMillis,
                            onOpenEnvelope = onOpenEnvelope
                        )
                    }
                }
            }
        }
    }
}

/** The one start action beside the title once plans exist. */
@Composable
private fun NewPlanPill(onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(50),
        color = BentoMustard,
        contentColor = BentoMustardInk,
        shadowElevation = 2.dp,
        onClick = onClick,
        // Cap so a long label at 200% font ellipsises inside the
        // pill instead of crushing the title beside it.
        modifier = Modifier.widthIn(max = 168.dp)
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = null,
                tint = BentoMustardInk,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                stringResource(R.string.plans14_new_plan),
                color = BentoMustardInk,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Teaching empty state: what a plan does, in three steps, one action. */
@Composable
private fun EmptyPlans(onStartEnvelope: () -> Unit) {
    BentoColumnCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = BentoTeal,
        contentColor = BentoOnTile
    ) {
        BentoIconChip(
            icon = Icons.Filled.Shield,
            containerColor = BentoMustard,
            contentColor = BentoMustardInk
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            stringResource(R.string.plans14_empty_title),
            color = BentoOnTile,
            fontSize = 22.sp,
            lineHeight = 27.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            stringResource(R.string.plans14_empty_body),
            color = BentoOnTileMuted,
            fontSize = 14.sp,
            lineHeight = 20.sp
        )
        Spacer(modifier = Modifier.height(16.dp))
        val steps = listOf(
            stringResource(R.string.plans14_empty_step1),
            stringResource(R.string.plans14_empty_step2),
            stringResource(R.string.plans14_empty_step3)
        )
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            steps.forEachIndexed { index, step ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .background(BentoMustard, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${index + 1}",
                            color = BentoMustardInk,
                            fontSize = 13.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        step,
                        color = BentoOnTile,
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
    Spacer(modifier = Modifier.height(14.dp))
    BentoButton(
        text = stringResource(R.string.plans14_start),
        onClick = onStartEnvelope,
        containerColor = BentoMustard,
        contentColor = BentoMustardInk
    )
}

/** One status group: eyebrow header with its real count, then cards. */
@Composable
private fun PlanSection(
    title: String,
    dotColor: Color,
    plans: List<EnvelopeEntity>,
    details: Map<String, PlanCardDetail>,
    nowMillis: Long,
    onOpenEnvelope: (String) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(dotColor, CircleShape)
        )
        Spacer(modifier = Modifier.width(8.dp))
        EyebrowLabel(text = title, color = BentoSlate)
        Spacer(modifier = Modifier.width(8.dp))
        Surface(
            shape = RoundedCornerShape(50),
            color = BentoSurface,
            contentColor = BentoSlate
        ) {
            Text(
                text = "${plans.size}",
                color = BentoSlate,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
    }
    Spacer(modifier = Modifier.height(10.dp))
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        plans.forEach { envelope ->
            PlanCard(
                envelope = envelope,
                detail = details[envelope.id] ?: PlanCardDetail(),
                nowMillis = nowMillis,
                onClick = { onOpenEnvelope(envelope.id) }
            )
        }
    }
}

/** Colours for one status block; colour is structural, never text tint. */
private data class PlanPalette(
    val container: Color,
    val title: Color,
    val secondary: Color,
    val pillContainer: Color,
    val pillContent: Color,
    val inset: Color,
    val insetTitle: Color,
    val insetSecondary: Color,
    val chipContainer: Color,
    val chipContent: Color,
    val divider: Color,
    val progress: Color,
    val progressTrack: Color
)

private fun paletteFor(status: String): PlanPalette = when (status) {
    "LIVE", "ACTIVE" -> PlanPalette(
        container = BentoTeal,
        title = BentoOnTile,
        secondary = BentoOnTileMuted,
        pillContainer = BentoMustard,
        pillContent = BentoMustardInk,
        inset = BentoOnTile.copy(alpha = 0.14f),
        insetTitle = BentoOnTile,
        insetSecondary = BentoOnTileMuted,
        chipContainer = BentoOnTile.copy(alpha = 0.16f),
        chipContent = BentoOnTile,
        divider = BentoOnTile.copy(alpha = 0.25f),
        progress = BentoMustard,
        progressTrack = BentoOnTile.copy(alpha = 0.25f)
    )
    // Brick, as before: red stays reserved for SOS, and escalating is SOS.
    "ESCALATING" -> PlanPalette(
        container = BentoBrick,
        title = BentoOnTile,
        secondary = BentoOnTileMuted,
        pillContainer = BentoSurface,
        pillContent = BentoBrick,
        inset = BentoOnTile.copy(alpha = 0.14f),
        insetTitle = BentoOnTile,
        insetSecondary = BentoOnTileMuted,
        chipContainer = BentoOnTile.copy(alpha = 0.16f),
        chipContent = BentoOnTile,
        divider = BentoOnTile.copy(alpha = 0.25f),
        progress = BentoOnTile,
        progressTrack = BentoOnTile.copy(alpha = 0.25f)
    )
    "PROPOSED" -> PlanPalette(
        container = BentoTealSoft,
        title = BentoTealDeep,
        secondary = BentoSlate,
        pillContainer = BentoTeal,
        pillContent = BentoOnTile,
        inset = BentoSurface,
        insetTitle = BentoInk,
        insetSecondary = TextMuted,
        chipContainer = BentoSurface,
        chipContent = BentoTealDeep,
        divider = BentoBorder,
        progress = BentoTeal,
        progressTrack = BentoSurface
    )
    "CLOSED_SAFE", "CLOSED_SOS", "EXPIRED" -> PlanPalette(
        container = BentoSurfaceMuted,
        title = BentoInk,
        secondary = TextMuted,
        pillContainer = BentoSlate,
        pillContent = BentoOnTile,
        inset = BentoSurface,
        insetTitle = BentoInk,
        insetSecondary = TextMuted,
        chipContainer = BentoSurface,
        chipContent = BentoSlate,
        divider = BentoBorder,
        progress = BentoSlate,
        progressTrack = BentoSurface
    )
    else -> PlanPalette(
        container = BentoMustardSoft,
        title = BentoMustardInk,
        secondary = BentoMustardInk.copy(alpha = 0.8f),
        pillContainer = BentoSurface,
        pillContent = BentoMustardInk,
        inset = BentoSurface,
        insetTitle = BentoInk,
        insetSecondary = TextMuted,
        chipContainer = BentoSurface,
        chipContent = BentoMustardInk,
        divider = BentoBorder,
        progress = BentoMustard,
        progressTrack = BentoSurface
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlanCard(
    envelope: EnvelopeEntity,
    detail: PlanCardDetail,
    nowMillis: Long,
    onClick: () -> Unit
) {
    val palette = paletteFor(envelope.status)
    // Escalating is a live plan past its check-in: it needs the
    // overdue line most of all. ACTIVE is the legacy live status.
    val isLive = envelope.status == "LIVE" ||
        envelope.status == "ACTIVE" || envelope.status == "ESCALATING"
    val isPast = envelope.status == "CLOSED_SAFE" ||
        envelope.status == "CLOSED_SOS" || envelope.status == "EXPIRED"

    BentoColumnCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        containerColor = palette.container,
        contentColor = palette.title
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BentoPill(
                text = statusLabel(envelope.status),
                containerColor = palette.pillContainer,
                contentColor = palette.pillContent
            )
            if (envelope.isPractice) {
                Spacer(modifier = Modifier.width(8.dp))
                PracticePill()
            }
            Spacer(modifier = Modifier.weight(1f))
            MetaChip(
                text = stringResource(R.string.common_version, envelope.version),
                icon = null,
                containerColor = palette.chipContainer,
                contentColor = palette.chipContent
            )
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = palette.secondary,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            engagementLabel(envelope.type),
            color = palette.title,
            fontSize = 20.sp,
            lineHeight = 25.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Filled.LocationOn,
                contentDescription = null,
                tint = palette.secondary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                envelope.areaLabel,
                color = palette.title,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MetaChip(
                text = tierLabel(envelope.tier),
                icon = Icons.Filled.Shield,
                containerColor = palette.chipContainer,
                contentColor = palette.chipContent
            )
            MetaChip(
                text = venueLabel(envelope.venueCategory),
                icon = Icons.Filled.Place,
                containerColor = palette.chipContainer,
                contentColor = palette.chipContent
            )
            if (detail.checkInCount > 0 || isLive || isPast) {
                MetaChip(
                    text = stringResource(
                        R.string.plans14_checkins_count,
                        detail.checkInCount
                    ),
                    icon = Icons.Filled.CheckCircle,
                    containerColor = palette.chipContainer,
                    contentColor = palette.chipContent
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        ScheduleBlock(
            envelope = envelope,
            detail = detail,
            palette = palette,
            nowMillis = nowMillis,
            isLive = isLive
        )
        BuddyBlock(envelope = envelope, detail = detail, palette = palette)
    }
}

/** Small structural chip: optional icon plus one short fact. */
@Composable
private fun MetaChip(
    text: String,
    icon: ImageVector?,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = containerColor,
        contentColor = contentColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
            }
            Text(
                text = text,
                color = contentColor,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Inset schedule panel: start, expected end, rhythm, live countdown. */
@Composable
private fun ScheduleBlock(
    envelope: EnvelopeEntity,
    detail: PlanCardDetail,
    palette: PlanPalette,
    nowMillis: Long,
    isLive: Boolean
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = palette.inset,
        contentColor = palette.insetTitle
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    EyebrowLabel(
                        text = stringResource(R.string.plans14_starts),
                        color = palette.insetSecondary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        formatLocalTime(envelope.startEpochMillis),
                        color = palette.insetTitle,
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(40.dp)
                        .background(palette.divider)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    EyebrowLabel(
                        text = stringResource(R.string.plans14_ends),
                        color = palette.insetSecondary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        formatLocalTime(envelope.expectedEndEpochMillis),
                        color = palette.insetTitle,
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = palette.divider)
            Spacer(modifier = Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Timer,
                    contentDescription = null,
                    tint = palette.insetSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    stringResource(
                        R.string.plans14_interval_grace,
                        envelope.intervalMinutes,
                        envelope.graceMinutes
                    ),
                    color = palette.insetTitle,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
            }
            if (isLive) {
                val intervalMillis =
                    envelope.intervalMinutes.coerceAtLeast(1) * 60_000L
                val baseMillis = detail.lastCheckInEpochMillis
                    ?: envelope.startEpochMillis
                val dueMillis = baseMillis + intervalMillis
                val overdue = dueMillis <= nowMillis
                // Rounded up, like Home: 30 seconds left is "in 1 min",
                // and a passed due time reads overdue, never "in 0 min".
                val minutesLeft =
                    (((dueMillis - nowMillis).coerceAtLeast(0L) + 59_999L) / 60_000L)
                        .toInt()
                val fraction = if (nowMillis <= baseMillis) {
                    0f
                } else {
                    ((nowMillis - baseMillis).toFloat() / intervalMillis)
                        .coerceIn(0.03f, 1f)
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (overdue) {
                            Icons.Filled.WarningAmber
                        } else {
                            Icons.Filled.Notifications
                        },
                        contentDescription = null,
                        tint = palette.insetTitle,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        if (overdue) {
                            stringResource(
                                R.string.plans14_checkin_overdue,
                                formatLocalTime(dueMillis)
                            )
                        } else {
                            stringResource(
                                R.string.plans14_next_checkin,
                                formatLocalTime(dueMillis),
                                minutesLeft
                            )
                        },
                        color = palette.insetTitle,
                        fontSize = 14.sp,
                        lineHeight = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .background(palette.progressTrack, RoundedCornerShape(50))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .fillMaxHeight()
                            .background(palette.progress, RoundedCornerShape(50))
                    )
                }
            }
        }
    }
}

/**
 * Buddy state as a proper row: an unsent plan gets a mustard action
 * row, a sent plan shows who holds it and whether they accepted.
 * The whole card opens the detail, where the action itself lives.
 */
@Composable
private fun BuddyBlock(
    envelope: EnvelopeEntity,
    detail: PlanCardDetail,
    palette: PlanPalette
) {
    val isPast = envelope.status == "CLOSED_SAFE" ||
        envelope.status == "CLOSED_SOS" || envelope.status == "EXPIRED"
    if (envelope.isPractice) {
        // Labelled everywhere: practice buddy, not a real person,
        // with the recorded local state as the chip.
        Spacer(modifier = Modifier.height(12.dp))
        BuddyRow(
            palette = palette,
            buddyName = stringResource(R.string.practice_buddy_name),
            subtitle = stringResource(R.string.practice_disclosure),
            chipText = when (detail.sendState) {
                PlanSendState.ACCEPTED ->
                    stringResource(R.string.plans14_chip_accepted)
                PlanSendState.SENT_WAITING ->
                    stringResource(R.string.plans14_chip_waiting)
                else -> null
            },
            chipContainer = BentoMustardSoft,
            chipContent = BentoMustardInk
        )
        return
    }
    when (detail.sendState) {
        PlanSendState.NOT_SENT -> {
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = BentoMustard,
                contentColor = BentoMustardInk
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BentoIconChip(
                        icon = Icons.Filled.Share,
                        containerColor = BentoSurface,
                        contentColor = BentoMustardInk
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.plans14_not_sent_title),
                            color = BentoMustardInk,
                            fontSize = 15.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            detail.buddyName?.let { name ->
                                stringResource(R.string.plans14_not_sent_chosen, name)
                            } ?: stringResource(R.string.plans14_not_sent_open),
                            color = BentoMustardInk.copy(alpha = 0.85f),
                            fontSize = 13.sp,
                            lineHeight = 17.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Filled.ChevronRight,
                        contentDescription = null,
                        tint = BentoMustardInk,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
        PlanSendState.ACCEPTED,
        PlanSendState.SENT_WAITING,
        PlanSendState.DECLINED -> {
            Spacer(modifier = Modifier.height(12.dp))
            val chipText = when (detail.sendState) {
                PlanSendState.ACCEPTED ->
                    stringResource(R.string.plans14_chip_accepted)
                PlanSendState.DECLINED ->
                    stringResource(R.string.plans14_chip_declined)
                else -> stringResource(R.string.plans14_chip_waiting)
            }
            // A past plan is nobody's watch any more: the chip keeps
            // the recorded decision, the line under the name does not
            // claim present cover.
            val subtitle = if (isPast) {
                stringResource(R.string.plans14_buddy_on_plan)
            } else when (detail.sendState) {
                PlanSendState.ACCEPTED ->
                    stringResource(R.string.plans14_buddy_watching)
                PlanSendState.DECLINED ->
                    stringResource(R.string.plans14_buddy_declined_sub)
                else -> stringResource(R.string.plans14_buddy_waiting_sub)
            }
            val chipContainer = when (detail.sendState) {
                PlanSendState.ACCEPTED -> BentoTealSoft
                PlanSendState.DECLINED -> BentoBrickSoft
                else -> BentoMustardSoft
            }
            val chipContent = when (detail.sendState) {
                PlanSendState.ACCEPTED -> BentoTealDeep
                PlanSendState.DECLINED -> BentoBrick
                else -> BentoMustardInk
            }
            BuddyRow(
                palette = palette,
                buddyName = detail.buddyName,
                subtitle = subtitle,
                chipText = chipText,
                chipContainer = chipContainer,
                chipContent = chipContent
            )
        }
        PlanSendState.NONE -> {
            if (detail.buddyName != null) {
                Spacer(modifier = Modifier.height(12.dp))
                BuddyRow(
                    palette = palette,
                    buddyName = detail.buddyName,
                    subtitle = stringResource(R.string.plans14_buddy_on_plan),
                    chipText = null,
                    chipContainer = palette.chipContainer,
                    chipContent = palette.chipContent
                )
            } else if (!isPast) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = palette.inset,
                    contentColor = palette.insetTitle
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BentoIconChip(
                            icon = Icons.Filled.Group,
                            containerColor = palette.chipContainer,
                            contentColor = palette.chipContent
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.plans14_no_buddy_title),
                                color = palette.insetTitle,
                                fontSize = 15.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                stringResource(R.string.plans14_no_buddy_sub),
                                color = palette.insetSecondary,
                                fontSize = 13.sp,
                                lineHeight = 17.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.Filled.ChevronRight,
                            contentDescription = null,
                            tint = palette.insetSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

/** Avatar, buddy name, state line and acceptance chip on the inset. */
@Composable
private fun BuddyRow(
    palette: PlanPalette,
    buddyName: String?,
    subtitle: String,
    chipText: String?,
    chipContainer: Color,
    chipContent: Color
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = palette.inset,
        contentColor = palette.insetTitle
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (buddyName.isNullOrBlank()) {
                BentoIconChip(
                    icon = Icons.Filled.Group,
                    containerColor = palette.chipContainer,
                    contentColor = palette.chipContent
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(BentoMustard, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = initialsOf(buddyName),
                        color = BentoMustardInk,
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    buddyName?.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.plans14_buddy_fallback),
                    color = palette.insetTitle,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    subtitle,
                    color = palette.insetSecondary,
                    fontSize = 13.sp,
                    lineHeight = 17.sp
                )
            }
            if (chipText != null) {
                Spacer(modifier = Modifier.width(10.dp))
                BentoPill(
                    text = chipText,
                    containerColor = chipContainer,
                    contentColor = chipContent
                )
            }
        }
    }
}

/** First letters of the first two name words, for the avatar circle. */
private fun initialsOf(name: String): String =
    name.trim()
        .split(' ')
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercaseChar().toString() }

@Composable
private fun formatLocalTime(epochMillis: Long): String =
    formatAppDateTime(epochMillis, "d MMM, HH:mm")
