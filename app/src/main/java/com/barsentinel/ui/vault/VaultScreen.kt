package com.barsentinel.ui.vault
import com.barsentinel.ui.vaultEnvelopeLabel
import com.barsentinel.ui.resolve
import com.barsentinel.ui.evidenceTypeLabel
import com.barsentinel.ui.UiMessage
import com.barsentinel.ui.accessLogLabel
import com.barsentinel.ui.formatAppDateTime
import com.barsentinel.R
import androidx.compose.ui.res.stringResource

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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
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
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.BentoIconChip
import com.barsentinel.ui.components.BentoCard
import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoOnTileMuted
import com.barsentinel.ui.theme.BentoBorder
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustard
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoSlate
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoSurfaceMuted
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealSoft
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextFaint
import com.barsentinel.ui.theme.TextSecondary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

/**
 * Evidence vault (Feature 3, spec §10/§13). Photos and notes are saved in
 * the app's private internal storage, each with a SHA-256 hash computed
 * from the file bytes at capture. Real data only — nothing here is seeded.
 */
data class VaultUiState(
    val items: List<EvidenceItemEntity> = emptyList(),
    val envelopes: List<EnvelopeEntity> = emptyList(),
    val message: UiMessage? = null,
    val messageIsError: Boolean = true,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false
)

