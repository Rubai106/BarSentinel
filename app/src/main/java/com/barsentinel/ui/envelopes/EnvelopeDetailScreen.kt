package com.barsentinel.ui.envelopes

import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoOnTileMuted

import com.barsentinel.ui.formatAppDateTime
import com.barsentinel.ui.venueLabel
import com.barsentinel.ui.tierLabel
import com.barsentinel.ui.resolve
import com.barsentinel.ui.eventTypeLabel
import com.barsentinel.ui.engagementLabel
import com.barsentinel.ui.UiMessage
import com.barsentinel.R
import androidx.compose.ui.res.stringResource

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.core.content.ContextCompat
import com.barsentinel.data.buddy.LocationMirrorWriter
import com.barsentinel.data.buddy.LocationSharingScheduler
import com.barsentinel.data.location.LocationSharingServiceController
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner
import com.barsentinel.data.local.LocationSharingStore
import com.barsentinel.ui.theme.BentoSurfaceMuted
import com.barsentinel.ui.theme.BentoTealSoft
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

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
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import com.barsentinel.data.local.ContactEntity
import com.barsentinel.data.local.EnvelopeEntity
import com.barsentinel.data.local.TimelineEventEntity
import com.barsentinel.domain.buddy.EnvelopeMirror
import com.barsentinel.domain.buddy.PhoneNormalization
import com.barsentinel.domain.buddy.ProposalStatus
import com.barsentinel.domain.envelope.EnvelopeLifecycle
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoPill
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoBorder
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoMustard
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoSlate
import com.barsentinel.ui.theme.BentoSos
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealDeep
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary

/**
 * Envelope detail (Feature 1). Real data only, from Room: latest version,
 * buddy, check-ins, recent timeline. A status-led focal tile heads the
 * screen; schedule, buddy, check-ins, timeline, location and actions sit
 * in grouped white tiles below. Buttons follow the envelope status.
 */
