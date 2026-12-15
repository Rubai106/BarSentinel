package com.barsentinel.ui.incidents

import com.barsentinel.ui.formatAppDateTime
import com.barsentinel.ui.evidenceTypeLabel
import com.barsentinel.ui.engagementLabel
import com.barsentinel.ui.UiMessage
import com.barsentinel.ui.resolve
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
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.barsentinel.data.evidence.EvidenceStore
import java.io.File
import java.util.UUID

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import com.barsentinel.data.auth.AuthRepository
import com.barsentinel.data.local.EnvelopeDao
import com.barsentinel.data.local.TimelineWriter
import com.barsentinel.data.local.EvidenceDao
import com.barsentinel.data.local.EvidenceItemEntity
import com.barsentinel.data.local.IncidentDao
import com.barsentinel.data.local.IncidentRecordEntity
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.incident.IncidentError
import com.barsentinel.domain.incident.UnfiledIncident
import com.barsentinel.domain.incident.IncidentForm
import com.barsentinel.domain.incident.IncidentNarrativeKeys
import com.barsentinel.domain.incident.parseNarrativeFields
import com.barsentinel.domain.timeline.TimelineChain
import com.barsentinel.data.local.ChainHeadAnchor
import androidx.room.withTransaction
import com.barsentinel.data.local.BarSentinelDatabase
import com.barsentinel.domain.incident.buildNarrative
import com.barsentinel.domain.incident.evidenceIdsFromCsv
import com.barsentinel.domain.incident.evidenceIdsToCsv
import com.barsentinel.domain.incident.validate
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.BentoIconChip
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustard
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoSlate
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoTealSoft
import com.barsentinel.ui.theme.BentoBorder
import com.barsentinel.ui.theme.BentoSurfaceMuted
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoOnTileMuted
import com.barsentinel.ui.theme.TextFaint
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary
import com.barsentinel.ui.theme.BarSentinelShapes
import com.barsentinel.ui.components.LoadingRow
import com.barsentinel.ui.components.MessageRow
import com.barsentinel.ui.components.FactRow
import com.barsentinel.ui.components.DisclosureRow
import com.barsentinel.ui.components.BentoPill
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Incident type keys (stored as-is) with their display labels. */
private val incidentTypes = listOf(
    "Intimidation" to R.string.incident_intimidation,
    "Threat" to R.string.incident_threat,
    "Unsafe venue" to R.string.incident_unsafe_venue,
    "Verbal abuse" to R.string.incident_verbal_abuse,
    "Physical incident" to R.string.incident_physical,
    "Other" to R.string.incident_other
)
private val impactOptions = listOf(
    "Felt unsafe" to R.string.impact_felt_unsafe,
    "Left early" to R.string.impact_left_early,
    "Missed the engagement" to R.string.impact_missed,
    "Other" to R.string.impact_other
)

data class IncidentFormUiState(
    val envelopeType: String = "",
    val envelopeArea: String = "",
    val type: String = "",
    val typeOther: String = "",
    val timeText: String = "",
    val location: String = "",
    val impact: String = "",
    val impactOther: String = "",
    val description: String = "",
    val followUp: String = "",
    val evidenceItems: List<EvidenceItemEntity> = emptyList(),
    val selectedEvidenceIds: Set<String> = emptySet(),
    val errors: List<IncidentError> = emptyList(),
    /** Plain result of the last add-photo attempt; never silent. */
    val attachMessage: UiMessage? = null,
    val attachMessageIsError: Boolean = true,
    val isAttaching: Boolean = false,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val saved: Boolean = false,
    val saveFailed: Boolean = false
)

/**
 * Guided incident form for one envelope (spec §13). The report is
 * stored on this phone only — nothing is submitted anywhere. Saving
 * replaces any earlier report for the same envelope (the envelope id
 * is the record's primary key, inserted with REPLACE).
 */
