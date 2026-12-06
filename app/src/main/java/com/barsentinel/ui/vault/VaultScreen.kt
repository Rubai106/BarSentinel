package com.barsentinel.ui.vault

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.PhotoCamera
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import com.barsentinel.data.evidence.EvidenceStore
import com.barsentinel.data.local.EnvelopeEntity
import com.barsentinel.data.local.EvidenceItemEntity
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.evidence.EvidenceHash
import com.barsentinel.ui.components.GlassCard
import com.barsentinel.ui.components.GlassColumnCard
import com.barsentinel.ui.components.GoldButton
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * Evidence vault (Feature 3, spec §10/§13). Photos and notes are saved in
 * the app's private internal storage, each with a SHA-256 hash computed
 * from the file bytes at capture. Real data only — nothing here is seeded.
 */
data class VaultUiState(
    val items: List<EvidenceItemEntity> = emptyList(),
    val envelopes: List<EnvelopeEntity> = emptyList(),
    val message: String? = null,
    val messageIsError: Boolean = true,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false
)

class VaultViewModel(
    container: AppContainer,
    context: Context
) : ViewModel() {

    private val evidenceDao = container.evidenceDao
    private val envelopeDao = container.envelopeDao
    private val evidenceDir = File(context.filesDir, "evidence")

    private val _state = MutableStateFlow(VaultUiState())
    val state: StateFlow<VaultUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            evidenceDao.getAll().collect { items ->
                _state.update { it.copy(items = items, isLoading = false) }
            }
        }
        viewModelScope.launch {
            envelopeDao.getLatestVersions().collect { envelopes ->
                _state.update { it.copy(envelopes = envelopes) }
            }
        }
    }

    /** A fresh file for the camera to write into; the id becomes the row id. */
    fun newPhotoFile(): Pair<String, File> {
        val id = UUID.randomUUID().toString()
        if (!evidenceDir.exists()) evidenceDir.mkdirs()
        return id to File(evidenceDir, "$id.jpg")
    }

    /** Called when the camera reports success: hash the file, then store the row. */
    fun onPhotoCaptured(id: String, file: File) {
        viewModelScope.launch {
            if (!file.exists()) {
                showMessage("Photo not saved. Try taking it again.")
                return@launch
            }
            insertItem(id, "PHOTO", file.name, EvidenceStore.readBytes(file))
        }
    }

    /** Called with a gallery Uri: copy its bytes into internal storage, then store the row. */
    fun onGalleryUri(resolver: ContentResolver, uri: Uri) {
        viewModelScope.launch {
            val bytes = try {
                resolver.openInputStream(uri)?.use { it.readBytes() }
            } catch (_: Exception) {
                null
            }
            if (bytes == null) {
                showMessage("Could not read that photo. Try a different one.")
                return@launch
            }
            val extension = if (resolver.getType(uri) == "image/png") "png" else "jpg"
            val id = UUID.randomUUID().toString()
            val file = EvidenceStore.saveEvidenceFile(evidenceDir, id, bytes, extension)
            insertItem(id, "PHOTO", file.name, bytes)
        }
    }

    /** Stores note text as a .txt file in internal storage, hashed the same way. */
    fun addNote(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            showMessage("Write the note first.")
            return
        }
        viewModelScope.launch {
            val bytes = trimmed.toByteArray(Charsets.UTF_8)
            val id = UUID.randomUUID().toString()
            val file = EvidenceStore.saveEvidenceFile(evidenceDir, id, bytes, "txt")
            insertItem(id, "NOTE", file.name, bytes)
        }
    }

    fun showMessage(message: String, isError: Boolean = true) {
        _state.update { it.copy(message = message, messageIsError = isError) }
    }

    private suspend fun insertItem(id: String, type: String, fileName: String, bytes: ByteArray) {
        _state.update { it.copy(isSaving = true) }
        try {
            val now = System.currentTimeMillis()
            val envelopeId = _state.value.envelopes
                .firstOrNull { it.status == "LIVE" || it.status == "PROPOSED" }
                ?.id ?: "unfiled"
            evidenceDao.insert(
                EvidenceItemEntity(
                    id = id,
                    envelopeId = envelopeId,
                    type = type,
                    fileReference = fileName,
                    sha256 = EvidenceHash.sha256Hex(bytes),
                    capturedAtEpochMillis = now,
                    accessLogReference = "Captured ${formatTime(now)}"
                )
            )
            showMessage(
                if (type == "PHOTO") "Photo saved to vault." else "Note saved to vault.",
                isError = false
            )
        } finally {
            _state.update { it.copy(isSaving = false) }
        }
    }
}

