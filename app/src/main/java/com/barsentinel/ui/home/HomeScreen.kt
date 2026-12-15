package com.barsentinel.ui.home

import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Message
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import com.barsentinel.R
import com.barsentinel.data.local.ContactEntity
import com.barsentinel.data.sos.ShakeSosController
import com.barsentinel.data.sos.ShakeSosSettings
import com.barsentinel.data.sos.SmsDispatchResult
import com.barsentinel.data.sos.SmsDispatcher
import com.barsentinel.domain.settings.SosConfirmationMode
import com.barsentinel.domain.sos.SosHomeRules
import com.barsentinel.domain.sos.SosRecipient
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoIconChip
import com.barsentinel.ui.components.MessageRow
import com.barsentinel.ui.components.ProfileAvatar
import com.barsentinel.ui.PermissionHelp
import com.barsentinel.ui.rememberDirectCaller
import com.barsentinel.ui.formatAppDateTime
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoMuted
import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoSos
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealSoft
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * SOS-first Home (direction A): calm light screen, one giant red SOS
 * circle in the centre, a readiness pill with real facts, and three
 * tiles — 999 dialler, Watch me, Broadcast.
 *
 * Fix Pass A honesty rules: "Protected" is claimed only when SOS
 * could actually text the circle (valid recipients + SMS + device
 * lock) — SOS itself fires and records either way; an
 * active SOS and a live Watch-me timer are shown as independent
 * facts with their own end actions; the setup card sits above the
 * tiles while setup is incomplete; loading is never shown as empty.
 */
