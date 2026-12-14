package com.barsentinel.ui.vault
import com.barsentinel.ui.evidenceTypeLabel
import com.barsentinel.ui.evidenceEnvelopeLabel
import com.barsentinel.R
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.background
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import androidx.core.content.FileProvider
import com.barsentinel.data.auth.AuthRepository
import com.barsentinel.data.evidence.EvidenceStore
import com.barsentinel.data.local.EnvelopeDao
import com.barsentinel.data.local.EnvelopeEntity
import com.barsentinel.data.local.EvidenceDao
import com.barsentinel.data.local.EvidenceItemEntity
import com.barsentinel.domain.evidence.EvidenceHash
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoIconChip
import com.barsentinel.ui.UiMessage
import com.barsentinel.ui.resolve
import com.barsentinel.ui.engagementLabel
import com.barsentinel.ui.statusLabel
import com.barsentinel.ui.accessLogLabel
import com.barsentinel.ui.formatAppDateTime
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoOnTileMuted
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustard
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoSlate
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealSoft
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.components.EyebrowLabel
import com.barsentinel.ui.components.FactRow
import com.barsentinel.ui.components.LoadingRow
import com.barsentinel.ui.components.MessageRow
import com.barsentinel.ui.components.PracticePill
import com.barsentinel.ui.theme.BentoBrickSoft
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Evidence detail (Feature 3). Shows one real item from Room: full hash,
 * capture time, type, envelope, and the local access log. The item is
 * only decrypted when the advocate taps Open: that recomputes the
 * SHA-256 over the plaintext and compares it with the capture hash,
 * renders photos and notes in-app, hands audio/video to another app
 * via FileProvider, and only then appends to the access log.
 */
data class EvidenceDetailUiState(
    val item: EvidenceItemEntity? = null,
    val isLoading: Boolean = true,
    val isOpening: Boolean = false,
    /** null until opened; true = hash matches capture, false = mismatch. */
    val hashVerified: Boolean? = null,
    val noteText: String? = null,
    /** Decrypted temp file for photo render (sampled decode, EXIF-aware). */
    val photoFile: File? = null,
    /** Decrypted temp file for audio/video open-with. */
    val openWithFile: File? = null,
    val message: UiMessage? = null,
    val envelopes: List<EnvelopeEntity> = emptyList(),
    /** Explicit acknowledgement before mismatched content is shown. */
    val mismatchAcknowledged: Boolean = false,
    /** The access-log append failed; surfaced, never swallowed. */
    val accessLogFailed: Boolean = false
)

