package com.barsentinel.ui.home

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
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
import com.barsentinel.data.sos.SmsDispatchResult
import com.barsentinel.data.sos.SmsDispatcher
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoIconChip
import com.barsentinel.ui.components.ProfileAvatar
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
import kotlinx.coroutines.launch

/**
 * SOS-first Home (direction A): calm light screen, one giant red SOS
 * circle in the centre, a Protected pill with real facts, and three
 * tiles — Call 999, Watch me, Broadcast. No plan prerequisite, no
 * wizard. A setup card appears only while the circle is empty or SMS
 * permission is missing, then never nags again. A running Watch-me
 * timer gets one card with check-in and end actions.
 */
@Composable
fun HomeScreen(
    onOpenSos: (String?) -> Unit,
    onOpenWatch: () -> Unit,
    onOpenCircle: () -> Unit,
    onOpenYou: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as BarSentinelApp
    val viewModel: HomeViewModel = viewModel(factory = HomeViewModelFactory(app.container))
    val state by viewModel.state.collectAsState()
    val advocateName by viewModel.advocateName.collectAsState()
    val photoPath by viewModel.photoPath.collectAsState()
    val contacts by viewModel.contacts.collectAsState()
    val justCheckedIn by viewModel.justCheckedIn.collectAsState()
    val checkInFailed by viewModel.checkInFailed.collectAsState()
    var showBroadcast by remember { mutableStateOf(false) }
    var smsGranted by remember { mutableStateOf(hasSmsPermission(context)) }
    val smsPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> smsGranted = granted }

    // Re-read profile/timer on resume: edits may have landed on
    // another tab while this one was in front.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onResume()
                smsGranted = hasSmsPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val live = state as? HomeUiState.Live
    val escalating = state as? HomeUiState.Escalating
    val needsSetup = contacts.isEmpty() || !smsGranted
    val sosCircleSize = if (live != null || needsSetup) 184.dp else 224.dp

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
            // Header: brand + avatar (tap = You tab).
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
                state = state,
                circleCount = contacts.size,
                shakeOn = shakeSosEnabled(context)
            )
            Spacer(modifier = Modifier.height(20.dp))

            // The giant SOS circle. Tap opens the SOS screen, where the
            // cancel countdown runs — Home itself never fires anything.
            val sosDesc = stringResource(R.string.sos_bar_hint)
            Surface(
                modifier = Modifier
                    .size(sosCircleSize)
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
                onClick = { onOpenSos(escalating?.envelope?.id ?: live?.envelope?.id) }
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = stringResource(R.string.sos_bar_label),
                        fontSize = 56.sp,
                        lineHeight = 60.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 2.sp
                    )
                    Text(
                        text = stringResource(R.string.home_sos_tap_hint),
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = BentoOnTile.copy(alpha = 0.9f)
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.home_sos_caption),
                color = BentoMuted,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(18.dp))

            // Tiles: Call 999 / Watch me / Broadcast.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HomeTile(
                    icon = Icons.Filled.Call,
                    title = stringResource(R.string.home_tile_call_999),
                    subtitle = stringResource(R.string.home_tile_call_999_sub),
                    iconContainer = BentoBrickSoft,
                    iconContent = BentoBrick,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        context.startActivity(
                            Intent(Intent.ACTION_DIAL, Uri.parse("tel:999"))
                        )
                    }
                )
                HomeTile(
                    icon = Icons.Filled.Schedule,
                    title = stringResource(R.string.home_tile_watch),
                    subtitle = stringResource(R.string.home_tile_watch_sub),
                    iconContainer = BentoMustardSoft,
                    iconContent = BentoMustardInk,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenWatch
                )
                HomeTile(
                    icon = Icons.Filled.Message,
                    title = stringResource(R.string.home_tile_broadcast),
                    subtitle = stringResource(R.string.home_tile_broadcast_sub),
                    iconContainer = BentoTealSoft,
                    iconContent = BentoTeal,
                    modifier = Modifier.weight(1f),
                    onClick = { showBroadcast = true }
                )
            }

            if (live != null) {
                Spacer(modifier = Modifier.height(16.dp))
                WatchActiveCard(
                    live = live,
                    justCheckedIn = justCheckedIn,
                    checkInFailed = checkInFailed,
                    onCheckIn = { viewModel.checkIn() },
                    onEnd = { viewModel.endWatch() }
                )
            }

            if (needsSetup) {
                Spacer(modifier = Modifier.height(16.dp))
                SetupCard(
                    circleEmpty = contacts.isEmpty(),
                    smsMissing = !smsGranted,
                    onAddCircle = onOpenCircle,
                    onAllowSms = {
                        smsPermissionLauncher.launch(Manifest.permission.SEND_SMS)
                    }
                )
            }
        }
    }

    if (showBroadcast) {
        BroadcastDialog(
            contacts = contacts,
            onDismiss = { showBroadcast = false }
        )
    }
}