@Composable
fun HomeScreen(
    onOpenSos: (String?) -> Unit,
    onOpenWatch: () -> Unit,
    onOpenCircle: () -> Unit,
    onOpenYou: () -> Unit
) {
    val context = LocalContext.current
    val directCaller = rememberDirectCaller()
    val app = context.applicationContext as BarSentinelApp
    val viewModel: HomeViewModel = viewModel(
        factory = HomeViewModelFactory(app.container, context.applicationContext)
    )
    val state by viewModel.state.collectAsState()
    val advocateName by viewModel.advocateName.collectAsState()
    val photoPath by viewModel.photoPath.collectAsState()
    val contacts by viewModel.contacts.collectAsState()
    val contactsLoaded by viewModel.contactsLoaded.collectAsState()
    val validCount by viewModel.validRecipientCount.collectAsState()
    val ownPhone by viewModel.ownPhone.collectAsState()
    val liveEnvelope by viewModel.liveEnvelope.collectAsState()
    val escalatingEnvelope by viewModel.escalatingEnvelope.collectAsState()
    val windowSeconds by viewModel.sosWindowSeconds.collectAsState()
    val confirmationMode by viewModel.sosConfirmationMode.collectAsState()
    val justCheckedIn by viewModel.justCheckedIn.collectAsState()
    val checkInFailed by viewModel.checkInFailed.collectAsState()
    val shakeRunning by ShakeSosController.running.collectAsState()
    val scope = rememberCoroutineScope()
    var showBroadcast by remember { mutableStateOf(false) }
    var smsGranted by remember { mutableStateOf<Boolean?>(hasSmsPermission(context)) }
    var lockReady by remember { mutableStateOf<Boolean?>(null) }
    var banner by remember { mutableStateOf<HomeBanner?>(null) }
    var checkingIn by remember { mutableStateOf(false) }
    var ending by remember { mutableStateOf(false) }
    val smsPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        smsGranted = granted
        if (granted) {
            PermissionHelp.clearAsked(context, Manifest.permission.SEND_SMS)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onResume()
                smsGranted = hasSmsPermission(context)
                if (smsGranted == true) {
                    PermissionHelp.clearAsked(
                        context, Manifest.permission.SEND_SMS
                    )
                }
                lockReady = deviceLockReady(context)
                ShakeSosController.reconcile(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Independent facts (M10): the hero state prioritises SOS, but a
    // live timer card must still show beside an active SOS.
    val live = (state as? HomeUiState.Live) ?: liveEnvelope?.let { envelope ->
        val now = System.currentTimeMillis()
        HomeUiState.Live(
            envelope = envelope,
            minutesLeft = SosHomeRules.minutesLeftCeil(
                now, envelope.expectedEndEpochMillis
            ),
            nextCheckInMinutes = 0,
            checkInCurrent = 0,
            checkInTotal = 1,
            overdue = SosHomeRules.isOverdue(
                now, envelope.expectedEndEpochMillis
            ),
            buddyName = null,
            buddyPhone = null
        )
    }
    val escalating = escalatingEnvelope != null
    val readiness = SosHomeRules.readiness(validCount, smsGranted, lockReady)
    val needsSetup = contactsLoaded && state !is HomeUiState.Loading &&
        (validCount == 0 || smsGranted == false)
    val sosCircleSize = if (liveEnvelope != null || escalating || needsSetup) {
        184.dp
    } else {
        224.dp
    }
    // Grow with font scale (capped by width) so the label never clips.
    val fontScale = LocalDensity.current.fontScale
    val circleSize = minOf(
        sosCircleSize * fontScale.coerceIn(1f, 1.35f),
        (LocalConfiguration.current.screenWidthDp.dp - 44.dp)
            .coerceAtLeast(160.dp)
    )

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
                .padding(top = 14.dp, bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.home_brand),
                        color = BentoInk,
                        fontSize = 28.sp,
                        lineHeight = 32.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = stringResource(R.string.home_brand_sub),
                        color = BentoMuted,
                        fontSize = 13.sp,
                        lineHeight = 17.sp
                    )
                }
                val avatarDesc = stringResource(R.string.home_avatar_desc)
                ProfileAvatar(
                    name = advocateName,
                    photoPath = photoPath,
                    size = 48.dp,
                    containerColor = BentoTeal,
                    contentColor = BentoOnTile,
                    modifier = Modifier
                        .semantics {
                            role = Role.Button
                            contentDescription = avatarDesc
                        }
                        .clickable { onOpenYou() }
                )
            }
            Spacer(modifier = Modifier.height(14.dp))

            ProtectedPill(
                readiness = readiness,
                validCount = validCount,
                escalating = escalating,
                liveMinutesLeft = live?.minutesLeft,
                liveOverdue = live?.overdue == true,
                shakeConfigured = ShakeSosSettings.isConfigured(
                    context, ShakeSosSettings.boundUid(context)
                ),
                shakeRunning = shakeRunning
            )
            Spacer(modifier = Modifier.height(20.dp))

            // The giant SOS circle. Tap opens the SOS screen, where
            // the auth gate + cancel countdown run — Home itself
            // never fires anything. While an SOS is active the tap
            // opens SOS management (end it / send again).
            val sosDesc = stringResource(R.string.sos_bar_hint)
            Surface(
                modifier = Modifier
                    .size(circleSize)
                    .shadow(
                        elevation = 18.dp,
                        shape = CircleShape,
                        ambientColor = BentoSos,
                        spotColor = BentoSos
                    )
                    .semantics {
                        role = Role.Button
                        contentDescription = sosDesc
                    },
                shape = CircleShape,
                color = BentoSos,
                contentColor = BentoOnTile,
                onClick = {
                    onOpenSos(escalatingEnvelope?.id ?: liveEnvelope?.id)
                }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = stringResource(R.string.sos_bar_label),
                        fontSize = 56.sp,
                        lineHeight = 60.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 2.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            escalating -> stringResource(
                                R.string.home_sos_active_detail
                            )
                            confirmationMode == SosConfirmationMode.HOLD ->
                                stringResource(R.string.home_sos_hold_hint)
                            else -> stringResource(
                                R.string.home_sos_tap_hint, windowSeconds
                            )
                        },
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = BentoOnTile.copy(alpha = 0.9f),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = stringResource(
                    when {
                        escalating -> R.string.home_caption_escalating
                        readiness == SosHomeRules.Readiness.READY ->
                            R.string.home_sos_caption
                        readiness == SosHomeRules.Readiness.NO_RECIPIENTS ->
                            R.string.home_caption_no_circle
                        readiness == SosHomeRules.Readiness.SMS_OFF ->
                            R.string.home_caption_sms_off
                        readiness == SosHomeRules.Readiness.NO_LOCK ->
                            R.string.home_caption_no_lock
                        else -> R.string.home_caption_checking
                    }
                ),
                color = BentoMuted,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                textAlign = TextAlign.Center
            )

            banner?.let { current ->
                Spacer(modifier = Modifier.height(14.dp))
                HomeBannerRow(current)
            }

            if (state is HomeUiState.Loading || !contactsLoaded) {
                Spacer(modifier = Modifier.height(16.dp))
                MessageRow(
                    icon = Icons.Filled.Schedule,
                    title = stringResource(R.string.home_loading),
                    containerColor = BentoTealSoft,
                    contentColor = BentoTeal
                )
            }

            // Active SOS first (C1): always an end-SOS surface while
            // an ESCALATING envelope exists.
            if (escalating) {
                Spacer(modifier = Modifier.height(16.dp))
                BentoColumnCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = BentoBrickSoft,
                    contentColor = BentoBrick
                ) {
                    Text(
                        text = stringResource(R.string.home_sos_card_title),
                        fontSize = 16.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.home_sos_card_body),
                        fontSize = 13.sp,
                        lineHeight = 17.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    BentoButton(
                        text = stringResource(R.string.home_end_sos),
                        onClick = {
                            if (ending) return@BentoButton
                            ending = true
                            viewModel.endEscalatingSos { ended ->
                                ending = false
                                banner = if (ended) {
                                    HomeBanner(
                                        context.getString(
                                            R.string.home_end_sos_done
                                        ),
                                        isError = false
                                    )
                                } else {
                                    HomeBanner(
                                        context.getString(
                                            R.string.home_end_sos_failed
                                        ),
                                        isError = true
                                    )
                                }
                            }
                        },
                        enabled = !ending,
                        containerColor = BentoSurface,
                        contentColor = BentoBrick
                    )
                }
            }

            // Live Watch-me timer — independent of any active SOS.
            if (live != null) {
                Spacer(modifier = Modifier.height(16.dp))
                WatchActiveCard(
                    live = live,
                    justCheckedIn = justCheckedIn,
                    checkInFailed = checkInFailed,
                    busy = checkingIn || ending,
                    onCheckIn = {
                        if (checkingIn) return@WatchActiveCard
                        checkingIn = true
                        checkInWithSms(
                            context, viewModel, contacts, ownPhone, scope
                        ) { result ->
                            checkingIn = false
                            banner = result
                        }
                    },
                    onEnd = {
                        if (ending) return@WatchActiveCard
                        ending = true
                        endWatchWithSms(
                            context, viewModel, contacts, ownPhone, scope
                        ) { result ->
                            ending = false
                            banner = result
                        }
                    }
                )
            }

            // Setup above the tiles while it is incomplete (M7).
            if (needsSetup) {
                Spacer(modifier = Modifier.height(16.dp))
                SetupCard(
                    circleEmpty = validCount == 0,
                    smsMissing = smsGranted == false,
                    onAddCircle = onOpenCircle,
                    onAllowSms = {
                        PermissionHelp.onAllowTapped(
                            context, Manifest.permission.SEND_SMS
                        ) {
                            smsPermissionLauncher.launch(
                                Manifest.permission.SEND_SMS
                            )
                        }
                    }
                )
            }

            Spacer(modifier = Modifier.height(18.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HomeTile(
                    icon = Icons.Filled.Call,
                    title = stringResource(R.string.home_tile_call_999),
                    subtitle = stringResource(R.string.home_tile_call_999_sub),
                    iconContainer = BentoBrickSoft,
                    iconContent = BentoBrick,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onClick = {
                        directCaller.call("999") {
                            banner = HomeBanner(
                                context.getString(R.string.home_dial_failed),
                                isError = true
                            )
                        }
                    }
                )
                HomeTile(
                    icon = Icons.Filled.Schedule,
                    title = stringResource(R.string.home_tile_watch),
                    subtitle = stringResource(R.string.home_tile_watch_sub),
                    iconContainer = BentoMustardSoft,
                    iconContent = BentoMustardInk,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onClick = onOpenWatch
                )
                HomeTile(
                    icon = Icons.Filled.Message,
                    title = stringResource(R.string.home_tile_broadcast),
                    subtitle = stringResource(R.string.home_tile_broadcast_sub),
                    iconContainer = BentoTealSoft,
                    iconContent = BentoTeal,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onClick = { showBroadcast = true }
                )
            }

            // Honest filler instead of an empty bottom: who is in
            // the circle and who is blocked from being texted.
            if (contactsLoaded && contacts.isNotEmpty() &&
                liveEnvelope == null && !escalating && !needsSetup
            ) {
                Spacer(modifier = Modifier.height(16.dp))
                CircleSummaryCard(
                    contacts = contacts,
                    ownPhone = ownPhone,
                    validCount = validCount ?: 0
                )
            }
        }
    }

    if (showBroadcast) {
        BroadcastDialog(
            contacts = contacts,
            ownPhone = ownPhone,
            onDismiss = { showBroadcast = false }
        )
    }
}

