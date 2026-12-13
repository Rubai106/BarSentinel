package com.barsentinel.ui.buddy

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Group
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import com.barsentinel.ui.components.BentoCard
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoIconChip
import com.barsentinel.ui.components.BentoPill
import com.barsentinel.ui.components.EmptyState
import com.barsentinel.ui.components.EyebrowLabel
import com.barsentinel.ui.components.ProfileAvatar
import com.barsentinel.ui.home.HomeUiState
import com.barsentinel.ui.home.HomeViewModel
import com.barsentinel.ui.home.HomeViewModelFactory
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustard
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoOnTileMuted
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary

/**
 * Buddy tab (Direction A): who is watching you, requests for you, and
 * the plans you watch — one place, real Firestore/Room state only.
 */
@Composable
fun BuddyScreen(
    onOpenProfile: () -> Unit,
    onOpenYouContacts: () -> Unit
) {
    val app = LocalContext.current.applicationContext as BarSentinelApp
    val homeViewModel: HomeViewModel = viewModel(
        factory = HomeViewModelFactory(app.container)
    )
    val homeState by homeViewModel.state.collectAsState()
    var incomingLoading by remember { mutableStateOf(true) }
    var incomingUnavailable by remember { mutableStateOf(false) }
    val nobodyWatching = when (val hs = homeState) {
        is HomeUiState.Live -> hs.buddyName.isNullOrBlank()
        is HomeUiState.Escalating -> hs.buddyName.isNullOrBlank()
        is HomeUiState.Proposed -> hs.buddyName.isNullOrBlank()
        else -> true
    }

    // Re-read the buddy acceptance on entry: a decision may have
    // landed while another tab was in front.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) homeViewModel.onResume()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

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
                stringResource(R.string.nav_buddy),
                color = BentoInk,
                fontSize = 30.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(16.dp))

            WatchingYouHero(homeState)
            Spacer(modifier = Modifier.height(20.dp))

            EyebrowLabel(stringResource(R.string.buddy_requests_for_you))
            Spacer(modifier = Modifier.height(8.dp))
            BuddyIncomingContent(
                onOpenProfile = onOpenProfile,
                onStatus = { loading, unavailable ->
                    incomingLoading = loading
                    incomingUnavailable = unavailable
                }
            )
            Spacer(modifier = Modifier.height(20.dp))

            EyebrowLabel(stringResource(R.string.buddy_you_are_watching))
            Spacer(modifier = Modifier.height(8.dp))
            BuddyWatchingContent(
                suppressLoading = incomingLoading,
                suppressUnavailable = incomingUnavailable,
                suppressEmpty = nobodyWatching
            )
            Spacer(modifier = Modifier.height(12.dp))

            // Trusted contacts also receive the SOS message; the editor
            // lives under You, this tile is the signpost.
            BentoCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = BentoMustardSoft,
                contentColor = BentoMustardInk,
                onClick = onOpenYouContacts
            ) {
                BentoIconChip(
                    icon = Icons.Filled.Group,
                    containerColor = BentoSurface,
                    contentColor = BentoMustardInk
                )
                Spacer(modifier = Modifier.width(14.dp))
                Text(
                    text = stringResource(R.string.buddy_trusted_contacts_sos),
                    color = BentoMustardInk,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    Icons.Filled.ChevronRight,
                    contentDescription = null,
                    tint = BentoMustardInk
                )
            }
        }
    }
}

/**
 * Who watches the current plan, from the same state Home shows.
 * "Watching" only when this exact version was really accepted; a
 * named buddy who has not accepted (or declined) is said plainly.
 */
@Composable
private fun WatchingYouHero(state: HomeUiState) {
    val buddyName = when (state) {
        is HomeUiState.Live -> state.buddyName
        is HomeUiState.Escalating -> state.buddyName
        is HomeUiState.Proposed -> state.buddyName
        else -> null
    }
    val acceptance = when (state) {
        is HomeUiState.Live -> state.acceptance
        is HomeUiState.Escalating -> state.acceptance
        is HomeUiState.Proposed -> state.acceptance
        else -> null
    }
    if (buddyName.isNullOrBlank()) {
        EmptyState(icon = Icons.Filled.Group, title = stringResource(R.string.buddy_nobody_watching))
        return
    }
    if (acceptance != "ACCEPTED") {
        BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = buddyName,
                color = TextPrimary,
                fontSize = 16.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (acceptance == "DECLINED") {
                    stringResource(R.string.home_buddy_declined)
                } else {
                    stringResource(R.string.home_buddy_not_accepted)
                },
                color = TextMuted,
                fontSize = 13.sp,
                lineHeight = 17.sp
            )
        }
        return
    }
    BentoColumnCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = BentoTeal,
        contentColor = BentoOnTile
    ) {
        BentoPill(
            text = stringResource(R.string.buddy_watching_you),
            containerColor = BentoMustard,
            contentColor = BentoMustardInk
        )
        Spacer(modifier = Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProfileAvatar(
                name = buddyName,
                size = 48.dp,
                containerColor = BentoSurface,
                contentColor = BentoTeal
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = buddyName,
                    color = BentoOnTile,
                    fontSize = 19.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = stringResource(R.string.home_buddy_alerted),
                    color = BentoOnTileMuted,
                    fontSize = 13.sp,
                    lineHeight = 17.sp
                )
            }
        }
    }
}
