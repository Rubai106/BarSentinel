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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.barsentinel.ui.home.formatRemaining
import com.barsentinel.ui.home.hasSmsPermission
import com.barsentinel.ui.home.sendSmsToCircle
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoMuted
import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealSoft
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
    val viewModel: HomeViewModel = viewModel(factory = HomeViewModelFactory(app.container))
    val state by viewModel.state.collectAsState()
    val contacts by viewModel.contacts.collectAsState()
    val justCheckedIn by viewModel.justCheckedIn.collectAsState()
    val checkInFailed by viewModel.checkInFailed.collectAsState()
    val scope = rememberCoroutineScope()

    var durationMinutes by remember { mutableIntStateOf(60) }
    var starting by remember { mutableStateOf(false) }
    var banner by remember { mutableStateOf<String?>(null) }
    var bannerIsError by remember { mutableStateOf(false) }

    val live = state as? HomeUiState.Live
    val safeText = stringResource(R.string.broadcast_safe)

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
                        contentDescription = null,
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

            banner?.let { message ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = if (bannerIsError) BentoMustardSoft else BentoTealSoft,
                    contentColor = if (bannerIsError) BentoMustardInk else BentoTeal
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!bannerIsError) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(
                            text = message,
                            fontSize = 14.sp,
                            lineHeight = 18.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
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
                                text = stringResource(R.string.watch_active_title),
                                fontSize = 16.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = stringResource(
                                    R.string.watch_ends_at,
                                    formatAppDateTime(
                                        live.envelope.expectedEndEpochMillis,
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
                                    formatRemaining(live.minutesLeft)
                                ),
                                modifier = Modifier.padding(
                                    horizontal = 12.dp, vertical = 6.dp
                                ),
                                fontSize = 13.sp,
                                lineHeight = 17.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = formatRemaining(live.minutesLeft),
                        fontSize = 44.sp,
                        lineHeight = 48.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    if (justCheckedIn || checkInFailed) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(
                                if (justCheckedIn) R.string.home_watch_checked_in
                                else R.string.home_check_in_failed
                            ),
                            fontSize = 13.sp,
                            lineHeight = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (justCheckedIn) BentoTeal else BentoBrick
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    BentoButton(
                        text = stringResource(
                            R.string.watch_check_in_now,
                            formatRemaining(live.envelope.intervalMinutes)
                        ),
                        onClick = { viewModel.checkIn() },
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = BentoTeal
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    BentoButton(
                        text = stringResource(R.string.watch_end),
                        onClick = {
                            viewModel.endWatch { ended ->
                                if (ended && contacts.isNotEmpty() &&
                                    hasSmsPermission(context)
                                ) {
                                    scope.launch {
                                        sendSmsToCircle(context, contacts, safeText)
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = BentoSurface,
                        contentColor = BentoTeal
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.watch_end_note),
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = BentoMustardInk.copy(alpha = 0.8f)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.watch_extend_note),
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = BentoMustardInk.copy(alpha = 0.8f)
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
                                text = if (contacts.isEmpty()) {
                                    stringResource(R.string.watch_no_circle)
                                } else {
                                    contacts.joinToString(", ") { it.name }
                                },
                                fontSize = 13.sp,
                                lineHeight = 17.sp,
                                color = BentoMuted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (contacts.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = BentoTealSoft,
                                contentColor = BentoTeal
                            ) {
                                Text(
                                    text = stringResource(
                                        R.string.watch_who_circle, contacts.size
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

                if (contacts.isEmpty()) {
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
                            val endAt = System.currentTimeMillis() +
                                durationMinutes * 60_000L
                            // Plain formatter here: formatAppDateTime is
                            // composable-only and this runs in a click.
                            val endLabel = java.text.SimpleDateFormat(
                                "HH:mm", java.util.Locale.getDefault()
                            ).format(java.util.Date(endAt))
                            val smsBody = context.getString(
                                R.string.watch_sms_body, endLabel
                            )
                            viewModel.startWatch(durationMinutes) { started ->
                                if (!started) {
                                    starting = false
                                    bannerIsError = true
                                    banner = context.getString(
                                        R.string.watch_start_failed
                                    )
                                } else if (hasSmsPermission(context)) {
                                    scope.launch {
                                        val (sent, total) = sendSmsToCircle(
                                            context, contacts, smsBody
                                        )
                                        starting = false
                                        bannerIsError = sent == 0
                                        banner = if (sent > 0) {
                                            context.getString(
                                                R.string.watch_started_sms,
                                                sent, total
                                            )
                                        } else {
                                            context.getString(
                                                R.string.watch_started_no_sms
                                            )
                                        }
                                    }
                                } else {
                                    starting = false
                                    bannerIsError = true
                                    banner = context.getString(
                                        R.string.watch_started_no_sms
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
                    Text(
                        text = stringResource(R.string.watch_start_note),
                        color = BentoMuted,
                        fontSize = 13.sp,
                        lineHeight = 17.sp
                    )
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
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = if (selected) BentoInk else BentoSurface,
        contentColor = if (selected) BentoOnTile else BentoInk,
        onClick = onClick
    ) {
        Text(
            text = label,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 12.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            fontSize = 14.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