/** One honest outcome line, shown as a structured row, never plain text. */
data class HomeBanner(val message: String, val isError: Boolean)

@Composable
fun HomeBannerRow(banner: HomeBanner) {
    MessageRow(
        icon = if (banner.isError) {
            Icons.Filled.WarningAmber
        } else {
            Icons.Filled.CheckCircle
        },
        title = banner.message,
        containerColor = if (banner.isError) BentoMustardSoft else BentoTealSoft,
        contentColor = if (banner.isError) BentoMustardInk else BentoTeal
    )
}

/**
 * One pill, real facts only (M1/M10): SOS active and/or Watch-me
 * time left as independent facts; otherwise Protected only when
 * SOS could actually text the circle, else the missing piece. Shake
 * state is the real service state, not the stored flag.
 */
@Composable
private fun ProtectedPill(
    readiness: SosHomeRules.Readiness,
    validCount: Int?,
    escalating: Boolean,
    liveMinutesLeft: Int?,
    liveOverdue: Boolean,
    shakeConfigured: Boolean,
    shakeRunning: Boolean
) {
    val watchDetail = liveMinutesLeft?.let { minutes ->
        if (liveOverdue) {
            stringResource(R.string.home_watch_overdue)
        } else {
            stringResource(
                R.string.home_watch_active, formatRemaining(minutes)
            )
        }
    }
    val (container, content, headline, detail) = when {
        escalating -> PillParts(
            BentoBrickSoft, BentoBrick,
            stringResource(R.string.home_sos_active),
            listOfNotNull(
                stringResource(R.string.home_sos_active_detail),
                watchDetail
            ).joinToString(" · ")
        )
        readiness == SosHomeRules.Readiness.CHECKING -> PillParts(
            BentoTealSoft, BentoTeal,
            stringResource(R.string.home_checking), watchDetail
        )
        readiness == SosHomeRules.Readiness.NO_RECIPIENTS -> PillParts(
            BentoMustardSoft, BentoMustardInk,
            stringResource(R.string.home_no_circle),
            listOfNotNull(
                stringResource(R.string.home_no_circle_hint), watchDetail
            ).joinToString(" · ")
        )
        readiness == SosHomeRules.Readiness.SMS_OFF -> PillParts(
            BentoMustardSoft, BentoMustardInk,
            stringResource(R.string.home_not_ready_sms),
            listOfNotNull(
                validCount?.let {
                    stringResource(R.string.home_protected_circle, it)
                },
                watchDetail
            ).joinToString(" · ").ifBlank { null }
        )
        readiness == SosHomeRules.Readiness.NO_LOCK -> PillParts(
            BentoMustardSoft, BentoMustardInk,
            stringResource(R.string.home_not_ready_lock),
            listOfNotNull(
                validCount?.let {
                    stringResource(R.string.home_protected_circle, it)
                },
                watchDetail
            ).joinToString(" · ").ifBlank { null }
        )
        else -> PillParts(
            BentoTealSoft, BentoTeal,
            stringResource(R.string.home_protected),
            listOfNotNull(
                validCount?.let {
                    stringResource(R.string.home_protected_circle, it)
                },
                if (shakeConfigured) {
                    stringResource(
                        if (shakeRunning) {
                            R.string.home_protected_shake_on
                        } else {
                            R.string.home_shake_not_running
                        }
                    )
                } else {
                    null
                },
                watchDetail
            ).joinToString(" · ").ifBlank { null }
        )
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = container,
        contentColor = content
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(content, CircleShape)
            )
            Spacer(modifier = Modifier.width(8.dp))
            // Wrap instead of truncating at 200% font scale.
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = headline,
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!detail.isNullOrBlank()) {
                    Text(
                        text = detail,
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                        fontWeight = FontWeight.Medium,
                        color = content.copy(alpha = 0.85f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private data class PillParts(
    val container: Color,
    val content: Color,
    val headline: String,
    val detail: String?
)

@Composable
private fun HomeTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    iconContainer: Color,
    iconContent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.heightIn(min = 104.dp),
        shape = RoundedCornerShape(20.dp),
        color = BentoSurface,
        contentColor = BentoInk,
        onClick = onClick
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 12.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            BentoIconChip(
                icon = icon,
                containerColor = iconContainer,
                contentColor = iconContent
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = title,
                fontSize = 15.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = BentoMuted,
                fontSize = 12.sp,
                lineHeight = 15.sp,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Running Watch-me timer: time left (ceil), overdue warning, actions. */
@Composable
private fun WatchActiveCard(
    live: HomeUiState.Live,
    justCheckedIn: Boolean,
    checkInFailed: Boolean,
    busy: Boolean,
    onCheckIn: () -> Unit,
    onEnd: () -> Unit
) {
    BentoColumnCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = BentoMustardSoft,
        contentColor = BentoMustardInk
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BentoIconChip(
                icon = Icons.Filled.Schedule,
                containerColor = BentoSurface,
                contentColor = BentoMustardInk
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (live.overdue) {
                        stringResource(R.string.home_watch_overdue)
                    } else {
                        stringResource(
                            R.string.home_watch_active,
                            formatRemaining(live.minutesLeft)
                        )
                    },
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = stringResource(
                        R.string.home_watch_until,
                        formatAppDateTime(
                            live.envelope.expectedEndEpochMillis, "HH:mm"
                        )
                    ),
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    color = BentoMustardInk.copy(alpha = 0.8f)
                )
            }
        }
        if (justCheckedIn || checkInFailed) {
            Spacer(modifier = Modifier.height(10.dp))
            MessageRow(
                icon = if (justCheckedIn) {
                    Icons.Filled.CheckCircle
                } else {
                    Icons.Filled.WarningAmber
                },
                title = stringResource(
                    if (justCheckedIn) R.string.home_watch_checked_in
                    else R.string.home_check_in_failed
                ),
                containerColor = BentoSurface,
                contentColor = if (justCheckedIn) BentoTeal else BentoBrick
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BentoButton(
                text = stringResource(R.string.home_check_in),
                onClick = onCheckIn,
                enabled = !busy,
                modifier = Modifier.weight(1f),
                containerColor = BentoTeal
            )
            BentoButton(
                text = stringResource(R.string.home_im_safe_end),
                onClick = onEnd,
                enabled = !busy,
                modifier = Modifier.weight(1f),
                containerColor = BentoSurface,
                contentColor = BentoTeal
            )
        }
    }
}

/** Circle summary with blocked numbers marked, never counted as reachable. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CircleSummaryCard(
    contacts: List<ContactEntity>,
    ownPhone: String?,
    validCount: Int
) {
    val blocked = contacts.count {
        !SosHomeRules.isValidRecipient(it.phone, ownPhone)
    }
    BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BentoIconChip(icon = Icons.Filled.Group)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.home_circle_summary_title),
                    fontSize = 15.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = BentoInk
                )
                Text(
                    text = contacts.joinToString(", ") { it.name },
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    color = BentoMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SummaryChip(
                text = stringResource(R.string.home_circle_valid, validCount),
                container = BentoTealSoft,
                content = BentoTeal
            )
            if (blocked > 0) {
                SummaryChip(
                    text = stringResource(
                        R.string.home_circle_blocked, blocked
                    ),
                    container = BentoMustardSoft,
                    content = BentoMustardInk
                )
            }
        }
    }
}

@Composable
private fun SummaryChip(text: String, container: Color, content: Color) {
    Surface(
        shape = RoundedCornerShape(50),
        color = container,
        contentColor = content
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * One-time setup: only the rows that are actually missing. Once the
 * circle has valid numbers and SMS is allowed this card never shows.
 */
@Composable
private fun SetupCard(
    circleEmpty: Boolean,
    smsMissing: Boolean,
    onAddCircle: () -> Unit,
    onAllowSms: () -> Unit
) {
    BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.home_setup_title),
            fontSize = 16.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.ExtraBold,
            color = BentoInk
        )
        if (circleEmpty) {
            Spacer(modifier = Modifier.height(12.dp))
            SetupRow(
                icon = Icons.Filled.Group,
                title = stringResource(R.string.home_setup_circle),
                subtitle = stringResource(R.string.home_setup_circle_sub),
                actionLabel = stringResource(R.string.home_setup_add),
                onAction = onAddCircle
            )
        }
        if (smsMissing) {
            Spacer(modifier = Modifier.height(12.dp))
            SetupRow(
                icon = Icons.Filled.Sms,
                title = stringResource(R.string.home_setup_sms),
                subtitle = stringResource(R.string.home_setup_sms_sub),
                actionLabel = stringResource(R.string.home_setup_allow),
                onAction = onAllowSms
            )
        }
    }
}

