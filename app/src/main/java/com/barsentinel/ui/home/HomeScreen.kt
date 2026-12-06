package com.barsentinel.ui.home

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
 * action. No demo data, no preview switcher. SOS is not on Home in this
 * build — it returns with real escalation in Phase 4.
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
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InfoCard(
                    icon = Icons.Filled.Lock,
                    title = "Evidence vault",
                    subtitle = "$vaultCount items",
                    onClick = onOpenVault,
                    modifier = Modifier.weight(1f)
                )
                InfoCard(
                    icon = Icons.Filled.History,
                    title = "Envelopes",
                    subtitle = "$envelopeCount saved",
                    onClick = onOpenEnvelopes,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                TextButton(onClick = onOpenPrivacy) {
                    Text("Privacy centre", color = TextMuted, fontSize = 14.sp)
                }
                TextButton(onClick = onSignOut) {
                    Text("Sign out", color = TextMuted, fontSize = 14.sp)
                }
            }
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
    Text("Good evening", color = TextMuted, fontSize = 14.sp)
    Text(
        "Advocate",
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
            text = "No live envelope",
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
            color = TextPrimary,
            fontSize = 30.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Text(
            text = "Start one before your next engagement.",
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
            color = TextSecondary,
            fontSize = 13.sp
        )
    }
    Spacer(modifier = Modifier.height(14.dp))
    GoldButton(text = "Start an envelope →", onClick = onStartEnvelope)
    if (draftCount > 0) {
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            TextButton(onClick = onOpenEnvelopes) {
                Text(
                    if (draftCount == 1) "1 draft plan saved" else "$draftCount draft plans saved",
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
    buddyLabel: String,
    onOpenEnvelope: () -> Unit
) {
    Spacer(modifier = Modifier.height(16.dp))
    GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            "Proposed",
            color = TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            "${prettyType(envelope.type)} · ${envelope.areaLabel}",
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
            "Buddy: $buddyLabel",
            color = TextMuted,
            fontSize = 13.sp
        )
        Text(
            "No acceptance recorded yet.",
            color = TextMuted,
            fontSize = 13.sp
        )
    }
    Spacer(modifier = Modifier.height(14.dp))
    GoldButton(text = "Open envelope →", onClick = onOpenEnvelope)
}

@Composable
private fun LiveContent(
    envelope: EnvelopeEntity,
    minutesLeft: Int,
    fractionLeft: Float,
    checkInCurrent: Int,
    checkInTotal: Int,
    buddyLabel: String,
    onOpenEnvelope: () -> Unit
) {
    Spacer(modifier = Modifier.height(16.dp))
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        CountdownRing(
            minutesLeft = minutesLeft,
            fractionLeft = fractionLeft
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "Envelope live",
                color = TextPrimary,
                fontSize = 24.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "${prettyType(envelope.type)} · ${envelope.areaLabel}",
                color = TextSecondary,
                fontSize = 12.5.sp
            )
            Text(
                "Check-in $checkInCurrent of $checkInTotal · every ${envelope.intervalMinutes} min",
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
                "Buddy: $buddyLabel",
                color = TextMuted,
                fontSize = 12.5.sp
            )
        }
    }
    Spacer(modifier = Modifier.height(14.dp))
    GoldButton(text = "Open envelope →", onClick = onOpenEnvelope)
}

@Composable
private fun CheckInDots(total: Int, current: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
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

/** "CLIENT_MEETING" -> "Client meeting". */
private fun prettyType(raw: String): String {
    val words = raw.lowercase(Locale.getDefault()).split('_')
    return words.joinToString(" ") { word ->
        word.replaceFirstChar { it.uppercaseChar() }
    }
}

private fun formatSchedule(startEpochMillis: Long, endEpochMillis: Long): String {
    val format = SimpleDateFormat("d MMM, h:mm a", Locale.getDefault())
    return "${format.format(Date(startEpochMillis))} – ${format.format(Date(endEpochMillis))}"
}
