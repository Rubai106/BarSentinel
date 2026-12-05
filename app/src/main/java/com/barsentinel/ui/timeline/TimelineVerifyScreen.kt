package com.barsentinel.ui.timeline

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import com.barsentinel.domain.chain.HashChain
import com.barsentinel.ui.components.GlassColumnCard
import com.barsentinel.ui.theme.Danger
import com.barsentinel.ui.theme.Gold
import com.barsentinel.ui.theme.Success
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Timeline + verify (spec §10, §11, Phase 3). One verdict card — Valid,
 * Broken at a named event, Record incomplete (anchor mismatch), or Empty —
 * plus the per-event list. The copy stays honest: the chain proves the
 * record has not changed since it was written, and the anchor catches
 * events cut off the end; neither proves the events themselves were true.
 */
@Composable
fun TimelineVerifyScreen(envelopeId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as BarSentinelApp
    val viewModel: TimelineVerifyViewModel = viewModel(
        factory = TimelineVerifyViewModelFactory(app.container.timelineDao, envelopeId, app.container.chainHeadAnchor)
    )
    val state by viewModel.state.collectAsState()

    Column(modifier = Modifier.fillMaxSize()) {
        IconButton(onClick = onBack) {
            Icon(Icons.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(
                "Timeline + verify",
                color = TextPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                "Every event this envelope recorded, in order, with the hash " +
                    "that links it to the one before. Re-verifying re-checks the " +
                    "whole chain from the start.",
                color = TextSecondary,
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.height(16.dp))

            GlassColumnCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        verdictTitle(state.verdict, state.events.size),
                        color = verdictColor(state.verdict),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    TextButton(onClick = { viewModel.reverify() }) {
                        Text("Re-verify", color = Gold, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    verdictDetail(state.verdict),
                    color = TextSecondary,
                    fontSize = 14.sp
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "The chain proves this record has not changed since it was " +
                        "written, and a separate record of the last event's hash — kept " +
                        "apart from the database — catches events cut off the end. It does " +
                        "not prove the events themselves were true, and it cannot rule out " +
                        "someone rewriting the database and that separate record together.",
                    color = TextMuted,
                    fontSize = 13.sp
                )
            }

            if (state.events.isNotEmpty()) {
                Spacer(modifier = Modifier.height(20.dp))
                Text("Events", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.events.forEach { event ->
                        GlassColumnCard {
                            Row(verticalAlignment = Alignment.Top) {
                                Text(
                                    "#${event.sequence}",
                                    color = TextMuted,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.padding(horizontal = 6.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(event.eventType, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        formatLocalTime(event.timestampEpochMillis),
                                        color = TextSecondary,
                                        fontSize = 13.sp
                                    )
                                }
                                Text(
                                    event.eventHash.take(12),
                                    color = TextMuted,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun verdictTitle(verdict: HashChain.Verification, eventCount: Int): String = when (verdict) {
    HashChain.Verification.Valid -> "Chain intact · $eventCount events"
    HashChain.Verification.Empty -> "No events yet"
    is HashChain.Verification.Broken -> "Broken at event #${verdict.sequence}"
    is HashChain.Verification.AnchorMismatch -> "Record incomplete"
}

private fun verdictColor(verdict: HashChain.Verification) = when (verdict) {
    HashChain.Verification.Valid -> Success
    HashChain.Verification.Empty -> TextSecondary
    is HashChain.Verification.Broken -> Danger
    is HashChain.Verification.AnchorMismatch -> Danger
}

private fun verdictDetail(verdict: HashChain.Verification): String = when (verdict) {
    HashChain.Verification.Valid ->
        "Every event links to the one before it, and no event has changed since it was written."
    HashChain.Verification.Empty ->
        "No events recorded for this envelope yet. Saving a plan records its first event."
    is HashChain.Verification.Broken ->
        verdict.reason
    is HashChain.Verification.AnchorMismatch ->
        verdict.reason
}

private val timeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm")

private fun formatLocalTime(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).format(timeFormatter)
