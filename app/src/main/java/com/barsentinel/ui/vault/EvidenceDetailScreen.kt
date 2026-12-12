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
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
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
    val photoBytes: ByteArray? = null,
    /** Decrypted temp file for audio/video open-with. */
    val openWithFile: File? = null,
    val message: UiMessage? = null,
    val envelopes: List<EnvelopeEntity> = emptyList()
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
            val found = evidenceDao.getById(evidenceId)
            // Owner check: another account's item reads as not found.
            val uid = authRepository?.currentUser()?.uid
            val owned = found?.takeIf { uid != null && it.ownerId == uid }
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
     * Decrypts (BSV1/BSV2 via [EvidenceStore.readBytes]), verifies the
     * SHA-256 against the capture hash, and prepares the content.
     * The access log is appended only here — an actual open — never
     * merely for viewing this screen.
     */
    fun openItem() {
        val item = _state.value.item ?: return
        if (_state.value.isOpening) return
        val dir = evidenceDir ?: return
        _state.update { it.copy(isOpening = true, message = null) }
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val file = File(dir, item.fileReference)
                    val bytes = EvidenceStore.readBytes(file)
                    val verified = EvidenceHash.sha256Hex(bytes)
                        .equals(item.sha256, ignoreCase = true)
                    Triple(bytes, verified, file)
                }
            }.onSuccess { (bytes, verified, _) ->
                val now = System.currentTimeMillis()
                val updatedLog = item.accessLogReference
                    ?.takeIf { it.isNotBlank() }
                    ?.let { "$it; Viewed ${context?.let { ctx -> formatTime(ctx, now) } ?: now}" }
                    ?: "Viewed ${context?.let { ctx -> formatTime(ctx, now) } ?: now}"
                runCatching { evidenceDao.updateAccessLog(evidenceId, updatedLog) }
                val tempFile = if (item.type == "AUDIO" || item.type == "VIDEO") {
                    runCatching {
                        withContext(Dispatchers.IO) {
                            val ext = item.fileReference.substringAfterLast('.', "bin")
                            val openDir = File(cacheDir, "evidence-open").apply { mkdirs() }
                            val out = File(openDir, "evidence-open-${item.id}.$ext")
                            out.writeBytes(bytes)
                            out
                        }
                    }.getOrNull()
                } else null
                _state.update {
                    it.copy(
                        isOpening = false,
                        item = item.copy(accessLogReference = updatedLog),
                        hashVerified = verified,
                        noteText = if (item.type == "NOTE") {
                            bytes.toString(Charsets.UTF_8)
                        } else null,
                        photoBytes = if (item.type == "PHOTO") bytes else null,
                        openWithFile = tempFile,
                        message = UiMessage.Res(
                            if (verified) R.string.flows_evidence_verified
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

    /** Re-attach to another of the advocate's envelopes, or unfile it. */
    fun reassign(envelopeId: String) {
        val item = _state.value.item ?: return
        val uid = authRepository?.currentUser()?.uid ?: return
        viewModelScope.launch {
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        IconButton(onClick = onBack, modifier = Modifier.align(Alignment.Start)) {
            Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back), tint = TextPrimary)
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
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
                state.isLoading -> Text(stringResource(R.string.common_loading), color = TextMuted, fontSize = 14.sp)
                item == null -> BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.vault_item_not_found),
                        color = TextMuted,
                        fontSize = 14.sp
                    )
                }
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
                                    lineHeight = 26.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    stringResource(R.string.vault_captured) +
                                        " · " + formatAppDateTime(item.capturedAtEpochMillis),
                                    color = secondaryColor,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    // Grouped metadata and the full hash, kept readable
                    // and selectable; the hash wraps rather than clips.
                    BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                        DetailRow(
                            stringResource(R.string.vault_envelope),
                            evidenceEnvelopeLabel(item.envelopeId)
                        )
                        Text(
                            "SHA-256",
                            color = TextMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(BentoTealSoft, RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            SelectionContainer {
                                Text(
                                    item.sha256,
                                    color = BentoInk,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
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
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(message.resolve(), color = TextPrimary, fontSize = 14.sp, lineHeight = 20.sp)
                        }
                        state.photoBytes?.let { bytes ->
                            val bitmap = androidx.compose.runtime.remember(bytes) {
                                android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            }
                            if (bitmap != null) {
                                Spacer(modifier = Modifier.height(12.dp))
                                Image(
                                    bitmap = bitmap.asImageBitmap(),
                                    contentDescription = stringResource(R.string.vault_evidence_title),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                        state.noteText?.let { note ->
                            Spacer(modifier = Modifier.height(12.dp))
                            SelectionContainer {
                                Text(note, color = BentoInk, fontSize = 15.sp, lineHeight = 21.sp)
                            }
                        }
                        state.openWithFile?.let { file ->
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
                    if (state.envelopes.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                stringResource(R.string.flows_evidence_attach_to),
                                color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            TextButton(onClick = { viewModel.reassign("unfiled") }) {
                                Text(
                                    stringResource(R.string.flows_evidence_unfiled),
                                    color = if (item.envelopeId == "unfiled") BentoTeal else TextPrimary,
                                    fontSize = 14.sp
                                )
                            }
                            state.envelopes.forEach { envelope ->
                                TextButton(onClick = { viewModel.reassign(envelope.id) }) {
                                    Text(
                                        engagementLabel(envelope.type) + " · " + envelope.areaLabel +
                                            " · " + statusLabel(envelope.status),
                                        color = if (item.envelopeId == envelope.id) BentoTeal else TextPrimary,
                                        fontSize = 14.sp
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    BentoColumnCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = BentoSlate,
                        contentColor = BentoOnTile
                    ) {
                        Text(
                            stringResource(R.string.vault_access_log),
                            color = BentoOnTile.copy(alpha = 0.75f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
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

@Composable
private fun DetailRow(label: String, value: String) {
    Text(label, color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
    Spacer(modifier = Modifier.height(2.dp))
    Text(value, color = BentoInk, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    Spacer(modifier = Modifier.height(14.dp))
}
