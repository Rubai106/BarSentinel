package com.barsentinel.ui.sos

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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoSlate
import com.barsentinel.ui.theme.BentoSurfaceMuted
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealSoft
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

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
        factory = SosHistoryViewModelFactory(app.container.timelineDao, app.container.envelopeDao)
    )
    val state by viewModel.state.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        IconButton(onClick = onBack, modifier = Modifier.align(Alignment.Start)) {
            Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back), tint = TextPrimary)
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(
                stringResource(R.string.soshistory_title),
                color = TextPrimary,
                fontSize = 28.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                stringResource(R.string.soshistory_intro),
                color = TextMuted,
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.height(16.dp))

            if (state.isLoading) {
                Text(
                    stringResource(R.string.common_loading),
                    color = TextSecondary,
                    fontSize = 14.sp
                )
            } else if (state.entries.isEmpty()) {
                BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.soshistory_empty),
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    state.entries.forEach { entry ->
                        BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.Top) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        sosCategoryLabel(entry.category),
                                        color = TextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        formatLocalTime(entry.timestampEpochMillis),
                                        color = TextSecondary,
                                        fontSize = 13.sp
                                    )
                                }
                                val outcomeColors = sosOutcomeColors(entry.outcome)
                                BentoPill(
                                    text = sosOutcomeLabel(entry.outcome),
                                    containerColor = outcomeColors.first,
                                    contentColor = outcomeColors.second,
                                    modifier = Modifier.padding(start = 8.dp),
                                    showDot = false
                                )
                            }
                        }
                    }
                }
            }
            if (!state.isLoading) {
                Spacer(modifier = Modifier.height(16.dp))
                BentoColumnCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = BentoSlate,
                    contentColor = Color.White
                ) {
                    Text(
                        stringResource(R.string.soshistory_note),
                        color = Color.White,
                        fontSize = 13.sp
                    )
                }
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

private val timeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm")

private fun formatLocalTime(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).format(timeFormatter)
