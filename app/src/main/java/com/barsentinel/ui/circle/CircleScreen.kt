package com.barsentinel.ui.circle

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Message
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import com.barsentinel.R
import com.barsentinel.ui.buddy.BuddyScreen
import com.barsentinel.ui.components.BentoIconChip
import com.barsentinel.ui.home.BroadcastDialog
import com.barsentinel.ui.home.HomeViewModel
import com.barsentinel.ui.home.HomeViewModelFactory
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoMuted
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealSoft

/**
 * Circle tab: your people in one place. A compact header carries the
 * four circle actions (Broadcast, advocates near you, scan QR, add to
 * circle); below it the existing buddy content — who is watching you,
 * requests for you, who you watch, and the trusted-contacts signpost —
 * renders unchanged.
 */
@Composable
fun CircleScreen(
    onOpenProfile: () -> Unit,
    onOpenYouContacts: () -> Unit,
    onOpenNearby: () -> Unit,
    onOpenQrScan: () -> Unit
) {
    val app = LocalContext.current.applicationContext as BarSentinelApp
    val homeViewModel: HomeViewModel = viewModel(
        factory = HomeViewModelFactory(app.container)
    )
    val contacts by homeViewModel.contacts.collectAsState()
    var showBroadcast by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground)
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .padding(horizontal = 22.dp)
                .padding(top = 14.dp, bottom = 4.dp)
        ) {
            Text(
                text = stringResource(R.string.circle_title),
                color = BentoInk,
                fontSize = 28.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = stringResource(R.string.circle_sub),
                color = BentoMuted,
                fontSize = 13.sp,
                lineHeight = 17.sp
            )
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CircleAction(
                    icon = Icons.Filled.Message,
                    label = stringResource(R.string.circle_action_broadcast),
                    iconContainer = BentoTealSoft,
                    iconContent = BentoTeal,
                    modifier = Modifier.weight(1f),
                    onClick = { showBroadcast = true }
                )
                CircleAction(
                    icon = Icons.Filled.Place,
                    label = stringResource(R.string.circle_action_nearby),
                    iconContainer = BentoMustardSoft,
                    iconContent = BentoMustardInk,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenNearby
                )
                CircleAction(
                    icon = Icons.Filled.QrCodeScanner,
                    label = stringResource(R.string.circle_action_scan),
                    iconContainer = BentoTealSoft,
                    iconContent = BentoTeal,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenQrScan
                )
                CircleAction(
                    icon = Icons.Filled.Group,
                    label = stringResource(R.string.circle_action_add),
                    iconContainer = BentoMustardSoft,
                    iconContent = BentoMustardInk,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenYouContacts
                )
            }
        }
        Box(modifier = Modifier.weight(1f)) {
            BuddyScreen(
                onOpenProfile = onOpenProfile,
                onOpenYouContacts = onOpenYouContacts
            )
        }
    }

    if (showBroadcast) {
        BroadcastDialog(
            contacts = contacts,
            onDismiss = { showBroadcast = false }
        )
    }
}

@Composable
private fun CircleAction(
    icon: ImageVector,
    label: String,
    iconContainer: Color,
    iconContent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.heightIn(min = 84.dp),
        shape = RoundedCornerShape(18.dp),
        color = BentoSurface,
        contentColor = BentoInk,
        onClick = onClick
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            BentoIconChip(
                icon = icon,
                containerColor = iconContainer,
                contentColor = iconContent
            )
            Spacer(modifier = Modifier.height(7.dp))
            Text(
                text = label,
                fontSize = 12.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
