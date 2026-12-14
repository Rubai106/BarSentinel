package com.barsentinel.ui.home

import android.content.Intent
import android.net.Uri
import com.barsentinel.R
import com.barsentinel.ui.engagementLabel
import com.barsentinel.ui.eventTypeLabel
import com.barsentinel.ui.formatAppDateTime
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Emergency
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Message
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties
import com.barsentinel.ui.components.EyebrowLabel
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import com.barsentinel.data.local.EnvelopeEntity
import com.barsentinel.data.local.TimelineEventEntity
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.BentoCard
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoIconChip
import com.barsentinel.ui.components.BentoPill
import com.barsentinel.ui.components.PracticePill
import com.barsentinel.ui.components.ProfileAvatar
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustard
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoOnTileMuted
import com.barsentinel.ui.theme.BentoSos
import com.barsentinel.ui.theme.BentoSosDeep
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoSurfaceMuted
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealSoft
import com.barsentinel.ui.theme.TextFaint
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary
import java.time.LocalTime

/**
 * Home dashboard (Direction A): greeting, status hero for every state
 * (escalating included), buddy card, six quick actions, recent activity
 * from the real timeline. Everything shown is real Room state. SOS
 * has its own state-aware card under the hero in every state — an
 * ink tile with a red action while a plan is live, calm and
 * explained (not faked) while it is not — so it is never hidden
 * inside the plan.
 */
