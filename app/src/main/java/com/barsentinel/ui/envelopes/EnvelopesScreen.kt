package com.barsentinel.ui.envelopes
import com.barsentinel.ui.engagementLabel
import com.barsentinel.R
import androidx.compose.ui.res.stringResource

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import com.barsentinel.data.local.EnvelopeEntity
import com.barsentinel.ui.components.GlassCard
import com.barsentinel.ui.components.GlassColumnCard
import com.barsentinel.ui.components.GoldButton
import com.barsentinel.ui.theme.Danger
import com.barsentinel.ui.theme.Gold
import com.barsentinel.ui.theme.Navy700
import com.barsentinel.ui.theme.Navy800
import com.barsentinel.ui.theme.Navy900
import com.barsentinel.ui.theme.Success
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Envelopes list (Feature 1). Every envelope the advocate has saved, latest
 * version only, newest first. Tapping a row opens its detail screen.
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
                // Wide screens (600dp+): keep the list at a readable
                // width instead of stretching the cards edge to edge.
                .widthIn(max = 560.dp)
                .align(Alignment.TopCenter)
        ) {
            Text(
                stringResource(R.string.envelopes_title),
                color = TextPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                stringResource(R.string.envelopes_subtitle),
                color = TextSecondary,
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.height(16.dp))

            if (state.isLoading) {
                Text(
                    stringResource(R.string.common_loading),
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                    color = TextSecondary,
                    fontSize = 14.sp
                )
            } else if (state.envelopes.isEmpty()) {
                GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.envelopes_none),
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        color = TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.home_no_live_hint),
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    GoldButton(text = stringResource(R.string.envelopes_start), onClick = onStartEnvelope)
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    state.envelopes.forEach { envelope ->
                        EnvelopeRow(
                            envelope = envelope,
                            onClick = { onOpenEnvelope(envelope.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EnvelopeRow(envelope: EnvelopeEntity, onClick: () -> Unit) {
    GlassCard(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusPill(status = envelope.status)
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    stringResource(R.string.common_version, envelope.version),
                    color = TextMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                "${engagementLabel(envelope.type)} · ${envelope.areaLabel}",
                color = TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                stringResource(
                    R.string.envelopes_row_times,
                    formatLocalTime(envelope.startEpochMillis),
                    formatLocalTime(envelope.expectedEndEpochMillis),
                    envelope.intervalMinutes
                ),
                color = TextSecondary,
                fontSize = 13.sp
            )
        }
    }
}

@Composable
private fun StatusPill(status: String) {
    val (label, color) = when (status) {
        "LIVE", "ACTIVE" -> stringResource(R.string.status_live) to Success
        "PROPOSED" -> stringResource(R.string.status_proposed) to Gold
        "ESCALATING" -> stringResource(R.string.status_escalating) to Danger
        "EXPIRED" -> stringResource(R.string.status_expired) to Danger
        "CLOSED_SAFE" -> stringResource(R.string.status_closed_safe) to TextMuted
        "CLOSED_SOS" -> stringResource(R.string.status_closed_sos) to TextMuted
        else -> stringResource(R.string.status_draft) to TextMuted
    }
    Surface(shape = RoundedCornerShape(50), color = color.copy(alpha = 0.16f)) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.2.sp,
            color = color
        )
    }
}

private val timeFormatter = DateTimeFormatter.ofPattern("d MMM, HH:mm")

private fun formatLocalTime(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).format(timeFormatter)