class IncidentFormViewModel(
    private val envelopeId: String,
    private val incidentDao: IncidentDao,
    private val evidenceDao: EvidenceDao,
    private val envelopeDao: EnvelopeDao,
    private val authRepository: AuthRepository? = null,
    private val database: BarSentinelDatabase? = null,
    private val timelineWriter: TimelineWriter? = null,
    private val chainHeadAnchor: ChainHeadAnchor? = null,
    /** Application context, for the evidence dir; null only in tests. */
    private val context: Context? = null
) : ViewModel() {

    private val evidenceDir: File?
        get() = context?.let { File(it.filesDir, "evidence") }

    private val _state = MutableStateFlow(IncidentFormUiState())
    val state: StateFlow<IncidentFormUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            envelopeDao.getAllVersions(envelopeId).collect { versions ->
                val uid = authRepository?.currentUser()?.uid
                val latest = versions.firstOrNull()
                    ?.takeIf { uid != null && it.ownerId == uid } ?: return@collect
                _state.update {
                    it.copy(envelopeType = latest.type, envelopeArea = latest.areaLabel)
                }
            }
        }
        viewModelScope.launch {
            val uid = authRepository?.currentUser()?.uid
            evidenceDao.getByEnvelope(envelopeId).collect { items ->
                val owned = items.filter { item -> item.ownerId == uid }
                _state.update {
                    // Prune stale selections (attached item since
                    // removed/reassigned): they have no row to deselect
                    // and would deadlock every save.
                    it.copy(
                        evidenceItems = owned,
                        selectedEvidenceIds = it.selectedEvidenceIds
                            .intersect(owned.map { item -> item.id }.toSet())
                    )
                }
            }
        }
        viewModelScope.launch {
            try {
                val uid = authRepository?.currentUser()?.uid
                val existing = uid?.let { incidentDao.getByEnvelopeOwned(envelopeId, it) }
                // Wait for the vault list so the form never shows before
                // it is ready, and stale attachment ids can be pruned.
                val ownedIds = evidenceDao.getByEnvelope(envelopeId).first()
                    .filter { it.ownerId == uid }.map { it.id }.toSet()
                if (existing != null) {
                    val fields = parseNarrativeFields(existing.narrative)
                    // Custom "Other" values are stored as the free text
                    // itself: rehydrate them into Other + text, or the
                    // chips show nothing selected and a re-save loses it.
                    val storedType = existing.category
                    val knownType = incidentTypes.any {
                        it.first == storedType && it.first != "Other"
                    }
                    val storedImpact = fields[IncidentNarrativeKeys.IMPACT] ?: ""
                    val knownImpact = impactOptions.any {
                        it.first == storedImpact && it.first != "Other"
                    }
                    _state.update {
                        it.copy(
                            type = if (knownType) storedType else "Other",
                            typeOther = if (knownType) "" else storedType,
                            timeText = fields[IncidentNarrativeKeys.TIME] ?: "",
                            location = fields[IncidentNarrativeKeys.LOCATION] ?: "",
                            impact = when {
                                storedImpact.isBlank() -> ""
                                knownImpact -> storedImpact
                                else -> "Other"
                            },
                            impactOther = if (knownImpact) "" else storedImpact,
                            description = fields[IncidentNarrativeKeys.DESCRIPTION] ?: "",
                            followUp = existing.outcome ?: fields[IncidentNarrativeKeys.FOLLOW_UP] ?: "",
                            selectedEvidenceIds = evidenceIdsFromCsv(existing.evidenceIdsCsv)
                                .toSet().intersect(ownedIds)
                        )
                    }
                }
            } finally {
                _state.update { it.copy(isLoading = false) }
            }
        }
    }

    fun update(transform: (IncidentFormUiState) -> IncidentFormUiState) {
        _state.update { transform(it).copy(errors = emptyList()) }
    }

    fun toggleEvidence(id: String) {
        _state.update {
            val selected = it.selectedEvidenceIds.toMutableSet()
            if (!selected.add(id)) selected.remove(id)
            it.copy(selectedEvidenceIds = selected)
        }
    }

    fun showAttachMessage(message: UiMessage, isError: Boolean = true) {
        _state.update { it.copy(attachMessage = message, attachMessageIsError = isError) }
    }

    /**
     * A fresh file for the camera to write into; the id becomes the
     * vault row id. Null (with a plain error shown) when there is no
     * evidence directory to write to.
     */
    fun newPhotoFile(): Pair<String, File>? {
        val dir = evidenceDir
        if (dir == null) {
            showAttachMessage(UiMessage.Res(R.string.vault_save_failed))
            return null
        }
        val id = UUID.randomUUID().toString()
        if (!dir.exists()) dir.mkdirs()
        return id to File(dir, "$id.jpg")
    }

    /** Camera cancelled/denied: the pending plaintext file goes at once. */
    fun onPhotoCaptureAbandoned(file: File) {
        file.delete()
    }

    /**
     * Camera reported success: hash + encrypt the file into the vault
     * (same streaming path as VaultScreen), store the row on THIS
     * envelope, and select it so it is attached to the report.
     */
    fun onPhotoCaptured(id: String, file: File) {
        if (_state.value.isAttaching) return
        _state.update { it.copy(isAttaching = true, attachMessage = null) }
        viewModelScope.launch {
            try {
                val dir = evidenceDir ?: throw IllegalStateException("No evidence dir")
                if (!file.exists() || file.length() == 0L) {
                    file.delete()
                    showAttachMessage(UiMessage.Res(R.string.vault_photo_not_saved))
                    return@launch
                }
                if (file.length() > MAX_PHOTO_BYTES) {
                    file.delete()
                    showAttachMessage(UiMessage.Res(R.string.vault_photo_too_large))
                    return@launch
                }
                // The camera wrote plaintext straight to disk: re-save
                // through EvidenceStore so the stored file is the
                // encrypted envelope; hash is over the plaintext.
                val (storedFile, hash) = withContext(Dispatchers.IO) {
                    EvidenceStore.saveEvidenceFileStreaming(dir, id, file, "jpg")
                }
                insertAttached(id, storedFile.name, hash)
            } catch (_: Exception) {
                // Never strand the camera plaintext or crash on a save.
                file.delete()
                showAttachMessage(UiMessage.Res(R.string.vault_save_failed))
            } finally {
                _state.update { it.copy(isAttaching = false) }
            }
        }
    }

    /**
     * Gallery pick: bounded streaming copy to a temp file (size cap
     * enforced while copying), then the same encrypted vault save,
     * row on this envelope, auto-selected.
     */
    fun onGalleryUri(resolver: ContentResolver, uri: Uri) {
        if (_state.value.isAttaching) return
        val appContext = context
        if (appContext == null) {
            showAttachMessage(UiMessage.Res(R.string.vault_save_failed))
            return
        }
        _state.update { it.copy(isAttaching = true, attachMessage = null) }
        viewModelScope.launch {
            val id = UUID.randomUUID().toString()
            val tempFile = File(appContext.cacheDir, "incident-gallery-$id.tmp")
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
                    showAttachMessage(UiMessage.Res(R.string.vault_photo_too_large))
                    return@launch
                }
                if (!copied) {
                    showAttachMessage(UiMessage.Res(R.string.vault_gallery_read_failed))
                    return@launch
                }
                val dir = evidenceDir ?: throw IllegalStateException("No evidence dir")
                val extension = if (resolver.getType(uri) == "image/png") "png" else "jpg"
                val (file, hash) = withContext(Dispatchers.IO) {
                    EvidenceStore.saveEvidenceFileStreaming(dir, id, tempFile, extension)
                }
                insertAttached(id, file.name, hash)
            } catch (_: Exception) {
                showAttachMessage(UiMessage.Res(R.string.vault_save_failed))
            } finally {
                tempFile.delete()
                _state.update { it.copy(isAttaching = false) }
            }
        }
    }

    /**
     * Stores the vault row bound to this envelope and owner, then
     * selects it. On any failure the stored file is removed and a
     * plain error is shown — an added photo is never silently lost.
     */
    private suspend fun insertAttached(id: String, fileName: String, sha256: String) {
        try {
            val uid = authRepository?.currentUser()?.uid
            val envelope = envelopeDao.getLatestVersion(envelopeId)
            // Unfiled report: no envelope exists by design; the
            // evidence row keys to the unfiled report id + owner.
            if (uid == null ||
                (!UnfiledIncident.isUnfiled(envelopeId) &&
                    (envelope == null || envelope.ownerId != uid))
            ) {
                evidenceDir?.let { File(it, fileName).delete() }
                showAttachMessage(UiMessage.Res(R.string.flows_incident_error_envelope))
                return
            }
            val now = System.currentTimeMillis()
            evidenceDao.insert(
                EvidenceItemEntity(
                    id = id,
                    envelopeId = envelopeId,
                    type = "PHOTO",
                    fileReference = fileName,
                    sha256 = sha256,
                    capturedAtEpochMillis = now,
                    accessLogReference = context?.let {
                        "Captured ${formatAppDateTime(it, now)}"
                    },
                    ownerId = uid
                )
            )
            // Attached means selected: the new row shows ticked in the
            // list below and its id lands in the saved record (and so
            // in the incident detail and PDF). Unticking removes it.
            _state.update {
                it.copy(
                    selectedEvidenceIds = it.selectedEvidenceIds + id,
                    attachMessage = UiMessage.Res(R.string.vault_photo_saved),
                    attachMessageIsError = false
                )
            }
        } catch (_: Exception) {
            evidenceDir?.let { File(it, fileName).delete() }
            showAttachMessage(UiMessage.Res(R.string.vault_save_failed))
        }
    }

    companion object {
        /** Gallery/camera import cap, same as the vault's. */
        const val MAX_PHOTO_BYTES = 25L * 1024 * 1024
    }

    /** The type as stored: "Other" means the free-text value. */
    private fun IncidentFormUiState.effectiveType(): String =
        if (type == "Other") typeOther else type

    /** The impact as stored: "Other" means the free-text value. */
    private fun IncidentFormUiState.effectiveImpact(): String =
        if (impact == "Other") impactOther else impact

    fun save() {
        // Not while a photo is still being attached: it would land
        // selected but after the record was written, so it would
        // silently not be in the report.
        if (_state.value.isSaving || _state.value.saved ||
            _state.value.isAttaching
        ) return
        val current = _state.value
        val form = IncidentForm(
            type = current.effectiveType(),
            timeText = current.timeText,
            location = current.location,
            impact = current.effectiveImpact(),
            description = current.description,
            followUp = current.followUp,
            evidenceIds = current.selectedEvidenceIds.toList()
        )
        val errors = validate(form)
        if (errors.isNotEmpty()) {
            _state.update { it.copy(errors = errors) }
            return
        }
        _state.update { it.copy(isSaving = true, errors = emptyList()) }
        viewModelScope.launch {
            runCatching {
                val uid = authRepository?.currentUser()?.uid
                val envelope = envelopeDao.getLatestVersion(envelopeId)
                val unfiled = UnfiledIncident.isUnfiled(envelopeId)
                if (uid == null ||
                    (!unfiled && (envelope == null || envelope.ownerId != uid))
                ) {
                    _state.update {
                        it.copy(isSaving = false, errors = listOf(IncidentError.ENVELOPE_NOT_FOUND))
                    }
                    return@launch
                }
                // Every attached item must belong to this envelope (and owner).
                val attached = form.evidenceIds.map { id -> evidenceDao.getByIdOwned(id, uid) }
                if (attached.any { it == null || it.envelopeId != envelopeId ||
                        it.ownerId != uid }
                ) {
                    _state.update {
                        it.copy(isSaving = false, errors = listOf(IncidentError.EVIDENCE_NOT_ON_ENVELOPE))
                    }
                    return@launch
                }
                val record = IncidentRecordEntity(
                    envelopeId = envelopeId,
                    category = form.type,
                    narrative = buildNarrative(form),
                    outcome = form.followUp.ifBlank { null },
                    evidenceIdsCsv = evidenceIdsToCsv(form.evidenceIds),
                    ownerId = uid
                )
                val db = database
                val writer = timelineWriter
                if (!unfiled && db != null && writer != null) {
                    // Record + timeline event in one transaction; anchor after commit.
                    val event = db.withTransaction {
                        incidentDao.insert(record)
                        writer.recordEvent(
                            envelopeId = envelopeId,
                            eventType = TimelineChain.REVISED,
                            canonicalPayload = TimelineChain.statusPayload(
                                "INCIDENT_REPORTED",
                                "Incident report saved on this phone"
                            )
                        )
                    }
                    chainHeadAnchor?.put(event.envelopeId, event.sequence, event.eventHash)
                } else {
                    incidentDao.insert(record)
                }
            }.onSuccess {
                _state.update { it.copy(isSaving = false, saved = true) }
            }.onFailure {
                _state.update { it.copy(isSaving = false, saveFailed = true) }
            }
        }
    }
}

