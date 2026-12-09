package com.barsentinel.ui.profile

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Person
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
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
import com.barsentinel.ui.UiMessage
import com.barsentinel.ui.components.GlassColumnCard
import com.barsentinel.ui.components.GoldButton
import com.barsentinel.ui.resolve
import com.barsentinel.ui.theme.Danger
import com.barsentinel.ui.theme.Gold
import com.barsentinel.ui.theme.GoldGlass
import com.barsentinel.ui.theme.Navy700
import com.barsentinel.ui.theme.Navy800
import com.barsentinel.ui.theme.Navy900
import com.barsentinel.ui.theme.Success
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary
import java.io.File

/**
 * Profile (completion build, job-list #4): the advocate's own photo,
 * name, phone and self-declared practice details. One primary action
 * (Save). The photo is stored on this phone only, never uploaded.
 */
private data class PendingPhoto(val file: File, val uri: Uri)

@Composable
fun ProfileScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as BarSentinelApp
    val viewModel: ProfileViewModel = viewModel(
        factory = ProfileViewModelFactory(app.container, context.applicationContext)
    )
    val state by viewModel.state.collectAsState()
    var pendingPhoto by remember { mutableStateOf<PendingPhoto?>(null) }

    var nameText by remember(state.displayName, state.isLoading) { mutableStateOf(state.displayName) }
    var phoneText by remember(state.phone, state.isLoading) { mutableStateOf(state.phone) }
    var chamberText by remember(state.chamber, state.isLoading) { mutableStateOf(state.chamber) }
    var areasText by remember(state.practiceAreas, state.isLoading) { mutableStateOf(state.practiceAreas) }
    var yearText by remember(state.enrolmentYear, state.isLoading) { mutableStateOf(state.enrolmentYear) }

    val takePictureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val pending = pendingPhoto
        pendingPhoto = null
        if (success && pending != null) {
            viewModel.onPhotoCaptured(pending.file)
        } else if (!success) {
            viewModel.showMessage(UiMessage.Res(R.string.profile_photo_not_taken), isError = true)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingPhoto?.let { takePictureLauncher.launch(it.uri) }
        } else {
            pendingPhoto = null
            viewModel.showMessage(UiMessage.Res(R.string.profile_camera_off), isError = true)
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) viewModel.onGalleryUri(context.contentResolver, uri)
    }

    fun startPhotoCapture() {
        val file = viewModel.newPhotoFile()
        val uri = FileProvider.getUriForFile(context, "com.barsentinel.fileprovider", file)
        pendingPhoto = PendingPhoto(file, uri)
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            takePictureLauncher.launch(uri)
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Navy700, Navy800, Navy900)))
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
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .padding(horizontal = 22.dp)
                    .padding(bottom = 32.dp)
            ) {
                Text(
                    stringResource(R.string.profile_title),
                    color = TextPrimary,
                    fontSize = 26.sp,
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
                    GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            stringResource(R.string.profile_not_signed_in),
                            color = TextSecondary,
                            fontSize = 14.sp
                        )
                    }
                    return@Column
                }

                // Photo
                GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.profile_photo),
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.profile_photo_hint),
                        color = TextMuted,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .size(96.dp)
                            .clip(CircleShape)
                            .background(GoldGlass),
                        contentAlignment = Alignment.Center
                    ) {
                        val photoPath = state.photoPath
                        val bitmap = remember(photoPath) {
                            if (photoPath.isBlank()) null
                            else BitmapFactory.decodeFile(photoPath)
                        }
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = stringResource(R.string.profile_photo),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                Icons.Filled.Person,
                                contentDescription = null,
                                tint = Gold,
                                modifier = Modifier.size(44.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    GoldButton(
                        text = stringResource(R.string.profile_take_photo),
                        onClick = ::startPhotoCapture,
                        enabled = !state.isSaving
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
                            color = Gold,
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
                                color = TextSecondary,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))

                // Details
                GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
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

                GoldButton(
                    text = if (state.isSaving) stringResource(R.string.common_saving)
                    else stringResource(R.string.profile_save),
                    onClick = {
                        viewModel.save(nameText, phoneText, chamberText, areasText, yearText)
                    },
                    enabled = !state.isSaving
                )

                state.message?.let { message ->
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        message.resolve(),
                        color = if (state.messageIsError) Danger else Success,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(onClick = { viewModel.clearFeedback() }) {
                        Text(stringResource(R.string.common_dismiss), color = TextSecondary, fontSize = 13.sp)
                    }
                }
            }
        }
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
        label = { Text(label, color = TextMuted, fontSize = 14.sp) },
        placeholder = { Text(placeholder, color = TextMuted, fontSize = 14.sp) },
        singleLine = true,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary,
            disabledTextColor = TextSecondary,
            focusedBorderColor = Gold,
            unfocusedBorderColor = TextMuted,
            cursorColor = Gold
        ),
        modifier = Modifier.fillMaxWidth()
    )
}