class EvidenceDetailViewModel(
    private val evidenceId: String,
    private val evidenceDao: EvidenceDao,
    private val envelopeDao: EnvelopeDao? = null,
    private val authRepository: AuthRepository? = null,
    private val evidenceDir: File? = null,
    private val cacheDir: File? = null,
    private val context: android.content.Context? = null
) : ViewModel() {

    private val _state = MutableStateFlow(EvidenceDetailUiState())
    val state: StateFlow<EvidenceDetailUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            // Owner-checked read: another account's item reads as not found.
            val uid = authRepository?.currentUser()?.uid
            val owned = uid?.let { evidenceDao.getByIdOwned(evidenceId, it) }
            _state.update { it.copy(item = owned, isLoading = false) }
            val dao = envelopeDao
            if (owned != null && dao != null && uid != null) {
                val envelopes = runCatching {
                    dao.getLatestVersionsForOwner(uid).first()
                }.getOrDefault(emptyList())
                _state.update { it.copy(envelopes = envelopes) }
            }
        }
    }

    /**
     * Decrypts and verifies the SHA-256 against the capture hash, and
     * prepares the content. Audio/video/photo stream-decrypt to the
     * evidence-open cache (never whole-file in memory); notes are
     * size-bounded before reading. Any previous decrypted cache is
     * cleared first, and [clearOpenCache] runs when leaving the
     * screen, so decrypted plaintext does not persist indefinitely.
     * The access log is appended only here — an actual open — never
     * merely for viewing this screen.
     */
    fun openItem() {
        val item = _state.value.item ?: return
        if (_state.value.isOpening) return
        val dir = evidenceDir ?: return
        _state.update {
            it.copy(
                isOpening = true, message = null,
                mismatchAcknowledged = false, accessLogFailed = false,
                noteText = null, photoFile = null, openWithFile = null,
                hashVerified = null
            )
        }
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    clearOpenCacheFiles()
                    val file = File(dir, item.fileReference)
                    when (item.type) {
                        "AUDIO", "VIDEO", "PHOTO" -> {
                            val ext = item.fileReference.substringAfterLast('.', "bin")
                            val openDir = File(cacheDir, "evidence-open").apply { mkdirs() }
                            val out = File(openDir, "evidence-open-${item.id}.$ext")
                            val hash = EvidenceStore.decryptToFile(file, out)
                            OpenedItem(
                                verified = hash.equals(item.sha256, ignoreCase = true),
                                noteText = null,
                                photoFile = if (item.type == "PHOTO") out else null,
                                openWithFile = if (item.type == "PHOTO") null else out
                            )
                        }
                        else -> {
                            check(file.length() <= MAX_NOTE_BYTES) { "Note too large" }
                            val bytes = EvidenceStore.readBytes(file)
                            OpenedItem(
                                verified = EvidenceHash.sha256Hex(bytes)
                                    .equals(item.sha256, ignoreCase = true),
                                noteText = bytes.toString(Charsets.UTF_8),
                                photoFile = null,
                                openWithFile = null
                            )
                        }
                    }
                }
            }.onSuccess { opened ->
                val now = System.currentTimeMillis()
                val stamp = context?.let { ctx -> formatTime(ctx, now) } ?: now.toString()
                // A mismatch is recorded as a mismatch, not a plain view.
                val segment = if (opened.verified) {
                    "Viewed $stamp"
                } else {
                    "Hash mismatch when opened $stamp"
                }
                val updatedLog = item.accessLogReference
                    ?.takeIf { it.isNotBlank() }
                    ?.let { "$it; $segment" }
                    ?: segment
                val logRows = runCatching {
                    val uid = authRepository?.currentUser()?.uid
                    if (uid != null && uid == item.ownerId) {
                        evidenceDao.updateAccessLogOwned(evidenceId, uid, updatedLog)
                    } else {
                        0
                    }
                }.getOrDefault(0)
                _state.update {
                    it.copy(
                        isOpening = false,
                        accessLogFailed = logRows != 1,
                        item = if (logRows == 1) {
                            item.copy(accessLogReference = updatedLog)
                        } else {
                            item
                        },
                        hashVerified = opened.verified,
                        noteText = opened.noteText,
                        photoFile = opened.photoFile,
                        openWithFile = opened.openWithFile,
                        message = UiMessage.Res(
                            if (opened.verified) R.string.flows_evidence_verified
                            else R.string.flows_evidence_mismatch
                        )
                    )
                }
            }.onFailure {
                _state.update {
                    it.copy(
                        isOpening = false,
                        hashVerified = false,
                        message = UiMessage.Res(R.string.flows_evidence_open_failed)
                    )
                }
            }
        }
    }

    private data class OpenedItem(
        val verified: Boolean,
        val noteText: String?,
        val photoFile: File?,
        val openWithFile: File?
    )

    /** Deletes decrypted evidence-open cache files. Safe to call anytime. */
    fun clearOpenCache() {
        viewModelScope.launch(Dispatchers.IO) { clearOpenCacheFiles() }
        _state.update { it.copy(photoFile = null, openWithFile = null) }
    }

    private fun clearOpenCacheFiles() {
        val openDir = cacheDir?.let { File(it, "evidence-open") } ?: return
        openDir.listFiles()?.forEach { it.delete() }
    }

    override fun onCleared() {
        // Best effort synchronous clear: decrypted plaintext must not
        // outlive the screen that opened it.
        runCatching { clearOpenCacheFiles() }
        super.onCleared()
    }

    companion object {
        private const val MAX_NOTE_BYTES = 5L * 1024 * 1024
    }

    fun acknowledgeMismatch() {
        _state.update { it.copy(mismatchAcknowledged = true) }
    }

    /**
     * Re-attach to another of the advocate's real envelopes, or unfile
     * it. Practice plans are never targets (real evidence must not
     * land on a rehearsal), and the target is re-read fresh so a
     * stale list cannot attach to another account's plan.
     */
    fun reassign(envelopeId: String) {
        val item = _state.value.item ?: return
        val uid = authRepository?.currentUser()?.uid ?: return
        if (uid != item.ownerId) return
        viewModelScope.launch {
            val targetOk = if (envelopeId == "unfiled") {
                true
            } else {
                val fresh = envelopeDao?.let {
                    runCatching { it.getLatestVersion(envelopeId) }.getOrNull()
                }
                fresh != null && fresh.ownerId == uid && !fresh.isPractice
            }
            if (!targetOk) {
                _state.update {
                    it.copy(message = UiMessage.Res(R.string.evidence_reassign_invalid))
                }
                return@launch
            }
            val rows = runCatching {
                evidenceDao.reassignOwned(item.id, uid, envelopeId)
            }.getOrDefault(0)
            if (rows == 1) {
                _state.update {
                    it.copy(
                        item = item.copy(envelopeId = envelopeId),
                        message = UiMessage.Res(R.string.flows_evidence_reassigned)
                    )
                }
            } else {
                _state.update {
                    it.copy(message = UiMessage.Res(R.string.evidence_reassign_invalid))
                }
            }
        }
    }

    fun showMessage(message: UiMessage) {
        _state.update { it.copy(message = message) }
    }
}

