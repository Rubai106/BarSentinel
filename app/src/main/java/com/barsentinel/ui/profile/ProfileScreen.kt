package com.barsentinel.ui.profile

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.barsentinel.ui.theme.Danger
import com.barsentinel.ui.theme.BarSentinelShapes
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustard
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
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

    var nameText by remember(state.displayName, state.isLoading) { mutableStateOf(state.displayName) }
    var phoneText by remember(state.phone, state.isLoading) { mutableStateOf(state.phone) }
    var chamberText by remember(state.chamber, state.isLoading) { mutableStateOf(state.chamber) }
    var areasText by remember(state.practiceAreas, state.isLoading) { mutableStateOf(state.practiceAreas) }
    var yearText by remember(state.enrolmentYear, state.isLoading) { mutableStateOf(state.enrolmentYear) }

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

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) viewModel.onGalleryUri(context.contentResolver, uri)
    }

    fun startPhotoCapture() {
        // TakePicture delegates to the camera app, which holds its
        // own permission — this app needs no CAMERA permission for it,
        // so there is no permission gate to refuse a willing user.
        val file = viewModel.newPhotoFile()
        val uri = FileProvider.getUriForFile(context, "com.barsentinel.fileprovider", file)
        pendingPhotoPath = file.absolutePath
        takePictureLauncher.launch(uri)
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
            IconButton(onClick = onBack) {
                Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back), tint = TextPrimary)
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .align(Alignment.CenterHorizontally)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp)
                    .padding(bottom = 32.dp)
            ) {
                Text(
                    stringResource(R.string.profile_title),
                    color = TextPrimary,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    stringResource(R.string.profile_subtitle),
                    color = TextSecondary,
                    fontSize = 13.sp
                )
                Spacer(modifier = Modifier.height(16.dp))

                if (state.isLoading) {
                    Text(stringResource(R.string.common_loading), color = TextMuted, fontSize = 14.sp)
                    return@Column
                }

                if (state.notSignedIn) {
                    BentoColumnCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = BentoMustardSoft,
                        contentColor = BentoMustardInk
                    ) {
                        Text(
                            stringResource(R.string.profile_not_signed_in),
                            color = BentoMustardInk,
                            fontSize = 14.sp
                        )
                    }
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
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(BentoMustard),
                            contentAlignment = Alignment.Center
                        ) {
                            val photoPath = state.photoPath
                            val bitmap = remember(photoPath) {
                                if (photoPath.isBlank()) null
                                else decodeProfilePhoto(photoPath)
                            }
                            if (bitmap != null) {
                                Image(
                                    bitmap = bitmap.asImageBitmap(),
                                    contentDescription = stringResource(R.string.profile_photo),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                val initials = profileInitials(nameText.ifBlank { state.email })
                                if (initials.isNotEmpty()) {
                                    Text(
                                        initials,
                                        color = BentoMustardInk,
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                } else {
                                    Icon(
                                        Icons.Filled.Person,
                                        contentDescription = null,
                                        tint = BentoMustardInk,
                                        modifier = Modifier.size(36.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                nameText.ifBlank { state.email },
                                color = BentoOnTile,
                                fontSize = 22.sp,
                                lineHeight = 27.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            if (nameText.isNotBlank() && state.email.isNotBlank()) {
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    state.email,
                                    color = BentoOnTileMuted,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        stringResource(R.string.profile_photo),
                        color = BentoOnTile,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.profile_photo_hint),
                        color = BentoOnTileMuted,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    BentoButton(
                        text = stringResource(R.string.profile_take_photo),
                        onClick = ::startPhotoCapture,
                        enabled = !state.isSaving,
                        containerColor = BentoOnTile,
                        contentColor = BentoTeal
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(
                        onClick = {
                            galleryLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        enabled = !state.isSaving,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            stringResource(R.string.profile_choose_gallery),
                            color = BentoOnTile,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (state.photoPath.isNotBlank()) {
                        TextButton(
                            onClick = { viewModel.removePhoto() },
                            enabled = !state.isSaving,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                stringResource(R.string.profile_remove_photo),
                                color = BentoOnTileMuted,
                                fontSize = 14.sp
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
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.qr_title),
                            color = TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            stringResource(R.string.qr_profile_tile_sub),
                            color = TextMuted,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )
                    }
                    Icon(
                        Icons.Filled.ChevronRight,
                        contentDescription = null,
                        tint = TextMuted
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
                    Spacer(modifier = Modifier.height(8.dp))
                    ProfileTextField(
                        value = phoneText,
                        onValueChange = { phoneText = it },
                        label = stringResource(R.string.profile_phone_label),
                        placeholder = stringResource(R.string.profile_phone_placeholder),
                        enabled = !state.isSaving,
                        keyboardType = KeyboardType.Phone
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.profile_phone_hint),
                        color = TextMuted,
                        fontSize = 12.5.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    ProfileTextField(
                        value = state.email,
                        onValueChange = {},
                        label = stringResource(R.string.profile_email_label),
                        placeholder = "",
                        enabled = false
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.profile_email_hint),
                        color = TextMuted,
                        fontSize = 12.5.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    ProfileTextField(
                        value = chamberText,
                        onValueChange = { chamberText = it },
                        label = stringResource(R.string.profile_chamber_label),
                        placeholder = stringResource(R.string.profile_chamber_placeholder),
                        enabled = !state.isSaving
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    ProfileTextField(
                        value = areasText,
                        onValueChange = { areasText = it },
                        label = stringResource(R.string.profile_areas_label),
                        placeholder = stringResource(R.string.profile_areas_placeholder),
                        enabled = !state.isSaving
                    )
                    Spacer(modifier = Modifier.height(8.dp))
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
                    BentoColumnCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = if (state.messageIsError) BentoBrickSoft else BentoTealSoft,
                        contentColor = if (state.messageIsError) Danger else BentoTealDeep
                    ) {
                        Text(
                            message.resolve(),
                            color = if (state.messageIsError) Danger else BentoTealDeep,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        TextButton(onClick = { viewModel.clearFeedback() }) {
                            Text(
                                stringResource(R.string.common_dismiss),
                                color = if (state.messageIsError) Danger else BentoTealDeep,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        }
    }

    if (showUnsavedQrWarning) {
        AlertDialog(
            onDismissRequest = { showUnsavedQrWarning = false },
            title = { Text(stringResource(R.string.profile_qr_unsaved_title)) },
            text = { Text(stringResource(R.string.profile_qr_unsaved_body)) },
            confirmButton = {
                TextButton(onClick = {
                    showUnsavedQrWarning = false
                    onOpenQrCard()
                }) { Text(stringResource(R.string.profile_qr_unsaved_open)) }
            },
            dismissButton = {
                TextButton(onClick = { showUnsavedQrWarning = false }) {
                    Text(stringResource(R.string.profile_qr_unsaved_stay))
                }
            }
        )
    }
}

/**
 * The profile photo decoded for a small avatar tile: sampled down
 * instead of loading a full camera image into memory, and rotated
 * upright per its EXIF orientation.
 */
private fun decodeProfilePhoto(path: String): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= AVATAR_DECODE_PX &&
        bounds.outHeight / (sample * 2) >= AVATAR_DECODE_PX
    ) {
        sample *= 2
    }
    val decoded = BitmapFactory.decodeFile(
        path,
        BitmapFactory.Options().apply { inSampleSize = sample }
    ) ?: return@runCatching null
    val orientation = runCatching {
        ExifInterface(path).getAttributeInt(
            ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
        )
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.postRotate(90f); matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.postRotate(270f); matrix.postScale(-1f, 1f)
        }
        else -> return@runCatching decoded
    }
    Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
}.getOrNull()

private const val AVATAR_DECODE_PX = 512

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
        label = { Text(label, color = TextMuted, fontSize = 14.sp) },
        placeholder = { Text(placeholder, color = TextMuted, fontSize = 14.sp) },
        singleLine = true,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = BentoInk,
            unfocusedTextColor = BentoInk,
            disabledTextColor = TextSecondary,
            focusedContainerColor = BentoSurfaceMuted,
            unfocusedContainerColor = BentoSurfaceMuted,
            disabledContainerColor = BentoSurfaceMuted,
            focusedBorderColor = BentoTeal,
            unfocusedBorderColor = TextMuted,
            focusedLabelColor = BentoTeal,
            unfocusedLabelColor = TextMuted,
            cursorColor = BentoTeal
        ),
        shape = BarSentinelShapes.medium,
        modifier = Modifier.fillMaxWidth()
    )
}

/** Up to two initials for the mustard avatar tile; empty when unknown. */
private fun profileInitials(name: String): String =
    name.trim()
        .split(Regex("\\s+"))
        .filter { it.isNotEmpty() }
        .take(2)
        .joinToString("") { it.first().uppercaseChar().toString() }