class IncidentFormViewModelFactory(
    private val container: AppContainer,
    private val envelopeId: String,
    private val context: Context? = null
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(IncidentFormViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return IncidentFormViewModel(
            envelopeId,
            container.incidentDao,
            container.evidenceDao,
            container.envelopeDao,
            container.authRepository,
            container.database,
            TimelineWriter(container.timelineDao),
            container.chainHeadAnchor,
            context
        ) as T
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IncidentFormScreen(envelopeId: String, onBack: () -> Unit, onSaved: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as BarSentinelApp
    val viewModel: IncidentFormViewModel = viewModel(
        factory = IncidentFormViewModelFactory(
            app.container, envelopeId, context.applicationContext
        )
    )
    val state by viewModel.state.collectAsState()

    // Supporting material can be added right here, not only picked
    // from vault items that already exist for this envelope (the old
    // section dead-ended at "No vault items…" with no way to add).
    // Saveable id + path, so rotating (or the process dying) while
    // the camera app is open does not lose which file the photo
    // lands in; the File and Uri are rebuilt from the path.
    var pendingPhotoId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingPhotoPath by rememberSaveable { mutableStateOf<String?>(null) }
    var galleryInFlight by rememberSaveable { mutableStateOf(false) }

    val takePictureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val pendingId = pendingPhotoId
        val pendingPath = pendingPhotoPath
        pendingPhotoId = null
        pendingPhotoPath = null
        if (success && pendingId != null && pendingPath != null) {
            viewModel.onPhotoCaptured(pendingId, File(pendingPath))
        } else if (success) {
            // Camera says a photo was taken but the pending file is
            // gone: say so plainly instead of silently dropping it.
            viewModel.showAttachMessage(
                UiMessage.Res(R.string.vault_photo_not_saved)
            )
        } else {
            pendingPath?.let { viewModel.onPhotoCaptureAbandoned(File(it)) }
            viewModel.showAttachMessage(
                UiMessage.Res(R.string.vault_photo_not_taken)
            )
        }
    }

    // A launch that never reaches another app must not strand the
    // pending plaintext file or crash: clear it and say so plainly.
    fun failPhotoCapture(messageRes: Int) {
        pendingPhotoPath?.let { viewModel.onPhotoCaptureAbandoned(File(it)) }
        pendingPhotoId = null
        pendingPhotoPath = null
        viewModel.showAttachMessage(UiMessage.Res(messageRes))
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
        } catch (_: IllegalArgumentException) {
            // FileProvider has no path covering the pending file.
            failPhotoCapture(R.string.vault_photo_not_taken)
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
        // Null uri = the user backed out of the picker; that is not
        // a failure, so no error (same as the vault).
        if (uri != null) viewModel.onGalleryUri(context.contentResolver, uri)
    }

    fun startPhotoCapture() {
        // A capture already in flight keeps its pending file: a
        // double tap must not overwrite it and orphan the first.
        if (pendingPhotoPath != null || state.isAttaching) return
        val (id, file) = viewModel.newPhotoFile() ?: return
        pendingPhotoId = id
        pendingPhotoPath = file.absolutePath
        // The manifest declares CAMERA, so Android requires the
        // runtime permission before TakePicture may launch — without
        // it the launch throws SecurityException (the profile-camera
        // crash class fixed 13 Dec).
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            launchTakePicture()
        } else {
            try {
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            } catch (_: ActivityNotFoundException) {
                failPhotoCapture(R.string.vault_photo_not_taken)
            } catch (_: SecurityException) {
                failPhotoCapture(R.string.vault_camera_off)
            }
        }
    }

    fun startGalleryPick() {
        if (galleryInFlight || state.isAttaching) return
        galleryInFlight = true
        try {
            galleryLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        } catch (_: ActivityNotFoundException) {
            galleryInFlight = false
            viewModel.showAttachMessage(
                UiMessage.Res(R.string.vault_gallery_read_failed)
            )
        } catch (_: SecurityException) {
            galleryInFlight = false
            viewModel.showAttachMessage(
                UiMessage.Res(R.string.vault_gallery_read_failed)
            )
        }
    }

    // The confirmation stays visible briefly so the user sees the save
    // land before leaving the screen.
    LaunchedEffect(state.saved) {
        if (state.saved) {
            delay(1200)
            onSaved()
        }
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
                // weight, not fillMaxSize: as a fillMaxSize child of
                // the outer Column this measured a full screen tall
                // under the back button, so the bottom of the form
                // could never scroll into view.
                .weight(1f)
                .widthIn(max = 560.dp)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(
                stringResource(R.string.incident_form_title),
                color = BentoInk,
                fontSize = 30.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(16.dp))
            // Focal slate tile: which envelope, and the replace rule.
            BentoColumnCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = BentoSlate,
                contentColor = BentoOnTile
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BentoIconChip(
                        icon = Icons.Filled.Report,
                        containerColor = BentoSurface,
                        contentColor = BentoSlate
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        if (UnfiledIncident.isUnfiled(envelopeId)) {
                            Text(
                                stringResource(R.string.incidents_unfiled),
                                color = BentoOnTile,
                                fontSize = 16.sp,
                                lineHeight = 21.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                        }
                        if (state.envelopeType.isNotEmpty()) {
                            Text(
                                "${engagementLabel(state.envelopeType)} · ${state.envelopeArea}",
                                color = BentoOnTile,
                                fontSize = 16.sp,
                                lineHeight = 21.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                        }
                        Text(
                            stringResource(R.string.incident_form_replace),
                            color = BentoOnTileMuted,
                            fontSize = 13.sp,
                            lineHeight = 17.sp
                        )
                    }
                }
            }

            if (state.isLoading) {
                LoadingRow(stringResource(R.string.common_loading), modifier = Modifier.padding(vertical = 48.dp))
            } else {

            Spacer(modifier = Modifier.height(12.dp))
            FormSection(
                title = stringResource(R.string.incident_form_type),
                icon = Icons.Filled.Report,
                chipColor = BentoBrickSoft,
                chipContentColor = BentoBrick
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    incidentTypes.forEach { (option, optionRes) ->
                        ChoiceChip(
                            label = stringResource(optionRes),
                            selected = state.type == option,
                            onClick = { viewModel.update { it.copy(type = option) } }
                        )
                    }
                }
                if (state.type == "Other") {
                    Spacer(modifier = Modifier.height(12.dp))
                    IncidentTextField(
                        value = state.typeOther,
                        onValueChange = { value -> viewModel.update { it.copy(typeOther = value) } },
                        placeholder = stringResource(R.string.incident_form_type_other_placeholder),
                        singleLine = true
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            FormSection(
                title = stringResource(R.string.incident_form_when),
                icon = Icons.Filled.Schedule,
                chipColor = BentoMustardSoft,
                chipContentColor = BentoMustardInk
            ) {
                IncidentTextField(
                    value = state.timeText,
                    onValueChange = { value -> viewModel.update { it.copy(timeText = value) } },
                    placeholder = stringResource(R.string.incident_form_when_placeholder),
                    singleLine = true
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            FormSection(
                title = stringResource(R.string.incident_form_where),
                icon = Icons.Filled.Place,
                chipColor = BentoTealSoft,
                chipContentColor = BentoTeal
            ) {
                IncidentTextField(
                    value = state.location,
                    onValueChange = { value -> viewModel.update { it.copy(location = value) } },
                    placeholder = stringResource(R.string.incident_form_where_placeholder),
                    singleLine = true
                )
                Spacer(modifier = Modifier.height(8.dp))
                BentoPill(
                    text = stringResource(R.string.incident_form_area_only),
                    containerColor = BentoMustardSoft,
                    contentColor = BentoMustardInk,
                    showDot = false
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            FormSection(
                title = stringResource(R.string.incident_form_impact),
                icon = Icons.Filled.WarningAmber,
                chipColor = BentoMustardSoft,
                chipContentColor = BentoMustardInk
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    impactOptions.forEach { (option, optionRes) ->
                        ChoiceChip(
                            label = stringResource(optionRes),
                            selected = state.impact == option,
                            onClick = { viewModel.update { it.copy(impact = option) } },
                            selectedColor = BentoMustard,
                            selectedContentColor = BentoMustardInk
                        )
                    }
                }
                if (state.impact == "Other") {
                    Spacer(modifier = Modifier.height(12.dp))
                    IncidentTextField(
                        value = state.impactOther,
                        onValueChange = { value -> viewModel.update { it.copy(impactOther = value) } },
                        placeholder = stringResource(R.string.incident_form_type_other_placeholder),
                        singleLine = true
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            FormSection(
                title = stringResource(R.string.incident_form_what_happened),
                icon = Icons.Filled.Description,
                chipColor = BentoTealSoft,
                chipContentColor = BentoTeal
            ) {
                IncidentTextField(
                    value = state.description,
                    onValueChange = { value -> viewModel.update { it.copy(description = value) } },
                    placeholder = stringResource(R.string.incident_form_what_happened_placeholder),
                    singleLine = false
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            FormSection(
                title = stringResource(R.string.incident_form_supporting),
                icon = Icons.Filled.AttachFile,
                chipColor = BentoSurfaceMuted,
                chipContentColor = BentoInk
            ) {
                if (state.evidenceItems.isEmpty()) {
                    FactRow(icon = Icons.Filled.AttachFile, title = stringResource(R.string.incident_form_no_vault))
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        state.evidenceItems.forEach { item ->
                            val selected = state.selectedEvidenceIds.contains(item.id)
                            BentoColumnCard(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { viewModel.toggleEvidence(item.id) },
                                containerColor = if (selected) BentoTealSoft else BentoSurfaceMuted,
                                contentColor = BentoInk
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(
                                        checked = selected,
                                        onCheckedChange = null,
                                        colors = CheckboxDefaults.colors(
                                            checkedColor = BentoTeal,
                                            uncheckedColor = TextMuted,
                                            checkmarkColor = BentoOnTile
                                        )
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            evidenceTypeLabel(item.type),
                                            color = BentoInk,
                                            fontSize = 15.sp,
                                            lineHeight = 20.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            item.fileReference,
                                            color = TextSecondary,
                                            fontSize = 13.sp,
                                            lineHeight = 17.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            formatLocalTime(item.capturedAtEpochMillis),
                                            color = TextMuted,
                                            fontSize = 12.sp, lineHeight = 16.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                // Add supporting material here: the photo is saved to
                // the vault on this envelope and ticked above, so it
                // is attached when the report is saved. Unticking a
                // row removes it from the report.
                Spacer(modifier = Modifier.height(12.dp))
                BentoButton(
                    text = stringResource(R.string.vault_take_photo),
                    onClick = ::startPhotoCapture,
                    enabled = !state.isAttaching && !state.isSaving &&
                        pendingPhotoPath == null,
                    containerColor = BentoTeal,
                    contentColor = BentoOnTile
                )
                Spacer(modifier = Modifier.height(12.dp))
                BentoButton(
                    text = stringResource(R.string.vault_choose_gallery),
                    onClick = ::startGalleryPick,
                    enabled = !state.isAttaching && !state.isSaving &&
                        !galleryInFlight,
                    containerColor = BentoSurface,
                    contentColor = BentoTeal
                )
                if (state.isAttaching) {
                    Spacer(modifier = Modifier.height(12.dp))
                    LoadingRow(stringResource(R.string.common_saving))
                }
                state.attachMessage?.let { message ->
                    Spacer(modifier = Modifier.height(12.dp))
                    MessageRow(
                        icon = if (state.attachMessageIsError) {
                            Icons.Filled.WarningAmber
                        } else {
                            Icons.Filled.CheckCircle
                        },
                        title = message.resolve(),
                        containerColor = if (state.attachMessageIsError) {
                            BentoBrickSoft
                        } else {
                            BentoTealSoft
                        },
                        contentColor = if (state.attachMessageIsError) {
                            BentoBrick
                        } else {
                            BentoTeal
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            FormSection(
                title = stringResource(R.string.incidents_follow_up),
                icon = Icons.Filled.SupportAgent,
                chipColor = BentoMustardSoft,
                chipContentColor = BentoMustardInk
            ) {
                IncidentTextField(
                    value = state.followUp,
                    onValueChange = { value -> viewModel.update { it.copy(followUp = value) } },
                    placeholder = stringResource(R.string.incident_form_follow_up_placeholder),
                    singleLine = false
                )
            }

            if (state.errors.isNotEmpty() || state.saveFailed) {
                Spacer(modifier = Modifier.height(12.dp))
                var errorText = ""
                if (state.saveFailed) {
                    errorText += stringResource(R.string.flows_incident_save_failed)
                }
                for (error in state.errors) {
                    if (errorText.isNotEmpty()) errorText += "\n"
                    errorText += stringResource(
                        when (error) {
                            IncidentError.TYPE_REQUIRED -> R.string.flows_incident_error_type
                            IncidentError.TIME_REQUIRED -> R.string.flows_incident_error_time
                            IncidentError.DESCRIPTION_REQUIRED -> R.string.flows_incident_error_description
                            IncidentError.ENVELOPE_NOT_FOUND -> R.string.flows_incident_error_envelope
                            IncidentError.EVIDENCE_NOT_ON_ENVELOPE -> R.string.flows_incident_error_evidence
                        }
                    )
                }
                MessageRow(
                    icon = Icons.Filled.WarningAmber,
                    title = errorText,
                    containerColor = BentoBrickSoft,
                    contentColor = BentoBrick
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
            // The one obvious action.
            BentoButton(
                text = stringResource(R.string.incident_form_save),
                onClick = { viewModel.save() },
                enabled = !state.isSaving && !state.saved && !state.isAttaching,
                containerColor = BentoTeal,
                contentColor = BentoOnTile
            )
            if (state.saved) {
                Spacer(modifier = Modifier.height(12.dp))
                MessageRow(icon = Icons.Filled.CheckCircle, title = stringResource(R.string.incident_form_saved), containerColor = BentoTealSoft, contentColor = BentoTeal)
            }
            Spacer(modifier = Modifier.height(12.dp))
            DisclosureRow(
                icon = Icons.Filled.Lock,
                text = stringResource(R.string.incidents_recorded_local),
                containerColor = BentoSlate,
                contentColor = BentoOnTile
            )
            }
        }
    }
}

/** One grouped white form tile: icon chip, section label, then its inputs. */
@Composable
private fun FormSection(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    chipColor: Color,
    chipContentColor: Color,
    content: @Composable () -> Unit
) {
    BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BentoIconChip(
                icon = icon,
                containerColor = chipColor,
                contentColor = chipContentColor
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                title,
                color = BentoInk,
                fontSize = 17.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        content()
    }
}

@Composable
private fun ChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    selectedColor: Color = BentoTeal,
    selectedContentColor: Color = BentoOnTile
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.semantics {
            role = androidx.compose.ui.semantics.Role.RadioButton
            this.selected = selected
        },
        shape = RoundedCornerShape(50),
        color = if (selected) selectedColor else BentoSurfaceMuted,
        contentColor = if (selected) selectedContentColor else BentoInk,
        border = BorderStroke(1.dp, if (selected) selectedColor else BentoBorder)
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .padding(horizontal = 14.dp, vertical = 9.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                label,
                color = if (selected) selectedContentColor else BentoInk,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun IncidentTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    singleLine: Boolean
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder, color = TextFaint, fontSize = 14.sp, lineHeight = 20.sp) },
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 4,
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
        ),
        shape = BarSentinelShapes.medium,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun formatLocalTime(epochMillis: Long): String = formatAppDateTime(epochMillis)