class EvidenceDetailViewModelFactory(
    private val evidenceDao: EvidenceDao,
    private val evidenceId: String,
    private val envelopeDao: EnvelopeDao? = null,
    private val authRepository: AuthRepository? = null,
    private val evidenceDir: File? = null,
    private val cacheDir: File? = null,
    private val context: android.content.Context? = null
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(EvidenceDetailViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return EvidenceDetailViewModel(
            evidenceId, evidenceDao, envelopeDao, authRepository, evidenceDir, cacheDir, context
        ) as T
    }
}

@Composable
fun EvidenceDetailScreen(
    evidenceId: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as BarSentinelApp
    val viewModel: EvidenceDetailViewModel = viewModel(
        factory = EvidenceDetailViewModelFactory(
            app.container.evidenceDao,
            evidenceId,
            app.container.envelopeDao,
            app.container.authRepository,
            java.io.File(context.filesDir, "evidence"),
            context.cacheDir,
            context.applicationContext
        )
    )
    val state by viewModel.state.collectAsState()
    val item = state.item

    // Leaving the detail clears the decrypted cache.
    DisposableEffect(Unit) {
        onDispose { viewModel.clearOpenCache() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        IconButton(onClick = onBack, modifier = Modifier.align(Alignment.Start).padding(start = 10.dp)) {
            Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back), tint = TextPrimary)
        }
        Column(
            modifier = Modifier
                // weight, not fillMaxSize: see IncidentFormScreen —
                // the bottom must be reachable by scrolling.
                .weight(1f)
                .widthIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(
                stringResource(R.string.vault_evidence_title),
                color = BentoInk,
                fontSize = 30.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(16.dp))

            when {
                state.isLoading -> LoadingRow(stringResource(R.string.common_loading))
                item == null -> MessageRow(icon = Icons.Filled.WarningAmber, title = stringResource(R.string.vault_item_not_found))
                else -> {
                    // Focal tile, coloured by the item's real type.
                    val containerColor = when (item.type) {
                        "PHOTO" -> BentoTeal
                        "AUDIO" -> BentoMustard
                        "VIDEO" -> BentoBrick
                        else -> BentoSlate
                    }
                    val primaryColor = if (item.type == "AUDIO") BentoMustardInk else BentoOnTile
                    val secondaryColor = if (item.type == "AUDIO") {
                        BentoMustardInk.copy(alpha = 0.8f)
                    } else {
                        BentoOnTileMuted
                    }
                    val typeIcon = when (item.type) {
                        "PHOTO" -> Icons.Filled.PhotoCamera
                        "AUDIO" -> Icons.Filled.Mic
                        "VIDEO" -> Icons.Filled.Videocam
                        else -> Icons.Filled.Description
                    }
                    BentoColumnCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = containerColor,
                        contentColor = primaryColor
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .background(
                                        if (item.type == "AUDIO") BentoInk else BentoSurface,
                                        RoundedCornerShape(18.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    typeIcon,
                                    contentDescription = null,
                                    tint = if (item.type == "AUDIO") BentoOnTile else containerColor,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    evidenceTypeLabel(item.type),
                                    color = primaryColor,
                                    fontSize = 22.sp,
                                    lineHeight = 27.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    stringResource(R.string.vault_captured) +
                                        " · " + formatAppDateTime(item.capturedAtEpochMillis),
                                    color = secondaryColor,
                                    fontSize = 13.sp,
                                    lineHeight = 17.sp
                                )
                            }
                            if (state.envelopes.firstOrNull {
                                    it.id == item.envelopeId
                                }?.isPractice == true
                            ) {
                                Spacer(modifier = Modifier.width(10.dp))
                                PracticePill()
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    // Grouped metadata and the full hash, kept readable
                    // and selectable; the hash wraps rather than clips.
                    BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                        FactRow(
                            icon = Icons.Filled.Folder,
                            title = stringResource(R.string.vault_envelope),
                            value = evidenceEnvelopeLabel(item, state.envelopes),
                            showDivider = true
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        EyebrowLabel("SHA-256")
                        Spacer(modifier = Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(BentoTealSoft, RoundedCornerShape(16.dp))
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            SelectionContainer {
                                Text(
                                    item.sha256,
                                    color = BentoInk,
                                    fontSize = 13.sp,
                                    lineHeight = 17.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                        BentoButton(
                            text = if (state.isOpening) {
                                stringResource(R.string.flows_evidence_opening)
                            } else {
                                stringResource(R.string.flows_evidence_open)
                            },
                            onClick = { viewModel.openItem() },
                            enabled = !state.isOpening
                        )
                        state.message?.let { message ->
                            Spacer(modifier = Modifier.height(12.dp))
                            FactRow(
                                icon = when (state.hashVerified) {
                                    true -> Icons.Filled.Check
                                    false -> Icons.Filled.WarningAmber
                                    null -> Icons.Filled.Info
                                },
                                title = message.resolve()
                            )
                        }
                        if (state.accessLogFailed) {
                            Spacer(modifier = Modifier.height(12.dp))
                            MessageRow(
                                icon = Icons.Filled.WarningAmber,
                                title = stringResource(R.string.evidence_log_failed),
                                containerColor = BentoBrickSoft,
                                contentColor = BentoBrick
                            )
                        }
                        val mismatchBlocked = state.hashVerified == false &&
                            !state.mismatchAcknowledged
                        if (mismatchBlocked) {
                            Spacer(modifier = Modifier.height(12.dp))
                            MessageRow(
                                icon = Icons.Filled.WarningAmber,
                                title = stringResource(
                                    R.string.flows_evidence_mismatch
                                ),
                                body = stringResource(
                                    R.string.evidence_mismatch_blocked
                                ),
                                actionLabel = stringResource(
                                    R.string.evidence_mismatch_ack
                                ),
                                onAction = { viewModel.acknowledgeMismatch() },
                                containerColor = BentoBrickSoft,
                                contentColor = BentoBrick
                            )
                        }
                        val photoFile = if (mismatchBlocked) null else state.photoFile
                        if (photoFile != null) {
                            // Decode off the main thread: even sampled,
                            // a large photo must not jank or block the UI.
                            var bitmap by remember(photoFile) {
                                mutableStateOf<android.graphics.Bitmap?>(null)
                            }
                            LaunchedEffect(photoFile) {
                                bitmap = withContext(Dispatchers.IO) {
                                    decodeSampledPhoto(photoFile)
                                }
                            }
                            if (bitmap != null) {
                                Spacer(modifier = Modifier.height(12.dp))
                                Image(
                                    bitmap = bitmap!!.asImageBitmap(),
                                    contentDescription = stringResource(R.string.vault_evidence_title),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                )
                            }
                        }
                        (if (mismatchBlocked) null else state.noteText)?.let { note ->
                            Spacer(modifier = Modifier.height(12.dp))
                            SelectionContainer {
                                Text(note, color = BentoInk, fontSize = 15.sp, lineHeight = 20.sp)
                            }
                        }
                        (if (mismatchBlocked) null else state.openWithFile)?.let { file ->
                            Spacer(modifier = Modifier.height(12.dp))
                            BentoButton(
                                text = stringResource(R.string.flows_evidence_open_with),
                                onClick = {
                                    runCatching {
                                        val uri = FileProvider.getUriForFile(
                                            context, "com.barsentinel.fileprovider", file
                                        )
                                        val intent = Intent(Intent.ACTION_VIEW).apply {
                                            setDataAndType(
                                                uri,
                                                if (item.type == "AUDIO") "audio/*" else "video/*"
                                            )
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(intent)
                                    }.onFailure {
                                        viewModel.showMessage(
                                            UiMessage.Res(R.string.flows_evidence_no_app)
                                        )
                                    }
                                }
                            )
                        }
                    }
                    val realEnvelopes = state.envelopes.filter { !it.isPractice }
                    val currentPractice = state.envelopes.firstOrNull {
                        it.id == item.envelopeId && it.isPractice
                    }
                    if (realEnvelopes.isNotEmpty() || currentPractice != null) {
                        Spacer(modifier = Modifier.height(12.dp))
                        BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                            EyebrowLabel(stringResource(R.string.flows_evidence_attach_to))
                            if (currentPractice != null) {
                                FactRow(
                                    icon = Icons.Filled.Description,
                                    title = engagementLabel(currentPractice.type) +
                                        " · " + currentPractice.areaLabel +
                                        " · " + stringResource(R.string.practice_badge),
                                    subtitle = statusLabel(currentPractice.status),
                                    value = stringResource(R.string.common_selected),
                                    showDivider = true
                                )
                            }
                            FactRow(
                                icon = Icons.Filled.Folder,
                                title = stringResource(R.string.flows_evidence_unfiled),
                                value = if (item.envelopeId == "unfiled") stringResource(R.string.common_selected) else null,
                                showDivider = realEnvelopes.isNotEmpty(),
                                onClick = { viewModel.reassign("unfiled") }
                            )
                            realEnvelopes.forEachIndexed { index, envelope ->
                                FactRow(
                                    icon = Icons.Filled.Description,
                                    title = engagementLabel(envelope.type) + " · " + envelope.areaLabel,
                                    subtitle = statusLabel(envelope.status),
                                    value = if (item.envelopeId == envelope.id) stringResource(R.string.common_selected) else null,
                                    showDivider = index < realEnvelopes.lastIndex,
                                    onClick = { viewModel.reassign(envelope.id) }
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    BentoColumnCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = BentoSlate,
                        contentColor = BentoOnTile
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BentoIconChip(icon = Icons.Filled.History, containerColor = BentoSurface, contentColor = BentoSlate)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                stringResource(R.string.vault_access_log),
                                color = BentoOnTile,
                                fontSize = 15.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            item.accessLogReference?.let { accessLogLabel(it) }
                                ?: stringResource(R.string.vault_no_access),
                            color = BentoOnTile,
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        )
                    }
                }
            }
        }
    }
}

/**
 * Sampled, EXIF-rotation-aware photo decode: bounds first, then a
 * power-of-two sample so a full-resolution photo never loads whole
 * into memory, then the EXIF orientation is applied.
 */
private fun decodeSampledPhoto(file: File): android.graphics.Bitmap? = runCatching {
    val bounds = android.graphics.BitmapFactory.Options().apply {
        inJustDecodeBounds = true
    }
    android.graphics.BitmapFactory.decodeFile(file.path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= MAX_PHOTO_DIMENSION ||
        bounds.outHeight / (sample * 2) >= MAX_PHOTO_DIMENSION
    ) {
        sample *= 2
    }
    val decoded = android.graphics.BitmapFactory.decodeFile(
        file.path,
        android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
    ) ?: return@runCatching null
    val orientation = runCatching {
        android.media.ExifInterface(file.path).getAttributeInt(
            android.media.ExifInterface.TAG_ORIENTATION,
            android.media.ExifInterface.ORIENTATION_NORMAL
        )
    }.getOrDefault(android.media.ExifInterface.ORIENTATION_NORMAL)
    val degrees = when (orientation) {
        android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> 0f
    }
    if (degrees == 0f) return@runCatching decoded
    val matrix = android.graphics.Matrix().apply { postRotate(degrees) }
    val rotated = android.graphics.Bitmap.createBitmap(
        decoded, 0, 0, decoded.width, decoded.height, matrix, true
    )
    if (rotated !== decoded) decoded.recycle()
    rotated
}.getOrNull()

private const val MAX_PHOTO_DIMENSION = 1600