@Composable
fun HomeScreen(
    onStartEnvelope: () -> Unit,
    onStartPractice: () -> Unit = {},
    onOpenEnvelope: (String) -> Unit,
    onOpenBuddyTab: () -> Unit,
    onOpenYouTab: () -> Unit,
    onOpenDirectory: () -> Unit,
    onOpenNearby: () -> Unit,
    onOpenIncidents: () -> Unit,
    onOpenVenues: () -> Unit,
    onOpenSosHistory: () -> Unit,
    onOpenTimeline: (String) -> Unit,
    onOpenSos: (String) -> Unit,
    onOpenPlans: () -> Unit
) {
    val app = LocalContext.current.applicationContext as BarSentinelApp
    val viewModel: HomeViewModel = viewModel(factory = HomeViewModelFactory(app.container))
    val state by viewModel.state.collectAsState()
    val advocateName by viewModel.advocateName.collectAsState()
    val photoPath by viewModel.photoPath.collectAsState()
    val recentEvents by viewModel.recentEvents.collectAsState()
    val practiceEnvelopeIds by viewModel.practiceEnvelopeIds.collectAsState()
    val latestEnvelopeId by viewModel.latestEnvelopeId.collectAsState()
    val justCheckedIn by viewModel.justCheckedIn.collectAsState()
    val checkInFailed by viewModel.checkInFailed.collectAsState()
    var showTimelineNoPlan by remember { mutableStateOf(false) }

    // Tab ViewModels are kept, so re-read the greeting and the buddy
    // acceptance every time Home comes back to the front.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.onResume()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground)
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = 560.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(top = 14.dp, bottom = 24.dp)
        ) {
            // Greeting + avatar (the avatar is the door to You).
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = greetingLabel(),
                        color = TextMuted,
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = advocateName.ifBlank {
                            stringResource(R.string.home_greeting_fallback)
                        },
                        color = BentoInk,
                        fontSize = 26.sp,
                        lineHeight = 32.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color.Transparent,
                    onClick = onOpenYouTab
                ) {
                    ProfileAvatar(name = advocateName, photoPath = photoPath, size = 48.dp)
                }
            }
            Spacer(modifier = Modifier.height(16.dp))

            when (val current = state) {
                HomeUiState.Loading -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = BentoTeal)
                }
                is HomeUiState.NoEnvelope -> {
                    NoEnvelopeHero(
                        draftCount = current.draftCount,
                        hasPracticeDraft = current.hasPracticeDraft,
                        onStartEnvelope = onStartEnvelope,
                        onOpenDraft = {
                            val draftId = current.draftId
                            if (draftId != null) onOpenEnvelope(draftId)
                            else onOpenPlans()
                        }
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    SosNotArmedCard(
                        hint = stringResource(R.string.home_sos_not_armed_hint),
                        // The one practice door: no plan live or
                        // proposed, so a rehearsal can start here.
                        // Hidden while a practice draft already
                        // exists — that draft is the rehearsal.
                        onPracticeRun = if (current.hasPracticeDraft) {
                            null
                        } else {
                            onStartPractice
                        }
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    BuddySetupCard(onOpenBuddyTab = onOpenBuddyTab)
                }
                is HomeUiState.Proposed -> {
                    ProposedHero(
                        current = current,
                        onOpenEnvelope = { onOpenEnvelope(current.envelope.id) }
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    SosNotArmedCard(
                        hint = when {
                            current.envelope.isPractice &&
                                current.acceptance == "ACCEPTED" ->
                                stringResource(
                                    R.string.home_sos_practice_accepted_hint
                                )
                            current.envelope.isPractice ->
                                stringResource(
                                    R.string.home_sos_practice_proposed_hint
                                )
                            current.acceptance == "ACCEPTED" ->
                                stringResource(
                                    R.string.home_sos_proposed_accepted_hint
                                )
                            current.acceptance == "DECLINED" ->
                                stringResource(
                                    R.string.home_sos_proposed_declined_hint
                                )
                            current.proposalPending ->
                                stringResource(
                                    R.string.home_sos_proposed_waiting_hint
                                )
                            else ->
                                stringResource(R.string.home_sos_proposed_hint)
                        },
                        isPractice = current.envelope.isPractice
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    if (current.envelope.isPractice) {
                        PracticeBuddyCard(
                            accepted = current.acceptance == "ACCEPTED"
                        )
                    } else if (current.buddyName.isNullOrBlank()) {
                        // Proposed but never sent: a state row — the
                        // hero above is the one door to the plan.
                        SendPlanToBuddyCard()
                    } else {
                        BuddyCard(
                            buddyName = current.buddyName,
                            buddyPhone = current.buddyPhone,
                            watching = current.acceptance == "ACCEPTED",
                            declined = current.acceptance == "DECLINED",
                            // Declined: the next step is on the plan
                            // (send to someone else), and the hero is
                            // already that door — a state row, not a
                            // second door to the Buddy tab.
                            onOpenBuddyTab = if (
                                current.acceptance == "DECLINED"
                            ) {
                                null
                            } else {
                                onOpenBuddyTab
                            }
                        )
                    }
                }
                is HomeUiState.Live -> {
                    LiveHero(
                        current = current,
                        justCheckedIn = justCheckedIn,
                        checkInFailed = checkInFailed,
                        onCheckIn = { viewModel.checkIn() },
                        onOpenEnvelope = { onOpenEnvelope(current.envelope.id) }
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    SosArmedCard(
                        onOpenSos = { onOpenSos(current.envelope.id) },
                        isPractice = current.envelope.isPractice
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    if (current.envelope.isPractice) {
                        PracticeBuddyCard(
                            accepted = current.acceptance == "ACCEPTED"
                        )
                    } else if (current.buddyName.isNullOrBlank()) {
                        NobodyWatchingCard()
                    } else {
                        BuddyCard(
                            buddyName = current.buddyName,
                            buddyPhone = current.buddyPhone,
                            watching = current.acceptance == "ACCEPTED",
                            declined = current.acceptance == "DECLINED",
                            onOpenBuddyTab = if (
                                current.acceptance == "DECLINED"
                            ) {
                                null
                            } else {
                                onOpenBuddyTab
                            }
                        )
                    }
                }
                is HomeUiState.Escalating -> {
                    EscalatingHero(
                        current = current,
                        onOpenEnvelope = { onOpenEnvelope(current.envelope.id) },
                        onOpenSos = { onOpenSos(current.envelope.id) }
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    if (current.envelope.isPractice) {
                        PracticeBuddyCard(
                            accepted = current.acceptance == "ACCEPTED"
                        )
                    } else if (current.buddyName.isNullOrBlank()) {
                        NobodyWatchingCard()
                    } else {
                        BuddyCard(
                            buddyName = current.buddyName,
                            buddyPhone = current.buddyPhone,
                            watching = current.acceptance == "ACCEPTED",
                            declined = current.acceptance == "DECLINED",
                            onOpenBuddyTab = onOpenBuddyTab
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            QuickActions(
                onOpenDirectory = onOpenDirectory,
                onOpenNearby = onOpenNearby,
                onOpenIncidents = onOpenIncidents,
                onOpenVenues = onOpenVenues,
                onOpenSosHistory = onOpenSosHistory,
                onOpenTimeline = {
                    val id = latestEnvelopeId
                    // No plan yet: say so instead of silently landing
                    // on the Plans tab.
                    if (id != null) onOpenTimeline(id) else showTimelineNoPlan = true
                }
            )

            if (recentEvents.isNotEmpty()) {
                Spacer(modifier = Modifier.height(20.dp))
                RecentActivity(
                    events = recentEvents,
                    practiceEnvelopeIds = practiceEnvelopeIds,
                    onOpenTimeline = onOpenTimeline
                )
            }
        }
    }

    if (showTimelineNoPlan) {
        AlertDialog(
            modifier = Modifier.safeDrawingPadding().imePadding(),
            properties = DialogProperties(decorFitsSystemWindows = false),
            onDismissRequest = { showTimelineNoPlan = false },
            containerColor = BentoSurface,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(stringResource(R.string.home_quick_timeline), color = TextPrimary)
            },
            text = {
                Text(
                    stringResource(R.string.home_timeline_no_plan),
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = { showTimelineNoPlan = false }) {
                    Text(stringResource(R.string.common_dismiss), color = BentoTeal, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun greetingLabel(): String = when (LocalTime.now().hour) {
    in 5..11 -> stringResource(R.string.home_greeting_morning)
    in 12..16 -> stringResource(R.string.home_greeting_afternoon)
    else -> stringResource(R.string.home_greeting_evening)
}

@Composable
private fun NoEnvelopeHero(
    draftCount: Int,
    hasPracticeDraft: Boolean = false,
    onStartEnvelope: () -> Unit,
    onOpenDraft: () -> Unit
) {
    BentoColumnCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = BentoTeal,
        contentColor = BentoOnTile
    ) {
        BentoPill(
            text = stringResource(R.string.home_no_live),
            containerColor = BentoMustard,
            contentColor = BentoMustardInk
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.home_no_live_hint),
            color = BentoOnTile,
            fontSize = 28.sp,
            lineHeight = 34.sp,
            fontWeight = FontWeight.ExtraBold
        )
        if (draftCount > 0) {
            Spacer(modifier = Modifier.height(12.dp))
            BentoPill(
                text = if (draftCount == 1) {
                    stringResource(R.string.home_draft_one)
                } else {
                    stringResource(R.string.home_drafts_many, draftCount)
                },
                containerColor = BentoMustardSoft,
                contentColor = BentoMustardInk,
                showDot = false
            )
        }
        if (hasPracticeDraft) {
            Spacer(modifier = Modifier.height(8.dp))
            BentoPill(
                text = stringResource(R.string.home_practice_draft_saved),
                containerColor = BentoMustardSoft,
                contentColor = BentoMustardInk,
                showDot = false
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        if (draftCount > 0) {
            // An unsent draft is the next step, not a new plan.
            BentoButton(
                text = if (draftCount == 1) {
                    stringResource(R.string.home_open_draft_plan)
                } else {
                    stringResource(R.string.home_open_draft_plans)
                },
                onClick = onOpenDraft,
                containerColor = BentoSurface,
                contentColor = BentoTeal
            )
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(
                onClick = onStartEnvelope,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp),
                shape = RoundedCornerShape(50)
            ) {
                Text(
                    text = stringResource(R.string.home_start_envelope),
                    color = BentoOnTile,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        } else {
            BentoButton(
                text = stringResource(R.string.home_start_envelope),
                onClick = onStartEnvelope,
                containerColor = BentoSurface,
                contentColor = BentoTeal
            )
        }
    }
}

/** Proposed plan with no buddy yet: state row; the hero opens the plan. */
@Composable
private fun SendPlanToBuddyCard() {
    BentoCard(modifier = Modifier.fillMaxWidth()) {
        BentoIconChip(
            icon = Icons.Filled.Group,
            containerColor = BentoMustardSoft,
            contentColor = BentoMustardInk
        )
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = stringResource(R.string.home_send_plan_to_buddy),
            color = TextPrimary,
            fontSize = 15.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
        )
    }
}

/** Live/escalating with no buddy: say plainly that nobody is watching. */
@Composable
private fun NobodyWatchingCard() {
    BentoCard(modifier = Modifier.fillMaxWidth()) {
        BentoIconChip(
            icon = Icons.Filled.Warning,
            containerColor = BentoMustardSoft,
            contentColor = BentoMustardInk
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.home_buddy_nobody_watching),
                color = TextPrimary,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = stringResource(R.string.home_buddy_nobody_watching_hint),
                color = TextMuted,
                fontSize = 13.sp,
                lineHeight = 17.sp
            )
        }
    }
}

@Composable
private fun ProposedHero(current: HomeUiState.Proposed, onOpenEnvelope: () -> Unit) {
    val envelope = current.envelope
    BentoColumnCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = BentoTeal,
        contentColor = BentoOnTile
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BentoPill(
                text = stringResource(R.string.status_proposed),
                containerColor = BentoMustardSoft,
                contentColor = BentoMustardInk
            )
            if (envelope.isPractice) {
                Spacer(modifier = Modifier.width(8.dp))
                PracticePill()
            }
        }
        if (envelope.isPractice) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.practice_disclosure),
                color = BentoOnTile,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "${engagementLabel(envelope.type)} · ${envelope.areaLabel}",
            color = BentoOnTile,
            fontSize = 26.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = formatSchedule(envelope),
            color = BentoOnTileMuted,
            fontSize = 14.sp, lineHeight = 20.sp
        )
        Spacer(modifier = Modifier.height(16.dp))
        BentoButton(
            text = stringResource(R.string.home_open_envelope),
            onClick = onOpenEnvelope,
            containerColor = BentoSurface,
            contentColor = BentoTeal
        )
    }
}

@Composable
private fun LiveHero(
    current: HomeUiState.Live,
    justCheckedIn: Boolean,
    checkInFailed: Boolean,
    onCheckIn: () -> Unit,
    onOpenEnvelope: () -> Unit
) {
    val envelope = current.envelope
    BentoColumnCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = BentoTeal,
        contentColor = BentoOnTile
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BentoPill(
                text = stringResource(R.string.home_live_plan),
                containerColor = BentoMustard,
                contentColor = BentoMustardInk
            )
            if (envelope.isPractice) {
                Spacer(modifier = Modifier.width(8.dp))
                PracticePill()
            }
        }
        if (envelope.isPractice) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.practice_disclosure),
                color = BentoOnTile,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "${engagementLabel(envelope.type)} · ${envelope.areaLabel}",
            color = BentoOnTile,
            fontSize = 26.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (current.nextCheckInOverdue) {
                stringResource(
                    R.string.home_checkin_overdue,
                    formatAppDateTime(envelope.expectedEndEpochMillis, "h:mm a")
                )
            } else {
                stringResource(
                    R.string.home_next_checkin,
                    current.nextCheckInMinutes,
                    formatAppDateTime(envelope.expectedEndEpochMillis, "h:mm a")
                )
            },
            color = BentoOnTileMuted,
            fontSize = 14.sp, lineHeight = 20.sp
        )
        Spacer(modifier = Modifier.height(12.dp))
        CheckInDots(total = current.checkInTotal, current = current.checkInCurrent)
        Spacer(modifier = Modifier.height(16.dp))
        BentoButton(
            text = if (justCheckedIn) {
                stringResource(R.string.home_checked_in)
            } else {
                stringResource(R.string.home_check_in_now)
            },
            onClick = onCheckIn,
            containerColor = BentoSurface,
            contentColor = BentoTeal
        )
        if (checkInFailed) {
            Spacer(modifier = Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                BentoIconChip(
                    icon = Icons.Filled.Warning,
                    containerColor = BentoMustardSoft,
                    contentColor = BentoMustardInk
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.home_checkin_failed),
                    color = BentoOnTile,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        // Ghost: check-in is the hero's one filled action; opening
        // the plan is the quiet second door.
        TextButton(
            onClick = onOpenEnvelope,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
            shape = RoundedCornerShape(50)
        ) {
            Text(
                text = stringResource(R.string.home_open_envelope),
                color = BentoOnTile,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/**
 * SOS card, one design in every state so Home reads as one system:
 * icon chip + title/subtitle header, then a single full-width
 * [BentoButton] in the same pill shape as the hero's actions.
 *
 * Armed: an ink tile under the teal hero — distinct at a glance
 * without a second saturated block competing with the hero. Red is
 * concentrated where it means something: the chip and the button.
 * The button opens the real SOS flow; nothing sends from here.
 */
@Composable
private fun SosArmedCard(onOpenSos: () -> Unit, isPractice: Boolean = false) {
    BentoColumnCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = BentoInk,
        contentColor = BentoOnTile
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BentoIconChip(
                icon = Icons.Filled.Emergency,
                containerColor = BentoSos,
                contentColor = BentoOnTile
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.home_sos_ready_title),
                    color = BentoOnTile,
                    fontSize = 17.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (isPractice) {
                        stringResource(R.string.home_sos_practice_ready_hint)
                    } else {
                        stringResource(R.string.home_sos_ready_hint)
                    },
                    color = BentoOnTileMuted,
                    fontSize = 13.sp,
                    lineHeight = 17.sp
                )
            }
            if (isPractice) {
                Spacer(modifier = Modifier.width(10.dp))
                PracticePill()
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        BentoButton(
            text = stringResource(R.string.envelope_detail_sos),
            onClick = onOpenSos,
            containerColor = BentoSos,
            contentColor = BentoOnTile
        )
    }
}

/**
 * SOS while no plan is live: calm white card, muted chip — nothing
 * is armed, so nothing here is red. What SOS will do is a row of
 * summary chips, not a five-row list taller than the hero. There
 * is deliberately no "start/open plan" button: the hero directly
 * above already carries that action. The card's only action, in
 * the no-plan state, is the practice run.
 */
@Composable
private fun SosNotArmedCard(
    hint: String,
    isPractice: Boolean = false,
    onPracticeRun: (() -> Unit)? = null
) {
    BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BentoIconChip(
                icon = Icons.Filled.Emergency,
                containerColor = BentoSurfaceMuted,
                contentColor = TextMuted
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.home_sos_not_armed_title),
                    color = TextPrimary,
                    fontSize = 17.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = hint,
                    color = TextMuted,
                    fontSize = 13.sp,
                    lineHeight = 17.sp
                )
            }
            if (isPractice) {
                Spacer(modifier = Modifier.width(10.dp))
                PracticePill()
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        EyebrowLabel(stringResource(R.string.home_sos_what_title))
        Spacer(modifier = Modifier.height(8.dp))
        SosWhatChips(isPractice = isPractice)
        if (onPracticeRun != null) {
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.practice_run_hint),
                color = TextMuted,
                fontSize = 13.sp,
                lineHeight = 17.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            BentoButton(
                text = stringResource(R.string.practice_run),
                onClick = onPracticeRun,
                containerColor = BentoMustard,
                contentColor = BentoMustardInk
            )
        }
    }
}

/** The practice buddy on Home: labelled, never a call/message door. */
@Composable
private fun PracticeBuddyCard(accepted: Boolean) {
    // State row, not a door: the hero above opens the same plan.
    BentoCard(modifier = Modifier.fillMaxWidth()) {
        BentoIconChip(
            icon = Icons.Filled.Group,
            containerColor = BentoMustardSoft,
            contentColor = BentoMustardInk
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.practice_buddy_name),
                color = TextPrimary,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (accepted) {
                    stringResource(R.string.practice_accepted)
                } else {
                    stringResource(R.string.practice_buddy_sub)
                },
                color = TextMuted,
                fontSize = 13.sp,
                lineHeight = 17.sp
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        PracticePill()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SosWhatChips(isPractice: Boolean) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SosWhatChip(
            icon = Icons.Filled.Lock,
            text = stringResource(R.string.home_sos_chip_confirm)
        )
        SosWhatChip(
            icon = Icons.Filled.Message,
            text = if (isPractice) {
                stringResource(R.string.home_sos_chip_sms_practice)
            } else {
                stringResource(R.string.home_sos_chip_sms)
            }
        )
        SosWhatChip(
            icon = Icons.Filled.Place,
            text = stringResource(R.string.home_sos_chip_location)
        )
        SosWhatChip(
            icon = Icons.Filled.Mic,
            text = stringResource(R.string.home_sos_chip_recording)
        )
        SosWhatChip(
            icon = Icons.Filled.Call,
            text = stringResource(R.string.home_sos_chip_999)
        )
    }
}

@Composable
private fun SosWhatChip(icon: ImageVector, text: String) {
    Surface(
        shape = RoundedCornerShape(50),
        color = BentoSurfaceMuted
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = TextMuted,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = text,
                color = TextSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun EscalatingHero(
    current: HomeUiState.Escalating,
    onOpenEnvelope: () -> Unit,
    onOpenSos: () -> Unit
) {
    val envelope = current.envelope
    BentoColumnCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = BentoSos,
        contentColor = BentoOnTile
    ) {
        if (envelope.isPractice) {
            PracticePill()
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.practice_disclosure),
                color = BentoOnTile,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(12.dp))
        }
        Text(
            text = "${engagementLabel(envelope.type)} · ${envelope.areaLabel}",
            color = BentoOnTile,
            fontSize = 26.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (envelope.isPractice) {
                stringResource(R.string.home_escalating_practice_hint)
            } else {
                stringResource(R.string.home_escalating_hint)
            },
            color = BentoOnTileMuted,
            fontSize = 14.sp,
            lineHeight = 20.sp
        )
        Spacer(modifier = Modifier.height(16.dp))
        BentoButton(
            text = stringResource(R.string.home_open_sos),
            onClick = onOpenSos,
            containerColor = BentoSurface,
            contentColor = BentoSos
        )
        Spacer(modifier = Modifier.height(12.dp))
        BentoButton(
            text = stringResource(R.string.home_open_envelope),
            onClick = onOpenEnvelope,
            containerColor = BentoSosDeep,
            contentColor = BentoOnTile
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CheckInDots(total: Int, current: Int) {
    // Capped: a long plan at a short interval would render hundreds of
    // dots. Past the cap the dots show progress as a proportion.
    val shownTotal = total.coerceAtMost(MAX_CHECKIN_DOTS)
    val shownCurrent = if (total <= MAX_CHECKIN_DOTS) {
        current
    } else {
        (current.toLong() * shownTotal / total.coerceAtLeast(1)).toInt()
            .coerceIn(if (current > 0) 1 else 0, shownTotal)
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        repeat(shownTotal) { index ->
            val color = when {
                index < shownCurrent - 1 -> BentoOnTile
                index == shownCurrent - 1 -> BentoMustard
                else -> BentoOnTile.copy(alpha = 0.3f)
            }
            Box(
                modifier = Modifier
                    .size(width = 26.dp, height = 6.dp)
                    .background(color, RoundedCornerShape(50))
            )
        }
    }
}

/** The named buddy for the current plan, with call/message when a number exists. */
@Composable
private fun BuddyCard(
    buddyName: String?,
    buddyPhone: String?,
    watching: Boolean,
    declined: Boolean,
    onOpenBuddyTab: (() -> Unit)?
) {
    val context = LocalContext.current
    if (buddyName.isNullOrBlank()) {
        if (onOpenBuddyTab != null) BuddySetupCard(onOpenBuddyTab = onOpenBuddyTab)
        return
    }
    BentoCard(modifier = Modifier.fillMaxWidth(), onClick = onOpenBuddyTab) {
        ProfileAvatar(
            name = buddyName,
            size = 48.dp,
            containerColor = BentoTealSoft,
            contentColor = BentoTeal
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (watching) {
                    stringResource(R.string.home_buddy_watching, buddyName)
                } else {
                    buddyName
                },
                color = TextPrimary,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = when {
                    declined -> stringResource(R.string.home_buddy_declined)
                    watching -> stringResource(R.string.home_buddy_alerted)
                    else -> stringResource(R.string.home_buddy_not_accepted)
                },
                color = TextMuted,
                fontSize = 13.sp,
                lineHeight = 17.sp
            )
        }
        if (!buddyPhone.isNullOrBlank()) {
            BuddyIconButton(
                icon = Icons.Filled.Call,
                description = stringResource(R.string.home_buddy_call, buddyName),
                containerColor = BentoTealSoft,
                contentColor = BentoTeal,
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_DIAL, Uri.parse("tel:$buddyPhone"))
                        )
                    }
                }
            )
            Spacer(modifier = Modifier.width(8.dp))
            BuddyIconButton(
                icon = Icons.Filled.Message,
                description = stringResource(R.string.home_buddy_message, buddyName),
                containerColor = BentoMustardSoft,
                contentColor = BentoMustardInk,
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$buddyPhone"))
                        )
                    }
                }
            )
        }
    }
}

