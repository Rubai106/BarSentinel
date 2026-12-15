package com.barsentinel.ui.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import com.barsentinel.R
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoIconChip
import com.barsentinel.ui.formatAppDateTime
import com.barsentinel.ui.home.HomeUiState
import com.barsentinel.ui.home.HomeViewModel
import com.barsentinel.ui.home.HomeViewModelFactory
import com.barsentinel.domain.sos.SosHomeRules
import com.barsentinel.ui.components.MessageRow
import com.barsentinel.ui.home.HomeBanner
import com.barsentinel.ui.home.HomeBannerRow
import com.barsentinel.ui.home.checkInWithSms
import com.barsentinel.ui.home.endWatchWithSms
import com.barsentinel.ui.home.formatRemaining
import com.barsentinel.ui.home.hasSmsPermission
import com.barsentinel.ui.home.sendSmsToCircle
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoMuted
import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealSoft
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Watch me: the check-in timer in two taps — pick how long, tap Start.
 * Starting stores one LIVE WATCH_ME envelope (see
 * [HomeViewModel.startWatch]), mirrors it for a buddy watching in the
 * app, and texts the circle the end time. While it runs this screen
 * shows the countdown, Check in now (extends the end by the chosen
 * interval) and I'm safe — end (texts the circle that all is well).
 */