class VaultViewModel(
    container: AppContainer,
    private val context: Context
) : ViewModel() {

    private val evidenceDao = container.evidenceDao
    private val envelopeDao = container.envelopeDao
    private val authRepository = container.authRepository
    private val evidenceDir = File(context.filesDir, "evidence")

    private val _state = MutableStateFlow(VaultUiState())
    val state: StateFlow<VaultUiState> = _state.asStateFlow()

    init {
        // Owner-scoped: a second account starts with an empty vault.
        val uid = authRepository.currentUser()?.uid
        viewModelScope.launch {
            if (uid == null) {
                _state.update { it.copy(items = emptyList(), isLoading = false) }
            } else {
                evidenceDao.getAllForOwner(uid).collect { items ->
                    _state.update { it.copy(items = items, isLoading = false) }
                }
            }
        }
        viewModelScope.launch {
            if (uid != null) {
                envelopeDao.getLatestVersionsForOwner(uid).collect { envelopes ->
                    _state.update { it.copy(envelopes = envelopes) }
                }
            }
        }
        // Sweep plaintext orphans (camera file whose row never landed,
        // e.g. the app was killed mid-capture). Known names cover ALL
        // owners' rows; the age guard protects in-flight saves.
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val known = evidenceDao.getAllFileReferences().toSet()
                    EvidenceStore.sweepOrphans(evidenceDir, known, ORPHAN_MIN_AGE_MILLIS)
                }
            }
        }
    }

    companion object {
        /** Gallery/camera import cap: bounds memory and vault size. */
        const val MAX_PHOTO_BYTES = 25L * 1024 * 1024
        const val MAX_NOTE_BYTES = 1024 * 1024
        private const val ORPHAN_MIN_AGE_MILLIS = 5 * 60_000L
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
            try {
                if (!file.exists() || file.length() == 0L) {
                    file.delete()
                    showMessage(UiMessage.Res(R.string.vault_photo_not_saved))
                    return@launch
                }
                if (file.length() > MAX_PHOTO_BYTES) {
                    file.delete()
                    showMessage(UiMessage.Res(R.string.vault_photo_too_large))
                    return@launch
                }
                // The camera wrote the JPEG straight to disk, bypassing the
                // vault: re-save it through EvidenceStore so the stored file
                // is the encrypted envelope. The hash is computed from the
                // plaintext bytes first, so it is unaffected.
                val bytes = withContext(Dispatchers.IO) { EvidenceStore.readBytes(file) }
                withContext(Dispatchers.IO) {
                    EvidenceStore.saveEvidenceFile(evidenceDir, id, bytes, "jpg")
                }
                insertItem(id, "PHOTO", file.name, bytes)
            } catch (_: Exception) {
                // Never strand the camera plaintext or crash on a save.
                file.delete()
                showMessage(UiMessage.Res(R.string.vault_save_failed))
            }
        }
    }

    /** Camera cancelled/denied: the pending plaintext file goes at once. */
    fun onPhotoCaptureAbandoned(file: File) {
        file.delete()
    }

    /** Called with a gallery Uri: copy its bytes into internal storage, then store the row. */
    fun onGalleryUri(resolver: ContentResolver, uri: Uri) {
        viewModelScope.launch {
            // Bounded read: a huge gallery image must not OOM the vault.
            var tooLarge = false
            val bytes = try {
                withContext(Dispatchers.IO) {
                    resolver.openInputStream(uri)?.use { input ->
                        val out = ByteArrayOutputStream()
                        val buffer = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > MAX_PHOTO_BYTES) {
                                tooLarge = true
                                break
                            }
                            out.write(buffer, 0, read)
                        }
                        if (tooLarge) null else out.toByteArray()
                    }
                }
            } catch (_: Exception) {
                null
            }
            if (tooLarge) {
                showMessage(UiMessage.Res(R.string.vault_photo_too_large))
                return@launch
            }
            if (bytes == null || bytes.isEmpty()) {
                showMessage(UiMessage.Res(R.string.vault_gallery_read_failed))
                return@launch
            }
            try {
                val extension = if (resolver.getType(uri) == "image/png") "png" else "jpg"
                val id = UUID.randomUUID().toString()
                val file = withContext(Dispatchers.IO) {
                    EvidenceStore.saveEvidenceFile(evidenceDir, id, bytes, extension)
                }
                insertItem(id, "PHOTO", file.name, bytes)
            } catch (_: Exception) {
                showMessage(UiMessage.Res(R.string.vault_save_failed))
            }
        }
    }

    /**
     * Stores note text as a .txt file in internal storage, hashed the
     * same way. [onSaved] runs only on success, so the screen clears
     * the note text only once it is actually saved.
     */
    fun addNote(text: String, onSaved: () -> Unit = {}) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            showMessage(UiMessage.Res(R.string.vault_write_note))
            return
        }
        val bytes = trimmed.toByteArray(Charsets.UTF_8)
        if (bytes.size > MAX_NOTE_BYTES) {
            showMessage(UiMessage.Res(R.string.vault_note_too_large))
            return
        }
        viewModelScope.launch {
            try {
                val id = UUID.randomUUID().toString()
                val file = withContext(Dispatchers.IO) {
                    EvidenceStore.saveEvidenceFile(evidenceDir, id, bytes, "txt")
                }
                if (insertItem(id, "NOTE", file.name, bytes)) onSaved()
            } catch (_: Exception) {
                showMessage(UiMessage.Res(R.string.vault_save_failed))
            }
        }
    }

    fun showMessage(message: UiMessage, isError: Boolean = true) {
        _state.update { it.copy(message = message, messageIsError = isError) }
    }

    /** True when the row landed; on failure the stored file is removed. */
    private suspend fun insertItem(
        id: String, type: String, fileName: String, bytes: ByteArray
    ): Boolean {
        _state.update { it.copy(isSaving = true) }
        return try {
            val now = System.currentTimeMillis()
            // Attach to the escalating plan first (evidence gathered
            // during SOS belongs to it), then live, then proposed.
            val envelopes = _state.value.envelopes
            val envelopeId = envelopes.firstOrNull { it.status == "ESCALATING" }?.id
                ?: envelopes.firstOrNull { it.status == "LIVE" }?.id
                ?: envelopes.firstOrNull { it.status == "PROPOSED" }?.id
                ?: "unfiled"
            evidenceDao.insert(
                EvidenceItemEntity(
                    id = id,
                    envelopeId = envelopeId,
                    type = type,
                    fileReference = fileName,
                    sha256 = EvidenceHash.sha256Hex(bytes),
                    capturedAtEpochMillis = now,
                    accessLogReference = "Captured ${formatTime(context, now)}",
                    ownerId = authRepository.currentUser()?.uid
                        ?: throw IllegalStateException("Nobody is signed in")
                )
            )
            showMessage(
                if (type == "PHOTO") UiMessage.Res(R.string.vault_photo_saved) else UiMessage.Res(R.string.vault_note_saved),
                isError = false
            )
            true
        } catch (_: Exception) {
            File(evidenceDir, fileName).delete()
            showMessage(UiMessage.Res(R.string.vault_save_failed))
            false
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
    onOpenIncidents: () -> Unit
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
            pending?.let { viewModel.onPhotoCaptureAbandoned(it.file) }
            viewModel.showMessage(UiMessage.Res(R.string.vault_photo_not_taken))
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingPhoto?.let { takePictureLauncher.launch(it.uri) }
        } else {
            pendingPhoto?.let { viewModel.onPhotoCaptureAbandoned(it.file) }
            pendingPhoto = null
            viewModel.showMessage(UiMessage.Res(R.string.vault_camera_off))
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
            .background(BentoBackground)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Vault is a bottom-bar tab like Home/Plans/Buddy/You, so
            // it has no back arrow; the 14dp top padding matches theirs.
            // weight(1f), not fillMaxSize(), so the bottom of the list
            // can always be scrolled into view, and imePadding comes
            // before the scroll so the keyboard shrinks the viewport.
            Column(
                modifier = Modifier
                    .weight(1f)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp)
                    .padding(top = 14.dp, bottom = 32.dp)
            ) {
                Text(
                    stringResource(R.string.home_vault_title),
                    color = BentoInk,
                    fontSize = 30.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    stringResource(R.string.vault_subtitle),
                    color = TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
                Spacer(modifier = Modifier.height(18.dp))

                // Incident reports live with the records they attach to.
                BentoCard(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onOpenIncidents
                ) {
                    BentoIconChip(
                        icon = Icons.Filled.Description,
                        containerColor = BentoMustardSoft,
                        contentColor = BentoMustardInk
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.vault_incidents),
                            color = BentoInk,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            stringResource(R.string.vault_incidents_sub),
                            color = TextMuted,
                            fontSize = 13.sp
                        )
                    }
                    Icon(
                        Icons.Filled.ChevronRight,
                        contentDescription = null,
                        tint = TextFaint
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))

                // The one obvious action, as on the board.
                BentoButton(
                    text = stringResource(R.string.vault_take_photo),
                    onClick = ::startPhotoCapture,
                    enabled = !state.isSaving,
                    containerColor = BentoTeal,
                    contentColor = BentoOnTile
                )
                Spacer(modifier = Modifier.height(10.dp))
                BentoButton(
                    text = stringResource(R.string.vault_choose_gallery),
                    onClick = {
                        galleryLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    enabled = !state.isSaving,
                    containerColor = BentoSurface,
                    contentColor = BentoTeal
                )
                Spacer(modifier = Modifier.height(12.dp))
                BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it },
                        label = { Text(stringResource(R.string.vault_add_note), color = TextMuted) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.isSaving,
                        minLines = 2,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = BentoInk,
                            unfocusedTextColor = BentoInk,
                            focusedContainerColor = BentoSurface,
                            unfocusedContainerColor = BentoSurfaceMuted,
                            focusedBorderColor = BentoTeal,
                            unfocusedBorderColor = BentoBorder,
                            cursorColor = BentoTeal
                        )
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(
                        onClick = {
                            // Cleared only when the save succeeds.
                            viewModel.addNote(noteText) { noteText = "" }
                        },
                        enabled = !state.isSaving,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            stringResource(R.string.vault_save_note),
                            color = BentoTeal,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }

                if (state.isSaving) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(stringResource(R.string.common_saving), color = TextMuted, fontSize = 13.sp)
                }

                state.message?.let { message ->
                    Spacer(modifier = Modifier.height(12.dp))
                    BentoColumnCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = if (state.messageIsError) BentoBrickSoft else BentoTealSoft,
                        contentColor = if (state.messageIsError) BentoBrick else BentoTeal
                    ) {
                        Text(
                            message.resolve(),
                            color = if (state.messageIsError) BentoBrick else BentoTeal,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))
                Text(
                    stringResource(R.string.vault_saved_items, state.items.size),
                    color = BentoInk,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (state.isLoading) {
                    Text(stringResource(R.string.common_loading), color = TextMuted, fontSize = 14.sp)
                } else if (state.items.isEmpty()) {
                    BentoColumnCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = BentoMustardSoft,
                        contentColor = BentoMustardInk
                    ) {
                        BentoIconChip(
                            icon = Icons.Filled.Lock,
                            containerColor = BentoSurface,
                            contentColor = BentoMustardInk
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            stringResource(R.string.vault_empty),
                            color = BentoMustardInk,
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        state.items.forEach { item ->
                            EvidenceTile(
                                item = item,
                                envelopeLabel = vaultEnvelopeLabel(item, state.envelopes),
                                onClick = { onOpenEvidence(item.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * One evidence item as a bold Bento tile, coloured by its real type:
 * photo on white with a teal block, voice on mustard, video on brick,
 * notes and anything else on slate. Hash and the latest access line
 * each appear once, under the title.
 */
@Composable
private fun EvidenceTile(
    item: EvidenceItemEntity,
    envelopeLabel: String,
    onClick: () -> Unit
) {
    val containerColor = when (item.type) {
        "PHOTO" -> BentoSurface
        "AUDIO" -> BentoMustard
        "VIDEO" -> BentoBrick
        else -> BentoSlate
    }
    val primaryColor = when (item.type) {
        "PHOTO" -> BentoInk
        "AUDIO" -> BentoMustardInk
        else -> BentoOnTile
    }
    val secondaryColor = when (item.type) {
        "PHOTO" -> TextMuted
        "AUDIO" -> BentoMustardInk.copy(alpha = 0.8f)
        else -> BentoOnTileMuted
    }
    val blockColor = when (item.type) {
        "PHOTO" -> BentoTeal
        "AUDIO" -> BentoInk
        "VIDEO" -> BentoSlate
        else -> BentoTealSoft
    }
    val blockIcon = when (item.type) {
        "PHOTO" -> Icons.Filled.PhotoCamera
        "AUDIO" -> Icons.Filled.PlayArrow
        "VIDEO" -> Icons.Filled.Videocam
        else -> Icons.Filled.Description
    }
    val blockIconTint = if (item.type == "NOTE") BentoTeal else BentoOnTile
    val lastAccess = item.accessLogReference
        ?.substringAfterLast("; ")
        ?.trim()
        ?.takeIf { it.isNotBlank() }

    BentoColumnCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        containerColor = containerColor,
        contentColor = primaryColor
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .background(blockColor, RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    blockIcon,
                    contentDescription = null,
                    tint = blockIconTint,
                    modifier = Modifier.size(30.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    stringResource(
                        R.string.vault_item_title,
                        evidenceTypeLabel(item.type),
                        formatAppDateTime(item.capturedAtEpochMillis)
                    ),
                    color = primaryColor,
                    fontSize = 16.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    envelopeLabel,
                    color = secondaryColor,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp
                )
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.vault_hash_short, EvidenceHash.shortHash(item.sha256)),
                color = primaryColor,
                fontSize = 12.5.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            if (lastAccess != null) {
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    accessLogLabel(lastAccess),
                    color = secondaryColor,
                    fontSize = 12.sp
                )
            }
        }
    }
}

/**
 * A timestamp in the in-app language, for stored access-log text
 * written outside a composable (vault capture, SOS capture, viewed).
 */
fun formatTime(context: Context, epochMillis: Long): String =
    formatAppDateTime(context, epochMillis)
