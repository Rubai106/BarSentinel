package com.barsentinel.ui.home
import com.barsentinel.ui.engagementLabel
import com.barsentinel.R
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import com.barsentinel.data.local.EnvelopeEntity
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.BentoCard
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoIconChip
import com.barsentinel.ui.components.BentoPill
import com.barsentinel.ui.components.CountdownRing
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustard
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealSoft
import com.barsentinel.ui.theme.TextFaint
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Home screen (spec §11), from real Room data only: one teal focal tile
 * carrying the current status and its one action, then the real vault
 * and saved-envelope counts. SOS lives on the live envelope's detail
 * screen, not on Home, so it always acts on a live plan.
 */
@Composable
fun HomeScreen(
    onStartEnvelope: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenVault: () -> Unit,
    onOpenEnvelopes: () -> Unit,
    onOpenEnvelope: (String) -> Unit,
    onSignOut: () -> Unit
) {
    val app = LocalContext.current.applicationContext as BarSentinelApp
    val viewModel: HomeViewModel = viewModel(factory = HomeViewModelFactory(app.container))
    val state by viewModel.state.collectAsState()
    val vaultCount by viewModel.vaultCount.collectAsState()
    val envelopeCount by viewModel.envelopeCount.collectAsState()
    val fontScale = LocalDensity.current.fontScale

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(top = 14.dp, bottom = 24.dp)
                // Wide screens (600dp+): keep the tiles at a readable
                // width instead of stretching them edge to edge.
                .widthIn(max = 560.dp)
                .align(Alignment.TopCenter)
        ) {
            Text(
                text = "BarSentinel",
                color = BentoInk,
                fontSize = 28.sp,
                fontWeight = FontWeight.ExtraBold
            )

            when (val current = state) {
                HomeUiState.Loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 64.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = BentoTeal)
                    }
                }
                is HomeUiState.NoEnvelope -> NoEnvelopeContent(
                    draftCount = current.draftCount,
                    onStartEnvelope = onStartEnvelope
                )
                is HomeUiState.Proposed -> ProposedContent(
                    envelope = current.envelope,
                    buddyLabel = current.buddyLabel,
                    onOpenEnvelope = { onOpenEnvelope(current.envelope.id) }
                )
                is HomeUiState.Live -> LiveContent(
                    envelope = current.envelope,
                    minutesLeft = current.minutesLeft,
                    fractionLeft = current.fractionLeft,
                    checkInCurrent = current.checkInCurrent,
                    checkInTotal = current.checkInTotal,
                    buddyLabel = current.buddyLabel,
                    onOpenEnvelope = { onOpenEnvelope(current.envelope.id) }
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            // Side by side only when the text column fits: below ~500dp the
            // titles clip — "Envelopes" is wider than its ~55dp column at
            // 400dp — so the tiles stack. Large text stacks at any width.
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                if (maxWidth < 500.dp || fontScale > 1.3f) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        VaultTile(
                            vaultCount = vaultCount,
                            onClick = onOpenVault,
                            modifier = Modifier.fillMaxWidth()
                        )
                        EnvelopesTile(
                            envelopeCount = envelopeCount,
                            onClick = onOpenEnvelopes,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        VaultTile(
                            vaultCount = vaultCount,
                            onClick = onOpenVault,
                            modifier = Modifier.weight(1f)
                        )
                        EnvelopesTile(
                            envelopeCount = envelopeCount,
                            onClick = onOpenEnvelopes,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            HomeFooter(onOpenPrivacy = onOpenPrivacy, onSignOut = onSignOut)
        }
    }
}