@Composable
private fun BuddyIconButton(
    icon: ImageVector,
    description: String,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        contentColor = contentColor,
        onClick = onClick,
        modifier = Modifier.size(48.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = description, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun BuddySetupCard(onOpenBuddyTab: () -> Unit) {
    BentoCard(modifier = Modifier.fillMaxWidth(), onClick = onOpenBuddyTab) {
        BentoIconChip(
            icon = Icons.Filled.Group,
            containerColor = BentoTealSoft,
            contentColor = BentoTeal
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.home_buddy_setup_title),
                color = TextPrimary,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = stringResource(R.string.home_buddy_setup_hint),
                color = TextMuted,
                fontSize = 13.sp,
                lineHeight = 17.sp
            )
        }
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = TextFaint)
    }
}

@Composable
private fun QuickActions(
    onOpenDirectory: () -> Unit,
    onOpenNearby: () -> Unit,
    onOpenIncidents: () -> Unit,
    onOpenVenues: () -> Unit,
    onOpenSosHistory: () -> Unit,
    onOpenTimeline: () -> Unit
) {
    val emergency = stringResource(R.string.home_quick_emergency)
    val nearby = stringResource(R.string.home_quick_nearby)
    val report = stringResource(R.string.home_quick_report)
    val venues = stringResource(R.string.home_quick_venues)
    val sosHistory = stringResource(R.string.home_quick_sos_history)
    val timeline = stringResource(R.string.home_quick_timeline)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            QuickAction(
                icon = Icons.Filled.Call, label = emergency,
                chipColor = BentoBrickSoft, chipContent = BentoBrick,
                onClick = onOpenDirectory, modifier = Modifier.weight(1f).fillMaxHeight()
            )
            QuickAction(
                icon = Icons.Filled.Group, label = nearby,
                chipColor = BentoTealSoft, chipContent = BentoTeal,
                onClick = onOpenNearby, modifier = Modifier.weight(1f).fillMaxHeight()
            )
            QuickAction(
                icon = Icons.Filled.ReportProblem, label = report,
                chipColor = BentoMustardSoft, chipContent = BentoMustardInk,
                onClick = onOpenIncidents, modifier = Modifier.weight(1f).fillMaxHeight()
            )
        }
        Row(
            modifier = Modifier.height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            QuickAction(
                icon = Icons.Filled.Place, label = venues,
                chipColor = BentoTealSoft, chipContent = BentoTeal,
                onClick = onOpenVenues, modifier = Modifier.weight(1f).fillMaxHeight()
            )
            QuickAction(
                icon = Icons.Filled.Warning, label = sosHistory,
                chipColor = BentoBrickSoft, chipContent = BentoBrick,
                onClick = onOpenSosHistory, modifier = Modifier.weight(1f).fillMaxHeight()
            )
            QuickAction(
                icon = Icons.Filled.History, label = timeline,
                chipColor = BentoMustardSoft, chipContent = BentoMustardInk,
                onClick = onOpenTimeline, modifier = Modifier.weight(1f).fillMaxHeight()
            )
        }
    }
}

