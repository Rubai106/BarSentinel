package com.barsentinel.ui.home
import com.barsentinel.ui.engagementLabel
import com.barsentinel.R
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import com.barsentinel.data.local.EnvelopeEntity
import com.barsentinel.ui.components.CountdownRing
import com.barsentinel.ui.components.GlassCard
import com.barsentinel.ui.components.GlassColumnCard
import com.barsentinel.ui.components.GoldButton
import com.barsentinel.ui.components.ShieldHero
import com.barsentinel.ui.theme.Gold
import com.barsentinel.ui.theme.GoldGlass
import com.barsentinel.ui.theme.Navy700
import com.barsentinel.ui.theme.Navy800
import com.barsentinel.ui.theme.Navy900
import com.barsentinel.ui.theme.Success
import com.barsentinel.ui.theme.TextFaint
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Home screen (spec §11), from real Room data only: one status, one clear
 * action. SOS lives on the live envelope's detail screen, not on Home, so
 * it always acts on a live plan.
 */
@Composable
fun HomeScreen(
    onStartEnvelope: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenVault: () -> Unit,
    onOpenEnvelopes: () -> Unit,
    onOpenEnvelope: (String) -> Unit,
    onSignOut: () -> Unit
) {
    val app = LocalContext.current.applicationContext as BarSentinelApp
    val viewModel: HomeViewModel = viewModel(factory = HomeViewModelFactory(app.container))
    val state by viewModel.state.collectAsState()
    val vaultCount by viewModel.vaultCount.collectAsState()
    val envelopeCount by viewModel.envelopeCount.collectAsState()
    val fontScale = LocalDensity.current.fontScale

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Navy700, Navy800, Navy900)))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(top = 14.dp, bottom = 24.dp)
        ) {
            Header()

            when (val current = state) {
                HomeUiState.Loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 64.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = Gold)
                    }
                }
                is HomeUiState.NoEnvelope -> NoEnvelopeContent(
                    draftCount = current.draftCount,
                    onStartEnvelope = onStartEnvelope,
                    onOpenEnvelopes = onOpenEnvelopes
                )
                is HomeUiState.Proposed -> ProposedContent(
                    envelope = current.envelope,
                    buddyLabel = current.buddyLabel,
                    onOpenEnvelope = { onOpenEnvelope(current.envelope.id) }
                )
                is HomeUiState.Live -> LiveContent(
                    envelope = current.envelope,
                    minutesLeft = current.minutesLeft,
                    fractionLeft = current.fractionLeft,
                    checkInCurrent = current.checkInCurrent,
                    checkInTotal = current.checkInTotal,
                    buddyLabel = current.buddyLabel,
                    onOpenEnvelope = { onOpenEnvelope(current.envelope.id) }
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            // Side by side only when the text column fits: below ~500dp the
            // titles clip — "Envelopes" is wider than its ~55dp column at
            // 400dp — so the cards stack. Large text stacks at any width.
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                if (maxWidth < 500.dp || fontScale > 1.3f) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        InfoCard(
                            icon = Icons.Filled.Lock,
                            title = stringResource(R.string.home_vault_title),
                            subtitle = stringResource(R.string.home_vault_items, vaultCount),
                            onClick = onOpenVault,
                            modifier = Modifier.fillMaxWidth()
                        )
                        InfoCard(
                            icon = Icons.Filled.History,
                            title = stringResource(R.string.home_envelopes_title),
                            subtitle = stringResource(R.string.home_envelopes_saved, envelopeCount),
                            onClick = onOpenEnvelopes,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        InfoCard(
                            icon = Icons.Filled.Lock,
                            title = stringResource(R.string.home_vault_title),
                            subtitle = stringResource(R.string.home_vault_items, vaultCount),
                            onClick = onOpenVault,
                            modifier = Modifier.weight(1f)
                        )
                        InfoCard(
                            icon = Icons.Filled.History,
                            title = stringResource(R.string.home_envelopes_title),
                            subtitle = stringResource(R.string.home_envelopes_saved, envelopeCount),
                            onClick = onOpenEnvelopes,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            HomeFooter(onOpenPrivacy = onOpenPrivacy, onSignOut = onSignOut)
        }
    }
}

@Composable
private fun Header() {
    Text(
        text = buildAnnotatedString {
            append("Bar")
            withStyle(SpanStyle(color = Gold)) { append("Sentinel") }
        },
        fontSize = 20.sp,
        fontWeight = FontWeight.ExtraBold,
        color = TextPrimary
    )
}

@Composable
private fun NoEnvelopeContent(
    draftCount: Int,
    onStartEnvelope: () -> Unit,
    onOpenEnvelopes: () -> Unit
) {
    Spacer(modifier = Modifier.height(16.dp))
    Text(stringResource(R.string.home_greeting), color = TextMuted, fontSize = 14.sp)
    Text(
        stringResource(R.string.home_advocate),
        color = TextPrimary,
        fontSize = 26.sp,
        fontWeight = FontWeight.ExtraBold
    )
    Spacer(modifier = Modifier.height(14.dp))
    GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
        ShieldHero(
            modifier = Modifier
                .size(148.dp)
                .align(Alignment.CenterHorizontally)
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.home_no_live),
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
            color = TextPrimary,
            fontSize = 30.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Text(
            text = stringResource(R.string.home_no_live_hint),
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
            color = TextSecondary,
            fontSize = 13.sp
        )
    }
    Spacer(modifier = Modifier.height(14.dp))
    GoldButton(text = stringResource(R.string.home_start_envelope), onClick = onStartEnvelope)
    if (draftCount > 0) {
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            TextButton(onClick = onOpenEnvelopes) {
                Text(
                    if (draftCount == 1) stringResource(R.string.home_draft_one) else stringResource(R.string.home_drafts_many, draftCount),
                    color = TextMuted,
                    fontSize = 14.sp
                )
            }
        }
    }
}

