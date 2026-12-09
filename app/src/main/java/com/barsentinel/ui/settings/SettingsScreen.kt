package com.barsentinel.ui.settings
import com.barsentinel.ui.resolve
import com.barsentinel.ui.formatFileSize
import com.barsentinel.ui.UiMessage
import com.barsentinel.R
import androidx.compose.ui.res.stringResource
import android.app.Activity

import android.content.Context
import android.content.Intent
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import com.barsentinel.data.auth.AuthRepository
import com.barsentinel.data.buddy.BuddyRepository
import com.barsentinel.data.buddy.BuddyResult
import com.barsentinel.data.draft.CompileDraftStore
import com.barsentinel.data.draft.RevisionStore
import com.barsentinel.data.local.BarSentinelDatabase
import com.barsentinel.data.local.ChainHeadAnchor
import com.barsentinel.data.local.ContactDao
import com.barsentinel.data.local.ContactEntity
import com.barsentinel.data.local.EnvelopeDao
import com.barsentinel.data.local.EvidenceDao
import com.barsentinel.data.local.IncidentDao
import com.barsentinel.data.local.TimelineDao
import com.barsentinel.data.local.UserDao
import com.barsentinel.data.settings.SettingsStore
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.settings.ExportBuilder
import com.barsentinel.domain.settings.ExportContact
import com.barsentinel.domain.settings.ExportEnvelope
import com.barsentinel.domain.settings.ExportEvidence
import com.barsentinel.domain.settings.ExportIncident
import com.barsentinel.domain.settings.ExportSettings
import com.barsentinel.domain.settings.ExportTimelineEvent
import com.barsentinel.domain.settings.SettingsValidation
import com.barsentinel.domain.settings.SosConfirmationMode
import com.barsentinel.ui.components.GlassCard
import com.barsentinel.ui.components.GlassColumnCard
import com.barsentinel.ui.components.GoldButton
import com.barsentinel.ui.theme.Danger
import com.barsentinel.ui.theme.DangerText
import com.barsentinel.ui.theme.GlassBorder
import com.barsentinel.ui.theme.GlassSurface
import com.barsentinel.ui.theme.Gold
import com.barsentinel.ui.theme.GoldBorder
import com.barsentinel.ui.theme.Navy700
import com.barsentinel.ui.theme.Navy800
import com.barsentinel.ui.theme.Navy900
import com.barsentinel.ui.theme.Success
import com.barsentinel.ui.theme.TextFaint
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary
import com.barsentinel.ui.theme.BarSentinelShapes
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Settings (spec §11, screen 14): language, check-in default, SOS
 * window, SOS confirmation (hold or tap), own phone, trusted contacts,
 * export, delete my data, sign out.
 * Everything here is real: values persist in [SettingsStore] and Room,
 * the check-in default feeds the compiler, and export/delete touch the
 * real database. The screen takes navigation callbacks — the NavGraph
 * wires onBack and onSignOut.
 */
data class SettingsUiState(
    val language: String = "en",
    val defaultIntervalMinutes: Int = 30,
    val sosWindowSeconds: Int = 5,
    /** SOS confirmation mode: "hold" (default) or "tap". */
    val sosConfirmationMode: String = SosConfirmationMode.HOLD,
    val ownPhone: String = "",
    val contacts: List<ContactEntity> = emptyList(),
    val isLoading: Boolean = true,
    val isBusy: Boolean = false,
    val message: UiMessage? = null,
    val error: UiMessage? = null,
    val exportFile: File? = null,
    val exportSizeBytes: Long = 0L,
    /** The account delete failed; the screen offers deleting local data only. */
    val deleteAccountFailed: Boolean = false,
    /** Local data (and, when it worked, the account) is deleted: time to sign out. */
    val deleteDone: Boolean = false
)

