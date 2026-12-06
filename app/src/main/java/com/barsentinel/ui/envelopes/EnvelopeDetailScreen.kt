package com.barsentinel.ui.envelopes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import com.barsentinel.data.local.EnvelopeEntity
import com.barsentinel.data.local.TimelineEventEntity
import com.barsentinel.domain.envelope.EnvelopeLifecycle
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
 * Envelope detail (Feature 1). Real data only, from Room: latest version,
 * buddy, check-ins, recent timeline. Buttons follow the envelope status.
 */
@Composable
fun EnvelopeDetailScreen(
    envelopeId: String,
    onBack: () -> Unit,
    onOpenTimeline: (String) -> Unit,
    onReportChange: (String) -> Unit,
    onReportIncident: (String) -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as BarSentinelApp
    val viewModel: EnvelopeDetailViewModel = viewModel(
        factory = EnvelopeDetailViewModelFactory(app.container, envelopeId)
    )
    val state by viewModel.state.collectAsState()
    var showGoLiveWarning by remember { mutableStateOf(false) }
    val envelope = state.envelope

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Navy700, Navy800, Navy900)))
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            IconButton(onClick = onBack) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp)
                    .padding(bottom = 24.dp)
            ) {
                if (state.isLoading) {
                    Text("Loading…", color = TextSecondary, fontSize = 14.sp)
                } else if (envelope == null) {
                    GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "This envelope couldn't be found.",
                            color = TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            "It may have been deleted.",
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        GoldButton(text = "Back", onClick = onBack)
                    }
                } else {
                    DetailContent(
                        envelope = envelope,
                        buddyName = state.buddyName,
                        buddyPhone = state.buddyPhone,
                        checkInCount = state.checkInCount,
                        lastCheckInEpochMillis = state.lastCheckInEpochMillis,
                        recentEvents = state.recentEvents,
                        hasAcceptance = state.hasAcceptance,
                        isBusy = state.isBusy,
                        confirmation = state.confirmation,
                        error = state.error,
                        onPropose = { viewModel.propose() },
                        onMarkLive = {
                            if (state.hasAcceptance) viewModel.markLive()
                            else showGoLiveWarning = true
                        },
                        onCheckIn = { viewModel.checkIn() },
                        onExtend = { viewModel.extend() },
                        onClose = { viewModel.close() },
                        onOpenTimeline = { onOpenTimeline(envelopeId) },
                        onReportChange = { onReportChange(envelopeId) },
                        onReportIncident = { onReportIncident(envelopeId) }
                    )
                }
            }
        }
    }

    if (showGoLiveWarning) {
        AlertDialog(
            onDismissRequest = { showGoLiveWarning = false },
            title = { Text("Go live without acceptance?") },
            text = {
                Text("No buddy acceptance recorded for this version — going live without it.")
            },
            confirmButton = {
                TextButton(onClick = {
                    showGoLiveWarning = false
                    viewModel.markLive()
                }) { Text("Go live anyway") }
            },
            dismissButton = {
                TextButton(onClick = { showGoLiveWarning = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun DetailContent(
    envelope: EnvelopeEntity,
    buddyName: String?,
    buddyPhone: String?,
    checkInCount: Int,
    lastCheckInEpochMillis: Long?,
    recentEvents: List<TimelineEventEntity>,
    hasAcceptance: Boolean,
    isBusy: Boolean,
    confirmation: String?,
    error: String?,
    onPropose: () -> Unit,
    onMarkLive: () -> Unit,
    onCheckIn: () -> Unit,
    onExtend: () -> Unit,
    onClose: () -> Unit,
    onOpenTimeline: () -> Unit,
    onReportChange: () -> Unit,
    onReportIncident: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        StatusPill(status = envelope.status)
        Spacer(modifier = Modifier.weight(1f))
        Text("v${envelope.version}", color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
    Spacer(modifier = Modifier.height(10.dp))
    Text(
        "${envelope.type} · ${envelope.areaLabel}",
        color = TextPrimary,
        fontSize = 24.sp,
        fontWeight = FontWeight.ExtraBold
    )
    Spacer(modifier = Modifier.height(4.dp))
    Text(envelope.venueCategory, color = TextSecondary, fontSize = 14.sp)
    Spacer(modifier = Modifier.height(16.dp))

    if (envelope.status == EnvelopeLifecycle.LIVE && !hasAcceptance) {
        GlassColumnCard {
            Text(
                "No buddy acceptance recorded for this version — going live without it.",
                color = Gold,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
    }

    GlassColumnCard {
        DetailRow("Starts", formatLocalTime(envelope.startEpochMillis))
        DetailRow("Expected end", formatLocalTime(envelope.expectedEndEpochMillis))
        DetailRow("Check-in every", "${envelope.intervalMinutes} min")
        DetailRow("Grace", "${envelope.graceMinutes} min")
        DetailRow("Tier", envelope.tier)
    }
    Spacer(modifier = Modifier.height(10.dp))

    GlassColumnCard {
        Text("Buddy", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(2.dp))
        if (buddyName != null) {
            Text(buddyName, color = TextSecondary, fontSize = 14.sp)
            if (buddyPhone != null) {
                Text(buddyPhone, color = TextMuted, fontSize = 13.sp)
            }
        } else {
            Text("No buddy assigned yet", color = TextMuted, fontSize = 14.sp)
        }
    }
    Spacer(modifier = Modifier.height(10.dp))

    GlassColumnCard {
        DetailRow("Check-ins done", "$checkInCount")
        if (envelope.status == EnvelopeLifecycle.LIVE) {
            val next = (lastCheckInEpochMillis ?: envelope.startEpochMillis) +
                envelope.intervalMinutes * 60_000L
            DetailRow("Next check-in", formatLocalTime(next))
        }
    }
    Spacer(modifier = Modifier.height(10.dp))

    if (recentEvents.isNotEmpty()) {
        GlassColumnCard(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenTimeline)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Timeline", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.weight(1f))
                Text("View full timeline →", color = Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                recentEvents.forEach { event ->
                    Row {
                        Text(
                            event.type,
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            formatLocalTime(event.timestampEpochMillis),
                            color = TextMuted,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
    }

    if (error != null) {
        Text(error, color = Danger, fontSize = 13.sp)
        Spacer(modifier = Modifier.height(8.dp))
    }

    when (envelope.status) {
        EnvelopeLifecycle.DRAFT -> {
            GoldButton(text = "Propose to buddy", onClick = onPropose, enabled = !isBusy)
        }
        EnvelopeLifecycle.PROPOSED -> {
            GoldButton(text = "Mark live", onClick = onMarkLive, enabled = !isBusy)
            Spacer(modifier = Modifier.height(10.dp))
            GhostButton(text = "Close", onClick = onClose, enabled = !isBusy)
        }
        EnvelopeLifecycle.LIVE -> {
            GoldButton(text = "Check in now", onClick = onCheckIn, enabled = !isBusy)
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(modifier = Modifier.weight(1f)) {
                    GhostButton(text = "Extend +30 min", onClick = onExtend, enabled = !isBusy)
                }
                Box(modifier = Modifier.weight(1f)) {
                    GhostButton(text = "Close", onClick = onClose, enabled = !isBusy)
                }
            }
        }
    }

    if (confirmation != null) {
        Spacer(modifier = Modifier.height(10.dp))
        Text(confirmation, color = Success, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }

    Spacer(modifier = Modifier.height(16.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        TextButton(onClick = onReportChange) {
            Text("Report a change", color = TextMuted, fontSize = 13.sp)
        }
        TextButton(onClick = onReportIncident) {
            Text("Report an incident", color = TextMuted, fontSize = 13.sp)
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(label, color = TextMuted, fontSize = 14.sp)
        Spacer(modifier = Modifier.weight(1f))
        Text(value, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun StatusPill(status: String) {
    val (label, color) = when (status) {
        "LIVE", "ACTIVE" -> "LIVE" to Success
        "PROPOSED" -> "PROPOSED" to Gold
        "ESCALATING" -> "ESCALATING" to Danger
        "EXPIRED" -> "EXPIRED" to Danger
        "CLOSED_SAFE" -> "CLOSED SAFE" to TextMuted
        "CLOSED_SOS" -> "CLOSED · SOS" to TextMuted
        else -> "DRAFT" to TextMuted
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

@Composable
private fun GhostButton(text: String, onClick: () -> Unit, enabled: Boolean = true) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(50)
    ) {
        Text(text, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

private val timeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm")

private fun formatLocalTime(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).format(timeFormatter)
