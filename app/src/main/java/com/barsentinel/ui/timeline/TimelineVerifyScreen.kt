package com.barsentinel.ui.timeline
import com.barsentinel.ui.eventTypeLabel
import com.barsentinel.ui.formatAppDateTime
import com.barsentinel.R
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import com.barsentinel.domain.chain.HashChain
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoIconChip
import com.barsentinel.ui.components.BentoPill
import com.barsentinel.ui.components.LoadingRow
import com.barsentinel.ui.components.MessageRow
import com.barsentinel.ui.components.PracticeBanner
import com.barsentinel.ui.components.PracticePill
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoSlate
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoSurfaceMuted
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary
import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoOnTileMuted

/**
 * Timeline + verify (spec §10, §11, Phase 3). One verdict card — Valid,
 * Broken at a named event, Record incomplete (anchor mismatch), or Empty —
 * plus the per-event list. The copy stays honest: the chain shows the
 * record has not changed since it was written, and the anchor catches
 * events cut off the end; neither shows the events themselves were true.
 */
@Composable
fun TimelineVerifyScreen(envelopeId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as BarSentinelApp
    val viewModel: TimelineVerifyViewModel = viewModel(
        factory = TimelineVerifyViewModelFactory(
            app.container.timelineDao, envelopeId, app.container.chainHeadAnchor,
            app.container.envelopeDao, app.container.authRepository
        )
    )
    val state by viewModel.state.collectAsState()
    // Practice labelling: the verify state carries no envelope, so
    // read the plan (owner-checked) here.
    var isPractice by remember { mutableStateOf(false) }
    LaunchedEffect(envelopeId) {
        val uid = app.container.authRepository.currentUser()?.uid
        val envelope = runCatching {
            app.container.envelopeDao.getLatestVersion(envelopeId)
        }.getOrNull()
        isPractice = envelope != null && envelope.ownerId == uid && envelope.isPractice
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground)
    ) {
        IconButton(onClick = onBack, modifier = Modifier.padding(start = 10.dp)) {
            Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back), tint = TextPrimary)
        }
        Column(
            modifier = Modifier
                // weight(1f), not fillMaxSize(): a fillMaxSize child of this
                // Column measures a full screen tall, so the bottom ~48dp of
                // the event list (below the back button) could never be
                // scrolled into view.
                .weight(1f)
                .align(Alignment.CenterHorizontally)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(
                stringResource(R.string.timeline_title),
                color = TextPrimary,
                fontSize = 30.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(16.dp))

            if (state.isLoading) {
                LoadingRow(label = stringResource(R.string.common_loading))
                return@Column
            }

            if (state.notFound) {
                MessageRow(icon = Icons.Filled.History, title = stringResource(R.string.timeline_not_found))
                return@Column
            }

            if (isPractice) {
                PracticeBanner()
                Spacer(modifier = Modifier.height(12.dp))
            }

            // Verdict focal tile: teal when the chain is intact, slate when
            // empty, brick-soft when something is wrong. Re-verify is the
            // one action, inside the tile, so it can never be pushed
            // off-screen by a long verdict at large font scales.
            val verdictContainer = when (state.verdict) {
                HashChain.Verification.Valid -> BentoTeal
                HashChain.Verification.Empty -> BentoSlate
                is HashChain.Verification.Broken -> BentoBrickSoft
                is HashChain.Verification.AnchorMismatch -> BentoBrickSoft
            }
            val verdictOnContainer = when (state.verdict) {
                is HashChain.Verification.Broken -> BentoBrick
                is HashChain.Verification.AnchorMismatch -> BentoBrick
                else -> BentoOnTile
            }
            val verdictDetailColor = when (state.verdict) {
                is HashChain.Verification.Broken -> TextSecondary
                is HashChain.Verification.AnchorMismatch -> TextSecondary
                else -> BentoOnTileMuted
            }
            BentoColumnCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = verdictContainer,
                contentColor = verdictOnContainer
            ) {
                Text(
                    verdictTitle(state.verdict, state.events.size),
                    color = verdictOnContainer,
                    fontSize = 22.sp,
                    lineHeight = 27.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    verdictDetail(state.verdict),
                    color = verdictDetailColor,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BentoIconChip(
                        icon = Icons.Filled.Shield,
                        containerColor = BentoSurface,
                        contentColor = BentoTeal
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        stringResource(R.string.timeline_chain_note),
                        color = verdictDetailColor.copy(alpha = 0.85f),
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                BentoButton(
                    text = stringResource(
                        if (state.isVerifying) R.string.timeline_verifying
                        else R.string.timeline_reverify
                    ),
                    onClick = { viewModel.reverify() },
                    enabled = !state.isVerifying,
                    containerColor = BentoSurface,
                    contentColor = if (verdictOnContainer == BentoBrick) BentoBrick else BentoInk
                )
                val lastCheckedAt = state.lastCheckedAtEpochMillis
                if (lastCheckedAt != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        stringResource(
                            R.string.timeline_last_checked,
                            formatAppDateTime(lastCheckedAt, "d MMM yyyy, HH:mm:ss")
                        ),
                        color = verdictDetailColor,
                        fontSize = 13.sp,
                        lineHeight = 17.sp
                    )
                }
            }

            if (state.verifyFailed) {
                Spacer(modifier = Modifier.height(12.dp))
                MessageRow(
                    icon = Icons.Filled.WarningAmber,
                    title = stringResource(R.string.timeline_verify_failed),
                    containerColor = BentoBrickSoft,
                    contentColor = BentoBrick
                )
            }

            if (state.events.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    state.events.forEach { event ->
                        BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.Top) {
                                BentoIconChip(icon = Icons.Filled.History)
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(eventTypeLabel(event.eventType), color = TextPrimary, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        formatAppDateTime(event.timestampEpochMillis),
                                        color = TextSecondary,
                                        fontSize = 13.sp, lineHeight = 17.sp
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        event.eventHash.take(12),
                                        color = TextMuted,
                                        fontSize = 13.sp,
                                        lineHeight = 17.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                if (isPractice) {
                                    PracticePill()
                                    Spacer(modifier = Modifier.width(8.dp))
                                }
                                BentoPill(
                                    text = stringResource(R.string.common_event_number, event.sequence),
                                    containerColor = BentoSurfaceMuted,
                                    contentColor = BentoInk,
                                    showDot = false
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

@Composable
private fun verdictDetail(verdict: HashChain.Verification): String = when (verdict) {
    HashChain.Verification.Valid ->
        stringResource(R.string.timeline_valid_detail)
    HashChain.Verification.Empty ->
        stringResource(R.string.timeline_empty_detail)
    is HashChain.Verification.Broken -> when (verdict.reason) {
        HashChain.BrokenReason.SEQUENCE_GAP -> stringResource(
            R.string.chain_broken_sequence_gap,
            verdict.expectedSequence ?: verdict.sequence,
            verdict.sequence
        )
        HashChain.BrokenReason.PREVIOUS_HASH_BROKEN ->
            stringResource(R.string.chain_broken_previous_hash)
        HashChain.BrokenReason.HASH_MISMATCH ->
            stringResource(R.string.chain_broken_hash_mismatch)
    }
    is HashChain.Verification.AnchorMismatch -> when (verdict.reason) {
        HashChain.AnchorMismatchReason.EMPTY_BUT_ANCHORED ->
            stringResource(R.string.chain_anchor_empty, verdict.anchorSequence)
        HashChain.AnchorMismatchReason.TRUNCATED -> stringResource(
            R.string.chain_anchor_truncated,
            verdict.headSequence ?: verdict.anchorSequence,
            verdict.anchorSequence
        )
        HashChain.AnchorMismatchReason.ANCHORED_EVENT_CHANGED ->
            stringResource(R.string.chain_anchor_changed, verdict.anchorSequence)
    }
}