class SettingsViewModel(
    private val settingsStore: SettingsStore,
    private val contactDao: ContactDao,
    private val userDao: UserDao,
    private val envelopeDao: EnvelopeDao,
    private val timelineDao: TimelineDao,
    private val evidenceDao: EvidenceDao,
    private val incidentDao: IncidentDao,
    private val buddyRepository: BuddyRepository,
    private val authRepository: AuthRepository,
    private val database: BarSentinelDatabase,
    private val cacheDir: File,
    private val chainHeadAnchor: ChainHeadAnchor? = null,
    private val appContext: Context? = null
) : ViewModel() {

    private val _state = MutableStateFlow(
        SettingsUiState(
            language = settingsStore.language,
            defaultIntervalMinutes = settingsStore.defaultIntervalMinutes,
            sosWindowSeconds = settingsStore.sosWindowSeconds,
            sosConfirmationMode = settingsStore.sosConfirmationMode,
            ownPhone = settingsStore.ownPhone
        )
    )
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            contactDao.getAll().collect { contacts ->
                _state.update { it.copy(contacts = contacts, isLoading = false) }
            }
        }
    }

    fun clearFeedback() {
        _state.update { it.copy(message = null, error = null) }
    }

    fun setLanguage(code: String) {
        val chosen = if (code == "bn") "bn" else "en"
        settingsStore.language = chosen
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(chosen))
        _state.update {
            it.copy(
                language = chosen,
                message = if (chosen == "bn") {
                    UiMessage.Res(R.string.settings_lang_bn)
                } else {
                    UiMessage.Res(R.string.settings_lang_en)
                },
                error = null
            )
        }
    }

    fun setDefaultInterval(minutes: Int) {
        settingsStore.defaultIntervalMinutes = minutes
        _state.update {
            it.copy(
                defaultIntervalMinutes = settingsStore.defaultIntervalMinutes,
                message = UiMessage.Res(
                    R.string.settings_interval_saved,
                    listOf(settingsStore.defaultIntervalMinutes)
                ),
                error = null
            )
        }
    }

    fun setSosWindow(seconds: Int) {
        settingsStore.sosWindowSeconds = seconds
        _state.update {
            it.copy(
                sosWindowSeconds = settingsStore.sosWindowSeconds,
                message = UiMessage.Res(
                    R.string.settings_sos_saved,
                    listOf(settingsStore.sosWindowSeconds)
                ),
                error = null
            )
        }
    }

    /** SOS confirmation: hold 3 seconds (recommended) or a single tap. Either way SOS still asks you to confirm it is you and still gives you time to cancel. */
    fun setSosConfirmationMode(mode: String) {
        settingsStore.sosConfirmationMode = mode
        _state.update {
            it.copy(
                sosConfirmationMode = settingsStore.sosConfirmationMode,
                message = UiMessage.Res(R.string.settings_sos_confirmation_saved),
                error = null
            )
        }
    }

    /** Saves the own phone number in Settings, the profile row, and the buddy lookup. */
    fun saveOwnPhone(raw: String) {
        val validationError = SettingsValidation.validateOwnPhone(raw)
        if (validationError != null) {
            _state.update { it.copy(error = UiMessage.Text(validationError), message = null) }
            return
        }
        val normalized = if (raw.isBlank()) "" else SettingsValidation.normalizedPhone(raw)
        _state.update { it.copy(isBusy = true, message = null, error = null) }
        viewModelScope.launch {
            runCatching {
                settingsStore.ownPhone = normalized
                val user = authRepository.currentUser()
                val uid = user?.uid
                if (uid != null) {
                    val profile = userDao.getById(uid)
                    if (profile != null) {
                        userDao.insert(profile.copy(phone = normalized))
                    }
                    if (normalized.isNotEmpty()) {
                        val result = buddyRepository.saveOwnPhone(uid, normalized)
                        val failed = result as? BuddyResult.Failed
                        if (failed != null) {
                            throw IllegalStateException(failed.message)
                        }
                    }
                }
                normalized
            }.onSuccess { saved ->
                _state.update {
                    it.copy(
                        isBusy = false,
                        ownPhone = saved,
                        message = if (saved.isEmpty()) {
                            UiMessage.Res(R.string.settings_phone_cleared)
                        } else {
                            UiMessage.Res(R.string.settings_phone_saved)
                        },
                        error = null
                    )
                }
            }.onFailure { failure ->
                // The number is saved on this phone even when the buddy
                // lookup could not be updated — say so, and what to do.
                _state.update {
                    it.copy(
                        isBusy = false,
                        ownPhone = normalized,
                        message = null,
                        error = UiMessage.Res(
                            R.string.settings_phone_lookup_failed,
                            listOf(failure.message.toString())
                        )
                    )
                }
            }
        }
    }

    /** Adds a trusted contact. Name and phone are both required. */
    fun addContact(name: String, phoneRaw: String, relationshipLabel: String) {
        val validationError = SettingsValidation.validateContact(name, phoneRaw)
        if (validationError != null) {
            _state.update { it.copy(error = UiMessage.Text(validationError), message = null) }
            return
        }
        _state.update { it.copy(isBusy = true, message = null, error = null) }
        viewModelScope.launch {
            runCatching {
                contactDao.insert(
                    ContactEntity(
                        id = UUID.randomUUID().toString(),
                        name = name.trim(),
                        phone = SettingsValidation.normalizedPhone(phoneRaw),
                        relationshipLabel = relationshipLabel.trim()
                    )
                )
            }.onSuccess {
                _state.update {
                    it.copy(isBusy = false, message = UiMessage.Res(R.string.settings_contact_added), error = null)
                }
            }.onFailure {
                _state.update {
                    it.copy(
                        isBusy = false,
                        message = null,
                        error = UiMessage.Res(R.string.settings_contact_add_failed)
                    )
                }
            }
        }
    }

    /**
     * Edits a trusted contact. There is no ContactDao update, so edit is
     * delete + insert with the same id — the buddy picker and SOS
     * recipients read contacts by id, so the contact keeps its identity.
     */
    fun updateContact(id: String, name: String, phoneRaw: String, relationshipLabel: String) {
        val validationError = SettingsValidation.validateContact(name, phoneRaw)
        if (validationError != null) {
            _state.update { it.copy(error = UiMessage.Text(validationError), message = null) }
            return
        }
        _state.update { it.copy(isBusy = true, message = null, error = null) }
        viewModelScope.launch {
            runCatching {
                contactDao.delete(id)
                contactDao.insert(
                    ContactEntity(
                        id = id,
                        name = name.trim(),
                        phone = SettingsValidation.normalizedPhone(phoneRaw),
                        relationshipLabel = relationshipLabel.trim()
                    )
                )
            }.onSuccess {
                _state.update {
                    it.copy(isBusy = false, message = UiMessage.Res(R.string.settings_contact_updated), error = null)
                }
            }.onFailure {
                _state.update {
                    it.copy(
                        isBusy = false,
                        message = null,
                        error = UiMessage.Res(R.string.settings_contact_update_failed)
                    )
                }
            }
        }
    }

    fun deleteContact(id: String) {
        _state.update { it.copy(isBusy = true, message = null, error = null) }
        viewModelScope.launch {
            runCatching { contactDao.delete(id) }
                .onSuccess {
                    _state.update {
                        it.copy(isBusy = false, message = UiMessage.Res(R.string.settings_contact_removed), error = null)
                    }
                }
                .onFailure {
                    _state.update {
                        it.copy(
                            isBusy = false,
                            message = null,
                            error = UiMessage.Res(R.string.settings_contact_remove_failed)
                        )
                    }
                }
        }
    }

    /**
     * Builds the real export JSON from Room and writes it to
     * cacheDir/barsentinel-export.json. Evidence is metadata only
     * (file reference + hash); no file bytes, no passwords, no
     * credentials ever leave the phone through this file.
     */
    fun exportData() {
        _state.update { it.copy(isBusy = true, message = null, error = null) }
        viewModelScope.launch {
            runCatching {
                val envelopes = envelopeDao.getLatestVersions().first()
                val timelineEvents = envelopes.flatMap { envelope ->
                    timelineDao.getAllList(envelope.id).map { event ->
                        ExportTimelineEvent(
                            envelopeId = event.envelopeId,
                            sequence = event.sequence,
                            type = event.type,
                            timestampEpochMillis = event.timestampEpochMillis,
                            canonicalPayload = event.canonicalPayload,
                            previousHash = event.previousHash,
                            eventHash = event.eventHash
                        )
                    }
                }
                val evidence = evidenceDao.getAll().first().map { item ->
                    ExportEvidence(
                        id = item.id,
                        envelopeId = item.envelopeId,
                        type = item.type,
                        fileReference = item.fileReference,
                        sha256 = item.sha256,
                        capturedAtEpochMillis = item.capturedAtEpochMillis,
                        accessLogReference = item.accessLogReference
                    )
                }
                val incidents = incidentDao.getAll().first().map { record ->
                    ExportIncident(
                        envelopeId = record.envelopeId,
                        category = record.category,
                        narrative = record.narrative,
                        outcome = record.outcome,
                        evidenceIdsCsv = record.evidenceIdsCsv
                    )
                }
                val contacts = _state.value.contacts.map { contact ->
                    ExportContact(
                        id = contact.id,
                        name = contact.name,
                        phone = contact.phone,
                        relationshipLabel = contact.relationshipLabel
                    )
                }
                val json = ExportBuilder.build(
                    exportedAtEpochMillis = System.currentTimeMillis(),
                    settings = ExportSettings(
                        language = settingsStore.language,
                        defaultIntervalMinutes = settingsStore.defaultIntervalMinutes,
                        sosWindowSeconds = settingsStore.sosWindowSeconds,
                        ownPhone = settingsStore.ownPhone
                    ),
                    contacts = contacts,
                    envelopes = envelopes.map { envelope ->
                        ExportEnvelope(
                            id = envelope.id,
                            version = envelope.version,
                            status = envelope.status,
                            type = envelope.type,
                            venueCategory = envelope.venueCategory,
                            areaLabel = envelope.areaLabel,
                            startEpochMillis = envelope.startEpochMillis,
                            expectedEndEpochMillis = envelope.expectedEndEpochMillis,
                            intervalMinutes = envelope.intervalMinutes,
                            graceMinutes = envelope.graceMinutes,
                            tier = envelope.tier,
                            rulesetVersion = envelope.rulesetVersion,
                            createdAtEpochMillis = envelope.createdAtEpochMillis
                        )
                    },
                    timelineEvents = timelineEvents,
                    evidence = evidence,
                    incidents = incidents
                )
                val file = File(cacheDir, "barsentinel-export.json")
                file.writeText(json)
                file to file.length()
            }.onSuccess { (file, size) ->
                _state.update {
                    it.copy(
                        isBusy = false,
                        exportFile = file,
                        exportSizeBytes = size,
                        message = UiMessage.WithFileSize(R.string.settings_export_ready, size),
                        error = null
                    )
                }
            }.onFailure {
                _state.update {
                    it.copy(
                        isBusy = false,
                        message = null,
                        error = UiMessage.Res(R.string.settings_export_failed)
                    )
                }
            }
        }
    }

    /**
     * Deletes everything. The account is deleted first: if that fails,
     * the local data is left untouched and the screen offers deleting
     * the local data on its own instead. On success the local data is
     * cleared and the screen signs out.
     */
    fun confirmDelete() {
        _state.update {
            it.copy(isBusy = true, message = null, error = null, deleteAccountFailed = false)
        }
        viewModelScope.launch {
            val accountDeleted = runCatching { authRepository.deleteCurrentUser() }
                .getOrDefault(false)
            if (!accountDeleted) {
                _state.update {
                    it.copy(
                        isBusy = false,
                        deleteAccountFailed = true,
                        error = UiMessage.Res(R.string.settings_delete_failed)
                    )
                }
                return@launch
            }
            clearLocalData()
        }
    }

    /** Deletes only the data on this phone, after the account delete failed. */
    fun deleteLocalDataOnly() {
        _state.update { it.copy(isBusy = true, message = null, error = null) }
        viewModelScope.launch { clearLocalData() }
    }

    private suspend fun clearLocalData() {
        runCatching {
            database.clearAllTables()
            settingsStore.clearAll()
            // The anchor and the wizard drafts live outside Room, in their
            // own SharedPreferences files — a wipe that skips them would
            // leave heads pointing at deleted timelines and stale drafts.
            chainHeadAnchor?.clearAll()
            appContext?.let { context ->
                context.getSharedPreferences(
                    CompileDraftStore.PREFS_NAME, Context.MODE_PRIVATE
                ).edit().clear().apply()
                context.getSharedPreferences(
                    RevisionStore.PREFS_NAME, Context.MODE_PRIVATE
                ).edit().clear().apply()
            }
        }.onSuccess {
            _state.update {
                it.copy(isBusy = false, deleteDone = true, deleteAccountFailed = false)
            }
        }.onFailure {
            _state.update {
                it.copy(
                    isBusy = false,
                    message = null,
                    error = UiMessage.Res(R.string.settings_delete_local_failed)
                )
            }
        }
    }
}