@Composable
private fun ProposedContent(
    envelope: EnvelopeEntity,
    buddyLabel: String?,
    onOpenEnvelope: () -> Unit
) {
    Spacer(modifier = Modifier.height(16.dp))
    GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.home_proposed),
            color = TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            "${engagementLabel(envelope.type)} · ${envelope.areaLabel}",
            color = TextSecondary,
            fontSize = 13.sp
        )
        Text(
            formatSchedule(envelope.startEpochMillis, envelope.expectedEndEpochMillis),
            color = TextSecondary,
            fontSize = 13.sp
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            stringResource(R.string.home_buddy, buddyLabel ?: stringResource(R.string.home_no_buddy)),
            color = TextMuted,
            fontSize = 13.sp
        )
        Text(
            stringResource(R.string.home_no_acceptance),
            color = TextMuted,
            fontSize = 13.sp
        )
    }
    Spacer(modifier = Modifier.height(14.dp))
    GoldButton(text = stringResource(R.string.home_open_envelope), onClick = onOpenEnvelope)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeFooter(onOpenPrivacy: () -> Unit, onSignOut: () -> Unit) {
    // FlowRow, not Row: at 200% font scale the two buttons are wider than
    // the screen and a Row clips them; here they wrap onto two centred lines.
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center
    ) {
        TextButton(onClick = onOpenPrivacy) {
            Text(stringResource(R.string.home_privacy), color = TextMuted, fontSize = 14.sp)
        }
        TextButton(onClick = onSignOut) {
            Text(stringResource(R.string.home_sign_out), color = TextMuted, fontSize = 14.sp)
        }
    }
}

@Composable
private fun LiveContent(
    envelope: EnvelopeEntity,
    minutesLeft: Int,
    fractionLeft: Float,
    checkInCurrent: Int,
    checkInTotal: Int,
    buddyLabel: String?,
    onOpenEnvelope: () -> Unit
) {
    val fontScale = LocalDensity.current.fontScale
    Spacer(modifier = Modifier.height(16.dp))
    if (fontScale > 1.3f) {
        // At 200% font scale the title alone ("Envelope" at 48sp) is wider
        // than the text column beside the ring, so it clips. Stack the ring
        // above the text and give the text the full card width.
        GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
            CountdownRing(
                minutesLeft = minutesLeft,
                fractionLeft = fractionLeft,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
            Spacer(modifier = Modifier.height(12.dp))
            LiveCardText(
                envelope = envelope,
                checkInCurrent = checkInCurrent,
                checkInTotal = checkInTotal,
                buddyLabel = buddyLabel,
                modifier = Modifier.fillMaxWidth()
            )
        }
    } else {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            CountdownRing(
                minutesLeft = minutesLeft,
                fractionLeft = fractionLeft
            )
            Spacer(modifier = Modifier.width(16.dp))
            LiveCardText(
                envelope = envelope,
                checkInCurrent = checkInCurrent,
                checkInTotal = checkInTotal,
                buddyLabel = buddyLabel,
                modifier = Modifier.weight(1f)
            )
        }
    }
    Spacer(modifier = Modifier.height(14.dp))
    GoldButton(text = stringResource(R.string.home_open_envelope), onClick = onOpenEnvelope)
}

@Composable
private fun LiveCardText(
    envelope: EnvelopeEntity,
    checkInCurrent: Int,
    checkInTotal: Int,
    buddyLabel: String?,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            stringResource(R.string.home_envelope_live),
            color = TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            "${engagementLabel(envelope.type)} · ${envelope.areaLabel}",
            color = TextSecondary,
            fontSize = 12.5.sp
        )
        Text(
            stringResource(R.string.home_checkin_progress, checkInCurrent, checkInTotal, envelope.intervalMinutes),
            color = TextSecondary,
            fontSize = 12.5.sp
        )
        Spacer(modifier = Modifier.height(10.dp))
        CheckInDots(
            total = checkInTotal,
            current = checkInCurrent
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            stringResource(R.string.home_buddy, buddyLabel ?: stringResource(R.string.home_no_buddy)),
            color = TextMuted,
            fontSize = 12.5.sp
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CheckInDots(total: Int, current: Int) {
    // FlowRow, not Row: the dot count is duration / interval and unbounded
    // (16 dots need 521dp); a Row spills past the card on every width.
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        repeat(total) { index ->
            val color = when {
                index < current - 1 -> Success
                index == current - 1 -> Gold
                else -> Color.White.copy(alpha = 0.16f)
            }
            Box(
                modifier = Modifier
                    .size(width = 26.dp, height = 6.dp)
                    .background(color, RoundedCornerShape(50))
            )
        }
    }
}

@Composable
private fun InfoCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(modifier = modifier, onClick = onClick) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .background(GoldGlass, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = Gold, modifier = Modifier.size(22.dp))
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = TextMuted, fontSize = 12.5.sp)
        }
        Icon(
            Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = TextFaint
        )
    }
}

private fun formatSchedule(startEpochMillis: Long, endEpochMillis: Long): String {
    val format = SimpleDateFormat("d MMM, h:mm a", Locale.getDefault())
    return "${format.format(Date(startEpochMillis))} – ${format.format(Date(endEpochMillis))}"
}
