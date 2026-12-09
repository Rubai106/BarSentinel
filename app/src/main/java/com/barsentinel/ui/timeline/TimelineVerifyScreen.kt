package com.barsentinel.ui.timeline
import com.barsentinel.ui.eventTypeLabel
import com.barsentinel.R
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.graphics.Brush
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Navy700, Navy800, Navy900)))
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back), tint = TextPrimary)
        }
        Column(
            modifier = Modifier
                // weight(1f), not fillMaxSize(): a fillMaxSize child of this
                // Column measures a full screen tall, so the bottom ~48dp of
                // the event list (below the back button) could never be
                // scrolled into view.
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(
                stringResource(R.string.timeline_title),
                color = TextPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                stringResource(R.string.timeline_intro),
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
                        fontWeight = FontWeight.ExtraBold,
                        // Weighted: in Bangla the verdict ("চেইন অক্ষত · ১২টি
                        // ইভেন্ট") is long enough at 360dp to push the
                        // "Re-verify" button off-screen; it must wrap
                        // instead of clipping the action.
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { viewModel.reverify() }) {
                        Text(stringResource(R.string.timeline_reverify), color = Gold, fontSize = 14.sp, fontWeight = FontWeight.Bold)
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
                    stringResource(R.string.timeline_chain_note),
                    color = TextMuted,
                    fontSize = 13.sp
                )
            }

            if (state.events.isNotEmpty()) {
                Spacer(modifier = Modifier.height(20.dp))
                Text(stringResource(R.string.timeline_events), color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.events.forEach { event ->
                        GlassColumnCard {
                            Row(verticalAlignment = Alignment.Top) {
                                Text(
                                    stringResource(R.string.common_event_number, event.sequence),
                                    color = TextMuted,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.padding(horizontal = 6.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(eventTypeLabel(event.eventType), color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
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

@Composable
private fun verdictTitle(verdict: HashChain.Verification, eventCount: Int): String = when (verdict) {
    HashChain.Verification.Valid -> stringResource(R.string.timeline_verdict_valid, eventCount)
    HashChain.Verification.Empty -> stringResource(R.string.timeline_verdict_empty)
    is HashChain.Verification.Broken -> stringResource(R.string.timeline_verdict_broken, verdict.sequence)
    is HashChain.Verification.AnchorMismatch -> stringResource(R.string.timeline_verdict_incomplete)
}

private fun verdictColor(verdict: HashChain.Verification) = when (verdict) {
    HashChain.Verification.Valid -> Success
    HashChain.Verification.Empty -> TextSecondary
    is HashChain.Verification.Broken -> Danger
    is HashChain.Verification.AnchorMismatch -> Danger
}

@Composable
private fun verdictDetail(verdict: HashChain.Verification): String = when (verdict) {
    HashChain.Verification.Valid ->
        stringResource(R.string.timeline_valid_detail)
    HashChain.Verification.Empty ->
        stringResource(R.string.timeline_empty_detail)
    is HashChain.Verification.Broken ->
        verdict.reason
    is HashChain.Verification.AnchorMismatch ->
        verdict.reason
}

private val timeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm")

private fun formatLocalTime(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).format(timeFormatter)