@Composable
fun EnvelopeDetailScreen(
    envelopeId: String,
    onBack: () -> Unit,
    onOpenTimeline: (String) -> Unit,
    onReportChange: (String) -> Unit,
    onReportIncident: (String) -> Unit,
    onOpenSos: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as BarSentinelApp
    val viewModel: EnvelopeDetailViewModel = viewModel(
        factory = EnvelopeDetailViewModelFactory(
            app.container, envelopeId, context.applicationContext
        )
    )
    val state by viewModel.state.collectAsState()
    var showGoLiveWarning by remember { mutableStateOf(false) }
    val envelope = state.envelope

    // Live location sharing (feature-list #9): a per-envelope switch,
    // default off, stored locally in LocationSharingStore. Enabling
    // writes one fresh fix to the mirror at once and schedules the
    // 15-minute refresher; disabling clears the mirror.
    val scope = rememberCoroutineScope()
    val sharingStore = remember { LocationSharingStore(context.applicationContext) }
    val mirrorWriter = remember { LocationMirrorWriter(context.applicationContext) }
    var sharingOn by remember { mutableStateOf(false) }
    var sharingPending by remember { mutableStateOf(false) }
    var sharingError by remember { mutableStateOf<String?>(null) }
    var approximateOnly by remember { mutableStateOf(false) }
    var pendingEnableSharing by remember { mutableStateOf(false) }
    var showLocationRationale by remember { mutableStateOf(false) }
    var locationPermissionDenied by remember { mutableStateOf(false) }
    val sharingFailedText = stringResource(R.string.location_sharing_failed)
    val serviceFailedText = stringResource(R.string.location_sharing_service_failed)

    fun refreshPermissionState() {
        val fine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        approximateOnly = !fine && coarse
        // Revocation while sharing must surface, not just a denied
        // rationale: sharing on + no permission = denied, shown with
        // the app-settings route. Never-asked + not sharing stays
        // quiet.
        locationPermissionDenied = if (fine || coarse) {
            false
        } else {
            sharingStore.isSharingOn(envelopeId) || locationPermissionDenied
        }
    }

    /**
     * Timeout is not failure: a mirror write that timed out may
     * still have landed (Firestore queues it). Before reverting the
     * switch, re-read the mirror and believe what it shows. A null
     * read (no doc / listener timeout) proves nothing either way.
     */
    suspend fun readMirrorForReconcile(): EnvelopeMirror? = runCatching {
        withTimeoutOrNull(6_000L) {
            app.container.buddyRepository.observeMirror(envelopeId).first()
        }
    }.getOrNull()

    suspend fun mirrorShowsSharing(): Boolean {
        val mirror = readMirrorForReconcile() ?: return false
        return mirror.sharingOn == true &&
            mirror.lastKnownLat != null && mirror.lastKnownLng != null
    }

    suspend fun mirrorShowsCleared(): Boolean {
        val mirror = readMirrorForReconcile() ?: return false
        return mirror.lastKnownLat == null && mirror.lastKnownLng == null &&
            mirror.sharingOn != true
    }

    /**
     * Resume/reopen path: recheck permission before starting the
     * service. Revoked while sharing stops the service and surfaces
     * the denial; re-granted restarts publishing. The service loop
     * itself verifies the envelope is still LIVE.
     */
    fun resumeSharing() {
        refreshPermissionState()
        sharingOn = sharingStore.isSharingOn(envelopeId)
        if (!sharingOn) {
            sharingError = sharingStore.serviceStartFailure() ?: sharingError
            return
        }
        if (!hasLocationPermission(context)) {
            locationPermissionDenied = true
            LocationSharingServiceController.stop(context)
            sharingError = sharingStore.serviceStartFailure() ?: sharingError
            return
        }
        locationPermissionDenied = false
        sharingError = if (LocationSharingServiceController.start(context)) {
            null
        } else {
            serviceFailedText
        }
        LocationSharingScheduler.schedule(context)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* FGS runs either way; notification visibility is the user's choice. */ }

    fun enableSharing() {
        if (sharingPending) return
        if (!hasLocationPermission(context)) {
            // Revoked between rationale and enable: surface, don't start.
            refreshPermissionState()
            locationPermissionDenied = true
            return
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        sharingPending = true
        sharingError = null
        scope.launch {
            val uid = envelope?.ownerId
            sharingStore.setSharing(envelopeId, true, uid)
            var published = mirrorWriter.publish(
                envelopeId, uid, envelope?.status ?: "LIVE", envelope?.graceMinutes
            )
            val serviceStarted = LocationSharingServiceController.start(context)
            LocationSharingScheduler.schedule(context)
            if (!published) {
                // Timeout is not failure: the publish may have landed.
                published = mirrorShowsSharing()
            }
            if (published && serviceStarted) {
                sharingOn = true
                sharingPending = false
            } else {
                // Honest revert: switch must not lie. Always clear,
                // even when publish reported failure — a queued
                // publish can land after the reconcile read, and the
                // queued clear lands after it. If the clear itself
                // cannot land, keep a pending-clear marker so the
                // sweep retries it instead of leaking coordinates;
                // the sharing key goes, so nothing republishes.
                val cleared = mirrorWriter.clear(envelopeId) ||
                    mirrorShowsCleared()
                if (cleared) {
                    sharingStore.remove(envelopeId)
                } else {
                    sharingStore.markPendingClear(envelopeId, uid)
                }
                LocationSharingServiceController
                    .stopIfNoOtherSharing(context, envelopeId)
                LocationSharingScheduler.schedule(context)
                sharingOn = false
                sharingPending = false
                sharingError = if (!serviceStarted) {
                    serviceFailedText
                } else {
                    sharingFailedText
                }
            }
        }
    }

    fun disableSharing() {
        if (sharingPending) return
        sharingPending = true
        sharingError = null
        scope.launch {
            sharingStore.remove(envelopeId)
            LocationSharingServiceController.stopIfNothingSharing(context)
            LocationSharingScheduler.schedule(context)
            // Timeout is not failure: believe the mirror if the
            // clear actually landed.
            val cleared = mirrorWriter.clear(envelopeId) ||
                mirrorShowsCleared()
            sharingPending = false
            if (cleared) {
                sharingOn = false
            } else {
                // Coordinates are still on the mirror, so sharing is
                // still on: switch back ON and restart the service
                // and sweep so ON means publishing, not just a label.
                sharingOn = true
                sharingStore.setSharing(envelopeId, true, envelope?.ownerId)
                refreshPermissionState()
                sharingError = sharingFailedText
                if (hasLocationPermission(context)) {
                    if (!LocationSharingServiceController.start(context)) {
                        sharingError = serviceFailedText
                    }
                } else {
                    locationPermissionDenied = true
                }
                LocationSharingScheduler.schedule(context)
            }
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        refreshPermissionState()
        val granted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted && pendingEnableSharing) {
            pendingEnableSharing = false
            enableSharing()
        } else {
            pendingEnableSharing = false
            if (!granted) locationPermissionDenied = true
        }
    }

    fun requestLocationPermission() {
        pendingEnableSharing = true
        locationPermissionLauncher.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        )
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumeSharing()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(envelopeId, envelope?.status) {
        // Go-live (or reopen) with sharing on: restart the FGS from
        // the foreground, permission rechecked first.
        resumeSharing()
    }

    if (showLocationRationale) {
        AlertDialog(
            onDismissRequest = { showLocationRationale = false },
            title = { Text(stringResource(R.string.location_permission_rationale_title)) },
            text = { Text(stringResource(R.string.location_permission_rationale_body)) },
            confirmButton = {
                TextButton(onClick = {
                    showLocationRationale = false
                    requestLocationPermission()
                }) { Text(stringResource(R.string.common_allow)) }
            },
            dismissButton = {
                TextButton(onClick = { showLocationRationale = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            IconButton(onClick = onBack) {
                Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back), tint = TextPrimary)
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp)
                    .padding(bottom = 24.dp)
                    // Wide screens (600dp+): keep the detail at a readable
                    // width instead of stretching the cards edge to edge.
                    .widthIn(max = 560.dp)
                    .align(Alignment.CenterHorizontally)
            ) {
                if (state.isLoading) {
                    Text(stringResource(R.string.common_loading), color = TextSecondary, fontSize = 14.sp)
                } else if (envelope == null) {
                    BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            stringResource(R.string.envelope_detail_not_found),
                            color = TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            stringResource(R.string.envelope_detail_deleted),
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        BentoButton(text = stringResource(R.string.common_back), onClick = onBack)
                    }
                } else {
                    DetailContent(
                        envelope = envelope,
                        buddyName = state.buddyName,
                        buddyPhone = state.buddyPhone,
                        checkInCount = state.checkInCount,
                        lastCheckInEpochMillis = state.lastCheckInEpochMillis,
                        recentEvents = state.recentEvents,
                        hasAcceptance = state.hasAcceptance,
                        isBusy = state.isBusy,
                        confirmation = state.confirmation,
                        error = state.error,
                        contacts = state.contacts,
                        proposalStatus = state.proposalStatus,
                        proposalBuddyPhone = state.proposalBuddyPhone,
                        sendingBuddy = state.sendingBuddy,
                        onPropose = { viewModel.propose() },
                        onSendToBuddy = { contact -> viewModel.sendToBuddy(contact) },
                        onResendToBuddy = { viewModel.resendToBuddy() },
                        onMarkLive = {
                            if (state.hasAcceptance) viewModel.markLive()
                            else showGoLiveWarning = true
                        },
                        onCheckIn = {
                            viewModel.checkIn()
                            // Status writes omit location, so no race:
                            // refresh the fix at once.
                            if (sharingOn && !sharingPending &&
                                sharingStore.isSharingOn(envelopeId)
                            ) {
                                scope.launch {
                                    mirrorWriter.publish(
                                        envelopeId, envelope.ownerId,
                                        envelope.status, envelope.graceMinutes
                                    )
                                }
                            }
                        },
                        onExtend = { viewModel.extend() },
                        onClose = {
                            viewModel.close()
                            if (sharingOn ||
                                sharingStore.isSharingOn(envelopeId)
                            ) {
                                sharingOn = false
                                scope.launch {
                                    // Keep the switch key until the
                                    // clear lands: the envelope is
                                    // closed, so the sweep retries a
                                    // failed clear instead of leaking
                                    // coordinates. Timeout is not
                                    // failure — reconcile first.
                                    val cleared =
                                        mirrorWriter.clear(envelopeId) ||
                                            mirrorShowsCleared()
                                    if (cleared) {
                                        sharingStore.remove(envelopeId)
                                    }
                                    LocationSharingServiceController
                                        .stopIfNoOtherSharing(
                                            context, envelopeId
                                        )
                                    LocationSharingScheduler
                                        .schedule(context)
                                }
                            }
                        },
                        sharingOn = sharingOn,
                        sharingPending = sharingPending,
                        sharingError = sharingError,
                        approximateOnly = approximateOnly,
                        locationPermissionDenied = locationPermissionDenied,
                        onSharingChange = { enabled ->
                            if (enabled) {
                                if (hasLocationPermission(context)) {
                                    enableSharing()
                                } else {
                                    showLocationRationale = true
                                }
                            } else {
                                disableSharing()
                            }
                        },
                        onOpenTimeline = { onOpenTimeline(envelopeId) },
                        onReportChange = { onReportChange(envelopeId) },
                        onReportIncident = { onReportIncident(envelopeId) },
                        onOpenSos = onOpenSos
                    )
                }
            }
        }
    }

    if (showGoLiveWarning) {
        // A Required buddy precaution blocks go-live without the
        // current buddy's acceptance (the ViewModel enforces it too):
        // the dialog says so and offers no "anyway" button. Without
        // one, going live without acceptance stays the advocate's
        // choice, warned about honestly.
        val blockedByRequiredBuddy = state.requiresBuddyAcceptance &&
            !state.hasAcceptance
        AlertDialog(
            onDismissRequest = { showGoLiveWarning = false },
            title = {
                Text(
                    stringResource(
                        if (blockedByRequiredBuddy) {
                            R.string.envelope_detail_go_live_blocked_title
                        } else {
                            R.string.envelope_detail_go_live_title
                        }
                    )
                )
            },
            text = {
                Text(
                    if (blockedByRequiredBuddy) {
                        stringResource(
                            R.string.plan_error_required_buddy,
                            state.requiredBuddyRuleIds.joinToString(", ")
                        )
                    } else {
                        stringResource(R.string.envelope_detail_go_live_body)
                    }
                )
            },
            confirmButton = {
                if (!blockedByRequiredBuddy) {
                    TextButton(onClick = {
                        showGoLiveWarning = false
                        viewModel.markLive()
                    }) { Text(stringResource(R.string.envelope_detail_go_live_anyway)) }
                }
            },
            dismissButton = {
                TextButton(onClick = { showGoLiveWarning = false }) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }
}

@Composable
private fun DetailContent(
    envelope: EnvelopeEntity,
    buddyName: String?,
    buddyPhone: String?,
    checkInCount: Int,
    lastCheckInEpochMillis: Long?,
    recentEvents: List<TimelineEventEntity>,
    hasAcceptance: Boolean,
    isBusy: Boolean,
    confirmation: UiMessage?,
    error: UiMessage?,
    contacts: List<ContactEntity>,
    proposalStatus: String?,
    proposalBuddyPhone: String?,
    sendingBuddy: Boolean,
    onPropose: () -> Unit,
    onSendToBuddy: (ContactEntity) -> Unit,
    onResendToBuddy: () -> Unit,
    onMarkLive: () -> Unit,
    onCheckIn: () -> Unit,
    onExtend: () -> Unit,
    onClose: () -> Unit,
    sharingOn: Boolean,
    sharingPending: Boolean = false,
    sharingError: String? = null,
    approximateOnly: Boolean = false,
    locationPermissionDenied: Boolean = false,
    onSharingChange: (Boolean) -> Unit,
    onOpenTimeline: () -> Unit,
    onReportChange: () -> Unit,
    onReportIncident: () -> Unit,
    onOpenSos: () -> Unit
) {
    var showBuddyPicker by remember { mutableStateOf(false) }
    val proposalBuddyName = proposalBuddyPhone?.let { phone ->
        contacts.firstOrNull { contact ->
            PhoneNormalization.normalize(contact.phone) == phone
        }?.name
    }

    // Status-led focal tile: teal live, white proposed, slate closed,
    // brick escalating. Saturated red stays reserved for the SOS action.
    val statusLabel = when (envelope.status) {
        "LIVE", "ACTIVE" -> stringResource(R.string.status_live)
        "PROPOSED" -> stringResource(R.string.status_proposed)
        "ESCALATING" -> stringResource(R.string.status_escalating)
        "EXPIRED" -> stringResource(R.string.status_expired)
        "CLOSED_SAFE" -> stringResource(R.string.status_closed_safe)
        "CLOSED_SOS" -> stringResource(R.string.status_closed_sos)
        else -> stringResource(R.string.status_draft)
    }
    val focalColor: Color
    val focalTitleColor: Color
    val focalSecondaryColor: Color
    val pillContainerColor: Color
    val pillContentColor: Color
    when (envelope.status) {
        EnvelopeLifecycle.LIVE, EnvelopeLifecycle.ACTIVE -> {
            focalColor = BentoTeal
            focalTitleColor = BentoOnTile
            focalSecondaryColor = BentoOnTileMuted
            pillContainerColor = BentoMustard
            pillContentColor = BentoMustardInk
        }
        EnvelopeLifecycle.ESCALATING -> {
            focalColor = BentoBrick
            focalTitleColor = BentoOnTile
            focalSecondaryColor = BentoOnTileMuted
            pillContainerColor = BentoSurface
            pillContentColor = BentoBrick
        }
        EnvelopeLifecycle.PROPOSED -> {
            focalColor = BentoSurface
            focalTitleColor = TextPrimary
            focalSecondaryColor = TextSecondary
            pillContainerColor = BentoMustardSoft
            pillContentColor = BentoMustardInk
        }
        EnvelopeLifecycle.CLOSED_SAFE,
        EnvelopeLifecycle.CLOSED_SOS,
        EnvelopeLifecycle.EXPIRED -> {
            focalColor = BentoSlate
            focalTitleColor = BentoOnTile
            focalSecondaryColor = BentoOnTileMuted
            pillContainerColor = BentoSurface
            pillContentColor = BentoSlate
        }
        else -> {
            focalColor = BentoSurface
            focalTitleColor = TextPrimary
            focalSecondaryColor = TextSecondary
            pillContainerColor = BentoSurfaceMuted
            pillContentColor = TextMuted
        }
    }
    BentoColumnCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = focalColor,
        contentColor = focalTitleColor
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BentoPill(
                text = statusLabel,
                containerColor = pillContainerColor,
                contentColor = pillContentColor
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                stringResource(R.string.common_version, envelope.version),
                color = focalSecondaryColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            "${engagementLabel(envelope.type)} · ${envelope.areaLabel}",
            color = focalTitleColor,
            fontSize = 24.sp,
            lineHeight = 30.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            venueLabel(envelope.venueCategory),
            color = focalSecondaryColor,
            fontSize = 14.sp
        )
    }
    Spacer(modifier = Modifier.height(10.dp))

    if (envelope.status == EnvelopeLifecycle.LIVE && !hasAcceptance) {
        BentoColumnCard(
            modifier = Modifier.fillMaxWidth(),
            containerColor = BentoBrickSoft,
            contentColor = BentoBrick
        ) {
            Text(
                stringResource(R.string.envelope_detail_go_live_body),
                color = BentoBrick,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
    }

    BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DetailRow(stringResource(R.string.envelope_detail_starts), formatLocalTime(envelope.startEpochMillis))
            DetailRow(stringResource(R.string.envelope_detail_expected_end), formatLocalTime(envelope.expectedEndEpochMillis))
            DetailRow(stringResource(R.string.envelope_detail_checkin_every), stringResource(R.string.common_minutes, envelope.intervalMinutes))
            DetailRow(stringResource(R.string.envelope_detail_grace), stringResource(R.string.common_minutes, envelope.graceMinutes))
            DetailRow(stringResource(R.string.envelope_detail_tier), tierLabel(envelope.tier))
        }
    }
    Spacer(modifier = Modifier.height(10.dp))

    BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.envelope_detail_buddy), color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(2.dp))
        if (buddyName != null) {
            Text(buddyName, color = TextSecondary, fontSize = 14.sp)
            if (buddyPhone != null) {
                Text(buddyPhone, color = TextMuted, fontSize = 13.sp)
            }
        } else {
            Text(stringResource(R.string.home_no_buddy), color = TextMuted, fontSize = 14.sp)
        }
    }
    Spacer(modifier = Modifier.height(10.dp))

    BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DetailRow(stringResource(R.string.envelope_detail_checkins_done), "$checkInCount")
            if (envelope.status == EnvelopeLifecycle.LIVE) {
                val next = (lastCheckInEpochMillis ?: envelope.startEpochMillis) +
                    envelope.intervalMinutes * 60_000L
                DetailRow(stringResource(R.string.envelope_detail_next_checkin), formatLocalTime(next))
            }
        }
    }
    Spacer(modifier = Modifier.height(10.dp))

    if (recentEvents.isNotEmpty()) {
        BentoColumnCard(
            modifier = Modifier.fillMaxWidth(),
            onClick = onOpenTimeline
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.envelope_detail_timeline),
                    color = TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    // Wraps inside its share so the link on the right is
                    // never squeezed at large font scales.
                    modifier = Modifier.weight(1f)
                )
                Text(stringResource(R.string.envelope_detail_view_timeline), color = BentoTeal, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                recentEvents.forEach { event ->
                    Row {
                        Text(
                            eventTypeLabel(event.type),
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            // The label wraps inside its share so a long
                            // Bangla event name can never squeeze the time
                            // off the right edge.
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            formatLocalTime(event.timestampEpochMillis),
                            color = TextMuted,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
    }

    val detailError = error
    if (detailError != null) {
        BentoColumnCard(
            modifier = Modifier.fillMaxWidth(),
            containerColor = BentoBrickSoft,
            contentColor = BentoBrick
        ) {
            Text(
                detailError.resolve(),
                color = BentoBrick,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
    }

    when (envelope.status) {
        EnvelopeLifecycle.DRAFT -> {
            BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                BentoButton(text = stringResource(R.string.envelope_detail_propose), onClick = onPropose, enabled = !isBusy)
                Spacer(modifier = Modifier.height(10.dp))
                GhostButton(text = stringResource(R.string.envelope_detail_close), onClick = onClose, enabled = !isBusy)
            }
        }
        EnvelopeLifecycle.PROPOSED -> {
            BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                BentoButton(text = stringResource(R.string.envelope_detail_mark_live), onClick = onMarkLive, enabled = !isBusy)
                Spacer(modifier = Modifier.height(10.dp))
                GhostButton(text = stringResource(R.string.envelope_detail_close), onClick = onClose, enabled = !isBusy)
            }
            Spacer(modifier = Modifier.height(10.dp))
            when (proposalStatus) {
                ProposalStatus.PENDING -> {
                    BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            stringResource(
                                R.string.envelope_detail_waiting,
                                proposalBuddyName ?: stringResource(R.string.envelope_detail_your_buddy)
                            ),
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            stringResource(R.string.envelope_detail_waiting_hint),
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        GhostButton(
                            text = stringResource(R.string.envelope_detail_resend),
                            onClick = onResendToBuddy,
                            enabled = !isBusy && !sendingBuddy
                        )
                    }
                }
                ProposalStatus.DECLINED -> {
                    BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            stringResource(R.string.envelope_detail_declined),
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            stringResource(R.string.envelope_detail_declined_hint),
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        GhostButton(
                            text = stringResource(R.string.envelope_detail_send_again),
                            onClick = { showBuddyPicker = true },
                            enabled = !isBusy && !sendingBuddy
                        )
                    }
                }
                ProposalStatus.ACCEPTED -> {
                    BentoColumnCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = BentoTealSoft,
                        contentColor = BentoTealDeep
                    ) {
                        Text(
                            stringResource(
                                R.string.envelope_detail_accepted,
                                proposalBuddyName ?: stringResource(R.string.envelope_detail_your_buddy)
                            ),
                            color = BentoTealDeep,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                else -> {
                    BentoButton(
                        text = stringResource(R.string.envelope_detail_send_to_buddy),
                        onClick = { showBuddyPicker = true },
                        enabled = !isBusy && !sendingBuddy,
                        containerColor = BentoSlate,
                        contentColor = BentoOnTile
                    )
                }
            }
        }
        EnvelopeLifecycle.LIVE -> {
            BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                BentoButton(text = stringResource(R.string.envelope_detail_check_in), onClick = onCheckIn, enabled = !isBusy)
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(modifier = Modifier.weight(1f)) {
                        GhostButton(text = stringResource(R.string.envelope_detail_extend), onClick = onExtend, enabled = !isBusy)
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        GhostButton(text = stringResource(R.string.envelope_detail_close), onClick = onClose, enabled = !isBusy)
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                // The one saturated-red action on the screen.
                BentoButton(
                    text = stringResource(R.string.envelope_detail_sos),
                    onClick = onOpenSos,
                    enabled = !isBusy,
                    containerColor = BentoSos,
                    contentColor = BentoOnTile
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            // Live location sharing: per-envelope switch, on only while
            // LIVE and only with an accepted buddy to share with. Off
            // by default; turning it on writes one fresh fix to the
            // mirror at once, and the foreground service refreshes it about every
            // 15 minutes until the envelope closes or it is switched off.
            BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.location_sharing_title),
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    val sharingLabel = stringResource(R.string.location_sharing_title)
                    Switch(
                        checked = sharingOn,
                        onCheckedChange = onSharingChange,
                        enabled = !isBusy && hasAcceptance && !sharingPending,
                        modifier = Modifier.semantics {
                            contentDescription = sharingLabel
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = BentoOnTile,
                            checkedTrackColor = BentoTeal,
                            checkedBorderColor = BentoTeal,
                            uncheckedThumbColor = BentoOnTile,
                            uncheckedTrackColor = BentoBorder,
                            uncheckedBorderColor = BentoBorder
                        )
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    stringResource(R.string.location_sharing_explain),
                    color = TextSecondary,
                    fontSize = 13.sp
                )
                if (!hasAcceptance) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.location_sharing_needs_buddy),
                        color = TextMuted,
                        fontSize = 13.sp
                    )
                }
                if (sharingPending) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.location_sharing_pending),
                        color = TextMuted, fontSize = 13.sp
                    )
                }
                if (sharingOn && approximateOnly) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.location_sharing_approximate),
                        color = TextMuted, fontSize = 13.sp
                    )
                }
                val sharingErrorValue = sharingError
                if (sharingErrorValue != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(sharingErrorValue, color = BentoBrick, fontSize = 13.sp)
                }
                if (locationPermissionDenied) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.location_permission_denied),
                        color = BentoBrick, fontSize = 13.sp
                    )
                    val detailContext = LocalContext.current
                    TextButton(onClick = {
                        val intent = Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", detailContext.packageName, null)
                        )
                        runCatching { detailContext.startActivity(intent) }
                    }) {
                        Text(stringResource(R.string.common_open_app_settings))
                    }
                }
                if (sharingOn) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.location_sharing_on),
                        color = BentoTeal,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        EnvelopeLifecycle.ESCALATING -> {
            // Re-SOS stays reachable after SOS has fired, and the plan
            // can still be closed (CLOSED_SOS) from here.
            BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                BentoButton(
                    text = stringResource(R.string.envelope_detail_sos),
                    onClick = onOpenSos,
                    enabled = !isBusy,
                    containerColor = BentoSos,
                    contentColor = BentoOnTile
                )
                Spacer(modifier = Modifier.height(10.dp))
                GhostButton(
                    text = stringResource(R.string.envelope_detail_close),
                    onClick = onClose,
                    enabled = !isBusy
                )
            }
        }
    }

    val detailConfirmation = confirmation
    if (detailConfirmation != null) {
        Spacer(modifier = Modifier.height(10.dp))
        BentoColumnCard(
            modifier = Modifier.fillMaxWidth(),
            containerColor = BentoTealSoft,
            contentColor = BentoTealDeep
        ) {
            Text(
                detailConfirmation.resolve(),
                color = BentoTealDeep,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }

    Spacer(modifier = Modifier.height(16.dp))
    // Both actions share the row equally: with no weights the first
    // button took its full intrinsic width and the second was squeezed
    // off the edge at larger font scales (and in Bangla). Each button
    // now wraps its own label inside its half and stays fully visible.
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        TextButton(
            onClick = onReportChange,
            modifier = Modifier.weight(1f)
        ) {
            Text(
                stringResource(R.string.envelope_detail_report_change),
                color = TextMuted,
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )
        }
        TextButton(
            onClick = onReportIncident,
            modifier = Modifier.weight(1f)
        ) {
            Text(
                stringResource(R.string.envelope_detail_report_incident),
                color = TextMuted,
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )
        }
    }

    if (showBuddyPicker) {
        AlertDialog(
            onDismissRequest = { showBuddyPicker = false },
            title = { Text(stringResource(R.string.envelope_detail_send_to_buddy)) },
            text = {
                if (contacts.isEmpty()) {
                    Text(stringResource(R.string.envelope_detail_no_contacts))
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        contacts.forEach { contact ->
                            TextButton(
                                onClick = {
                                    showBuddyPicker = false
                                    onSendToBuddy(contact)
                                }
                            ) {
                                Text(
                                    "${contact.name} · ${contact.phone}",
                                    color = TextPrimary,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showBuddyPicker = false }) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        // The label takes the flexible share and the value keeps its
        // own width, right-aligned: a long Bangla label and a long date
        // can no longer crowd each other into a wrap or a clip.
        Text(
            label,
            color = TextMuted,
            fontSize = 14.sp,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            value,
            color = TextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.End
        )
    }
}

/** Secondary action: a muted pill inside its white tile. */
@Composable
private fun GhostButton(text: String, onClick: () -> Unit, enabled: Boolean = true) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(50),
        colors = ButtonDefaults.textButtonColors(
            containerColor = BentoSurfaceMuted,
            contentColor = TextPrimary,
            disabledContainerColor = BentoSurfaceMuted.copy(alpha = 0.5f),
            disabledContentColor = TextMuted
        )
    ) {
        Text(
            text,
            color = if (enabled) TextPrimary else TextMuted,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
    }
}

private fun hasLocationPermission(context: android.content.Context): Boolean =
    ContextCompat.checkSelfPermission(
        context, Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

@Composable
private fun formatLocalTime(epochMillis: Long): String = formatAppDateTime(epochMillis)