@Composable
private fun NoEnvelopeContent(
    draftCount: Int,
    onStartEnvelope: () -> Unit
) {
    Spacer(modifier = Modifier.height(16.dp))
    BentoColumnCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = BentoTeal,
        contentColor = Color.White
    ) {
        BentoPill(
            text = stringResource(R.string.home_no_live).uppercase(),
            containerColor = BentoMustard,
            contentColor = BentoMustardInk
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.home_no_live_hint),
            color = Color.White,
            fontSize = 28.sp,
            lineHeight = 34.sp,
            fontWeight = FontWeight.ExtraBold
        )
        if (draftCount > 0) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = if (draftCount == 1) {
                    stringResource(R.string.home_draft_one)
                } else {
                    stringResource(R.string.home_drafts_many, draftCount)
                },
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(18.dp))
        BentoButton(
            text = stringResource(R.string.home_start_envelope),
            onClick = onStartEnvelope,
            containerColor = BentoSurface,
            contentColor = BentoTeal
        )
    }
}

@Composable
private fun ProposedContent(
    envelope: EnvelopeEntity,
    buddyLabel: String?,
    onOpenEnvelope: () -> Unit
) {
    Spacer(modifier = Modifier.height(16.dp))
    BentoColumnCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = BentoTeal,
        contentColor = Color.White
    ) {
        BentoPill(
            text = stringResource(R.string.home_proposed).uppercase(),
            containerColor = BentoMustardSoft,
            contentColor = BentoMustardInk
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "${engagementLabel(envelope.type)} · ${envelope.areaLabel}",
            color = Color.White,
            fontSize = 26.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = formatSchedule(envelope.startEpochMillis, envelope.expectedEndEpochMillis),
            color = Color.White.copy(alpha = 0.85f),
            fontSize = 14.sp
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(
                R.string.home_buddy,
                buddyLabel ?: stringResource(R.string.home_no_buddy)
            ),
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = stringResource(R.string.home_no_acceptance),
            color = Color.White.copy(alpha = 0.85f),
            fontSize = 13.sp
        )
        Spacer(modifier = Modifier.height(18.dp))
        BentoButton(
            text = stringResource(R.string.home_open_envelope),
            onClick = onOpenEnvelope,
            containerColor = BentoSurface,
            contentColor = BentoTeal
        )
    }
}