/**
 * One pill, real facts only: SOS active, or Protected with the circle
 * size (and shake state when that setting exists on this phone), or
 * the honest no-circle state. Nothing here is invented.
 */
@Composable
private fun ProtectedPill(state: HomeUiState, circleCount: Int, shakeOn: Boolean?) {
    val (container, content, headline, detail) = when {
        state is HomeUiState.Escalating -> PillParts(
            BentoBrickSoft, BentoBrick,
            stringResource(R.string.home_sos_active), null
        )
        circleCount == 0 -> PillParts(
            BentoMustardSoft, BentoMustardInk,
            stringResource(R.string.home_no_circle),
            stringResource(R.string.home_no_circle_hint)
        )
        else -> PillParts(
            BentoTealSoft, BentoTeal,
            stringResource(R.string.home_protected),
            listOfNotNull(
                stringResource(R.string.home_protected_circle, circleCount),
                shakeOn?.let {
                    stringResource(
                        if (it) R.string.home_protected_shake_on
                        else R.string.home_protected_shake_off
                    )
                }
            ).joinToString(" · ")
        )
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(50),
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
            Text(
                text = headline,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!detail.isNullOrBlank()) {
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = detail,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.Medium,
                    color = content.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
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
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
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
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = BentoMuted,
                fontSize = 12.sp,
                lineHeight = 15.sp,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Running Watch-me timer: time left, until when, check-in + end. */
@Composable
private fun WatchActiveCard(
    live: HomeUiState.Live,
    justCheckedIn: Boolean,
    checkInFailed: Boolean,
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
                    text = stringResource(
                        R.string.home_watch_active,
                        formatRemaining(live.minutesLeft)
                    ),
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (justCheckedIn) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = BentoTeal,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = stringResource(
                        if (justCheckedIn) R.string.home_watch_checked_in
                        else R.string.home_check_in_failed
                    ),
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (justCheckedIn) BentoTeal else BentoBrick
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BentoButton(
                text = stringResource(R.string.home_check_in),
                onClick = onCheckIn,
                modifier = Modifier.weight(1f),
                containerColor = BentoTeal
            )
            BentoButton(
                text = stringResource(R.string.home_im_safe_end),
                onClick = onEnd,
                modifier = Modifier.weight(1f),
                containerColor = BentoSurface,
                contentColor = BentoTeal
            )
        }
    }
}

/**
 * One-time setup: only the rows that are actually missing. Once the
 * circle has people and SMS is allowed this card never shows again.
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
            shape = RoundedCornerShape(50),
            color = BentoTeal,
            contentColor = BentoOnTile,
            onClick = onAction
        ) {
            Text(
                text = actionLabel,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

/**
 * Broadcast: one SMS to the whole circle. With SEND_SMS granted the
 * message goes through [SmsDispatcher] and the result row says how
 * many actually sent; without it, the messages app opens pre-filled
 * instead — the app never claims a send it did not make.
 */
@Composable
fun BroadcastDialog(contacts: List<ContactEntity>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val helpText = stringResource(R.string.broadcast_help)
    val safeText = stringResource(R.string.broadcast_safe)
    var selected by remember { mutableStateOf(helpText) }
    var custom by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    val failedText = stringResource(R.string.broadcast_failed)
    val body = custom.trim().ifBlank { selected }

    AlertDialog(
        onDismissRequest = { if (!sending) onDismiss() },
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
                    text = if (contacts.isEmpty()) {
                        stringResource(R.string.broadcast_no_circle)
                    } else {
                        stringResource(R.string.broadcast_sub, contacts.size)
                    },
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    color = BentoMuted
                )
            }
        },
        text = {
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                if (contacts.isNotEmpty() && !hasSmsPermission(context)) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.broadcast_compose_note),
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                        color = BentoMustardInk
                    )
                }
                if (sending) {
                    Spacer(modifier = Modifier.height(14.dp))
                    CircularProgressIndicator(
                        color = BentoTeal,
                        modifier = Modifier.size(22.dp)
                    )
                }
                result?.let { message ->
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = message,
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = BentoTeal
                    )
                }
            }
        },
        confirmButton = {
            if (result == null) {
                TextButton(
                    enabled = contacts.isNotEmpty() && body.isNotBlank() && !sending,
                    onClick = {
                        if (hasSmsPermission(context)) {
                            sending = true
                            scope.launch {
                                val (sent, total) =
                                    sendSmsToCircle(context, contacts, body)
                                sending = false
                                result = if (sent > 0) {
                                    context.getString(R.string.broadcast_sent, sent, total)
                                } else {
                                    failedText
                                }
                            }
                        } else {
                            openSmsCompose(context, contacts, body)
                            onDismiss()
                        }
                    }
                ) {
                    Text(
                        text = stringResource(R.string.broadcast_send),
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
                TextButton(onClick = onDismiss, enabled = !sending) {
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
        shape = RoundedCornerShape(50),
        color = if (selected) BentoInk else BentoTealSoft,
        contentColor = if (selected) BentoOnTile else BentoInk,
        onClick = onClick
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            fontSize = 13.sp,
            lineHeight = 17.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** True when SEND_SMS is granted right now. */
fun hasSmsPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(
        context, Manifest.permission.SEND_SMS
    ) == PackageManager.PERMISSION_GRANTED

/**
 * Shake-to-SOS state when the setting exists on this phone (global or
 * per-account key); null when the feature has never been configured
 * here, so the Protected pill simply omits it instead of guessing.
 */
fun shakeSosEnabled(context: Context): Boolean? {
    val prefs = context.getSharedPreferences("barsentinel_settings", Context.MODE_PRIVATE)
    val key = prefs.all.keys.firstOrNull {
        it == "shake_sos_enabled" || it.startsWith("shake_sos_enabled:")
    } ?: return null
    return runCatching { prefs.getBoolean(key, false) }.getOrNull()
}

/**
 * Sends [body] to every circle contact through the real SMS
 * dispatcher. Returns (sent, total): "sent" means the radio confirmed
 * it, never merely that no exception was thrown.
 */
suspend fun sendSmsToCircle(
    context: Context,
    contacts: List<ContactEntity>,
    body: String
): Pair<Int, Int> {
    var sent = 0
    for (contact in contacts) {
        if (contact.phone.isBlank()) continue
        val result = SmsDispatcher.sendAndAwaitResult(context, contact.phone, body)
        if (result == SmsDispatchResult.SENT) sent++
    }
    return sent to contacts.count { it.phone.isNotBlank() }
}

/** Opens the messages app pre-filled for the whole circle. */
fun openSmsCompose(context: Context, contacts: List<ContactEntity>, body: String) {
    val recipients = contacts.map { it.phone }.filter { it.isNotBlank() }
        .joinToString(";")
    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$recipients"))
        .putExtra("sms_body", body)
    runCatching { context.startActivity(intent) }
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
