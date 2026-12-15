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

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Group
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.barsentinel.domain.buddy.Proposal
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.BentoPill
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoMustard
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoSlate
import com.barsentinel.ui.theme.BentoSos
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoSurfaceMuted
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary
import com.barsentinel.ui.components.LoadingRow
import com.barsentinel.ui.components.MessageRow
import com.barsentinel.ui.components.FactRow
import com.barsentinel.ui.components.EmptyState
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
 * The sharing case is read from the mirror's sharingOn flag with
 * LIVE status and coordinates present (the Firestore rules only
 * allow coordinates while LIVE when sharingOn is true). Stopping
 * sharing clears the coordinates, so the live position disappears
 * with it.
 *
 * Call uses only the advocate's own phone from their profile,
 * carried on the envelope mirror the accepted buddy already reads.
 * Trusted contacts' numbers are not shared with the buddy, so
 * Message has no number to use unless a mirror written by an older
 * build still carries one. A button stays off with a plain note
 * when its number is missing. No number is invented here.
 */
@Composable
fun BuddyWatchingContent(
    suppressLoading: Boolean = false,
    suppressUnavailable: Boolean = false,
    suppressEmpty: Boolean = false
) {
    val context = LocalContext.current
    val app = context.applicationContext as BarSentinelApp
    val viewModel: BuddyWatchingViewModel = viewModel(
        factory = BuddyWatchingViewModelFactory(app.container)
    )
    val state by viewModel.state.collectAsState()
    val stateValue = state
    var mapsError by remember { mutableStateOf<UiMessage?>(null) }
    // Index watched envelopes per uid so sign-out/delete can
    // clear only this account's missed-check-in marks.
    val watchedIds = stateValue.items.map { it.proposal.envelopeId }
    LaunchedEffect(watchedIds) {
        val uid = app.container.authRepository.currentUser()?.uid
        if (uid != null) {
            val prefs = context.getSharedPreferences(
                "barsentinel_missed_checkin", Context.MODE_PRIVATE
            )
            val editor = prefs.edit()
            watchedIds.forEach { id ->
                editor.putBoolean("watched:$uid:$id", true)
            }
            editor.apply()
        }
    }

    // The notification-permission card lives once, in the requests
    // section above — not repeated here.
    Column(modifier = Modifier.fillMaxWidth()) {
    if (stateValue.isLoading) {
        if (!suppressLoading) LoadingRow(stringResource(R.string.common_loading))
    } else if (stateValue.listUnavailable) {
        if (!suppressUnavailable) {
            MessageRow(
                icon = Icons.Filled.WifiOff,
                title = stringResource(R.string.buddy_watching_unavailable),
                body = stringResource(R.string.buddy_watching_unavailable_hint),
                containerColor = BentoBrickSoft,
                contentColor = BentoBrick
            )
        }
    } else if (stateValue.items.isEmpty()) {
        if (!suppressEmpty) {
            EmptyState(icon = Icons.Filled.Group, title = stringResource(R.string.buddy_watching_none))
        }
    } else {
        // Active vs past/terminal, separated: a closed or expired
        // plan must not sit in the list posing as current cover.
        val (active, past) = stateValue.items.partition { item ->
            val status = item.mirror?.status
            status == null || status in setOf(
                "LIVE", "ESCALATING", "PROPOSED", "ACTIVE", "DRAFT"
            )
        }
        if (active.isNotEmpty()) {
            WatchingSectionBand(
                title = stringResource(R.string.buddy_watching_active_heading),
                containerColor = BentoTeal,
                contentColor = BentoOnTile
            )
            Spacer(modifier = Modifier.height(12.dp))
            active.forEach { item ->
                WatchingCard(
                    item = item,
                    nowEpochMillis = stateValue.nowEpochMillis,
                    onOpenInMaps = { lat, lng ->
                        mapsError = openInMaps(context, lat, lng)
                    }
                )
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
        if (past.isNotEmpty()) {
            WatchingSectionBand(
                title = stringResource(R.string.buddy_watching_past_heading),
                containerColor = BentoSurfaceMuted,
                contentColor = BentoSlate
            )
            Spacer(modifier = Modifier.height(12.dp))
            past.forEach { item ->
                WatchingCard(
                    item = item,
                    nowEpochMillis = stateValue.nowEpochMillis,
                    onOpenInMaps = { lat, lng ->
                        mapsError = openInMaps(context, lat, lng)
                    }
                )
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    val mapsErrorValue = mapsError
    if (mapsErrorValue != null) {
        MessageRow(icon = Icons.Filled.WarningAmber, title = mapsErrorValue.resolve(), containerColor = BentoBrickSoft, contentColor = BentoBrick)
        Spacer(modifier = Modifier.height(8.dp))
    }
    val watchingError = stateValue.error
    if (watchingError != null) {
        MessageRow(icon = Icons.Filled.WarningAmber, title = watchingError.resolve(), containerColor = BentoBrickSoft, contentColor = BentoBrick)
    }
    }
}

/** Full-width band heading a watching section, like Circle's section bands. */
@Composable
private fun WatchingSectionBand(
    title: String,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color
) {
    BentoColumnCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = containerColor,
        contentColor = contentColor
    ) {
        Text(
            text = title,
            color = contentColor,
            fontSize = 15.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.ExtraBold
        )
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
            lineHeight = 16.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .weight(1f)
                .padding(start = 8.dp),
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
    Spacer(modifier = Modifier.height(12.dp))
    Text(
        proposal.advocateName,
        color = onFocal,
        fontSize = 20.sp,
        lineHeight = 25.sp,
        fontWeight = FontWeight.ExtraBold
    )
    Spacer(modifier = Modifier.height(2.dp))
    Text(
        "${engagementLabel(proposal.envelopeType)} · ${proposal.areaLabel}",
        color = onFocalSecondary,
        fontSize = 14.sp, lineHeight = 20.sp
    )
    if (isSos) {
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            stringResource(R.string.buddy_watching_sos, proposal.advocateName),
            color = BentoOnTile,
            fontSize = 15.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.ExtraBold
        )
    } else if (isMissed) {
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            stringResource(R.string.buddy_watching_missed),
            color = BentoBrick,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Bold
        )
    }
        }
        Spacer(modifier = Modifier.height(12.dp))
        BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
            FactRow(Icons.Filled.Schedule, stringResource(R.string.buddy_watching_last_checkin), value = mirror?.lastCheckInAtEpochMillis?.let { formatLocalTime(it) } ?: stringResource(R.string.buddy_watching_not_yet), showDivider = true)
            FactRow(Icons.Filled.Timer, stringResource(R.string.buddy_watching_next_due), value = mirror?.nextCheckInDueEpochMillis?.let { formatLocalTime(it) } ?: stringResource(R.string.buddy_watching_not_yet), showDivider = true)
            Spacer(modifier = Modifier.height(12.dp))

            if (isSharingLive && lastLat != null && lastLng != null) {
                val updatedText = ageMinutes?.let {
                    if (it <= 0L) stringResource(R.string.buddy_watching_updated_just_now)
                    else stringResource(R.string.buddy_watching_updated_minutes_ago, it.toInt())
                }
                FactRow(
                    icon = Icons.Filled.LocationOn,
                    title = stringResource(R.string.buddy_location_live_label),
                    subtitle = stringResource(R.string.buddy_watching_sharing_cadence) +
                        (updatedText?.let { " · " + it } ?: ""),
                    value = stringResource(R.string.buddy_coords, lastLat, lastLng)
                )
                if (approximate) {
                    Spacer(modifier = Modifier.height(6.dp))
                    BentoPill(
                        text = stringResource(R.string.buddy_watching_approximate),
                        containerColor = BentoMustardSoft,
                        contentColor = BentoMustardInk,
                        showDot = false
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                BentoButton(
                    text = stringResource(R.string.buddy_watching_open_maps),
                    onClick = { onOpenInMaps(lastLat, lastLng) }
                )
            } else if (!showLocation) {
                // Healthy or not sharing: no location is shown, exactly
                // as before — this line is the whole location story.
                BentoPill(
                    text = stringResource(R.string.buddy_watching_no_map),
                    containerColor = BentoSurfaceMuted,
                    contentColor = BentoSlate,
                    showDot = false
                )
            } else {
                if (lastLat != null && lastLng != null) {
                    val updatedText = ageMinutes?.let {
                        if (it <= 0L) stringResource(R.string.buddy_watching_updated_just_now)
                        else stringResource(R.string.buddy_watching_updated_minutes_ago, it.toInt())
                    }
                    FactRow(
                        icon = Icons.Filled.LocationOn,
                        title = stringResource(R.string.buddy_location_last_label),
                        subtitle = updatedText,
                        value = stringResource(R.string.buddy_coords, lastLat, lastLng)
                    )
                    if (approximate) {
                        Spacer(modifier = Modifier.height(6.dp))
                        BentoPill(
                            text = stringResource(R.string.buddy_watching_approximate),
                            containerColor = BentoMustardSoft,
                            contentColor = BentoMustardInk,
                            showDot = false
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    BentoButton(
                        text = stringResource(R.string.buddy_watching_open_maps),
                        onClick = { onOpenInMaps(lastLat, lastLng) }
                    )
                } else {
                    FactRow(
                        icon = Icons.Filled.VisibilityOff,
                        title = stringResource(R.string.buddy_watching_location_unavailable)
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
private fun StatusPill(mirror: EnvelopeMirror?, isSos: Boolean, isMissed: Boolean) {
    // SOS/missed lines below carry the state; no duplicate pill.
    if (isSos || isMissed) return
    // Mustard LIVE, muted waiting/closed. (SOS/missed returned above:
    // their lines below carry the state, no duplicate pill.)
    val labelAndColors = when {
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
