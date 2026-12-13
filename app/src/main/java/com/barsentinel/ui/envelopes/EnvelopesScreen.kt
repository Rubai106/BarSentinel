package com.barsentinel.ui.envelopes

import com.barsentinel.ui.formatAppDateTime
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import com.barsentinel.data.local.EnvelopeEntity
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoPill
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoOnTileMuted
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustard
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoSlate
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoSurfaceMuted
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary
import com.barsentinel.ui.components.EmptyState
import com.barsentinel.ui.components.LoadingRow

/**
 * Envelopes list (Feature 1). Every envelope the advocate has saved, latest
 * version only, newest first. The tile colour carries the status: teal
 * live, white proposed, slate closed. Tapping a tile opens its detail.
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
            .background(BentoBackground)
    ) {
        Column(
            modifier = Modifier
                // widthIn BEFORE fillMaxSize: after it, the cap is a
                // no-op and tiles stretch edge to edge on wide screens.
                .align(Alignment.TopCenter)
                .widthIn(max = 560.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(top = 14.dp, bottom = 24.dp)
        ) {
            Text(
                stringResource(R.string.envelopes_title),
                color = BentoInk,
                fontSize = 30.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(16.dp))

            if (state.isLoading) {
                LoadingRow(stringResource(R.string.common_loading))
            } else if (state.envelopes.isEmpty()) {
                EmptyState(
                    icon = Icons.Filled.Description,
                    title = stringResource(R.string.envelopes_none),
                    actionLabel = stringResource(R.string.envelopes_start),
                    onAction = onStartEnvelope
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    state.envelopes.forEach { envelope ->
                        EnvelopeTile(
                            envelope = envelope,
                            unsent = envelope.id in state.unsentIds,
                            onClick = { onOpenEnvelope(envelope.id) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                BentoButton(
                    text = stringResource(R.string.envelopes_start),
                    onClick = onStartEnvelope,
                    containerColor = BentoMustard,
                    contentColor = BentoMustardInk
                )
            }
        }
    }
}

@Composable
private fun EnvelopeTile(envelope: EnvelopeEntity, unsent: Boolean, onClick: () -> Unit) {
    val label = when (envelope.status) {
        "LIVE", "ACTIVE" -> stringResource(R.string.status_live)
        "PROPOSED" -> stringResource(R.string.status_proposed)
        "ESCALATING" -> stringResource(R.string.status_escalating)
        "EXPIRED" -> stringResource(R.string.status_expired)
        "CLOSED_SAFE" -> stringResource(R.string.status_closed_safe)
        "CLOSED_SOS" -> stringResource(R.string.status_closed_sos)
        else -> stringResource(R.string.status_draft)
    }
    val containerColor: Color
    val titleColor: Color
    val secondaryColor: Color
    val pillContainerColor: Color
    val pillContentColor: Color
    when (envelope.status) {
        "LIVE", "ACTIVE" -> {
            containerColor = BentoTeal
            titleColor = BentoOnTile
            secondaryColor = BentoOnTileMuted
            pillContainerColor = BentoMustard
            pillContentColor = BentoMustardInk
        }
        "ESCALATING" -> {
            containerColor = BentoBrick
            titleColor = BentoOnTile
            secondaryColor = BentoOnTileMuted
            pillContainerColor = BentoSurface
            pillContentColor = BentoBrick
        }
        "PROPOSED" -> {
            containerColor = BentoSurface
            titleColor = TextPrimary
            secondaryColor = TextSecondary
            pillContainerColor = BentoMustardSoft
            pillContentColor = BentoMustardInk
        }
        "CLOSED_SAFE", "CLOSED_SOS", "EXPIRED" -> {
            containerColor = BentoSlate
            titleColor = BentoOnTile
            secondaryColor = BentoOnTileMuted
            pillContainerColor = BentoSurface
            pillContentColor = BentoSlate
        }
        else -> {
            containerColor = BentoSurface
            titleColor = TextPrimary
            secondaryColor = TextSecondary
            pillContainerColor = BentoSurfaceMuted
            pillContentColor = TextMuted
        }
    }

    BentoColumnCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        containerColor = containerColor,
        contentColor = titleColor
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BentoPill(
                text = label,
                containerColor = pillContainerColor,
                contentColor = pillContentColor
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                stringResource(R.string.common_version, envelope.version),
                color = secondaryColor,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            "${engagementLabel(envelope.type)} · ${envelope.areaLabel}",
            color = titleColor,
            fontSize = 18.sp,
            lineHeight = 23.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            stringResource(
                R.string.envelopes_row_times,
                formatLocalTime(envelope.startEpochMillis),
                formatLocalTime(envelope.expectedEndEpochMillis),
                envelope.intervalMinutes
            ),
            color = secondaryColor,
            fontSize = 13.sp, lineHeight = 17.sp
        )
        if (unsent) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                stringResource(R.string.envelope_not_sent_line),
                color = BentoMustardInk,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun formatLocalTime(epochMillis: Long): String =
    formatAppDateTime(epochMillis, "d MMM, HH:mm")