@Composable
private fun SetupRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        BentoIconChip(icon = icon)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 15.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.Bold,
                color = BentoInk
            )
            Text(
                text = subtitle,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                color = BentoMuted
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Surface(
            modifier = Modifier.heightIn(min = 48.dp),
            shape = RoundedCornerShape(50),
            color = BentoTeal,
            contentColor = BentoOnTile,
            onClick = onAction
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = actionLabel,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Broadcast: one SMS to the valid circle numbers (same validation
 * as SOS — blocked/own/duplicate numbers are excluded and counted
 * honestly). Sends run concurrently with progress; the dialog stays
 * dismissible while sending (the send itself continues). Result
 * colour/icon follow the outcome. Without SEND_SMS the dialog offers
 * Allow texting (system dialog, or app Settings when permanently
 * denied) and the button opens the messages app instead, labelled
 * so; a compose failure is reported, never silently dismissed.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BroadcastDialog(
    contacts: List<ContactEntity>,
    onDismiss: () -> Unit,
    ownPhone: String? = null
) {
    val context = LocalContext.current
    // App-scoped so dismissing mid-send does not cancel the texts.
    val sendScope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Main) }
    val helpText = stringResource(R.string.broadcast_help)
    val safeText = stringResource(R.string.broadcast_safe)
    var selected by remember { mutableStateOf(helpText) }
    var custom by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var sentSoFar by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<HomeBanner?>(null) }
    val body = custom.trim().ifBlank { selected }
    val valid = remember(contacts, ownPhone) {
        SosHomeRules.validRecipients(
            contacts.map { SosRecipient(it.name, it.phone) }, ownPhone
        )
    }
    val blockedCount = contacts.size - valid.size
    // State, not a one-off read: granting SMS from inside this dialog
    // (system dialog or a trip to Settings and back) must flip the
    // note and the confirm button to the real send path.
    var smsGranted by remember { mutableStateOf(hasSmsPermission(context)) }
    val smsPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        smsGranted = granted
        if (granted) {
            PermissionHelp.clearAsked(context, Manifest.permission.SEND_SMS)
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                smsGranted = hasSmsPermission(context)
                if (smsGranted) {
                    PermissionHelp.clearAsked(
                        context, Manifest.permission.SEND_SMS
                    )
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 8.dp),
        shape = RoundedCornerShape(24.dp),
        containerColor = BentoSurface,
        title = {
            Column {
                Text(
                    text = stringResource(R.string.broadcast_title),
                    fontSize = 20.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = BentoInk
                )
                Text(
                    text = when {
                        contacts.isEmpty() ->
                            stringResource(R.string.broadcast_no_circle)
                        valid.isEmpty() ->
                            stringResource(R.string.broadcast_no_valid)
                        else -> stringResource(
                            R.string.broadcast_sub, valid.size
                        )
                    },
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    color = BentoMuted
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BroadcastChip(
                        label = helpText,
                        selected = custom.isBlank() && selected == helpText,
                        onClick = { selected = helpText; custom = "" }
                    )
                    BroadcastChip(
                        label = safeText,
                        selected = custom.isBlank() && selected == safeText,
                        onClick = { selected = safeText; custom = "" }
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = custom,
                    onValueChange = { custom = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = {
                        Text(stringResource(R.string.broadcast_custom_hint))
                    },
                    singleLine = false,
                    maxLines = 3
                )
                if (blockedCount > 0 && valid.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    MessageRow(
                        icon = Icons.Filled.WarningAmber,
                        title = stringResource(
                            R.string.broadcast_invalid_note, blockedCount
                        )
                    )
                }
                if (valid.isNotEmpty() && !smsGranted) {
                    Spacer(modifier = Modifier.height(10.dp))
                    MessageRow(
                        icon = Icons.Filled.Sms,
                        title = stringResource(
                            R.string.broadcast_compose_note
                        ),
                        actionLabel = stringResource(
                            R.string.sos_sms_allow
                        ),
                        onAction = {
                            PermissionHelp.onAllowTapped(
                                context, Manifest.permission.SEND_SMS
                            ) {
                                smsPermissionLauncher.launch(
                                    Manifest.permission.SEND_SMS
                                )
                            }
                        }
                    )
                }
                if (sending) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            color = BentoTeal,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(
                                R.string.broadcast_sending
                            ) + " $sentSoFar/${valid.size}",
                            fontSize = 14.sp,
                            lineHeight = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = BentoInk
                        )
                    }
                }
                result?.let { banner ->
                    Spacer(modifier = Modifier.height(12.dp))
                    HomeBannerRow(banner)
                }
            }
        },
        confirmButton = {
            if (result == null) {
                TextButton(
                    enabled = valid.isNotEmpty() && body.isNotBlank() && !sending,
                    onClick = {
                        if (smsGranted) {
                            sending = true
                            sentSoFar = 0
                            sendScope.launch {
                                val (sent, total) = sendSmsToCircle(
                                    context, contacts, body, ownPhone
                                ) { done -> sentSoFar = done }
                                sending = false
                                result = when (
                                    SosHomeRules.broadcastOutcome(sent, total)
                                ) {
                                    SosHomeRules.BroadcastOutcome.ALL_SENT ->
                                        HomeBanner(
                                            context.getString(
                                                R.string.broadcast_sent,
                                                sent, total
                                            ),
                                            isError = false
                                        )
                                    SosHomeRules.BroadcastOutcome.PARTIAL ->
                                        HomeBanner(
                                            context.getString(
                                                R.string.broadcast_sent,
                                                sent, total
                                            ),
                                            isError = true
                                        )
                                    else -> HomeBanner(
                                        context.getString(
                                            R.string.broadcast_failed
                                        ),
                                        isError = true
                                    )
                                }
                            }
                        } else {
                            val opened = openSmsCompose(
                                context, contacts, body, ownPhone
                            )
                            if (opened) {
                                onDismiss()
                            } else {
                                result = HomeBanner(
                                    context.getString(
                                        R.string.broadcast_compose_failed
                                    ),
                                    isError = true
                                )
                            }
                        }
                    }
                ) {
                    Text(
                        text = stringResource(
                            if (smsGranted) {
                                R.string.broadcast_send
                            } else {
                                R.string.broadcast_open_messages
                            }
                        ),
                        fontWeight = FontWeight.ExtraBold,
                        color = BentoTeal
                    )
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text(
                        text = stringResource(R.string.broadcast_done),
                        fontWeight = FontWeight.ExtraBold,
                        color = BentoTeal
                    )
                }
            }
        },
        dismissButton = {
            if (result == null) {
                // Dismissible even while sending; sends continue.
                TextButton(onClick = onDismiss) {
                    Text(
                        text = stringResource(R.string.broadcast_cancel),
                        color = BentoMuted
                    )
                }
            }
        }
    )
}

