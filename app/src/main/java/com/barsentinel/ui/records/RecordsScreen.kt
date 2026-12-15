package com.barsentinel.ui.records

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Emergency
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import com.barsentinel.R
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.BentoIconChip
import com.barsentinel.ui.home.HomeViewModel
import com.barsentinel.ui.home.HomeViewModelFactory
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoMuted
import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealSoft

private enum class RecordsFilter { ALL, SOS, EVIDENCE, INCIDENTS }

/**
 * Records tab: one hub for everything kept on this phone — evidence
 * vault, SOS history, incident notes, saved places, the latest
 * check-in timer and timeline verification. Filter chips narrow the
 * rows; every row opens the existing screen for that record type.
 * No counts are shown, so nothing here can claim a number it does
 * not have.
 */
@Composable
fun RecordsScreen(
    onOpenVault: () -> Unit,
    onOpenSosHistory: () -> Unit,
    onOpenIncidents: () -> Unit,
    onOpenVenues: () -> Unit,
    onOpenEnvelope: (String) -> Unit,
    onOpenTimeline: (String) -> Unit
) {
    val app = LocalContext.current.applicationContext as BarSentinelApp
    val homeViewModel: HomeViewModel = viewModel(
        factory = HomeViewModelFactory(app.container)
    )
    val latestEnvelopeId by homeViewModel.latestEnvelopeId.collectAsState()
    var filter by rememberSaveable { mutableStateOf(RecordsFilter.ALL) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground)
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = 560.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(top = 14.dp, bottom = 24.dp)
        ) {
            Text(
                text = stringResource(R.string.records_title),
                color = BentoInk,
                fontSize = 28.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = stringResource(R.string.records_sub),
                color = BentoMuted,
                fontSize = 13.sp,
                lineHeight = 17.sp
            )
            Spacer(modifier = Modifier.height(16.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    label = stringResource(R.string.records_filter_all),
                    selected = filter == RecordsFilter.ALL,
                    onClick = { filter = RecordsFilter.ALL }
                )
                FilterChip(
                    label = stringResource(R.string.records_filter_sos),
                    selected = filter == RecordsFilter.SOS,
                    onClick = { filter = RecordsFilter.SOS }
                )
                FilterChip(
                    label = stringResource(R.string.records_filter_evidence),
                    selected = filter == RecordsFilter.EVIDENCE,
                    onClick = { filter = RecordsFilter.EVIDENCE }
                )
                FilterChip(
                    label = stringResource(R.string.records_filter_incidents),
                    selected = filter == RecordsFilter.INCIDENTS,
                    onClick = { filter = RecordsFilter.INCIDENTS }
                )
            }
            Spacer(modifier = Modifier.height(16.dp))

            if (filter == RecordsFilter.ALL || filter == RecordsFilter.SOS) {
                RecordRow(
                    icon = Icons.Filled.Emergency,
                    title = stringResource(R.string.records_sos_history_title),
                    subtitle = stringResource(R.string.records_sos_history_sub),
                    chipLabel = stringResource(R.string.records_chip_sos),
                    chipContainer = BentoBrickSoft,
                    chipContent = BentoBrick,
                    iconContainer = BentoBrickSoft,
                    iconContent = BentoBrick,
                    onClick = onOpenSosHistory
                )
                Spacer(modifier = Modifier.height(12.dp))
            }
            if (filter == RecordsFilter.ALL || filter == RecordsFilter.EVIDENCE) {
                RecordRow(
                    icon = Icons.Filled.Lock,
                    title = stringResource(R.string.records_vault_title),
                    subtitle = stringResource(R.string.records_vault_sub),
                    chipLabel = stringResource(R.string.records_chip_vault),
                    chipContainer = BentoTealSoft,
                    chipContent = BentoTeal,
                    iconContainer = BentoTealSoft,
                    iconContent = BentoTeal,
                    onClick = onOpenVault
                )
                Spacer(modifier = Modifier.height(12.dp))
            }
            if (filter == RecordsFilter.ALL || filter == RecordsFilter.INCIDENTS) {
                RecordRow(
                    icon = Icons.Filled.Description,
                    title = stringResource(R.string.records_incidents_title),
                    subtitle = stringResource(R.string.records_incidents_sub),
                    chipLabel = stringResource(R.string.records_chip_report),
                    chipContainer = BentoMustardSoft,
                    chipContent = BentoMustardInk,
                    iconContainer = BentoMustardSoft,
                    iconContent = BentoMustardInk,
                    onClick = onOpenIncidents
                )
                Spacer(modifier = Modifier.height(12.dp))
            }
            if (filter == RecordsFilter.ALL) {
                RecordRow(
                    icon = Icons.Filled.Place,
                    title = stringResource(R.string.records_places_title),
                    subtitle = stringResource(R.string.records_places_sub),
                    chipLabel = stringResource(R.string.records_chip_places),
                    chipContainer = BentoTealSoft,
                    chipContent = BentoTeal,
                    iconContainer = BentoTealSoft,
                    iconContent = BentoTeal,
                    onClick = onOpenVenues
                )
                Spacer(modifier = Modifier.height(12.dp))
            }
            // Timer + timeline rows exist only when a real envelope
            // exists to open — never a dead row.
            latestEnvelopeId?.let { envelopeId ->
                if (filter == RecordsFilter.ALL || filter == RecordsFilter.SOS) {
                    RecordRow(
                        icon = Icons.Filled.Schedule,
                        title = stringResource(R.string.records_timer_title),
                        subtitle = stringResource(R.string.records_timer_sub),
                        chipLabel = stringResource(R.string.records_chip_timer),
                        chipContainer = BentoMustardSoft,
                        chipContent = BentoMustardInk,
                        iconContainer = BentoMustardSoft,
                        iconContent = BentoMustardInk,
                        onClick = { onOpenEnvelope(envelopeId) }
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    RecordRow(
                        icon = Icons.Filled.VerifiedUser,
                        title = stringResource(R.string.records_timeline_title),
                        subtitle = stringResource(R.string.records_timeline_sub),
                        chipLabel = stringResource(R.string.records_chip_verify),
                        chipContainer = BentoTealSoft,
                        chipContent = BentoTeal,
                        iconContainer = BentoTealSoft,
                        iconContent = BentoTeal,
                        onClick = { onOpenTimeline(envelopeId) }
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            BentoButton(
                text = "+  " + stringResource(R.string.records_capture),
                onClick = onOpenVault,
                modifier = Modifier.fillMaxWidth(),
                containerColor = BentoInk
            )
        }
    }
}

@Composable
private fun FilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) BentoInk else BentoSurface,
        contentColor = if (selected) BentoOnTile else BentoInk,
        onClick = onClick
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
            fontSize = 13.sp,
            lineHeight = 17.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun RecordRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    chipLabel: String,
    chipContainer: Color,
    chipContent: Color,
    iconContainer: Color,
    iconContent: Color,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = BentoSurface,
        contentColor = BentoInk,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BentoIconChip(
                icon = icon,
                containerColor = iconContainer,
                contentColor = iconContent
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    color = BentoMuted,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Surface(
                shape = RoundedCornerShape(50),
                color = chipContainer,
                contentColor = chipContent
            ) {
                Text(
                    text = chipLabel,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
            }
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = BentoMuted
            )
        }
    }
}