@Composable
private fun QuickAction(
    icon: ImageVector,
    label: String,
    chipColor: Color,
    chipContent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Centred chip and label with 10dp side padding: at 360dp each tile
    // is ~97dp wide, so the standard 18dp card padding left only ~61dp
    // for text and the longest single-word label (Emergency) crowded
    // the edges / broke, while shorter siblings sat left with spare
    // room. 10dp leaves ~77dp, every label fits or wraps at a space,
    // and centring puts each word in the same place in its tile.
    // minLines reserves the same two-line label height in every tile,
    // so first baselines line up across the row at any font scale.
    BentoColumnCard(
        modifier = modifier.heightIn(min = 92.dp),
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 14.dp)
    ) {
        BentoIconChip(
            icon = icon,
            containerColor = chipColor,
            contentColor = chipContent,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = label,
            color = TextPrimary,
            fontSize = 13.sp,
            lineHeight = 17.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun RecentActivity(
    events: List<TimelineEventEntity>,
    practiceEnvelopeIds: Set<String> = emptySet(),
    onOpenTimeline: (String) -> Unit
) {
    EyebrowLabel(stringResource(R.string.home_recent_activity))
    Spacer(modifier = Modifier.height(8.dp))
    BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
        events.forEachIndexed { index, event ->
            val label = eventTypeLabel(event.type)
            val time = formatAppDateTime(event.timestampEpochMillis, "d MMM, h:mm a")
            Surface(
                color = Color.Transparent,
                onClick = { onOpenTimeline(event.envelopeId) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(
                                if (event.type == "SOS") BentoSos else BentoTeal,
                                CircleShape
                            )
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = label,
                        color = TextPrimary,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (event.envelopeId in practiceEnvelopeIds) {
                        Spacer(modifier = Modifier.width(8.dp))
                        PracticePill()
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(text = time, color = TextFaint, fontSize = 12.sp, lineHeight = 16.sp)
                }
            }
            if (index < events.lastIndex) {
                Spacer(modifier = Modifier.height(4.dp))
            }
        }
    }
}

@Composable
private fun formatSchedule(envelope: EnvelopeEntity): String =
    "${formatAppDateTime(envelope.startEpochMillis, "d MMM, h:mm a")} – " +
        formatAppDateTime(envelope.expectedEndEpochMillis, "d MMM, h:mm a")

private const val MAX_CHECKIN_DOTS = 24
