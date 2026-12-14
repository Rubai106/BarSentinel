package com.barsentinel.ui.sos

import com.barsentinel.ui.formatAppDateTime

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Emergency
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import com.barsentinel.R
import com.barsentinel.domain.timeline.SosHistoryFilter
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoPill
import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoSlate
import com.barsentinel.ui.theme.BentoSurfaceMuted
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealSoft
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary
import com.barsentinel.ui.components.DisclosureRow
import com.barsentinel.ui.components.EmptyState
import com.barsentinel.ui.components.LoadingRow
import com.barsentinel.ui.components.PracticePill

/**
 * SOS history (completion build, job-list #17). Read-only list of SOS
 * events from the hash-chained timeline: one row per event with time,
 * category and outcome (sent, cancelled, closed after SOS). Nothing on
 * this screen can change the record.
 *
 * One honest limit, stated on screen: a cancelled SOS is not recorded
 * in the timeline, so cancelled alerts never appear here.
 */
@Composable
fun SosHistoryScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as BarSentinelApp
    val viewModel: SosHistoryViewModel = viewModel(
        factory = SosHistoryViewModelFactory(app.container.timelineDao, app.container.envelopeDao, app.container.authRepository)
    )
    val state by viewModel.state.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        IconButton(onClick = onBack, modifier = Modifier.align(Alignment.Start).padding(start = 10.dp)) {
            Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back), tint = TextPrimary)
        }
        Column(
            modifier = Modifier
                // weight(1f), not fillMaxSize(): see DirectoryScreen.
                .weight(1f)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(
                stringResource(R.string.soshistory_title),
                color = TextPrimary,
                fontSize = 30.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(12.dp))
            DisclosureRow(
                icon = Icons.Filled.Info,
                text = stringResource(R.string.soshistory_intro)
            )
            Spacer(modifier = Modifier.height(16.dp))

            if (state.isLoading) {
                LoadingRow(stringResource(R.string.common_loading))
            } else if (state.entries.isEmpty()) {
                EmptyState(icon = Icons.Filled.Emergency, title = stringResource(R.string.soshistory_empty))
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    state.entries.forEach { entry ->
                        BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.Top) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        sosCategoryLabel(entry.category),
                                        color = TextPrimary,
                                        fontSize = 15.sp,
                                        lineHeight = 20.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (entry.isPractice) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        PracticePill()
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        formatLocalTime(entry.timestampEpochMillis),
                                        color = TextSecondary,
                                        fontSize = 13.sp, lineHeight = 17.sp
                                    )
                                }
                                val outcomeColors = sosOutcomeColors(entry.outcome)
                                BentoPill(
                                    text = sosOutcomeLabel(entry.outcome),
                                    containerColor = outcomeColors.first,
                                    contentColor = outcomeColors.second,
                                    modifier = Modifier
                                        .padding(start = 8.dp)
                                        .widthIn(max = 150.dp),
                                    showDot = false
                                )
                            }
                        }
                    }
                }
            }
            if (!state.isLoading) {
                Spacer(modifier = Modifier.height(16.dp))
                DisclosureRow(
                    icon = Icons.Filled.Info,
                    text = stringResource(R.string.soshistory_note),
                    containerColor = BentoSlate,
                    contentColor = BentoOnTile
                )
            }
        }
    }
}

/** SOS category as recorded ("Unsafe", "Medical", "Other") -> the label. */
@Composable
private fun sosCategoryLabel(category: String): String = when (category) {
    "Unsafe" -> stringResource(R.string.sos_category_unsafe)
    "Medical" -> stringResource(R.string.sos_category_medical)
    "Other" -> stringResource(R.string.sos_category_other)
    else -> stringResource(R.string.soshistory_category_unknown)
}

@Composable
private fun sosOutcomeLabel(outcome: SosHistoryFilter.SosOutcome): String = when (outcome) {
    SosHistoryFilter.SosOutcome.FIRED -> stringResource(R.string.soshistory_outcome_fired)
    SosHistoryFilter.SosOutcome.CANCELLED -> stringResource(R.string.soshistory_outcome_cancelled)
    SosHistoryFilter.SosOutcome.CLOSED -> stringResource(R.string.soshistory_outcome_closed)
}

/** Brick / slate / teal-soft pills — history never uses saturated SOS red. */
private fun sosOutcomeColors(outcome: SosHistoryFilter.SosOutcome) = when (outcome) {
    SosHistoryFilter.SosOutcome.FIRED -> BentoBrickSoft to BentoBrick
    SosHistoryFilter.SosOutcome.CANCELLED -> BentoSurfaceMuted to BentoSlate
    SosHistoryFilter.SosOutcome.CLOSED -> BentoTealSoft to BentoTeal
}

@Composable
private fun formatLocalTime(epochMillis: Long): String = formatAppDateTime(epochMillis)