@Composable
private fun BroadcastChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .semantics {
                role = Role.RadioButton
                this.selected = selected
            },
        shape = RoundedCornerShape(50),
        color = if (selected) BentoInk else BentoTealSoft,
        contentColor = if (selected) BentoOnTile else BentoInk,
        onClick = onClick
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                fontSize = 13.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** True when SEND_SMS is granted right now. */
fun hasSmsPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(
        context, Manifest.permission.SEND_SMS
    ) == PackageManager.PERMISSION_GRANTED

/**
 * Device-auth readiness for the pill: a secure lock screen exists
 * (biometric or credential). Same check the SOS screen runs.
 */
fun deviceLockReady(context: Context): Boolean =
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
        context.getSystemService(KeyguardManager::class.java)
            ?.isDeviceSecure == true
    } else {
        BiometricManager.from(context).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        ) == BiometricManager.BIOMETRIC_SUCCESS
    }

/**
 * Sends [body] concurrently to every valid circle number through
 * the real SMS dispatcher (same validation as SOS). Returns
 * (sent, total): "sent" means the radio confirmed it, never merely
 * that no exception was thrown. [onProgress] reports completions.
 */
suspend fun sendSmsToCircle(
    context: Context,
    contacts: List<ContactEntity>,
    body: String,
    ownPhone: String? = null,
    onProgress: ((Int) -> Unit)? = null
): Pair<Int, Int> {
    val recipients = SosHomeRules.validRecipients(
        contacts.map { SosRecipient(it.name, it.phone) }, ownPhone
    )
    var done = 0
    val sent = coroutineScope {
        recipients.map { recipient ->
            async {
                val result = SmsDispatcher.sendAndAwaitResult(
                    context, recipient.phoneNormalized, body
                )
                done++
                onProgress?.invoke(done)
                result == SmsDispatchResult.SENT
            }
        }.awaitAll().count { it }
    }
    return sent to recipients.size
}

