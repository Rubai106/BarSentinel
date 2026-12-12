package com.barsentinel.ui.buddy

import com.barsentinel.ui.theme.BentoOnTile

import com.barsentinel.ui.formatAppDateTime
import com.barsentinel.ui.tierLabel
import com.barsentinel.ui.statusLabel
import com.barsentinel.ui.resolve
import com.barsentinel.ui.engagementLabel
import com.barsentinel.ui.UiMessage
import com.barsentinel.R
import androidx.compose.ui.res.stringResource

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.buddy.BuddyListState
import com.barsentinel.domain.buddy.EnvelopeMirror
import com.barsentinel.domain.buddy.MissedCheckIn
import com.barsentinel.domain.buddy.SosPresentation
import com.barsentinel.domain.location.LocationSharing
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.barsentinel.domain.buddy.Proposal
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.BentoPill
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoMustard
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoSlate
import com.barsentinel.ui.theme.BentoSos
import com.barsentinel.ui.theme.BentoSosDeep
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoSurfaceMuted
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One envelope I watch: the accepted proposal, its live mirror, and its grace. */
data class WatchingItem(
    val proposal: Proposal,
    val mirror: EnvelopeMirror? = null
) {
    /** Grace from Firestore only (proposal, then mirror). */
    val graceMinutes: Int get() = MissedCheckIn.graceFor(proposal, mirror)
}

/** Envelopes I watch: live status, with location only when something is wrong. */
data class BuddyWatchingUiState(
    val isLoading: Boolean = true,
    val items: List<WatchingItem> = emptyList(),
    /**
     * True when the list could not be loaded at all — offline with
     * nothing cached, or the listener failed. Distinct from watching
     * nothing: the screen says "couldn't load", never "you watch
     * nothing", for a list it never saw.
     */
    val listUnavailable: Boolean = false,
    val nowEpochMillis: Long = System.currentTimeMillis(),
    val error: UiMessage? = null
)

class BuddyWatchingViewModel(container: AppContainer) : ViewModel() {

    private val authRepository = container.authRepository
    private val buddyRepository = container.buddyRepository

    private val _state = MutableStateFlow(BuddyWatchingUiState())
    val state: StateFlow<BuddyWatchingUiState> = _state.asStateFlow()

    /** Live mirror collectors, one per watched envelope. */
    private val mirrorJobs = mutableMapOf<String, Job>()

    init {
        viewModelScope.launch {
            val uid = authRepository.currentUser()?.uid
            if (uid == null) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        error = UiMessage.Res(R.string.buddy_watching_sign_in)
                    )
                }
                return@launch
            }
            buddyRepository.observeWatching(uid).collect { update ->
                val currentProposals = when (update) {
                    BuddyListState.Loading -> {
                        _state.update { it.copy(isLoading = true) }
                        return@collect
                    }
                    is BuddyListState.Loaded -> {
                        _state.update { it.copy(listUnavailable = false) }
                        update.proposals
                    }
                    BuddyListState.Unavailable -> {
                        _state.update { it.copy(isLoading = false, listUnavailable = true) }
                        return@collect
                    }
                }
                val currentIds = currentProposals.map { proposal -> proposal.envelopeId }.toSet()
                val staleIds = mirrorJobs.keys - currentIds
                staleIds.forEach { staleId ->
                    mirrorJobs.remove(staleId)?.cancel()
                }
                val previousItems = _state.value.items
                _state.update {
                    it.copy(
                        isLoading = false,
                        items = currentProposals.map { proposal ->
                            val previous = previousItems.firstOrNull { item ->
                                item.proposal.envelopeId == proposal.envelopeId
                            }
                            WatchingItem(
                                proposal = proposal,
                                mirror = previous?.mirror
                            )
                        }
                    )
                }
                currentProposals.forEach { proposal ->
                    if (!mirrorJobs.containsKey(proposal.envelopeId)) {
                        mirrorJobs[proposal.envelopeId] = viewModelScope.launch {
                            buddyRepository.observeMirror(proposal.envelopeId).collect { mirror ->
                                val mirrorValue = mirror
                                updateItem(proposal.envelopeId) { item ->
                                    item.copy(mirror = mirrorValue)
                                }
                            }
                        }
                    }
                }
            }
        }
        viewModelScope.launch {
            while (true) {
                delay(60_000L)
                _state.update { it.copy(nowEpochMillis = System.currentTimeMillis()) }
            }
        }
    }

    private fun updateItem(envelopeId: String, transform: (WatchingItem) -> WatchingItem) {
        _state.update { stateValue ->
            stateValue.copy(
                items = stateValue.items.map { item ->
                    if (item.proposal.envelopeId == envelopeId) transform(item) else item
                }
            )
        }
    }
}

