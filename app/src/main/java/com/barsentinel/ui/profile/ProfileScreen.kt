package com.barsentinel.ui.profile

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.PersonOff
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import com.barsentinel.R
import com.barsentinel.domain.buddy.PhoneNormalization
import com.barsentinel.ui.UiMessage
import com.barsentinel.ui.components.BentoCard
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.BentoIconChip
import com.barsentinel.ui.resolve
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.text.style.TextOverflow
import com.barsentinel.ui.components.ProfileAvatar
import com.barsentinel.ui.theme.BentoBorder
import com.barsentinel.ui.theme.TextFaint
import com.barsentinel.ui.theme.Danger
import com.barsentinel.ui.theme.BarSentinelShapes
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustard
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoSurfaceMuted
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealDeep
import com.barsentinel.ui.theme.BentoTealSoft
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoOnTileMuted
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary
import com.barsentinel.ui.components.LoadingRow
import com.barsentinel.ui.components.MessageRow
import com.barsentinel.ui.components.BentoPill
import java.io.File

/**
 * Profile (completion build, job-list #4): the advocate's own photo,
 * name, phone and self-declared practice details. One primary action
 * (Save). The photo is stored on this phone only, never uploaded.
 */

@Composable
fun ProfileScreen(
    onBack: () -> Unit,
    onOpenQrCard: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as BarSentinelApp
    val viewModel: ProfileViewModel = viewModel(
        factory = ProfileViewModelFactory(app.container, context.applicationContext)
    )
    val state by viewModel.state.collectAsState()
    // Saveable, so rotating (or the process dying) while the camera
    // app is open does not lose which file the photo lands in.
    var pendingPhotoPath by rememberSaveable { mutableStateOf<String?>(null) }
    var showUnsavedQrWarning by remember { mutableStateOf(false) }

    // Saveable + seeded once when loading finishes: plain remember
    // keyed on the saved values lost unsaved edits on rotation.
    var nameText by rememberSaveable { mutableStateOf("") }
    var phoneText by rememberSaveable { mutableStateOf("") }
    var chamberText by rememberSaveable { mutableStateOf("") }
    var areasText by rememberSaveable { mutableStateOf("") }
    var yearText by rememberSaveable { mutableStateOf("") }
    var fieldsSeeded by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.isLoading, state.notSignedIn) {
        if (!state.isLoading && !state.notSignedIn && !fieldsSeeded) {
            nameText = state.displayName
            phoneText = state.phone
            chamberText = state.chamber
            areasText = state.practiceAreas
            yearText = state.enrolmentYear
            fieldsSeeded = true
        }
    }

    var galleryInFlight by remember { mutableStateOf(false) }

    val takePictureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val pendingPath = pendingPhotoPath
        pendingPhotoPath = null
        if (success && pendingPath != null) {
            viewModel.onPhotoCaptured(File(pendingPath))
        } else {
            // Cancelled or failed: the empty target file is an orphan.
            if (pendingPath != null) runCatching { File(pendingPath).delete() }
            if (!success) {
                viewModel.showMessage(
                    UiMessage.Res(R.string.profile_photo_not_taken), isError = true
                )
            }
        }
    }

    // A launch that never reaches another app must not strand the
    // pending file or crash: clear it and say so plainly.
    fun failPhotoCapture(messageRes: Int) {
        pendingPhotoPath?.let { path -> runCatching { File(path).delete() } }
        pendingPhotoPath = null
        viewModel.showMessage(UiMessage.Res(messageRes), isError = true)
    }

    fun launchTakePicture() {
        val pendingPath = pendingPhotoPath ?: return
        try {
            val uri = FileProvider.getUriForFile(
                context, "com.barsentinel.fileprovider", File(pendingPath)
            )
            takePictureLauncher.launch(uri)
        } catch (_: ActivityNotFoundException) {
            failPhotoCapture(R.string.profile_photo_not_taken)
        } catch (_: SecurityException) {
            failPhotoCapture(R.string.vault_camera_off)
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchTakePicture()
        } else {
            failPhotoCapture(R.string.vault_camera_off)
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        galleryInFlight = false
        if (uri != null) viewModel.onGalleryUri(context.contentResolver, uri)
    }

    fun startPhotoCapture() {
        // The manifest declares CAMERA, so Android requires the
        // runtime permission before TakePicture may launch — without
        // it the launch throws SecurityException. Ask first, the
        // same way the vault does. A capture already in flight keeps
        // its pending file: a double tap must not overwrite it.
        if (pendingPhotoPath != null) return
        val file = viewModel.newPhotoFile()
        pendingPhotoPath = file.absolutePath
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            launchTakePicture()
        } else {
            try {
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            } catch (_: ActivityNotFoundException) {
                failPhotoCapture(R.string.profile_photo_not_taken)
            } catch (_: SecurityException) {
                failPhotoCapture(R.string.vault_camera_off)
            }
        }
    }

    fun startGalleryPick() {
        if (galleryInFlight) return
        galleryInFlight = true
        try {
            galleryLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        } catch (_: ActivityNotFoundException) {
            galleryInFlight = false
            viewModel.showMessage(
                UiMessage.Res(R.string.profile_photo_not_taken), isError = true
            )
        } catch (_: SecurityException) {
            galleryInFlight = false
            viewModel.showMessage(
                UiMessage.Res(R.string.profile_photo_not_taken), isError = true
            )
        }
    }

    // The QR card shows the saved profile only; warn before opening
    // it over unsaved edits so nobody shows a stale card unknowingly.
    fun openQrCard() {
        val unsaved = nameText.trim() != state.savedName ||
            (if (phoneText.isBlank()) "" else PhoneNormalization.normalize(phoneText)) !=
            state.savedPhone ||
            chamberText.trim() != state.savedChamber ||
            areasText.trim() != state.savedPracticeAreas ||
            yearText.trim() != state.savedEnrolmentYear
        if (unsaved) showUnsavedQrWarning = true else onOpenQrCard()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
        ) {
            IconButton(onClick = onBack, modifier = Modifier.padding(start = 10.dp)) {
                Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back), tint = TextPrimary)
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    // widthIn BEFORE fillMaxWidth: after it the cap
                    // is a no-op and the form stretches on tablets.
                    .align(Alignment.CenterHorizontally)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp)
                    .padding(bottom = 32.dp)
            ) {
                Text(
                    stringResource(R.string.profile_title),
                    color = TextPrimary,
                    fontSize = 30.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Shield, contentDescription = null, tint = BentoTeal, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    BentoPill(
                        text = stringResource(R.string.profile_subtitle),
                        containerColor = BentoTealSoft,
                        contentColor = BentoTeal,
                        showDot = false
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))

                if (state.isLoading) {
                    LoadingRow(stringResource(R.string.common_loading))
                    return@Column
                }

                if (state.notSignedIn) {
                    MessageRow(icon = Icons.Filled.PersonOff, title = stringResource(R.string.profile_not_signed_in))
                    return@Column
                }

                // Focal tile: mustard avatar/photo and white name on teal.
                // Name and details are self-declared, exactly as typed below.
                BentoColumnCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = BentoTeal,
                    contentColor = BentoOnTile
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ProfileAvatar(
                            name = nameText.ifBlank { state.email },
                            photoPath = state.photoPath,
                            size = 72.dp
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                nameText.ifBlank { state.email },
                                color = BentoOnTile,
                                fontSize = 22.sp,
                                lineHeight = 27.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (nameText.isNotBlank() && state.email.isNotBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    state.email,
                                    color = BentoOnTileMuted,
                                    fontSize = 13.sp,
                                    lineHeight = 17.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Lock, contentDescription = null, tint = BentoMustard, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.profile_photo_hint),
                            color = BentoOnTileMuted,
                            fontSize = 13.sp,
                            lineHeight = 17.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    BentoButton(
                        text = stringResource(R.string.profile_take_photo),
                        onClick = ::startPhotoCapture,
                        enabled = !state.isSaving && pendingPhotoPath == null,
                        containerColor = BentoOnTile,
                        contentColor = BentoTeal
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    TextButton(
                        onClick = ::startGalleryPick,
                        enabled = !state.isSaving && !galleryInFlight,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp),
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            stringResource(R.string.profile_choose_gallery),
                            color = BentoOnTile,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (state.photoPath.isNotBlank()) {
                        TextButton(
                            onClick = { viewModel.removePhoto() },
                            enabled = !state.isSaving,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp),
                            shape = RoundedCornerShape(50)
                        ) {
                            Text(
                                stringResource(R.string.profile_remove_photo),
                                color = BentoOnTileMuted,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))

                // QR identity card: show the saved details as a scannable
                // card, or scan another advocate's.
                BentoCard(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { openQrCard() }
                ) {
                    BentoIconChip(icon = Icons.Filled.QrCode)
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.qr_title),
                            color = TextPrimary,
                            fontSize = 16.sp,
                            lineHeight = 21.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            stringResource(R.string.qr_profile_tile_sub),
                            color = TextMuted,
                            fontSize = 13.sp,
                            lineHeight = 17.sp
                        )
                    }
                    Icon(
                        Icons.Filled.ChevronRight,
                        contentDescription = null,
                        tint = TextFaint
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))

                // Details
                BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                    ProfileTextField(
                        value = nameText,
                        onValueChange = { nameText = it },
                        label = stringResource(R.string.profile_name_label),
                        placeholder = stringResource(R.string.profile_name_placeholder),
                        enabled = !state.isSaving
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    ProfileTextField(
                        value = phoneText,
                        onValueChange = { phoneText = it },
                        label = stringResource(R.string.profile_phone_label),
                        placeholder = stringResource(R.string.profile_phone_placeholder),
                        enabled = !state.isSaving,
                        keyboardType = KeyboardType.Phone
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 4.dp)
                    ) {
                        Icon(
                            Icons.Filled.Phone,
                            contentDescription = null,
                            tint = BentoTeal,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.profile_phone_hint),
                            color = TextMuted,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    ProfileTextField(
                        value = chamberText,
                        onValueChange = { chamberText = it },
                        label = stringResource(R.string.profile_chamber_label),
                        placeholder = stringResource(R.string.profile_chamber_placeholder),
                        enabled = !state.isSaving
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    ProfileTextField(
                        value = areasText,
                        onValueChange = { areasText = it },
                        label = stringResource(R.string.profile_areas_label),
                        placeholder = stringResource(R.string.profile_areas_placeholder),
                        enabled = !state.isSaving
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    ProfileTextField(
                        value = yearText,
                        onValueChange = { yearText = it },
                        label = stringResource(R.string.profile_year_label),
                        placeholder = stringResource(R.string.profile_year_placeholder),
                        enabled = !state.isSaving,
                        keyboardType = KeyboardType.Number
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))

                BentoButton(
                    text = if (state.isSaving) stringResource(R.string.common_saving)
                    else stringResource(R.string.profile_save),
                    onClick = {
                        viewModel.save(nameText, phoneText, chamberText, areasText, yearText)
                    },
                    enabled = !state.isSaving
                )

                state.message?.let { message ->
                    Spacer(modifier = Modifier.height(12.dp))
                    MessageRow(
                        icon = if (state.messageIsError) Icons.Filled.WarningAmber else Icons.Filled.CheckCircle,
                        title = message.resolve(),
                        actionLabel = stringResource(R.string.common_dismiss),
                        onAction = { viewModel.clearFeedback() },
                        containerColor = if (state.messageIsError) BentoBrickSoft else BentoTealSoft,
                        contentColor = if (state.messageIsError) Danger else BentoTealDeep
                    )
                }
            }
        }
    }

    if (showUnsavedQrWarning) {
        AlertDialog(
            modifier = Modifier.safeDrawingPadding().imePadding(),
            properties = DialogProperties(decorFitsSystemWindows = false),
            onDismissRequest = { showUnsavedQrWarning = false },
            containerColor = BentoSurface,
            shape = RoundedCornerShape(24.dp),
            title = { Text(stringResource(R.string.profile_qr_unsaved_title), color = TextPrimary) },
            text = { Text(stringResource(R.string.profile_qr_unsaved_body), color = TextSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    showUnsavedQrWarning = false
                    onOpenQrCard()
                }) { Text(stringResource(R.string.profile_qr_unsaved_open), color = BentoTeal, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showUnsavedQrWarning = false }) {
                    Text(stringResource(R.string.profile_qr_unsaved_stay), color = TextSecondary, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}


@Composable
private fun ProfileTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    enabled: Boolean,
    keyboardType: KeyboardType = KeyboardType.Text
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, color = TextMuted, fontSize = 14.sp, lineHeight = 20.sp) },
        placeholder = { Text(placeholder, color = TextFaint, fontSize = 14.sp, lineHeight = 20.sp) },
        singleLine = true,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = BentoInk,
            unfocusedTextColor = BentoInk,
            disabledTextColor = TextSecondary,
            focusedContainerColor = BentoSurface,
            unfocusedContainerColor = BentoSurfaceMuted,
            disabledContainerColor = BentoSurfaceMuted,
            focusedBorderColor = BentoTeal,
            unfocusedBorderColor = BentoBorder,
            focusedLabelColor = BentoTeal,
            unfocusedLabelColor = TextMuted,
            cursorColor = BentoTeal
        ),
        shape = BarSentinelShapes.medium,
        modifier = Modifier.fillMaxWidth()
    )
}

