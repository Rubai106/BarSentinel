package com.barsentinel.ui.more
import com.barsentinel.R
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.barsentinel.ui.components.GlassCard
import com.barsentinel.ui.theme.Gold
import com.barsentinel.ui.theme.GoldGlass
import com.barsentinel.ui.theme.Navy700
import com.barsentinel.ui.theme.Navy800
import com.barsentinel.ui.theme.Navy900
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary

/**
 * More menu: the screens that do not have a bottom-nav tab. Every row
 * leads somewhere real.
 */
@Composable
fun MoreScreen(
    onOpenProfile: () -> Unit,
    onOpenEnvelopes: () -> Unit,
    onOpenVault: () -> Unit,
    onOpenIncidents: () -> Unit,
    onOpenScenarios: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenBuddy: () -> Unit,
    onOpenSosHistory: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Navy700, Navy800, Navy900)))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp)
            .padding(top = 14.dp, bottom = 24.dp)
    ) {
        Text(
            stringResource(R.string.more_title),
            color = TextPrimary,
            fontSize = 26.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(modifier = Modifier.height(16.dp))
        MenuRow(
            icon = Icons.Filled.Person,
            title = stringResource(R.string.profile_title),
            subtitle = stringResource(R.string.profile_more_sub),
            onClick = onOpenProfile
        )
        Spacer(modifier = Modifier.height(10.dp))
        MenuRow(
            icon = Icons.Filled.History,
            title = stringResource(R.string.home_envelopes_title),
            subtitle = stringResource(R.string.more_envelopes_sub),
            onClick = onOpenEnvelopes
        )
        Spacer(modifier = Modifier.height(10.dp))
        MenuRow(
            icon = Icons.Filled.Lock,
            title = stringResource(R.string.home_vault_title),
            subtitle = stringResource(R.string.more_vault_sub),
            onClick = onOpenVault
        )
        Spacer(modifier = Modifier.height(10.dp))
        MenuRow(
            icon = Icons.Filled.Report,
            title = stringResource(R.string.more_incidents),
            subtitle = stringResource(R.string.more_incidents_sub),
            onClick = onOpenIncidents
        )
        Spacer(modifier = Modifier.height(10.dp))
        MenuRow(
            icon = Icons.Filled.Science,
            title = stringResource(R.string.more_scenarios),
            subtitle = stringResource(R.string.more_scenarios_sub),
            onClick = onOpenScenarios
        )
        Spacer(modifier = Modifier.height(10.dp))
        MenuRow(
            icon = Icons.Filled.Shield,
            title = stringResource(R.string.home_privacy),
            subtitle = stringResource(R.string.more_privacy_sub),
            onClick = onOpenPrivacy
        )
        Spacer(modifier = Modifier.height(10.dp))
        MenuRow(
            icon = Icons.Filled.Group,
            title = stringResource(R.string.more_buddy),
            subtitle = stringResource(R.string.more_buddy_sub),
            onClick = onOpenBuddy
        )
        Spacer(modifier = Modifier.height(10.dp))
        MenuRow(
            icon = Icons.Filled.WarningAmber,
            title = stringResource(R.string.soshistory_title),
            subtitle = stringResource(R.string.soshistory_more_sub),
            onClick = onOpenSosHistory
        )
        Spacer(modifier = Modifier.height(10.dp))
        MenuRow(
            icon = Icons.Filled.Settings,
            title = stringResource(R.string.settings_title),
            subtitle = stringResource(R.string.more_settings_sub),
            onClick = onOpenSettings
        )
    }
}

@Composable
private fun MenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    GlassCard(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .background(GoldGlass, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = Gold, modifier = Modifier.size(22.dp))
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = TextMuted, fontSize = 12.5.sp)
        }
        Icon(
            Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = TextSecondary
        )
    }
}