class BuddyWatchingViewModelFactory(
    private val container: AppContainer
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(BuddyWatchingViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return BuddyWatchingViewModel(container) as T
    }
}

/**
 * Buddy watching (spec §11, screen 7). Real Firestore data only: the
 * proposals I accepted, each with its live status mirror.
 *
 * While healthy the screen shows status only — no map, no location.
 * Location appears in two cases, and only from the mirror:
 * - a check-in is missed or SOS fired (the existing rule), or
 * - the advocate is sharing live location for this live envelope.
 * The mirror carries no sharingOn field in the app model, so the
 * sharing case is read as LIVE status with coordinates present: the
 * Firestore rules only allow coordinates while LIVE when sharingOn
 * is true, so a LIVE mirror with coordinates can only be a live
 * share. Stopping sharing clears the coordinates, so the live
 * position disappears with it.
 *
 * Call / Message use only numbers the users typed themselves: the
 * advocate's phone from their profile and the advocate's first
 * trusted contact other than the buddy, both carried on the envelope
 * mirror the accepted buddy already reads. A button stays off with
 * a plain note when its number is missing. No number is invented here.
 */
@Composable
fun BuddyWatchingScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as BarSentinelApp
    val viewModel: BuddyWatchingViewModel = viewModel(
        factory = BuddyWatchingViewModelFactory(app.container)
    )
    val state by viewModel.state.collectAsState()
    val stateValue = state

    var notificationsGranted by remember {
        mutableStateOf(hasNotificationPermission(context))
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationsGranted = granted
    }
    var mapsError by remember { mutableStateOf<UiMessage?>(null) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsGranted = hasNotificationPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground)
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back), tint = TextPrimary)
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .align(Alignment.CenterHorizontally)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(
                stringResource(R.string.buddy_watching_title),
                color = TextPrimary,
                fontSize = 28.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                stringResource(R.string.buddy_watching_subtitle),
                color = TextMuted,
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.height(16.dp))

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationsGranted) {
                BentoColumnCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = BentoMustard,
                    contentColor = BentoMustardInk
                ) {
                    Text(
                        stringResource(R.string.buddy_watching_notify),
                        color = BentoMustardInk,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    BentoButton(
                        text = stringResource(R.string.buddy_watching_allow_notify),
                        onClick = {
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        },
                        containerColor = BentoSurface,
                        contentColor = BentoMustardInk
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            if (stateValue.isLoading) {
                Text(stringResource(R.string.common_loading), color = TextSecondary, fontSize = 14.sp)
            } else if (stateValue.listUnavailable) {
                BentoColumnCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = BentoBrickSoft
                ) {
                    Text(
                        stringResource(R.string.buddy_watching_unavailable),
                        color = TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.buddy_watching_unavailable_hint),
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                }
            } else if (stateValue.items.isEmpty()) {
                BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.buddy_watching_none),
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.buddy_watching_none_hint),
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                }
            } else {
                stateValue.items.forEach { item ->
                    WatchingCard(
                        item = item,
                        nowEpochMillis = stateValue.nowEpochMillis,
                        onOpenInMaps = { lat, lng ->
                            mapsError = openInMaps(context, lat, lng)
                        }
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                }
            }

            val mapsErrorValue = mapsError
            if (mapsErrorValue != null) {
                Text(mapsErrorValue.resolve(), color = BentoBrick, fontSize = 13.sp)
                Spacer(modifier = Modifier.height(8.dp))
            }
            val watchingError = stateValue.error
            if (watchingError != null) {
                Text(watchingError.resolve(), color = BentoBrick, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun WatchingCard(
    item: WatchingItem,
    nowEpochMillis: Long,
    onOpenInMaps: (Double, Double) -> Unit
) {
    val proposal = item.proposal
    val mirror = item.mirror
    val isSos = SosPresentation.isActiveSos(mirror)
    val isMissed = mirror != null && MissedCheckIn.isMissed(proposal, mirror, nowEpochMillis)
    val showLocation = SosPresentation.shouldShowSosLocation(mirror) || isMissed
    val lastLat = mirror?.lastKnownLat
    val lastLng = mirror?.lastKnownLng
    val isSharingLive = mirror?.status == "LIVE" && mirror.sharingOn == true &&
        lastLat != null && lastLng != null && !showLocation
    val ageMinutes = LocationSharing.ageMinutes(
        mirror?.locationUpdatedAtEpochMillis, nowEpochMillis
    )
    val approximate = LocationSharing.isApproximate(mirror?.locationAccuracyMeters)
    val isLive = mirror?.status == "LIVE"

    // One focal tile per state: saturated red only for SOS, brick-soft
    // for a missed check-in, teal with a mustard LIVE pill while live,
    // plain white while waiting or closed.
    val focalColor = when {
        isSos -> BentoSos
        isMissed -> BentoBrickSoft
        isLive -> BentoTeal
        else -> BentoSurface
    }
    val onFocal = if (isSos || isLive) BentoOnTile else TextPrimary
    val onFocalSecondary = if (isSos || isLive) BentoOnTile else TextSecondary

    Column(modifier = Modifier.fillMaxWidth()) {
        BentoColumnCard(
            modifier = Modifier.fillMaxWidth(),
            containerColor = focalColor,
            contentColor = onFocal
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusPill(mirror = mirror, isSos = isSos, isMissed = isMissed)
                Text(
                    tierLabel(proposal.tier),
                    color = onFocalSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 8.dp),
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                proposal.advocateName,
                color = onFocal,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                "${engagementLabel(proposal.envelopeType)} · ${proposal.areaLabel}",
                color = onFocalSecondary,
                fontSize = 14.sp
            )
            if (isSos) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    stringResource(R.string.buddy_watching_sos, proposal.advocateName),
                    color = BentoOnTile,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            } else if (isMissed) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    stringResource(R.string.buddy_watching_missed),
                    color = BentoBrick,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
            WatchingRow(stringResource(R.string.buddy_watching_last_checkin), mirror?.lastCheckInAtEpochMillis?.let { formatLocalTime(it) } ?: stringResource(R.string.buddy_watching_not_yet))
            WatchingRow(stringResource(R.string.buddy_watching_next_due), mirror?.nextCheckInDueEpochMillis?.let { formatLocalTime(it) } ?: stringResource(R.string.buddy_watching_not_yet))
            Spacer(modifier = Modifier.height(12.dp))

            if (isSharingLive && lastLat != null && lastLng != null) {
                Text(
                    stringResource(R.string.buddy_watching_live_sharing),
                    color = BentoTeal,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    stringResource(R.string.buddy_watching_live_location, lastLat, lastLng),
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    stringResource(R.string.buddy_watching_sharing_cadence),
                    color = TextMuted,
                    fontSize = 13.sp
                )
                if (ageMinutes != null) {
                    Text(
                        if (ageMinutes <= 0L) {
                            stringResource(R.string.buddy_watching_updated_just_now)
                        } else {
                            stringResource(
                                R.string.buddy_watching_updated_minutes_ago,
                                ageMinutes.toInt()
                            )
                        },
                        color = TextMuted, fontSize = 13.sp
                    )
                }
                if (approximate) {
                    Text(
                        stringResource(R.string.buddy_watching_approximate),
                        color = TextMuted, fontSize = 13.sp
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                BentoButton(
                    text = stringResource(R.string.buddy_watching_open_maps),
                    onClick = { onOpenInMaps(lastLat, lastLng) }
                )
            } else if (!showLocation) {
                // Healthy or not sharing: no location is shown, exactly
                // as before — this line is the whole location story.
                Text(
                    stringResource(R.string.buddy_watching_no_map),
                    color = TextMuted,
                    fontSize = 13.sp
                )
            } else {
                if (lastLat != null && lastLng != null) {
                    Text(
                        stringResource(R.string.buddy_watching_last_location, lastLat, lastLng),
                        color = TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (ageMinutes != null) {
                        Text(
                            if (ageMinutes <= 0L) {
                                stringResource(R.string.buddy_watching_updated_just_now)
                            } else {
                                stringResource(
                                    R.string.buddy_watching_updated_minutes_ago,
                                    ageMinutes.toInt()
                                )
                            },
                            color = TextMuted, fontSize = 13.sp
                        )
                    }
                    if (approximate) {
                        Text(
                            stringResource(R.string.buddy_watching_approximate),
                            color = TextMuted, fontSize = 13.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    BentoButton(
                        text = stringResource(R.string.buddy_watching_open_maps),
                        onClick = { onOpenInMaps(lastLat, lastLng) }
                    )
                } else {
                    Text(
                        stringResource(R.string.buddy_watching_location_unavailable),
                        color = TextSecondary,
                        fontSize = 14.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            BuddyContactActions(
                advocatePhone = mirror?.advocatePhone,
                trustedContactPhone = mirror?.trustedContactPhone,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun WatchingRow(label: String, value: String) {
    // Both sides share the row equally: the label wraps inside its half
    // and the value wraps right-aligned inside its half. An unweighted
    // value would take its full width first and crush a long Bangla
    // label (or a 200% font scale) into a sliver.
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            label,
            color = TextMuted,
            fontSize = 14.sp,
            modifier = Modifier.weight(1f)
        )
        Text(
            value,
            color = TextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.End
        )
    }
}

@Composable
private fun StatusPill(mirror: EnvelopeMirror?, isSos: Boolean, isMissed: Boolean) {
    // Mustard LIVE, white SOS, brick missed, muted waiting/closed.
    val labelAndColors = when {
        isSos -> Triple(
            stringResource(R.string.buddy_watching_status_sos),
            BentoSurface,
            BentoSosDeep
        )
        isMissed -> Triple(
            stringResource(R.string.buddy_watching_status_missed),
            BentoBrick,
            BentoOnTile
        )
        mirror == null -> Triple(
            stringResource(R.string.buddy_watching_status_waiting),
            BentoSurfaceMuted,
            BentoSlate
        )
        mirror.status == "LIVE" -> Triple(
            stringResource(R.string.status_live),
            BentoMustard,
            BentoMustardInk
        )
        mirror.status == "CLOSED_SAFE" -> Triple(
            stringResource(R.string.status_closed_safe),
            BentoSurfaceMuted,
            BentoSlate
        )
        else -> Triple(
            statusLabel(mirror.status),
            BentoSurfaceMuted,
            BentoSlate
        )
    }
    BentoPill(
        text = labelAndColors.first,
        containerColor = labelAndColors.second,
        contentColor = labelAndColors.third
    )
}

private fun hasNotificationPermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
    return ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS
    ) == PackageManager.PERMISSION_GRANTED
}

/** Returns an error message when no maps app can open the location, null on success. */
private fun openInMaps(context: Context, lat: Double, lng: Double): UiMessage? {
    val uri = Uri.parse("geo:$lat,$lng?q=$lat,$lng")
    val intent = Intent(Intent.ACTION_VIEW, uri)
    return try {
        context.startActivity(intent)
        null
    } catch (e: Exception) {
        UiMessage.Res(R.string.buddy_watching_maps_error)
    }
}

@Composable
private fun formatLocalTime(epochMillis: Long): String = formatAppDateTime(epochMillis)
