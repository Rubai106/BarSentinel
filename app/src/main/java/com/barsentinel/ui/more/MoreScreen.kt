package com.barsentinel.ui.more

import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoOnTileMuted
import com.barsentinel.R
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.barsentinel.ui.components.BentoCard
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoIconChip
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustard
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoSlate
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoSurfaceMuted
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealSoft
import com.barsentinel.ui.theme.TextMuted

/**
 * More menu: a Bento grid of the screens that do not have a bottom-nav
 * tab. Envelopes and Vault live in the bottom bar, so they are not
 * repeated here as second doors to the same screens.
 */
@Composable
fun MoreScreen(
    onOpenProfile: () -> Unit,
    onOpenIncidents: () -> Unit,
    onOpenScenarios: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenBuddy: () -> Unit,
    onOpenSosHistory: () -> Unit,
    onOpenDirectory: () -> Unit,
    onOpenVenues: () -> Unit,
    onOpenNearby: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp)
            .padding(top = 14.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
            Text(
                stringResource(R.string.more_title),
                color = BentoInk,
                fontSize = 30.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(16.dp))

            // Profile is the focal tile.
            BentoCard(
                modifier = Modifier.fillMaxWidth(),
                onClick = onOpenProfile,
                containerColor = BentoTeal,
                contentColor = BentoOnTile
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .background(BentoMustard, RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.Person,
                        contentDescription = null,
                        tint = BentoMustardInk,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.profile_title),
                        color = BentoOnTile,
                        fontSize = 19.sp,
                        lineHeight = 24.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        stringResource(R.string.profile_more_sub),
                        color = BentoOnTileMuted,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                }
                Icon(
                    Icons.Filled.ChevronRight,
                    contentDescription = null,
                    tint = BentoOnTile
                )
            }
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MenuTile(
                    icon = Icons.Filled.Report,
                    title = stringResource(R.string.more_incidents),
                    subtitle = stringResource(R.string.more_incidents_sub),
                    onClick = onOpenIncidents,
                    containerColor = BentoMustard,
                    titleColor = BentoMustardInk,
                    subtitleColor = BentoMustardInk.copy(alpha = 0.8f),
                    chipColor = BentoSurface,
                    chipContentColor = BentoMustardInk,
                    modifier = Modifier.weight(1.15f).fillMaxHeight()
                )
                MenuTile(
                    icon = Icons.Filled.Shield,
                    title = stringResource(R.string.home_privacy),
                    subtitle = stringResource(R.string.more_privacy_sub),
                    onClick = onOpenPrivacy,
                    containerColor = BentoSurface,
                    titleColor = BentoInk,
                    subtitleColor = TextMuted,
                    chipColor = BentoTealSoft,
                    chipContentColor = BentoTeal,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MenuTile(
                    icon = Icons.Filled.Group,
                    title = stringResource(R.string.more_buddy),
                    subtitle = stringResource(R.string.more_buddy_sub),
                    onClick = onOpenBuddy,
                    containerColor = BentoSurface,
                    titleColor = BentoInk,
                    subtitleColor = TextMuted,
                    chipColor = BentoTealSoft,
                    chipContentColor = BentoTeal,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                MenuTile(
                    icon = Icons.Filled.WarningAmber,
                    title = stringResource(R.string.soshistory_title),
                    subtitle = stringResource(R.string.soshistory_more_sub),
                    onClick = onOpenSosHistory,
                    containerColor = BentoBrickSoft,
                    titleColor = BentoInk,
                    subtitleColor = TextMuted,
                    chipColor = BentoSurface,
                    chipContentColor = BentoBrick,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MenuTile(
                    icon = Icons.Filled.PhoneInTalk,
                    title = stringResource(R.string.more_directory),
                    subtitle = stringResource(R.string.more_directory_sub),
                    onClick = onOpenDirectory,
                    containerColor = BentoSurface,
                    titleColor = BentoInk,
                    subtitleColor = TextMuted,
                    chipColor = BentoTealSoft,
                    chipContentColor = BentoTeal,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                MenuTile(
                    icon = Icons.Filled.Place,
                    title = stringResource(R.string.more_venues),
                    subtitle = stringResource(R.string.more_venues_sub),
                    onClick = onOpenVenues,
                    containerColor = BentoMustardSoft,
                    titleColor = BentoInk,
                    subtitleColor = TextMuted,
                    chipColor = BentoSurface,
                    chipContentColor = BentoMustardInk,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }
            Spacer(modifier = Modifier.height(12.dp))

            // Nearby advocates: full-width tile, the discovery door.
            BentoCard(
                modifier = Modifier.fillMaxWidth(),
                onClick = onOpenNearby,
                containerColor = BentoTealSoft,
                contentColor = BentoInk
            ) {
                BentoIconChip(
                    icon = Icons.Filled.People,
                    containerColor = BentoSurface,
                    contentColor = BentoTeal
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.more_nearby),
                        color = BentoInk,
                        fontSize = 16.sp,
                        lineHeight = 21.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        stringResource(R.string.more_nearby_sub),
                        color = TextMuted,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp
                    )
                }
                Icon(
                    Icons.Filled.ChevronRight,
                    contentDescription = null,
                    tint = BentoTeal
                )
            }
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MenuTile(
                    icon = Icons.Filled.Science,
                    title = stringResource(R.string.more_scenarios),
                    subtitle = stringResource(R.string.more_scenarios_sub),
                    onClick = onOpenScenarios,
                    containerColor = BentoSlate,
                    titleColor = BentoOnTile,
                    subtitleColor = BentoOnTileMuted,
                    chipColor = BentoSurface,
                    chipContentColor = BentoSlate,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                MenuTile(
                    icon = Icons.Filled.Settings,
                    title = stringResource(R.string.settings_title),
                    subtitle = stringResource(R.string.more_settings_sub),
                    onClick = onOpenSettings,
                    containerColor = BentoSurface,
                    titleColor = BentoInk,
                    subtitleColor = TextMuted,
                    chipColor = BentoSurfaceMuted,
                    chipContentColor = BentoInk,
                    modifier = Modifier.weight(1.15f).fillMaxHeight()
                )
            }
        }
    }
}

@Composable
private fun MenuTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    containerColor: Color,
    titleColor: Color,
    subtitleColor: Color,
    chipColor: Color,
    chipContentColor: Color,
    modifier: Modifier = Modifier
) {
    BentoColumnCard(
        modifier = modifier.heightIn(min = 132.dp),
        onClick = onClick,
        containerColor = containerColor,
        contentColor = titleColor
    ) {
        BentoIconChip(
            icon = icon,
            containerColor = chipColor,
            contentColor = chipContentColor
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            title,
            color = titleColor,
            fontSize = 16.sp,
            lineHeight = 21.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            subtitle,
            color = subtitleColor,
            fontSize = 12.5.sp,
            lineHeight = 17.sp
        )
    }
}

