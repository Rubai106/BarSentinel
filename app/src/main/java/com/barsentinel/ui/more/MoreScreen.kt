package com.barsentinel.ui.more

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
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.barsentinel.ui.components.GlassCard
import com.barsentinel.ui.theme.Gold
import com.barsentinel.ui.theme.GoldGlass
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary

/**
 * More menu: the screens that do not have a bottom-nav tab. Rows that
 * lead somewhere real navigate; Settings is labelled as not built yet
 * and opens its honest placeholder screen.
 */
@Composable
fun MoreScreen(
    onOpenEnvelopes: () -> Unit,
    onOpenVault: () -> Unit,
    onOpenIncidents: () -> Unit,
    onOpenScenarios: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp)
            .padding(top = 14.dp, bottom = 24.dp)
    ) {
        Text(
            "More",
            color = TextPrimary,
            fontSize = 26.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(modifier = Modifier.height(16.dp))
        MenuRow(
            icon = Icons.Filled.History,
            title = "Envelopes",
            subtitle = "Proposed, live and closed",
            onClick = onOpenEnvelopes
        )
        Spacer(modifier = Modifier.height(10.dp))
        MenuRow(
            icon = Icons.Filled.Lock,
            title = "Evidence vault",
            subtitle = "Photos and notes, hashed at capture",
            onClick = onOpenVault
        )
        Spacer(modifier = Modifier.height(10.dp))
        MenuRow(
            icon = Icons.Filled.Report,
            title = "Incident reports",
            subtitle = "Kept on this phone, never sent",
            onClick = onOpenIncidents
        )
        Spacer(modifier = Modifier.height(10.dp))
        MenuRow(
            icon = Icons.Filled.Science,
            title = "Scenario tester",
            subtitle = "33 compiler cases",
            onClick = onOpenScenarios
        )
        Spacer(modifier = Modifier.height(10.dp))
        MenuRow(
            icon = Icons.Filled.Shield,
            title = "Privacy centre",
            subtitle = "What the app does with your data",
            onClick = onOpenPrivacy
        )
        Spacer(modifier = Modifier.height(10.dp))
        MenuRow(
            icon = Icons.Filled.Settings,
            title = "Settings",
            subtitle = "Not built yet",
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