@Composable
fun WatchMeScreen(
    onBack: () -> Unit,
    onOpenCircle: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as BarSentinelApp
    val viewModel: HomeViewModel = viewModel(
        factory = HomeViewModelFactory(app.container, context.applicationContext)
    )
    val state by viewModel.state.collectAsState()
    val contacts by viewModel.contacts.collectAsState()
    val ownPhone by viewModel.ownPhone.collectAsState()
    val validCount by viewModel.validRecipientCount.collectAsState()
    val liveEnvelope by viewModel.liveEnvelope.collectAsState()
    val escalatingEnvelope by viewModel.escalatingEnvelope.collectAsState()
    val justCheckedIn by viewModel.justCheckedIn.collectAsState()
    val checkInFailed by viewModel.checkInFailed.collectAsState()
    val scope = rememberCoroutineScope()

    var durationMinutes by remember { mutableIntStateOf(60) }
    var starting by remember { mutableStateOf(false) }
    var banner by remember { mutableStateOf<HomeBanner?>(null) }
    var busy by remember { mutableStateOf(false) }
    // Tick so minutes-left/overdue stay honest while the screen is open.
    var nowMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            nowMillis = System.currentTimeMillis()
        }
    }

    // Live timer and active SOS are independent facts: derive the
    // timer display from the live envelope itself, so an active SOS
    // never hides a running timer here either.
    val liveState = state as? HomeUiState.Live
    val live = liveEnvelope
    val minutesLeft = live?.let {
        liveState?.minutesLeft ?: SosHomeRules.minutesLeftCeil(
            nowMillis, it.expectedEndEpochMillis
        )
    } ?: 0
    val overdue = live?.let {
        liveState?.overdue ?: SosHomeRules.isOverdue(
            nowMillis, it.expectedEndEpochMillis
        )
    } ?: false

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
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.common_back),
                        tint = BentoInk
                    )
                }
                Column {
                    Text(
                        text = stringResource(R.string.watch_title),
                        color = BentoInk,
                        fontSize = 28.sp,
                        lineHeight = 32.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.watch_sub),
                color = BentoMuted,
                fontSize = 14.sp,
                lineHeight = 19.sp
            )
            Spacer(modifier = Modifier.height(18.dp))

            banner?.let { current ->
                HomeBannerRow(current)
                Spacer(modifier = Modifier.height(16.dp))
            }

            if (live != null) {
                // Running timer: countdown first, then the two actions.
                BentoColumnCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = BentoMustardSoft,
                    contentColor = BentoMustardInk
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BentoIconChip(
                            icon = Icons.Filled.Schedule,
                            containerColor = BentoSurface,
                            contentColor = BentoMustardInk
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(
                                    if (overdue) R.string.home_watch_overdue
                                    else R.string.watch_active_title
                                ),
                                fontSize = 16.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = stringResource(
                                    R.string.watch_ends_at,
                                    formatAppDateTime(
                                        live.expectedEndEpochMillis,
                                        "d MMM, HH:mm"
                                    )
                                ),
                                fontSize = 13.sp,
                                lineHeight = 17.sp,
                                color = BentoMustardInk.copy(alpha = 0.8f)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = BentoSurface,
                            contentColor = BentoMustardInk
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.watch_left,
                                    formatRemaining(minutesLeft)
                                ),
                                modifier = Modifier.padding(
                                    horizontal = 12.dp, vertical = 12.dp
                                ),
                                fontSize = 13.sp,
                                lineHeight = 17.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = formatRemaining(minutesLeft),
                        fontSize = 44.sp,
                        lineHeight = 48.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    if (justCheckedIn || checkInFailed) {
                        Spacer(modifier = Modifier.height(8.dp))
                        MessageRow(
                            icon = if (justCheckedIn) {
                                Icons.Filled.CheckCircle
                            } else {
                                Icons.Filled.WarningAmber
                            },
                            title = stringResource(
                                if (justCheckedIn) R.string.home_watch_checked_in
                                else R.string.home_check_in_failed
                            ),
                            containerColor = BentoSurface,
                            contentColor = if (justCheckedIn) {
                                BentoTeal
                            } else {
                                BentoBrick
                            }
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    BentoButton(
                        text = stringResource(
                            R.string.watch_check_in_now,
                            formatRemaining(live.intervalMinutes)
                        ),
                        onClick = {
                            if (busy) return@BentoButton
                            busy = true
                            checkInWithSms(
                                context, viewModel, contacts, ownPhone, scope
                            ) { result ->
                                busy = false
                                if (result != null) banner = result
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = BentoTeal
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    BentoButton(
                        text = stringResource(R.string.watch_end),
                        onClick = {
                            if (busy) return@BentoButton
                            busy = true
                            endWatchWithSms(
                                context, viewModel, contacts, ownPhone, scope
                            ) { result ->
                                busy = false
                                banner = result
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = BentoSurface,
                        contentColor = BentoTeal
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    MessageRow(
                        icon = Icons.Filled.Schedule,
                        title = stringResource(R.string.watch_deadline_note),
                        containerColor = BentoSurface,
                        contentColor = BentoMustardInk
                    )
                    if (!hasSmsPermission(context)) {
                        Spacer(modifier = Modifier.height(8.dp))
                        MessageRow(
                            icon = Icons.Filled.WarningAmber,
                            title = stringResource(R.string.watch_sms_off_note),
                            containerColor = BentoSurface,
                            contentColor = BentoBrick
                        )
                    }
                }
            } else if (escalatingEnvelope != null) {
                // An active SOS blocks starting Watch me — surface
                // ending it here instead of a start form that fails.
                BentoColumnCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = BentoBrickSoft,
                    contentColor = BentoBrick
                ) {
                    Text(
                        text = stringResource(R.string.home_sos_card_title),
                        fontSize = 16.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.home_sos_card_body),
                        fontSize = 13.sp,
                        lineHeight = 17.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    BentoButton(
                        text = stringResource(R.string.home_end_sos),
                        onClick = {
                            if (busy) return@BentoButton
                            busy = true
                            viewModel.endEscalatingSos { ended ->
                                busy = false
                                banner = if (ended) {
                                    HomeBanner(
                                        context.getString(
                                            R.string.home_end_sos_done
                                        ),
                                        isError = false
                                    )
                                } else {
                                    HomeBanner(
                                        context.getString(
                                            R.string.home_end_sos_failed
                                        ),
                                        isError = true
                                    )
                                }
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = BentoSurface,
                        contentColor = BentoBrick
                    )
                }
            } else {
                // Start form: duration chips + who + Start. Two taps.
                Text(
                    text = stringResource(R.string.watch_duration_label),
                    color = BentoInk,
                    fontSize = 15.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DurationChip(
                        label = stringResource(R.string.watch_30m),
                        selected = durationMinutes == 30,
                        modifier = Modifier.weight(1f),
                        onClick = { durationMinutes = 30 }
                    )
                    DurationChip(
                        label = stringResource(R.string.watch_1h),
                        selected = durationMinutes == 60,
                        modifier = Modifier.weight(1f),
                        onClick = { durationMinutes = 60 }
                    )
                    DurationChip(
                        label = stringResource(R.string.watch_2h),
                        selected = durationMinutes == 120,
                        modifier = Modifier.weight(1f),
                        onClick = { durationMinutes = 120 }
                    )
                    DurationChip(
                        label = stringResource(R.string.watch_4h),
                        selected = durationMinutes == 240,
                        modifier = Modifier.weight(1f),
                        onClick = { durationMinutes = 240 }
                    )
                }
                Spacer(modifier = Modifier.height(18.dp))

                BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BentoIconChip(icon = Icons.Filled.Group)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.watch_who_label),
                                fontSize = 15.sp,
                                lineHeight = 19.sp,
                                fontWeight = FontWeight.Bold,
                                color = BentoInk
                            )
                            Text(
                                text = if (contacts.isEmpty() ||
                                    (validCount ?: 0) == 0
                                ) {
                                    stringResource(R.string.watch_no_circle)
                                } else {
                                    contacts.joinToString(", ") { contact ->
                                        if (SosHomeRules.isValidRecipient(
                                                contact.phone, ownPhone
                                            )
                                        ) {
                                            contact.name
                                        } else {
                                            contact.name + " (" +
                                                context.getString(
                                                    R.string.home_circle_blocked_chip
                                                ) + ")"
                                        }
                                    }
                                },
                                fontSize = 13.sp,
                                lineHeight = 17.sp,
                                color = BentoMuted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if ((validCount ?: 0) > 0) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = BentoTealSoft,
                                contentColor = BentoTeal
                            ) {
                                Text(
                                    text = stringResource(
                                        R.string.watch_who_circle, validCount ?: 0
                                    ),
                                    modifier = Modifier.padding(
                                        horizontal = 12.dp, vertical = 6.dp
                                    ),
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(18.dp))

                if (contacts.isEmpty() || (validCount ?: 0) == 0) {
                    BentoButton(
                        text = stringResource(R.string.watch_add_circle),
                        onClick = onOpenCircle,
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = BentoTeal
                    )
                } else {
                    BentoButton(
                        text = stringResource(R.string.watch_start),
                        onClick = {
                            if (starting) return@BentoButton
                            starting = true
                            banner = null
                            viewModel.startWatch(durationMinutes) { endAt ->
                                if (endAt == null) {
                                    starting = false
                                    banner = HomeBanner(
                                        context.getString(
                                            R.string.watch_start_failed
                                        ),
                                        isError = true
                                    )
                                } else if (hasSmsPermission(context)) {
                                    // SMS carries the stored end time,
                                    // not a click-time estimate.
                                    val endLabel = java.text.SimpleDateFormat(
                                        "HH:mm", java.util.Locale.getDefault()
                                    ).format(java.util.Date(endAt))
                                    val smsBody = context.getString(
                                        R.string.watch_sms_body, endLabel
                                    )
                                    scope.launch {
                                        val (sent, total) = sendSmsToCircle(
                                            context, contacts, smsBody,
                                            ownPhone
                                        )
                                        starting = false
                                        banner = if (sent > 0) {
                                            HomeBanner(
                                                context.getString(
                                                    R.string.watch_started_sms,
                                                    sent, total
                                                ),
                                                isError = sent < total
                                            )
                                        } else {
                                            HomeBanner(
                                                context.getString(
                                                    R.string.watch_started_no_sms
                                                ),
                                                isError = true
                                            )
                                        }
                                    }
                                } else {
                                    starting = false
                                    banner = HomeBanner(
                                        context.getString(
                                            R.string.watch_started_no_sms
                                        ),
                                        isError = true
                                    )
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !starting,
                        containerColor = BentoTeal
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    if (starting) {
                        CircularProgressIndicator(
                            color = BentoTeal,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                    MessageRow(
                        icon = Icons.Filled.Schedule,
                        title = stringResource(R.string.watch_start_note),
                        body = stringResource(R.string.watch_deadline_note),
                        containerColor = BentoTealSoft,
                        contentColor = BentoTeal
                    )
                    if (!hasSmsPermission(context)) {
                        Spacer(modifier = Modifier.height(10.dp))
                        MessageRow(
                            icon = Icons.Filled.WarningAmber,
                            title = stringResource(R.string.watch_sms_off_note)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DurationChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics {
                role = Role.RadioButton
                this.selected = selected
            },
        shape = RoundedCornerShape(50),
        color = if (selected) BentoInk else BentoSurface,
        contentColor = if (selected) BentoOnTile else BentoInk,
        onClick = onClick
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = androidx.compose.ui.Alignment.Center
        ) {
            Text(
                text = label,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