@Composable
private fun LiveContent(
    envelope: EnvelopeEntity,
    minutesLeft: Int,
    fractionLeft: Float,
    checkInCurrent: Int,
    checkInTotal: Int,
    buddyLabel: String?,
    onOpenEnvelope: () -> Unit
) {
    val fontScale = LocalDensity.current.fontScale
    Spacer(modifier = Modifier.height(16.dp))
    BentoColumnCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = BentoTeal,
        contentColor = Color.White
    ) {
        BentoPill(
            text = stringResource(R.string.status_live),
            containerColor = BentoMustard,
            contentColor = BentoMustardInk
        )
        Spacer(modifier = Modifier.height(16.dp))
        if (fontScale > 1.3f) {
            // At 200% font scale the title alone is wider than the text
            // column beside the ring, so it clips. Stack the ring above
            // the text and give the text the full tile width.
            CountdownRing(
                minutesLeft = minutesLeft,
                fractionLeft = fractionLeft,
                modifier = Modifier.align(Alignment.CenterHorizontally),
                progressColor = BentoMustard,
                trackColor = Color.White.copy(alpha = 0.35f),
                contentColor = Color.White,
                mutedContentColor = Color.White.copy(alpha = 0.85f)
            )
            Spacer(modifier = Modifier.height(12.dp))
            LiveTileText(
                envelope = envelope,
                checkInCurrent = checkInCurrent,
                checkInTotal = checkInTotal,
                buddyLabel = buddyLabel,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CountdownRing(
                    minutesLeft = minutesLeft,
                    fractionLeft = fractionLeft,
                    progressColor = BentoMustard,
                    trackColor = Color.White.copy(alpha = 0.35f),
                    contentColor = Color.White,
                    mutedContentColor = Color.White.copy(alpha = 0.85f)
                )
                Spacer(modifier = Modifier.width(16.dp))
                LiveTileText(
                    envelope = envelope,
                    checkInCurrent = checkInCurrent,
                    checkInTotal = checkInTotal,
                    buddyLabel = buddyLabel,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Spacer(modifier = Modifier.height(18.dp))
        BentoButton(
            text = stringResource(R.string.home_open_envelope),
            onClick = onOpenEnvelope,
            containerColor = BentoSurface,
            contentColor = BentoTeal
        )
    }
}

@Composable
private fun LiveTileText(
    envelope: EnvelopeEntity,
    checkInCurrent: Int,
    checkInTotal: Int,
    buddyLabel: String?,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        // The mustard LIVE pill above carries the state; the headline is
        // the engagement itself, not a second statement of "live".
        Text(
            text = "${engagementLabel(envelope.type)} · ${envelope.areaLabel}",
            color = Color.White,
            fontSize = 20.sp,
            lineHeight = 25.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(
                R.string.home_checkin_progress,
                checkInCurrent,
                checkInTotal,
                envelope.intervalMinutes
            ),
            color = Color.White.copy(alpha = 0.85f),
            fontSize = 13.sp
        )
        Spacer(modifier = Modifier.height(10.dp))
        CheckInDots(
            total = checkInTotal,
            current = checkInCurrent
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(
                R.string.home_buddy,
                buddyLabel ?: stringResource(R.string.home_no_buddy)
            ),
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CheckInDots(total: Int, current: Int) {
    // FlowRow, not Row: the dot count is duration / interval and unbounded
    // (16 dots need 521dp); a Row spills past the tile on every width.
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        repeat(total) { index ->
            val color = when {
                index < current - 1 -> Color.White
                index == current - 1 -> BentoMustard
                else -> Color.White.copy(alpha = 0.3f)
            }
            Box(
                modifier = Modifier
                    .size(width = 26.dp, height = 6.dp)
                    .background(color, RoundedCornerShape(50))
            )
        }
    }
}

@Composable
private fun VaultTile(
    vaultCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    CountTile(
        icon = Icons.Filled.Lock,
        title = stringResource(R.string.home_vault_title),
        subtitle = stringResource(R.string.home_vault_items, vaultCount),
        onClick = onClick,
        modifier = modifier,
        containerColor = BentoMustard,
        titleColor = BentoMustardInk,
        subtitleColor = BentoMustardInk,
        chipContainerColor = BentoSurface,
        chipContentColor = BentoMustardInk,
        chevronColor = BentoMustardInk
    )
}

@Composable
private fun EnvelopesTile(
    envelopeCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    CountTile(
        icon = Icons.Filled.History,
        title = stringResource(R.string.home_envelopes_title),
        subtitle = stringResource(R.string.home_envelopes_saved, envelopeCount),
        onClick = onClick,
        modifier = modifier,
        containerColor = BentoSurface,
        titleColor = TextPrimary,
        subtitleColor = TextMuted,
        chipContainerColor = BentoTealSoft,
        chipContentColor = BentoTeal,
        chevronColor = TextFaint
    )
}

@Composable
private fun CountTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier,
    containerColor: Color,
    titleColor: Color,
    subtitleColor: Color,
    chipContainerColor: Color,
    chipContentColor: Color,
    chevronColor: Color
) {
    BentoCard(
        modifier = modifier,
        onClick = onClick,
        containerColor = containerColor,
        contentColor = titleColor
    ) {
        BentoIconChip(
            icon = icon,
            containerColor = chipContainerColor,
            contentColor = chipContentColor
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = titleColor,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = subtitle,
                color = subtitleColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Icon(
            Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = chevronColor
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeFooter(onOpenPrivacy: () -> Unit, onSignOut: () -> Unit) {
    // FlowRow, not Row: at 200% font scale the two buttons are wider than
    // the screen and a Row clips them; here they wrap onto two centred lines.
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center
    ) {
        TextButton(onClick = onOpenPrivacy) {
            Text(stringResource(R.string.home_privacy), color = TextMuted, fontSize = 14.sp)
        }
        TextButton(onClick = onSignOut) {
            Text(stringResource(R.string.home_sign_out), color = TextMuted, fontSize = 14.sp)
        }
    }
}

private fun formatSchedule(startEpochMillis: Long, endEpochMillis: Long): String {
    val format = SimpleDateFormat("d MMM, h:mm a", Locale.getDefault())
    return "${format.format(Date(startEpochMillis))} – ${format.format(Date(endEpochMillis))}"
}