class SettingsViewModelFactory(
    private val container: AppContainer,
    private val cacheDir: File,
    private val appContext: Context
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(SettingsViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return SettingsViewModel(
            container.settingsStore,
            container.contactDao,
            container.userDao,
            container.envelopeDao,
            container.timelineDao,
            container.evidenceDao,
            container.incidentDao,
            container.buddyRepository,
            container.authRepository,
            container.database,
            cacheDir,
            container.chainHeadAnchor,
            appContext
        ) as T
    }
}

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as BarSentinelApp
    val viewModel: SettingsViewModel = viewModel(
        factory = SettingsViewModelFactory(app.container, context.cacheDir, context.applicationContext)
    )
    val state by viewModel.state.collectAsState()
    val language = state.language
    val defaultInterval = state.defaultIntervalMinutes
    val sosWindow = state.sosWindowSeconds
    val sosConfirmationMode = state.sosConfirmationMode
    val savedOwnPhone = state.ownPhone
    val contacts = state.contacts
    val isBusy = state.isBusy
    val isLoading = state.isLoading
    val message = state.message
    val error = state.error
    val exportFile = state.exportFile
    val exportSizeBytes = state.exportSizeBytes
    val deleteAccountFailed = state.deleteAccountFailed
    val deleteDone = state.deleteDone

    var phoneText by remember(savedOwnPhone) { mutableStateOf(savedOwnPhone) }
    var contactName by remember { mutableStateOf("") }
    var contactPhone by remember { mutableStateOf("") }
    var contactLabel by remember { mutableStateOf("") }
    var editingContact by remember { mutableStateOf<ContactEntity?>(null) }
    var contactPendingDelete by remember { mutableStateOf<ContactEntity?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val editing = editingContact
    LaunchedEffect(editing) {
        val contact = editing
        if (contact != null) {
            contactName = contact.name
            contactPhone = contact.phone
            contactLabel = contact.relationshipLabel
        }
    }
    LaunchedEffect(deleteDone) {
        if (deleteDone) onSignOut()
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
                    stringResource(R.string.settings_title),
                    color = TextPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    stringResource(R.string.settings_subtitle),
                    color = TextMuted,
                    fontSize = 14.sp
                )
                Spacer(modifier = Modifier.height(16.dp))

                if (message != null) {
                    GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
                        Text(message.resolve(), color = Success, fontSize = 14.sp)
                        Spacer(modifier = Modifier.height(6.dp))
                        TextButton(onClick = { viewModel.clearFeedback() }) {
                            Text(stringResource(R.string.common_dismiss), color = TextSecondary, fontSize = 13.sp)
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }
                if (error != null) {
                    GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
                        Text(error.resolve(), color = DangerText, fontSize = 14.sp)
                        Spacer(modifier = Modifier.height(6.dp))
                        TextButton(onClick = { viewModel.clearFeedback() }) {
                            Text(stringResource(R.string.common_dismiss), color = TextSecondary, fontSize = 13.sp)
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

                // Language
                GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
                    SectionTitle(stringResource(R.string.settings_language))
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.settings_language_hint),
                        color = TextMuted,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    ChoiceChips(
                        options = listOf(
                            "en" to stringResource(R.string.settings_language_en),
                            "bn" to stringResource(R.string.settings_language_bn)
                        ),
                        selected = language,
                        enabled = !isBusy,
                        onSelect = { code ->
                            viewModel.setLanguage(code)
                            // The delegate recreates AppCompat activities, but
                            // MainActivity is a plain ComponentActivity, so
                            // recreate explicitly to re-read resources.
                            (context as? Activity)?.recreate()
                        }
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))

                // Check-in default
                GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
                    SectionTitle(stringResource(R.string.settings_interval))
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.settings_interval_hint),
                        color = TextMuted,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    ChoiceChips(
                        options = listOf(15, 30, 45, 60).map { minutes ->
                            minutes.toString() to stringResource(R.string.common_minutes, minutes)
                        },
                        selected = defaultInterval.toString(),
                        enabled = !isBusy,
                        onSelect = { value ->
                            val minutes = value.toIntOrNull()
                            if (minutes != null) viewModel.setDefaultInterval(minutes)
                        }
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))

                // SOS window
                GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
                    SectionTitle(stringResource(R.string.settings_sos_window))
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.settings_sos_window_hint),
                        color = TextMuted,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    ChoiceChips(
                        options = listOf(3, 5, 10).map { seconds ->
                            seconds.toString() to stringResource(R.string.common_seconds, seconds)
                        },
                        selected = sosWindow.toString(),
                        enabled = !isBusy,
                        onSelect = { value ->
                            val seconds = value.toIntOrNull()
                            if (seconds != null) viewModel.setSosWindow(seconds)
                        }
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))

                // SOS confirmation: hold 3 seconds (recommended) or one tap.
                GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
                    SectionTitle(stringResource(R.string.settings_sos_confirmation))
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.settings_sos_confirmation_hint),
                        color = TextMuted,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    ChoiceChips(
                        options = listOf(
                            SosConfirmationMode.HOLD to stringResource(R.string.settings_sos_confirmation_hold),
                            SosConfirmationMode.TAP to stringResource(R.string.settings_sos_confirmation_tap)
                        ),
                        selected = sosConfirmationMode,
                        enabled = !isBusy,
                        onSelect = { mode -> viewModel.setSosConfirmationMode(mode) }
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))

                // My phone number
                GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
                    SectionTitle(stringResource(R.string.settings_phone))
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.settings_phone_hint),
                        color = TextMuted,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    SettingsTextField(
                        value = phoneText,
                        onValueChange = { newValue -> phoneText = newValue },
                        label = stringResource(R.string.settings_phone_label),
                        placeholder = stringResource(R.string.settings_phone_placeholder)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    GoldButton(
                        text = if (isBusy) stringResource(R.string.common_saving) else stringResource(R.string.settings_save_phone),
                        onClick = { viewModel.saveOwnPhone(phoneText) },
                        enabled = !isBusy
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))

                // Trusted contacts
                GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
                    SectionTitle(stringResource(R.string.settings_contacts))
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.settings_contacts_hint),
                        color = TextMuted,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    if (isLoading) {
                        CircularProgressIndicator(color = Gold, modifier = Modifier.size(24.dp))
                    } else if (contacts.isEmpty()) {
                        Text(
                            stringResource(R.string.settings_no_contacts),
                            color = TextMuted,
                            fontSize = 13.sp
                        )
                    } else {
                        contacts.forEach { contact ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        contact.name,
                                        color = TextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(contact.phone, color = TextSecondary, fontSize = 13.sp)
                                    if (contact.relationshipLabel.isNotBlank()) {
                                        Text(
                                            contact.relationshipLabel,
                                            color = TextMuted,
                                            fontSize = 12.5.sp
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { editingContact = contact },
                                    enabled = !isBusy
                                ) {
                                    Icon(
                                        Icons.Filled.Edit,
                                        contentDescription = stringResource(R.string.settings_edit_contact, contact.name),
                                        tint = TextSecondary
                                    )
                                }
                                IconButton(
                                    onClick = { contactPendingDelete = contact },
                                    enabled = !isBusy
                                ) {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = stringResource(R.string.settings_remove_contact, contact.name),
                                        tint = DangerText
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    SettingsTextField(
                        value = contactName,
                        onValueChange = { newValue -> contactName = newValue },
                        label = stringResource(R.string.settings_name_label),
                        placeholder = stringResource(R.string.settings_name_placeholder)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SettingsTextField(
                        value = contactPhone,
                        onValueChange = { newValue -> contactPhone = newValue },
                        label = stringResource(R.string.settings_phone_label),
                        placeholder = stringResource(R.string.settings_phone_placeholder)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SettingsTextField(
                        value = contactLabel,
                        onValueChange = { newValue -> contactLabel = newValue },
                        label = stringResource(R.string.settings_who_label),
                        placeholder = stringResource(R.string.settings_who_placeholder)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    val editingId = editing?.id
                    GoldButton(
                        text = if (editingId != null) {
                            if (isBusy) stringResource(R.string.common_saving) else stringResource(R.string.settings_save_changes)
                        } else {
                            if (isBusy) stringResource(R.string.settings_adding) else stringResource(R.string.settings_add_contact)
                        },
                        onClick = {
                            val contactId = editingId
                            val formError = SettingsValidation.validateContact(
                                contactName,
                                contactPhone
                            )
                            if (contactId != null) {
                                viewModel.updateContact(
                                    contactId,
                                    contactName,
                                    contactPhone,
                                    contactLabel
                                )
                            } else {
                                viewModel.addContact(contactName, contactPhone, contactLabel)
                            }
                            // Keep a failed form filled in so the advocate
                            // can fix it; clear it only once it saved.
                            if (formError == null) {
                                editingContact = null
                                contactName = ""
                                contactPhone = ""
                                contactLabel = ""
                            }
                        },
                        enabled = !isBusy
                    )
                    if (editingId != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        TextButton(
                            onClick = {
                                editingContact = null
                                contactName = ""
                                contactPhone = ""
                                contactLabel = ""
                            }
                        ) {
                            Text(stringResource(R.string.settings_cancel_edit), color = TextSecondary, fontSize = 13.sp)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))

                // Export my data
                GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
                    SectionTitle(stringResource(R.string.settings_export))
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.settings_export_hint),
                        color = TextMuted,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    GoldButton(
                        text = if (isBusy) stringResource(R.string.settings_preparing) else stringResource(R.string.settings_prepare_export),
                        onClick = { viewModel.exportData() },
                        enabled = !isBusy
                    )
                    val readyFile = exportFile
                    if (readyFile != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            stringResource(
                                R.string.settings_export_ready_line,
                                readyFile.name,
                                formatFileSize(exportSizeBytes)
                            ),
                            color = Success,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        GoldButton(
                            text = stringResource(R.string.settings_share_export),
                            onClick = {
                                val uri = FileProvider.getUriForFile(
                                    context,
                                    "com.barsentinel.fileprovider",
                                    readyFile
                                )
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/json"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(
                                    Intent.createChooser(shareIntent, context.getString(R.string.settings_share_export))
                                )
                            },
                            enabled = !isBusy
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))

                // Delete my data
                GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
                    SectionTitle(stringResource(R.string.settings_delete))
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.settings_delete_hint),
                        color = TextMuted,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(50),
                        color = Color.Transparent,
                        border = androidx.compose.foundation.BorderStroke(1.dp, Danger),
                        onClick = { if (!isBusy) showDeleteConfirm = true }
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 15.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                stringResource(R.string.settings_delete),
                                color = DangerText,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                    if (deleteAccountFailed) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            stringResource(R.string.settings_account_still_there),
                            color = TextMuted,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        GoldButton(
                            text = if (isBusy) stringResource(R.string.settings_deleting) else stringResource(R.string.settings_delete_local_only),
                            onClick = { viewModel.deleteLocalDataOnly() },
                            enabled = !isBusy
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))

                // Sign out
                GlassCard(modifier = Modifier.fillMaxWidth(), onClick = onSignOut) {
                    Text(
                        stringResource(R.string.settings_sign_out),
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                if (isBusy) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(color = Gold, modifier = Modifier.size(24.dp))
                    }
                }
            }
        }
    }

    val pendingDelete = contactPendingDelete
    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { contactPendingDelete = null },
            title = { Text(stringResource(R.string.settings_remove_title, pendingDelete.name), color = TextPrimary) },
            text = {
                Text(
                    stringResource(R.string.settings_remove_body),
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteContact(pendingDelete.id)
                        contactPendingDelete = null
                    }
                ) { Text(stringResource(R.string.settings_remove), color = DangerText) }
            },
            dismissButton = {
                TextButton(onClick = { contactPendingDelete = null }) {
                    Text(stringResource(R.string.settings_keep), color = TextSecondary)
                }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.settings_delete_title), color = TextPrimary) },
            text = {
                Text(
                    stringResource(R.string.settings_delete_hint),
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        viewModel.confirmDelete()
                    }
                ) { Text(stringResource(R.string.settings_delete_everything), color = DangerText) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(R.string.settings_keep_data), color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        title,
        color = TextPrimary,
        fontSize = 16.sp,
        fontWeight = FontWeight.Bold
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoiceChips(
    options: List<Pair<String, String>>,
    selected: String,
    enabled: Boolean,
    onSelect: (String) -> Unit
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { option ->
            val value = option.first
            val label = option.second
            val isSelected = value == selected
            Surface(
                shape = RoundedCornerShape(50),
                color = if (isSelected) Gold else GlassSurface,
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    if (isSelected) GoldBorder else GlassBorder
                ),
                onClick = { if (enabled) onSelect(value) }
            ) {
                Text(
                    label,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    color = if (isSelected) Navy900 else TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                )
            }
        }
    }
}

@Composable
private fun SettingsTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, color = TextMuted, fontSize = 14.sp) },
        placeholder = { Text(placeholder, color = TextFaint, fontSize = 14.sp) },
        singleLine = true,
        colors = TextFieldDefaults.colors(
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary,
            focusedContainerColor = GlassSurface,
            unfocusedContainerColor = GlassSurface,
            focusedIndicatorColor = Gold,
            unfocusedIndicatorColor = GlassBorder,
            cursorColor = Gold
        ),
        shape = BarSentinelShapes.medium,
        modifier = Modifier.fillMaxWidth()
    )
}