class VaultViewModelFactory(
    private val container: AppContainer,
    private val context: Context
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(VaultViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return VaultViewModel(container, context) as T
    }
}

private data class PendingPhoto(val id: String, val file: File, val uri: Uri)

@Composable
fun VaultScreen(
    onOpenEvidence: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as BarSentinelApp
    val viewModel: VaultViewModel = viewModel(
        factory = VaultViewModelFactory(app.container, context.applicationContext)
    )
    val state by viewModel.state.collectAsState()
    var noteText by remember { mutableStateOf("") }
    var pendingPhoto by remember { mutableStateOf<PendingPhoto?>(null) }

    val takePictureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val pending = pendingPhoto
        pendingPhoto = null
        if (success && pending != null) {
            viewModel.onPhotoCaptured(pending.id, pending.file)
        } else if (!success) {
            viewModel.showMessage("Photo not taken. Try again.")
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingPhoto?.let { takePictureLauncher.launch(it.uri) }
        } else {
            pendingPhoto = null
            viewModel.showMessage(
                "Camera permission is off. Turn it on in Settings to take a photo."
            )
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) viewModel.onGalleryUri(context.contentResolver, uri)
    }

    fun startPhotoCapture() {
        val (id, file) = viewModel.newPhotoFile()
        val uri = FileProvider.getUriForFile(context, "com.barsentinel.fileprovider", file)
        pendingPhoto = PendingPhoto(id, file, uri)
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
        Column(modifier = Modifier.fillMaxSize()) {
            IconButton(onClick = onBack) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp)
                    .padding(bottom = 32.dp)
            ) {
                Text(
                    "Evidence vault",
                    color = TextPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "Stored on this phone only. Hashes show if a file changed since capture.",
                    color = TextSecondary,
                    fontSize = 13.sp
                )
                Spacer(modifier = Modifier.height(16.dp))

                GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
                    GoldButton(
                        text = "Take photo",
                        onClick = ::startPhotoCapture,
                        enabled = !state.isSaving
                    )
                    Spacer(modifier = Modifier.height(10.dp))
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
                            "Choose from gallery",
                            color = Gold,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it },
                        label = { Text("Add a note", color = TextMuted) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.isSaving,
                        minLines = 2,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedBorderColor = Gold,
                            unfocusedBorderColor = TextMuted,
                            cursorColor = Gold
                        )
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    TextButton(
                        onClick = {
                            viewModel.addNote(noteText)
                            noteText = ""
                        },
                        enabled = !state.isSaving,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "Save note",
                            color = Gold,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (state.isSaving) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Saving…", color = TextMuted, fontSize = 13.sp)
                }

                state.message?.let { message ->
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        message,
                        color = if (state.messageIsError) Danger else Success,
                        fontSize = 13.sp
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))
                Text(
                    "Saved items · ${state.items.size}",
                    color = TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (state.isLoading) {
                    Text("Loading…", color = TextMuted, fontSize = 14.sp)
                } else if (state.items.isEmpty()) {
                    Text(
                        "Take a photo or add a note to keep your first piece of " +
                            "evidence here.",
                        color = TextMuted,
                        fontSize = 14.sp
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.items.forEach { item ->
                            GlassCard(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { onOpenEvidence(item.id) }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .background(GoldGlass, RoundedCornerShape(16.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        if (item.type == "PHOTO") Icons.Filled.PhotoCamera
                                        else Icons.Filled.Description,
                                        contentDescription = null,
                                        tint = Gold,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        (if (item.type == "PHOTO") "Photo" else "Note") +
                                            " · " + formatTime(item.capturedAtEpochMillis),
                                        color = TextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        envelopeLabel(item, state.envelopes),
                                        color = TextSecondary,
                                        fontSize = 12.5.sp
                                    )
                                    Text(
                                        "SHA-256 ${EvidenceHash.shortHash(item.sha256)}",
                                        color = TextMuted,
                                        fontSize = 12.5.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Short label for where an item is attached, or that it is not attached yet. */
fun envelopeLabel(item: EvidenceItemEntity, envelopes: List<EnvelopeEntity>): String {
    if (item.envelopeId == "unfiled") return "Not attached to an envelope yet"
    val envelope = envelopes.firstOrNull { it.id == item.envelopeId }
    return if (envelope == null) {
        "Envelope ${item.envelopeId.take(8)}…"
    } else {
        "${envelope.type} · ${envelope.areaLabel} · ${envelope.status}"
    }
}

private val timeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm")

fun formatTime(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).format(timeFormatter)
