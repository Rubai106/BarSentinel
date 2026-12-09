package com.barsentinel.ui.sos

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import com.barsentinel.R
import com.barsentinel.domain.timeline.SosHistoryFilter
import com.barsentinel.ui.components.GlassColumnCard
import com.barsentinel.ui.theme.Danger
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
            .background(Brush.verticalGradient(listOf(Navy700, Navy800, Navy900))),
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
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                stringResource(R.string.soshistory_intro),
                color = TextSecondary,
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
                GlassColumnCard {
                    Text(
                        stringResource(R.string.soshistory_empty),
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.entries.forEach { entry ->
                        GlassColumnCard {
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
                                Text(
                                    sosOutcomeLabel(entry.outcome),
                                    color = sosOutcomeColor(entry.outcome),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.padding(start = 8.dp)
                                )
                            }
                        }
                    }
                }
            }
            if (!state.isLoading) {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    stringResource(R.string.soshistory_note),
                    color = TextMuted,
                    fontSize = 13.sp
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

private fun sosOutcomeColor(outcome: SosHistoryFilter.SosOutcome) = when (outcome) {
    SosHistoryFilter.SosOutcome.FIRED -> Danger
    SosHistoryFilter.SosOutcome.CANCELLED -> TextSecondary
    SosHistoryFilter.SosOutcome.CLOSED -> Success
}

private val timeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm")

private fun formatLocalTime(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).format(timeFormatter)
