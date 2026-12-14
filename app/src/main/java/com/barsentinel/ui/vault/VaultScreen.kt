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
import android.content.ActivityNotFoundException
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
import com.barsentinel.ui.theme.BarSentinelShapes
import com.barsentinel.ui.components.EyebrowLabel
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.WarningAmber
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
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.barsentinel.ui.components.BentoPill
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.BentoIconChip
import com.barsentinel.ui.components.BentoCard
import com.barsentinel.ui.components.PracticePill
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
import com.barsentinel.ui.components.LoadingRow
import com.barsentinel.ui.components.MessageRow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
                // is the encrypted envelope. Streaming copy + hash, so a
                // full-size photo is never held whole in memory; the hash
                // is over the plaintext, exactly as before.
                val (storedFile, hash) = withContext(Dispatchers.IO) {
                    EvidenceStore.saveEvidenceFileStreaming(evidenceDir, id, file, "jpg")
                }
                insertItem(id, "PHOTO", storedFile.name, hash)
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

    /** Called with a gallery Uri: stream it into internal storage, then store the row. */
    fun onGalleryUri(resolver: ContentResolver, uri: Uri) {
        viewModelScope.launch {
            // Bounded streaming copy to a temp file first: a huge
            // gallery image must not OOM the vault, and the size cap
            // is enforced while copying, never after loading it whole.
            val id = UUID.randomUUID().toString()
            val tempFile = File(context.cacheDir, "vault-gallery-$id.tmp")
            var tooLarge = false
            val copied = try {
                withContext(Dispatchers.IO) {
                    resolver.openInputStream(uri)?.use { input ->
                        tempFile.outputStream().use { output ->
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
                                output.write(buffer, 0, read)
                            }
                        }
                        !tooLarge && tempFile.length() > 0L
                    } ?: false
                }
            } catch (_: Exception) {
                false
            }
            try {
                if (tooLarge) {
                    showMessage(UiMessage.Res(R.string.vault_photo_too_large))
                    return@launch
                }
                if (!copied) {
                    showMessage(UiMessage.Res(R.string.vault_gallery_read_failed))
                    return@launch
                }
                try {
                    val extension = when (resolver.getType(uri)?.lowercase()) {
                        "image/png" -> "png"
                        "image/webp" -> "webp"
                        "image/heic" -> "heic"
                        "image/heif" -> "heif"
                        "image/gif" -> "gif"
                        "image/bmp" -> "bmp"
                        "image/avif" -> "avif"
                        else -> "jpg"
                    }
                    val (file, hash) = withContext(Dispatchers.IO) {
                        EvidenceStore.saveEvidenceFileStreaming(
                            evidenceDir, id, tempFile, extension
                        )
                    }
                    insertItem(id, "PHOTO", file.name, hash)
                } catch (_: Exception) {
                    showMessage(UiMessage.Res(R.string.vault_save_failed))
                }
            } finally {
                tempFile.delete()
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
                if (insertItem(id, "NOTE", file.name, EvidenceHash.sha256Hex(bytes))) onSaved()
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
        id: String, type: String, fileName: String, sha256: String
    ): Boolean {
        _state.update { it.copy(isSaving = true) }
        return try {
            val now = System.currentTimeMillis()
            // Attach to the real escalating plan first (evidence
            // gathered during SOS belongs to it), then real live,
            // then real proposed. Practice plans are skipped: a
            // rehearsal must never collect real evidence.
            val envelopes = _state.value.envelopes.filter { !it.isPractice }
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
                    sha256 = sha256,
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
    var noteText by rememberSaveable { mutableStateOf("") }
    // Saveable id + path, so rotating (or the process dying) while
    // the camera app is open does not lose which file the photo
    // lands in; the File and Uri are rebuilt from the path.
    var pendingPhotoId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingPhotoPath by rememberSaveable { mutableStateOf<String?>(null) }
    var galleryInFlight by remember { mutableStateOf(false) }

    val takePictureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val pendingId = pendingPhotoId
        val pendingPath = pendingPhotoPath
        pendingPhotoId = null
        pendingPhotoPath = null
        if (success && pendingId != null && pendingPath != null) {
            viewModel.onPhotoCaptured(pendingId, File(pendingPath))
        } else if (!success) {
            pendingPath?.let { viewModel.onPhotoCaptureAbandoned(File(it)) }
            viewModel.showMessage(UiMessage.Res(R.string.vault_photo_not_taken))
        }
    }

    // A launch that never reaches another app must not strand the
    // pending plaintext file or crash: clear it and say so plainly.
    fun failPhotoCapture(messageRes: Int) {
        pendingPhotoPath?.let { viewModel.onPhotoCaptureAbandoned(File(it)) }
        pendingPhotoId = null
        pendingPhotoPath = null
        viewModel.showMessage(UiMessage.Res(messageRes))
    }

    fun launchTakePicture() {
        val pendingPath = pendingPhotoPath ?: return
        try {
            val uri = FileProvider.getUriForFile(
                context, "com.barsentinel.fileprovider", File(pendingPath)
            )
            takePictureLauncher.launch(uri)
        } catch (_: ActivityNotFoundException) {
            failPhotoCapture(R.string.vault_photo_not_taken)
        } catch (_: SecurityException) {
            failPhotoCapture(R.string.vault_camera_off)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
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
        // A capture already in flight keeps its pending file: a
        // double tap must not overwrite it and orphan the first.
        if (pendingPhotoPath != null) return
        val (id, file) = viewModel.newPhotoFile()
        pendingPhotoId = id
        pendingPhotoPath = file.absolutePath
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            launchTakePicture()
        } else {
            try {
                permissionLauncher.launch(Manifest.permission.CAMERA)
            } catch (_: ActivityNotFoundException) {
                failPhotoCapture(R.string.vault_photo_not_taken)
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
            viewModel.showMessage(UiMessage.Res(R.string.vault_gallery_read_failed))
        } catch (_: SecurityException) {
            galleryInFlight = false
            viewModel.showMessage(UiMessage.Res(R.string.vault_gallery_read_failed))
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
                    .padding(top = 14.dp, bottom = 24.dp)
            ) {
                Text(
                    stringResource(R.string.home_vault_title),
                    color = BentoInk,
                    fontSize = 30.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BentoPill(text = stringResource(R.string.vault_pill_on_phone), containerColor = BentoTealSoft, contentColor = BentoTeal, showDot = false)
                    BentoPill(text = stringResource(R.string.vault_pill_hash), containerColor = BentoMustardSoft, contentColor = BentoMustardInk, showDot = false)
                }
                Spacer(modifier = Modifier.height(16.dp))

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
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.Bold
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
                    enabled = !state.isSaving && pendingPhotoPath == null,
                    containerColor = BentoTeal,
                    contentColor = BentoOnTile
                )
                Spacer(modifier = Modifier.height(12.dp))
                BentoButton(
                    text = stringResource(R.string.vault_choose_gallery),
                    onClick = ::startGalleryPick,
                    enabled = !state.isSaving && !galleryInFlight,
                    containerColor = BentoSurface,
                    contentColor = BentoTeal
                )
                Spacer(modifier = Modifier.height(12.dp))
                BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it },
                        label = { Text(stringResource(R.string.vault_add_note), color = TextMuted, fontSize = 14.sp, lineHeight = 20.sp) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.isSaving,
                        minLines = 2,
                        shape = BarSentinelShapes.medium,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = BentoInk,
                            unfocusedTextColor = BentoInk,
                            focusedContainerColor = BentoSurface,
                            unfocusedContainerColor = BentoSurfaceMuted,
                            focusedBorderColor = BentoTeal,
                            unfocusedBorderColor = BentoBorder,
                            focusedLabelColor = BentoTeal,
                            unfocusedLabelColor = TextMuted,
                            cursorColor = BentoTeal
                        )
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    TextButton(
                        onClick = {
                            // Cleared only when the save succeeds.
                            viewModel.addNote(noteText) { noteText = "" }
                        },
                        enabled = !state.isSaving,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp),
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            stringResource(R.string.vault_save_note),
                            color = BentoTeal,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (state.isSaving) {
                    Spacer(modifier = Modifier.height(12.dp))
                    LoadingRow(stringResource(R.string.common_saving))
                }

                state.message?.let { message ->
                    Spacer(modifier = Modifier.height(12.dp))
                    MessageRow(
                        icon = if (state.messageIsError) Icons.Filled.WarningAmber else Icons.Filled.CheckCircle,
                        title = message.resolve(),
                        containerColor = if (state.messageIsError) BentoBrickSoft else BentoTealSoft,
                        contentColor = if (state.messageIsError) BentoBrick else BentoTeal
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))
                EyebrowLabel(stringResource(R.string.vault_saved_items, state.items.size))
                Spacer(modifier = Modifier.height(8.dp))
                if (state.isLoading) {
                    LoadingRow(stringResource(R.string.common_loading))
                } else if (state.items.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        state.items.forEach { item ->
                            EvidenceTile(
                                item = item,
                                envelopeLabel = vaultEnvelopeLabel(item, state.envelopes),
                                isPractice = state.envelopes.firstOrNull {
                                    it.id == item.envelopeId
                                }?.isPractice == true,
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
    isPractice: Boolean = false,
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
                    .size(64.dp)
                    .background(blockColor, RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    blockIcon,
                    contentDescription = null,
                    tint = blockIconTint,
                    modifier = Modifier.size(28.dp)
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
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    envelopeLabel,
                    color = secondaryColor,
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
            }
            if (isPractice) {
                Spacer(modifier = Modifier.width(10.dp))
                PracticePill()
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.vault_hash_short, EvidenceHash.shortHash(item.sha256)),
                color = primaryColor,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (lastAccess != null) {
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    accessLogLabel(lastAccess),
                    color = secondaryColor,
                    fontSize = 12.sp, lineHeight = 16.sp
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