/**
 * Opens the messages app pre-filled for the valid circle numbers.
 * False when no messages app could be opened — caller reports it.
 */
fun openSmsCompose(
    context: Context,
    contacts: List<ContactEntity>,
    body: String,
    ownPhone: String? = null
): Boolean {
    val recipients = SosHomeRules.validRecipients(
        contacts.map { SosRecipient(it.name, it.phone) }, ownPhone
    ).joinToString(";") { it.phoneNormalized }
    if (recipients.isBlank()) return false
    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$recipients"))
        .putExtra("sms_body", body)
    return runCatching { context.startActivity(intent) }.isSuccess
}

/**
 * The one shared end-Watch flow (M2): Home and Watch me end the
 * timer identically, then text the circle "I'm safe" and report
 * the SMS outcome honestly — sent x/y, or plainly not sent.
 */
fun endWatchWithSms(
    context: Context,
    viewModel: HomeViewModel,
    contacts: List<ContactEntity>,
    ownPhone: String?,
    scope: CoroutineScope,
    onBanner: (HomeBanner) -> Unit
) {
    viewModel.endWatch { ended ->
        if (!ended) {
            onBanner(
                HomeBanner(
                    context.getString(R.string.watch_end_failed),
                    isError = true
                )
            )
            return@endWatch
        }
        val valid = SosHomeRules.validRecipients(
            contacts.map { SosRecipient(it.name, it.phone) }, ownPhone
        )
        if (valid.isEmpty() || !hasSmsPermission(context)) {
            onBanner(
                HomeBanner(
                    context.getString(R.string.watch_ended_no_sms),
                    isError = true
                )
            )
            return@endWatch
        }
        scope.launch {
            val (sent, total) = sendSmsToCircle(
                context, contacts,
                context.getString(R.string.broadcast_safe), ownPhone
            )
            onBanner(
                if (sent > 0) {
                    HomeBanner(
                        context.getString(
                            R.string.watch_ended_sms, sent, total
                        ),
                        isError = sent < total
                    )
                } else {
                    HomeBanner(
                        context.getString(R.string.watch_ended_no_sms),
                        isError = true
                    )
                }
            )
        }
    }
}

