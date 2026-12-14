package com.barsentinel.ui.envelopes

import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoOnTileMuted

import com.barsentinel.ui.formatAppDateTime
import com.barsentinel.ui.venueLabel
import com.barsentinel.ui.tierLabel
import com.barsentinel.ui.resolve
import com.barsentinel.ui.eventTypeLabel
import com.barsentinel.ui.engagementLabel
import com.barsentinel.ui.precautionActionLabel
import com.barsentinel.ui.precautionLevelLabel
import com.barsentinel.ui.precautionTriggerLabel
import com.barsentinel.data.local.PrecautionEntity
import com.barsentinel.domain.compiler.Precaution
import com.barsentinel.domain.compiler.PrecautionLevel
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
import com.barsentinel.ui.components.LoadingRow
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Emergency
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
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
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.barsentinel.ui.components.BentoIconChip
import com.barsentinel.ui.components.BentoPill
import com.barsentinel.ui.components.PracticePill
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoBorder
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoMustard
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoSlate
import com.barsentinel.ui.theme.BentoSos
import com.barsentinel.ui.theme.BentoSosDeep
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealDeep
import com.barsentinel.ui.theme.TextFaint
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
    onOpenSos: () -> Unit,
    onAddTrustedContact: () -> Unit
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

    // Practice plan deleted whole: leave before the not-found state shows.
    LaunchedEffect(state.deleted) {
        if (state.deleted) onBack()
    }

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
    // Generation counter: turning sharing off always wins over an
    // enable still in flight.
    var sharingOp by remember { mutableStateOf(0) }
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
        // Practice plans never share location: no mirror exists.
        if (state.envelope?.isPractice == true) {
            sharingOn = false
            return
        }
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
        if (state.envelope?.isPractice == true) return
        if (sharingPending && !sharingOn) return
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
        val op = ++sharingOp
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
            if (op != sharingOp) {
                // Turned off while enabling: off wins, clear again.
                mirrorWriter.clear(envelopeId)
                sharingStore.remove(envelopeId)
                LocationSharingServiceController
                    .stopIfNoOtherSharing(context, envelopeId)
                sharingOn = false
                sharingPending = false
                return@launch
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
        // Always turn-off-able, even while an enable is in flight
        // or the plan action state is busy.
        sharingOp++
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
            modifier = Modifier.safeDrawingPadding().imePadding(),
            properties = DialogProperties(decorFitsSystemWindows = false),
            onDismissRequest = { showLocationRationale = false },
            containerColor = BentoSurface,
            shape = RoundedCornerShape(24.dp),
            title = { Text(stringResource(R.string.location_permission_rationale_title), color = TextPrimary) },
            text = { Text(stringResource(R.string.location_permission_rationale_body), color = TextSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    showLocationRationale = false
                    requestLocationPermission()
                }) { Text(stringResource(R.string.common_allow), color = BentoTeal, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showLocationRationale = false }) {
                    Text(stringResource(R.string.common_cancel), color = TextSecondary, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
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
            IconButton(onClick = onBack, modifier = Modifier.padding(start = 10.dp)) {
                Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back), tint = TextPrimary)
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    // widthIn BEFORE fillMaxWidth/scroll/padding, or
                    // the 560dp cap is a no-op on wide screens.
                    .align(Alignment.CenterHorizontally)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp)
                    .padding(bottom = 32.dp)
            ) {
                if (state.isLoading) {
                    LoadingRow(stringResource(R.string.common_loading))
                } else if (envelope == null) {
                    BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            stringResource(R.string.envelope_detail_not_found),
                            color = TextPrimary,
                            fontSize = 18.sp,
                            lineHeight = 23.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            stringResource(R.string.envelope_detail_deleted),
                            color = TextSecondary,
                            fontSize = 13.sp, lineHeight = 17.sp
                        )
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
                        practiceWaiting = state.practiceWaiting,
                        requiresBuddyAcceptance = state.requiresBuddyAcceptance,
                        precautions = state.precautions,
                        ownPhone = state.ownPhone,
                        detailLoaded = state.detailLoaded,
                        proposalUnavailable = state.proposalUnavailable,
                        secondContactName = state.secondContactName,
                        requiredBuddyRuleIds = state.requiredBuddyRuleIds,
                        connectivity = state.connectivity,
                        practiceBlockerId = state.practiceBlockerId,
                        onClosePracticeAndGoLive = {
                            viewModel.closePracticeAndGoLive()
                        },
                        onSendToBuddy = { contact -> viewModel.sendToBuddy(contact) },
                        onSendToPracticeBuddy = { viewModel.sendToPracticeBuddy() },
                        onDeletePracticePlan = { viewModel.deletePracticePlan() },
                        onAddTrustedContact = onAddTrustedContact,
                        onMarkLive = {
                            if (state.hasAcceptance) viewModel.markLive()
                            else showGoLiveWarning = true
                        },
                        onCheckIn = {
                            viewModel.checkIn()
                            // Status writes omit location, so no race:
                            // refresh the fix at once. Practice plans
                            // publish nothing, ever.
                            if (!envelope.isPractice &&
                                sharingOn && !sharingPending &&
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
                            if (!envelope.isPractice && (sharingOn ||
                                sharingStore.isSharingOn(envelopeId))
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
            modifier = Modifier.safeDrawingPadding().imePadding(),
            properties = DialogProperties(decorFitsSystemWindows = false),
            onDismissRequest = { showGoLiveWarning = false },
            containerColor = BentoSurface,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    stringResource(
                        if (blockedByRequiredBuddy) {
                            R.string.envelope_detail_go_live_blocked_title
                        } else {
                            R.string.envelope_detail_go_live_title
                        }
                    ),
                    color = TextPrimary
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
                    }) { Text(stringResource(R.string.envelope_detail_go_live_anyway), color = BentoTeal, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold) }
                }
            },
            dismissButton = {
                TextButton(onClick = { showGoLiveWarning = false }) { Text(stringResource(R.string.common_cancel), color = TextSecondary, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold) }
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
    practiceWaiting: Boolean = false,
    requiresBuddyAcceptance: Boolean,
    precautions: List<PrecautionEntity>,
    ownPhone: String?,
    detailLoaded: Boolean = true,
    proposalUnavailable: Boolean = false,
    secondContactName: String? = null,
    requiredBuddyRuleIds: List<String> = emptyList(),
    connectivity: String? = null,
    practiceBlockerId: String? = null,
    onClosePracticeAndGoLive: () -> Unit = {},
    onSendToBuddy: (ContactEntity) -> Unit,
    onSendToPracticeBuddy: () -> Unit = {},
    onDeletePracticePlan: () -> Unit = {},
    onAddTrustedContact: () -> Unit,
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
    var showCloseConfirm by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showPracticeBlockerConfirm by remember { mutableStateOf(false) }
    val proposalBuddyName = proposalBuddyPhone?.let { phone ->
        contacts.firstOrNull { contact ->
            PhoneNormalization.normalize(contact.phone) == phone
        }?.name
    }

    // One buddy state, read once: the tile under the focal tile is
    // the only place send / waiting / declined / watching is stated.
    val status = envelope.status
    val terminal = EnvelopeLifecycle.isTerminal(status)
    val liveLike = status == EnvelopeLifecycle.LIVE ||
        status == EnvelopeLifecycle.ACTIVE ||
        status == EnvelopeLifecycle.ESCALATING
    val isPractice = envelope.isPractice
    // Accepted means identity-checked acceptance only; a raw
    // proposal status never counts on its own.
    val accepted = hasAcceptance
    val declined = !isPractice &&
        proposalStatus == ProposalStatus.DECLINED && !accepted
    val pending = (practiceWaiting ||
        proposalStatus == ProposalStatus.PENDING) && !accepted
    val unsent = proposalStatus == null && !accepted && !practiceWaiting
    val buddyDisplayName = if (isPractice) {
        stringResource(R.string.practice_buddy_name)
    } else {
        proposalBuddyName ?: buddyName
    }
    val buddyDisplayPhone = if (isPractice) {
        null
    } else {
        buddyPhone ?: proposalBuddyPhone
    }
    val hasBuddy = buddyDisplayName != null
    // The contact a direct "Send to {name}" goes to: the plan's
    // buddy row first, then a phone match. Null falls back to the
    // picker (e.g. the contact was deleted).
    val sendContact = contacts.firstOrNull { it.id == envelope.buddyId }
        ?: buddyDisplayPhone?.let { phone ->
            contacts.firstOrNull { contact ->
                PhoneNormalization.normalize(contact.phone) ==
                    PhoneNormalization.normalize(phone)
            }
        }
    val goLiveBlocked = requiresBuddyAcceptance && !accepted
    val sendEnabled = detailLoaded && !proposalUnavailable &&
        !isBusy && !sendingBuddy

    // Status-led focal tile: teal live, white proposed, slate closed,
    // brick escalating. Saturated red stays reserved for the SOS action.
    // The pill is the one status statement on the screen.
    val statusLabel = when (status) {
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
    when (status) {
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
            if (isPractice) {
                Spacer(modifier = Modifier.width(8.dp))
                PracticePill()
            }
            Spacer(modifier = Modifier.weight(1f))
            Text(
                stringResource(R.string.common_version, envelope.version),
                color = focalSecondaryColor,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            "${engagementLabel(envelope.type)} · ${envelope.areaLabel}",
            color = focalTitleColor,
            fontSize = 26.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            venueLabel(envelope.venueCategory),
            color = focalSecondaryColor,
            fontSize = 14.sp, lineHeight = 20.sp
        )
        if (isPractice) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                stringResource(R.string.practice_disclosure),
                color = focalTitleColor,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
    Spacer(modifier = Modifier.height(12.dp))

    // SOS, directly under the focal tile while the plan is live or
    // escalating: the one saturated-red card on the screen, one tap
    // from the real SOS flow. It used to sit at the bottom of the
    // actions card, below check-in / extend / close, where it was
    // easy to miss entirely.
    if (status == EnvelopeLifecycle.LIVE ||
        status == EnvelopeLifecycle.ACTIVE ||
        status == EnvelopeLifecycle.ESCALATING
    ) {
        val escalating = status == EnvelopeLifecycle.ESCALATING
        BentoColumnCard(
            modifier = Modifier.fillMaxWidth(),
            containerColor = BentoSos,
            contentColor = BentoOnTile
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BentoIconChip(
                    icon = Icons.Filled.Emergency,
                    containerColor = BentoSosDeep,
                    contentColor = BentoOnTile
                )
                Spacer(modifier = Modifier.width(14.dp))
                Text(
                    text = if (escalating) {
                        stringResource(R.string.sos_title)
                    } else {
                        stringResource(R.string.home_sos_ready_title)
                    },
                    color = BentoOnTile,
                    fontSize = 20.sp,
                    lineHeight = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = when {
                    // Practice disclosure lives once, on the focal tile.
                    isPractice -> stringResource(R.string.practice_sos_own)
                    escalating -> stringResource(R.string.home_escalating_hint)
                    else -> stringResource(R.string.home_sos_ready_hint)
                },
                color = BentoOnTileMuted,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
            Spacer(modifier = Modifier.height(16.dp))
            BentoButton(
                text = if (escalating) {
                    stringResource(R.string.sos_send_again)
                } else {
                    stringResource(R.string.envelope_detail_sos)
                },
                onClick = onOpenSos,
                enabled = !isBusy,
                containerColor = BentoSurface,
                contentColor = BentoSos
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
    }


    // Next step: the ONE action this state needs, directly under the
    // focal/SOS tile so it is visible without scrolling. Draft plans
    // used to hide Send inside a white info tile and Mark live below
    // the schedule — users could not find either. The buddy tile
    // below keeps state + call/message only; no duplicate doors.
    val showNextStep = !terminal &&
        status != EnvelopeLifecycle.ESCALATING
    if (showNextStep) {
        BentoColumnCard(
            modifier = Modifier.fillMaxWidth(),
            containerColor = BentoMustardSoft,
            contentColor = TextPrimary
        ) {
            Text(
                stringResource(R.string.plan_next_step_title),
                color = BentoMustardInk,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(10.dp))
            when {
                !detailLoaded -> {
                    // Buddy/acceptance/proposal not known yet: never
                    // present an unknown send state as unsent.
                    LoadingRow(stringResource(R.string.common_loading))
                }
                proposalUnavailable && !accepted && !isPractice &&
                    (status == EnvelopeLifecycle.DRAFT ||
                        status == EnvelopeLifecycle.PROPOSED) -> {
                    BentoButton(
                        text = stringResource(
                            R.string.envelope_detail_send_to_buddy
                        ),
                        onClick = {},
                        enabled = false
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.plan_proposal_unavailable),
                        color = TextSecondary,
                        fontSize = 13.sp, lineHeight = 17.sp
                    )
                }
                isPractice && practiceWaiting -> {
                    Text(
                        stringResource(R.string.practice_waiting),
                        color = TextPrimary,
                        fontSize = 16.sp,
                        lineHeight = 21.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.practice_waiting_hint),
                        color = TextSecondary,
                        fontSize = 13.sp, lineHeight = 17.sp
                    )
                }
                isPractice && !accepted && !liveLike -> {
                    BentoButton(
                        text = if (sendingBuddy) {
                            stringResource(R.string.plan_sending)
                        } else {
                            stringResource(R.string.practice_send)
                        },
                        onClick = onSendToPracticeBuddy,
                        enabled = sendEnabled
                    )
                }
                liveLike && status != EnvelopeLifecycle.ESCALATING -> {
                    // One primary only while live: SOS. Check-in is
                    // demoted to a ghost here.
                    GhostButton(
                        text = stringResource(R.string.envelope_detail_check_in),
                        onClick = onCheckIn,
                        enabled = !isBusy
                    )
                }
                accepted && status == EnvelopeLifecycle.PROPOSED -> {
                    BentoButton(
                        text = stringResource(R.string.envelope_detail_mark_live),
                        onClick = onMarkLive,
                        enabled = !isBusy
                    )
                    if ("R-05" in requiredBuddyRuleIds) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            if (secondContactName != null) {
                                stringResource(
                                    R.string.plan_second_contact_named,
                                    secondContactName
                                )
                            } else {
                                stringResource(
                                    R.string.plan_blocked_second_contact
                                )
                            },
                            color = TextSecondary,
                            fontSize = 13.sp, lineHeight = 17.sp
                        )
                    }
                }
                pending -> {
                    Text(
                        stringResource(
                            R.string.envelope_detail_waiting,
                            buddyDisplayName
                                ?: stringResource(R.string.envelope_detail_your_buddy)
                        ),
                        color = TextPrimary,
                        fontSize = 16.sp,
                        lineHeight = 21.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.plan_no_action_needed),
                        color = TextSecondary,
                        fontSize = 13.sp, lineHeight = 17.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    GhostButton(
                        text = if (sendingBuddy) {
                            stringResource(R.string.plan_sending)
                        } else {
                            stringResource(R.string.envelope_choose_someone_else)
                        },
                        onClick = { showBuddyPicker = true },
                        enabled = sendEnabled
                    )
                }
                declined -> {
                // Decline is stated in the next-step card; the tile
                // keeps the name only.
                Text(
                    buddyDisplayName
                        ?: stringResource(R.string.envelope_detail_your_buddy),
                    color = TextPrimary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            unsent && hasBuddy -> {
                    BentoButton(
                        text = if (sendingBuddy) {
                            stringResource(R.string.plan_sending)
                        } else {
                            stringResource(
                                R.string.envelope_send_to_name,
                                buddyDisplayName.orEmpty()
                            )
                        },
                        onClick = {
                            val contact = sendContact
                            if (contact != null) onSendToBuddy(contact)
                            else showBuddyPicker = true
                        },
                        enabled = sendEnabled
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    GhostButton(
                        text = stringResource(R.string.envelope_choose_someone_else),
                        onClick = { showBuddyPicker = true },
                        enabled = sendEnabled
                    )
                }
                else -> {
                    BentoButton(
                        text = if (sendingBuddy) {
                            stringResource(R.string.plan_sending)
                        } else {
                            stringResource(R.string.envelope_detail_send_to_buddy)
                        },
                        onClick = { showBuddyPicker = true },
                        enabled = sendEnabled
                    )
                }
            }
            // Blocked reasons, stated where the action is.
            if (detailLoaded && requiresBuddyAcceptance && !accepted &&
                !liveLike && !isPractice
            ) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    stringResource(
                        when {
                            pending -> R.string.plan_blocked_waiting_acceptance
                            declined -> R.string.plan_blocked_declined_acceptance
                            else -> R.string.plan_blocked_required_acceptance
                        }
                    ),
                    color = TextSecondary,
                    fontSize = 13.sp, lineHeight = 17.sp
                )
            }
            if (detailLoaded && "R-05" in requiredBuddyRuleIds &&
                secondContactName == null && !accepted && !isPractice
            ) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    stringResource(R.string.plan_blocked_second_contact),
                    color = TextSecondary,
                    fontSize = 13.sp, lineHeight = 17.sp
                )
            }
            if (sendingBuddy && !isPractice) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    stringResource(R.string.plan_sending_hint),
                    color = TextSecondary,
                    fontSize = 13.sp, lineHeight = 17.sp
                )
            }
            if (isBusy) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    stringResource(R.string.plan_working),
                    color = TextSecondary,
                    fontSize = 13.sp, lineHeight = 17.sp
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    }

    // Error / confirmation directly under the next-step card, where
    // the action that produced them is — not below the protocol.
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
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold
            )
            if (practiceBlockerId != null) {
                Spacer(modifier = Modifier.height(12.dp))
                BentoButton(
                    text = stringResource(R.string.plan_close_practice_go_live),
                    onClick = { showPracticeBlockerConfirm = true },
                    enabled = !isBusy
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    }

    val detailConfirmation = confirmation
    if (detailConfirmation != null) {
        BentoColumnCard(
            modifier = Modifier.fillMaxWidth(),
            containerColor = BentoTealSoft,
            contentColor = BentoTealDeep
        ) {
            Text(
                detailConfirmation.resolve(),
                color = BentoTealDeep,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
    }

    // Buddy tile, under the next-step card: title, one state
    // line, and the actions that state allows. Sending from here is
    // the only send action — a successful send proposes the plan.
    BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BentoIconChip(
                icon = Icons.Filled.Group,
                containerColor = BentoTealSoft,
                contentColor = BentoTeal
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                stringResource(R.string.envelope_detail_buddy),
                color = TextPrimary,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        when {
            !detailLoaded -> {
                LoadingRow(stringResource(R.string.common_loading))
            }
            isPractice -> {
                Text(
                    stringResource(R.string.practice_buddy_name),
                    color = TextPrimary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = when {
                        accepted ->
                            stringResource(R.string.practice_accepted)
                        practiceWaiting ->
                            stringResource(R.string.practice_waiting)
                        status == EnvelopeLifecycle.DRAFT ->
                            stringResource(R.string.practice_not_sent)
                        else -> stringResource(R.string.practice_waiting)
                    },
                    color = TextSecondary,
                    fontSize = 13.sp, lineHeight = 17.sp
                )
            }
            terminal -> {
                Text(
                    buddyDisplayName ?: stringResource(R.string.envelope_buddy_none),
                    color = TextPrimary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                if (buddyDisplayPhone != null) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(buddyDisplayPhone, color = TextMuted, fontSize = 13.sp, lineHeight = 17.sp)
                }
            }
            liveLike -> {
                Text(
                    if (accepted) {
                        stringResource(
                            R.string.envelope_detail_accepted,
                            buddyDisplayName
                                ?: stringResource(R.string.envelope_detail_your_buddy)
                        )
                    } else {
                        stringResource(R.string.envelope_no_buddy_accepted)
                    },
                    color = TextPrimary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                if (buddyDisplayPhone != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    BuddyCallMessageRow(
                        name = buddyDisplayName ?: buddyDisplayPhone,
                        phone = buddyDisplayPhone
                    )
                }
            }
            accepted -> {
                Text(
                    stringResource(
                        R.string.envelope_detail_accepted,
                        buddyDisplayName
                            ?: stringResource(R.string.envelope_detail_your_buddy)
                    ),
                    color = TextPrimary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                if (buddyDisplayPhone != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    BuddyCallMessageRow(
                        name = buddyDisplayName ?: buddyDisplayPhone,
                        phone = buddyDisplayPhone
                    )
                }
            }
            pending -> {
                // Name + call/message only: "waiting" is stated
                // once, in the next-step card above.
                Text(
                    buddyDisplayName
                        ?: stringResource(R.string.envelope_detail_your_buddy),
                    color = TextPrimary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                if (buddyDisplayPhone != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    BuddyCallMessageRow(
                        name = buddyDisplayName ?: buddyDisplayPhone,
                        phone = buddyDisplayPhone
                    )
                }
            }
            declined -> {
                Text(
                    stringResource(
                        R.string.envelope_detail_declined,
                        buddyDisplayName
                            ?: stringResource(R.string.envelope_detail_your_buddy)
                    ),
                    color = TextPrimary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            unsent && hasBuddy -> {
                Text(
                    if (buddyDisplayPhone != null) {
                        "$buddyDisplayName · $buddyDisplayPhone"
                    } else {
                        buddyDisplayName.orEmpty()
                    },
                    color = TextPrimary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            else -> {
                // Draft or proposed, never sent, no buddy chosen yet.
                Text(
                    stringResource(R.string.envelope_buddy_none),
                    color = TextPrimary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
    Spacer(modifier = Modifier.height(12.dp))


    // Protocol: the compiled precautions this plan runs on, near the
    // top. They were only shown in the wizard before, so on the plan
    // itself there was no visible protocol at all.
    BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BentoIconChip(
                icon = Icons.Filled.Shield,
                containerColor = BentoTealSoft,
                contentColor = BentoTeal
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                stringResource(R.string.plan_protocol_title),
                color = TextPrimary,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        // Active only, Required -> Recommended -> Consider, then
        // rule id. The unfiltered count tells "all dismissed" apart
        // from "none compiled"; loading tells both apart from unknown.
        val activePrecautions = precautions
            .filter { it.state == "ACTIVE" }
            .sortedWith(
                compareBy<com.barsentinel.data.local.PrecautionEntity> {
                    when (it.level) {
                        "REQUIRED" -> 0
                        "RECOMMENDED" -> 1
                        else -> 2
                    }
                }.thenBy { it.ruleId }
            )
        when {
            !detailLoaded -> {
                LoadingRow(stringResource(R.string.common_loading))
            }
            activePrecautions.isEmpty() -> {
                Text(
                    if (precautions.isEmpty()) {
                        stringResource(R.string.plan_protocol_empty)
                    } else {
                        stringResource(
                            R.string.plan_protocol_all_dismissed,
                            precautions.size
                        )
                    },
                    color = TextSecondary,
                    fontSize = 14.sp, lineHeight = 20.sp
                )
            }
            else -> {
                activePrecautions.forEachIndexed { index, entity ->
                    if (index > 0) GroupedDivider()
                    val precaution = Precaution(
                        ruleId = entity.ruleId,
                        level = runCatching {
                            PrecautionLevel.valueOf(entity.level)
                        }.getOrDefault(PrecautionLevel.CONSIDER),
                        action = entity.action,
                        triggerText = entity.triggerText,
                        // R-08's reason comes from the stored
                        // connectivity answer: unknown stays unknown,
                        // never misreported as poor.
                        args = if (entity.ruleId == "R-08" &&
                            connectivity != null
                        ) {
                            listOf(connectivity)
                        } else {
                            emptyList()
                        }
                    )
                    val actionText = precautionActionLabel(precaution)
                    val triggerText = precautionTriggerLabel(precaution)
                    val levelText = precautionLevelLabel(entity.level)
                    // Pill stacked above the action: at large font
                    // sizes a side-by-side row squeezes the action
                    // into a column of single words. Level colours
                    // mirror the wizard (brick / mustard / slate).
                    BentoPill(
                        text = levelText,
                        containerColor = when (entity.level) {
                            "REQUIRED" -> BentoBrick
                            "RECOMMENDED" -> BentoMustard
                            else -> BentoSlate
                        },
                        contentColor = when (entity.level) {
                            "RECOMMENDED" -> BentoMustardInk
                            else -> BentoOnTile
                        },
                        showDot = false
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        actionText,
                        color = TextPrimary,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (triggerText.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            triggerText,
                            color = TextSecondary,
                            fontSize = 13.sp, lineHeight = 17.sp
                        )
                    }
                }
            }
        }
    }
    Spacer(modifier = Modifier.height(12.dp))

    // Schedule and check-ins in one grouped card: You-style icon
    // rows with dividers, each fact stated once.
    BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
        IconDetailRow(
            icon = Icons.Filled.Schedule,
            label = stringResource(R.string.envelope_detail_starts),
            value = formatLocalTime(envelope.startEpochMillis)
        )
        GroupedDivider()
        IconDetailRow(
            icon = Icons.Filled.Event,
            label = stringResource(R.string.envelope_detail_expected_end),
            value = formatLocalTime(envelope.expectedEndEpochMillis)
        )
        GroupedDivider()
        IconDetailRow(
            icon = Icons.Filled.Timer,
            label = stringResource(R.string.envelope_detail_checkin_every),
            value = stringResource(R.string.common_minutes, envelope.intervalMinutes)
        )
        GroupedDivider()
        IconDetailRow(
            icon = Icons.Filled.HourglassEmpty,
            label = stringResource(R.string.envelope_detail_grace),
            value = stringResource(R.string.common_minutes, envelope.graceMinutes)
        )
        GroupedDivider()
        IconDetailRow(
            icon = Icons.Filled.Shield,
            label = stringResource(R.string.envelope_detail_tier),
            value = tierLabel(envelope.tier)
        )
        GroupedDivider()
        IconDetailRow(
            icon = Icons.Filled.CheckCircle,
            label = stringResource(R.string.envelope_detail_checkins_done),
            value = "$checkInCount"
        )
        if (status == EnvelopeLifecycle.LIVE ||
            status == EnvelopeLifecycle.ACTIVE
        ) {
            GroupedDivider()
            val next = (lastCheckInEpochMillis ?: envelope.startEpochMillis) +
                envelope.intervalMinutes * 60_000L
            IconDetailRow(
                icon = Icons.Filled.Notifications,
                label = stringResource(R.string.envelope_detail_next_checkin),
                // Overdue is stated, never left as a past time to
                // work out — practice plans included, with no fake
                // buddy alert behind it.
                value = if (next <= System.currentTimeMillis()) {
                    stringResource(
                        R.string.plans14_checkin_overdue,
                        formatLocalTime(next)
                    )
                } else {
                    formatLocalTime(next)
                }
            )
        }
    }
    Spacer(modifier = Modifier.height(12.dp))

    if (recentEvents.isNotEmpty()) {
        BentoColumnCard(
            modifier = Modifier.fillMaxWidth(),
            onClick = onOpenTimeline
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BentoIconChip(
                    icon = Icons.Filled.History,
                    containerColor = BentoMustardSoft,
                    contentColor = BentoMustardInk
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    stringResource(R.string.envelope_detail_view_timeline),
                    color = BentoTeal,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                recentEvents.forEach { event ->
                    Row {
                        Text(
                            eventTypeLabel(event.type),
                            color = TextPrimary,
                            fontSize = 13.sp,
                            lineHeight = 17.sp,
                            fontWeight = FontWeight.Bold,
                            // The label wraps inside its share so a long
                            // Bangla event name can never squeeze the time
                            // off the right edge.
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            formatLocalTime(event.timestampEpochMillis),
                            color = TextMuted,
                            fontSize = 13.sp, lineHeight = 17.sp
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    }

    when (status) {
        EnvelopeLifecycle.DRAFT -> {
            BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                GhostButton(
                    text = stringResource(R.string.envelope_detail_close),
                    onClick = { showCloseConfirm = true },
                    enabled = !isBusy
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
        EnvelopeLifecycle.PROPOSED -> {
            BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                if (!isPractice && !accepted && !goLiveBlocked) {
                    // Going live without acceptance stays possible
                    // where no Required precaution blocks it, but
                    // demoted below the next-step card. Practice
                    // plans always rehearse send → accept → live.
                    GhostButton(
                        text = stringResource(R.string.envelope_go_live_without_buddy),
                        onClick = onMarkLive,
                        enabled = !isBusy && detailLoaded &&
                            !proposalUnavailable
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
                GhostButton(
                    text = stringResource(R.string.envelope_detail_close),
                    onClick = { showCloseConfirm = true },
                    enabled = !isBusy
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
        EnvelopeLifecycle.LIVE, EnvelopeLifecycle.ACTIVE -> {
            BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GhostButton(
                        text = stringResource(R.string.envelope_detail_extend),
                        onClick = onExtend,
                        enabled = !isBusy,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    GhostButton(
                        text = stringResource(R.string.envelope_detail_close),
                        onClick = { showCloseConfirm = true },
                        enabled = !isBusy,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
            }
            // Live location sharing: per-envelope switch, on only
            // while LIVE and only with an accepted buddy to share
            // with. Three fact rows say who sees it, how often it
            // updates, and when it stops. Practice plans have no
            // mirror and nobody to share with, so no switch at all.
            if (!isPractice) {
                Spacer(modifier = Modifier.height(12.dp))
                BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.location_sharing_title),
                            color = TextPrimary,
                            fontSize = 15.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        val sharingLabel = stringResource(R.string.location_sharing_title)
                        Switch(
                            checked = sharingOn,
                            onCheckedChange = onSharingChange,
                            // Always turn-off-able: sharingOn alone
                            // enables the switch, whatever else is busy.
                            enabled = sharingOn ||
                                (!isBusy && hasAcceptance && !sharingPending),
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
                    Spacer(modifier = Modifier.height(12.dp))
                    DetailRow(
                        stringResource(R.string.location_who_sees),
                        stringResource(R.string.location_who_sees_value)
                    )
                    DetailRow(
                        stringResource(R.string.location_updates),
                        stringResource(R.string.location_updates_value)
                    )
                    DetailRow(
                        stringResource(R.string.location_stops),
                        stringResource(R.string.location_stops_value)
                    )
                    if (sharingPending) {
                        Text(
                            stringResource(R.string.location_sharing_pending),
                            color = TextMuted, fontSize = 13.sp, lineHeight = 17.sp
                        )
                    }
                    if (sharingOn && approximateOnly) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            stringResource(R.string.location_sharing_approximate),
                            color = TextMuted, fontSize = 13.sp, lineHeight = 17.sp
                        )
                    }
                    val sharingErrorValue = sharingError
                    if (sharingErrorValue != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(sharingErrorValue, color = BentoBrick, fontSize = 13.sp, lineHeight = 17.sp)
                    }
                    if (locationPermissionDenied) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            stringResource(R.string.location_permission_denied),
                            color = BentoBrick, fontSize = 13.sp, lineHeight = 17.sp
                        )
                        val detailContext = LocalContext.current
                        TextButton(
                            onClick = {
                                val intent = Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", detailContext.packageName, null)
                                )
                                runCatching { detailContext.startActivity(intent) }
                            },
                            contentPadding = PaddingValues(0.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(
                                stringResource(R.string.common_open_app_settings),
                                color = BentoTeal,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            }
        }
        EnvelopeLifecycle.ESCALATING -> {
            // Re-SOS is the red card under the focal tile; the plan
            // can still be closed (CLOSED_SOS) from here.
            BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                GhostButton(
                    text = stringResource(R.string.envelope_detail_close),
                    onClick = { showCloseConfirm = true },
                    enabled = !isBusy
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    // Report actions as icon rows in one grouped card. A change can
    // only be reported while the plan is still open; an incident can
    // be reported either way.
    BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
        if (!terminal) {
            ReportRow(
                icon = Icons.Filled.SwapHoriz,
                title = stringResource(R.string.envelope_detail_report_change),
                onClick = onReportChange
            )
            GroupedDivider()
        }
        ReportRow(
            icon = Icons.Filled.ReportProblem,
            title = stringResource(R.string.envelope_detail_report_incident),
            onClick = onReportIncident
        )
    }

    if (isPractice) {
        Spacer(modifier = Modifier.height(12.dp))
        BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
            PracticePill()
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                stringResource(
                    if (liveLike) {
                        R.string.practice_delete_live_hint
                    } else {
                        R.string.practice_delete_hint
                    }
                ),
                color = TextSecondary,
                fontSize = 13.sp, lineHeight = 17.sp
            )
            Spacer(modifier = Modifier.height(12.dp))
            BentoButton(
                text = stringResource(R.string.practice_delete),
                onClick = { showDeleteConfirm = true },
                enabled = !isBusy && !liveLike,
                containerColor = BentoBrick,
                contentColor = BentoOnTile
            )
        }
    }

    if (showCloseConfirm) {
        AlertDialog(
            modifier = Modifier.safeDrawingPadding().imePadding(),
            properties = DialogProperties(decorFitsSystemWindows = false),
            onDismissRequest = { showCloseConfirm = false },
            containerColor = BentoSurface,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    stringResource(R.string.plan_close_confirm_title),
                    color = TextPrimary
                )
            },
            text = {
                Text(
                    stringResource(
                        if (liveLike) {
                            R.string.plan_close_confirm_live_body
                        } else {
                            R.string.plan_close_confirm_body
                        }
                    ),
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showCloseConfirm = false
                    onClose()
                }) {
                    Text(
                        stringResource(R.string.envelope_detail_close),
                        color = BentoBrick,
                        fontSize = 14.sp, lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showCloseConfirm = false }) {
                    Text(
                        stringResource(R.string.common_cancel),
                        color = TextSecondary,
                        fontSize = 14.sp, lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        )
    }

    if (showDeleteConfirm && isPractice) {
        AlertDialog(
            modifier = Modifier.safeDrawingPadding().imePadding(),
            properties = DialogProperties(decorFitsSystemWindows = false),
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = BentoSurface,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    stringResource(R.string.plan_practice_delete_confirm_title),
                    color = TextPrimary
                )
            },
            text = {
                Text(
                    stringResource(R.string.plan_practice_delete_confirm_body),
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    onDeletePracticePlan()
                }) {
                    Text(
                        stringResource(R.string.practice_delete),
                        color = BentoBrick,
                        fontSize = 14.sp, lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(
                        stringResource(R.string.common_cancel),
                        color = TextSecondary,
                        fontSize = 14.sp, lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        )
    }

    if (showPracticeBlockerConfirm) {
        AlertDialog(
            modifier = Modifier.safeDrawingPadding().imePadding(),
            properties = DialogProperties(decorFitsSystemWindows = false),
            onDismissRequest = { showPracticeBlockerConfirm = false },
            containerColor = BentoSurface,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    stringResource(R.string.plan_close_practice_go_live),
                    color = TextPrimary
                )
            },
            text = {
                Text(
                    stringResource(R.string.plan_close_practice_go_live_body),
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showPracticeBlockerConfirm = false
                    onClosePracticeAndGoLive()
                }) {
                    Text(
                        stringResource(R.string.plan_close_practice_go_live),
                        color = BentoTeal,
                        fontSize = 14.sp, lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showPracticeBlockerConfirm = false }) {
                    Text(
                        stringResource(R.string.common_cancel),
                        color = TextSecondary,
                        fontSize = 14.sp, lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        )
    }

    if (showBuddyPicker && !isPractice) {
        // The designated second contact can never be the buddy —
        // by id or by normalised phone — so they are not offered,
        // and the dialog says why in one line. The advocate's own
        // row is shown disabled and labelled "(you)".
        val secondContact = contacts.firstOrNull {
            it.id == envelope.secondContactId
        }
        val secondPhone = secondContact?.phone
            ?.let { PhoneNormalization.normalize(it) }
        val pickerContacts = contacts.filter { contact ->
            contact.id != envelope.secondContactId &&
                (secondPhone == null ||
                    PhoneNormalization.normalize(contact.phone) != secondPhone)
        }
        AlertDialog(
            modifier = Modifier.safeDrawingPadding().imePadding(),
            properties = DialogProperties(decorFitsSystemWindows = false),
            onDismissRequest = { showBuddyPicker = false },
            containerColor = BentoSurface,
            shape = RoundedCornerShape(24.dp),
            title = { Text(stringResource(R.string.envelope_detail_send_to_buddy), color = TextPrimary) },
            text = {
                Column {
                    if (envelope.secondContactId != null) {
                        Text(
                            if (secondContactName != null) {
                                stringResource(
                                    R.string.plan_picker_second_excluded,
                                    secondContactName
                                )
                            } else {
                                stringResource(
                                    R.string.plan_picker_second_excluded_generic
                                )
                            },
                            color = TextSecondary,
                            fontSize = 13.sp, lineHeight = 17.sp
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                    if (declined && sendContact != null) {
                        BentoButton(
                            text = if (sendingBuddy) {
                                stringResource(R.string.plan_sending)
                            } else {
                                stringResource(
                                    R.string.plan_send_again_to,
                                    sendContact.name
                                )
                            },
                            onClick = {
                                showBuddyPicker = false
                                onSendToBuddy(sendContact)
                            },
                            enabled = sendEnabled
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                    if (pickerContacts.isEmpty()) {
                        Text(stringResource(R.string.envelope_detail_no_contacts))
                        Spacer(modifier = Modifier.height(12.dp))
                        BentoButton(
                            text = stringResource(R.string.envelope_add_trusted_contact),
                            onClick = {
                                showBuddyPicker = false
                                onAddTrustedContact()
                            }
                        )
                    } else {
                        // Height-capped and scrollable: a long contact
                        // list can never push Cancel off screen.
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .heightIn(max = 360.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            pickerContacts.forEach { contact ->
                                val isOwnRow = ownPhone != null &&
                                    PhoneNormalization.normalize(ownPhone) ==
                                    PhoneNormalization.normalize(contact.phone)
                                TextButton(
                                    onClick = {
                                        showBuddyPicker = false
                                        onSendToBuddy(contact)
                                    },
                                    enabled = !isOwnRow && sendEnabled,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        if (isOwnRow) {
                                            stringResource(
                                                R.string.plan_picker_own_row,
                                                contact.name,
                                                contact.phone
                                            )
                                        } else {
                                            "${contact.name} · ${contact.phone}"
                                        },
                                        color = if (isOwnRow) TextMuted else TextPrimary,
                                        fontSize = 14.sp,
                                        lineHeight = 20.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showBuddyPicker = false }) {
                    Text(stringResource(R.string.common_cancel), color = TextSecondary, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

/** Call / Message ghost row for the buddy, dialler and SMS intents. */
@Composable
private fun BuddyCallMessageRow(name: String, phone: String) {
    val context = LocalContext.current
    Row(
        modifier = Modifier.height(IntrinsicSize.Max),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
            GhostButton(
                modifier = Modifier.fillMaxHeight(),
                text = stringResource(R.string.home_buddy_call, name),
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone"))
                        )
                    }
                }
            )
        }
        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
            GhostButton(
                modifier = Modifier.fillMaxHeight(),
                text = stringResource(R.string.home_buddy_message, name),
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$phone"))
                        )
                    }
                }
            )
        }
    }
}

/** You-style grouped row: icon chip, label, value on the right. */
@Composable
private fun IconDetailRow(icon: ImageVector, label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BentoIconChip(
            icon = icon,
            containerColor = BentoTealSoft,
            contentColor = BentoTeal
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            label,
            color = TextMuted,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            value,
            color = TextPrimary,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}

/** You-style report row: icon chip, title, chevron. */
@Composable
private fun ReportRow(icon: ImageVector, title: String, onClick: () -> Unit) {
    Surface(
        color = Color.Transparent,
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BentoIconChip(
                icon = icon,
                containerColor = BentoTealSoft,
                contentColor = BentoTeal
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                title,
                color = TextPrimary,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = TextFaint
            )
        }
    }
}

@Composable
private fun GroupedDivider() {
    Spacer(modifier = Modifier.height(8.dp))
    HorizontalDivider(color = BentoBorder)
    Spacer(modifier = Modifier.height(8.dp))
}

@Composable
private fun DetailRow(label: String, value: String) {
    // One DetailRow form: 14/14, equal weights, 8dp apart, value
    // right-aligned so a long Bangla label and a long value wrap
    // inside their own halves instead of crowding each other.
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            label,
            color = TextMuted,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            modifier = Modifier.weight(1f)
        )
        Text(
            value,
            color = TextPrimary,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}

/** Secondary action: a muted pill inside its white tile. */
@Composable
private fun GhostButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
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
            lineHeight = 20.sp,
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