/**
 * The one shared check-in flow (M3): extend the timer, then text
 * the circle the new end time — or plainly say the SMS was not
 * sent. [onBanner] always runs exactly once.
 */
fun checkInWithSms(
    context: Context,
    viewModel: HomeViewModel,
    contacts: List<ContactEntity>,
    ownPhone: String?,
    scope: CoroutineScope,
    onBanner: (HomeBanner?) -> Unit
) {
    viewModel.checkIn { newEndMillis ->
        if (newEndMillis == null) {
            // Failure is already surfaced by the card's failed row.
            onBanner(null)
            return@checkIn
        }
        val endLabel = SimpleDateFormat("HH:mm", Locale.getDefault())
            .format(Date(newEndMillis))
        val valid = SosHomeRules.validRecipients(
            contacts.map { SosRecipient(it.name, it.phone) }, ownPhone
        )
        if (valid.isEmpty() || !hasSmsPermission(context)) {
            onBanner(
                HomeBanner(
                    context.getString(
                        R.string.watch_checked_in_no_sms, endLabel
                    ),
                    isError = true
                )
            )
            return@checkIn
        }
        scope.launch {
            val body = context.getString(R.string.watch_sms_body, endLabel)
            val (sent, total) = sendSmsToCircle(
                context, contacts, body, ownPhone
            )
            onBanner(
                if (sent > 0) {
                    HomeBanner(
                        context.getString(
                            R.string.watch_checked_in_sms,
                            endLabel, sent, total
                        ),
                        isError = sent < total
                    )
                } else {
                    HomeBanner(
                        context.getString(
                            R.string.watch_checked_in_no_sms, endLabel
                        ),
                        isError = true
                    )
                }
            )
        }
    }
}

/** "45m" / "1h 20m" / "2h" — language-neutral duration for pills/cards. */
fun formatRemaining(minutes: Int): String {
    val safe = minutes.coerceAtLeast(0)
    val hours = safe / 60
    val mins = safe % 60
    return when {
        hours == 0 -> "${mins}m"
        mins == 0 -> "${hours}h"
        else -> "${hours}h ${mins}m"
    }
}
