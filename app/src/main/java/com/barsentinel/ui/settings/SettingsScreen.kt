package com.barsentinel.ui.settings
import com.barsentinel.ui.resolve
import com.barsentinel.ui.formatFileSize
import com.barsentinel.ui.UiMessage
import com.barsentinel.ui.toUiMessage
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.barsentinel.data.buddy.AccountCleanup
import com.barsentinel.data.buddy.BuddyRepository
import com.barsentinel.data.buddy.BuddyResult
import com.barsentinel.data.draft.CompileDraftStore
import com.barsentinel.data.draft.RevisionStore
import com.barsentinel.data.local.BarSentinelDatabase
import com.barsentinel.data.local.ChainHeadAnchor
import com.barsentinel.data.local.AcceptanceDao
import com.barsentinel.data.local.CheckInDao
import com.barsentinel.data.local.CompilerDao
import com.barsentinel.data.local.ContactDao
import com.barsentinel.data.local.ContactEntity
import com.barsentinel.data.local.EnvelopeDao
import com.barsentinel.data.local.EvidenceDao
import com.barsentinel.data.local.IncidentDao
import com.barsentinel.data.local.TimelineDao
import com.barsentinel.data.local.VenueDao
import com.barsentinel.data.local.UserDao
import com.barsentinel.data.settings.SettingsStore
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.buddy.PhoneNormalization
import com.barsentinel.domain.settings.ExportAcceptance
import com.barsentinel.domain.settings.ExportBuilder
import com.barsentinel.domain.settings.ExportCheckIn
import com.barsentinel.domain.settings.ExportCompilerInput
import com.barsentinel.domain.settings.ExportPrecaution
import com.barsentinel.domain.settings.ExportProfile
import com.barsentinel.domain.settings.ExportVenueNote
import com.barsentinel.domain.settings.ExportContact
import com.barsentinel.domain.settings.ExportEnvelope
import com.barsentinel.domain.settings.ExportEvidence
import com.barsentinel.domain.settings.ExportIncident
import com.barsentinel.domain.settings.ExportSettings
import com.barsentinel.domain.settings.ExportTimelineEvent
import com.barsentinel.domain.settings.SettingsValidation
import com.barsentinel.domain.settings.SosConfirmationMode
import com.barsentinel.ui.components.BentoCard
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.BentoIconChip
import com.barsentinel.ui.theme.Danger
import com.barsentinel.ui.theme.DangerText
import com.barsentinel.ui.theme.BentoBorder
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustard
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoSlate
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoSurfaceMuted
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealDeep
import com.barsentinel.ui.theme.BentoTealSoft
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoOnTileMuted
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    private val appContext: Context? = null,
    private val venueDao: VenueDao? = null,
    private val compilerDao: CompilerDao? = null,
    private val checkInDao: CheckInDao? = null,
    private val acceptanceDao: AcceptanceDao? = null
) : ViewModel() {

    private val currentUid: String? get() = authRepository.currentUser()?.uid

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
            // Owner-scoped: a second account never sees the first's contacts.
            val uid = currentUid
            if (uid == null) {
                _state.update { it.copy(contacts = emptyList(), isLoading = false) }
            } else {
                contactDao.getAllForOwner(uid).collect { contacts ->
                    _state.update { it.copy(contacts = contacts, isLoading = false) }
                }
            }
        }
        viewModelScope.launch {
            // Own phone single source of truth: SettingsStore mirrors
            // the profile row; if they drift (profile edited first),
            // adopt the profile value here.
            val uid = currentUid ?: return@launch
            val profilePhone = runCatching { userDao.getById(uid)?.phone }.getOrNull()
            if (!profilePhone.isNullOrBlank() && profilePhone != settingsStore.ownPhone) {
                settingsStore.ownPhone = profilePhone
                _state.update { it.copy(ownPhone = profilePhone) }
            }
        }
    }

    /** Letters (or stray symbols) in a phone field, checked before save. */
    private fun phoneHasLetters(raw: String): Boolean =
        raw.trim().any { it.isLetter() }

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
        if (phoneHasLetters(raw)) {
            _state.update { it.copy(error = UiMessage.Res(R.string.flows_phone_letters), message = null) }
            return
        }
        val validationError = SettingsValidation.validateOwnPhone(raw)
        if (validationError != null) {
            _state.update { it.copy(error = validationError.toUiMessage(), message = null) }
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
                    val result = if (normalized.isNotEmpty()) {
                        buddyRepository.saveOwnPhone(uid, normalized)
                    } else {
                        // Blank means removed: clear the buddy lookup too,
                        // or requests keep arriving at a removed number.
                        buddyRepository.clearOwnPhone(uid)
                    }
                    val failed = result as? BuddyResult.Failed
                    if (failed != null) {
                        throw IllegalStateException(failed.message)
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
        if (phoneHasLetters(phoneRaw)) {
            _state.update { it.copy(error = UiMessage.Res(R.string.flows_phone_letters), message = null) }
            return
        }
        val validationError = SettingsValidation.validateContact(name, phoneRaw)
        if (validationError != null) {
            _state.update { it.copy(error = validationError.toUiMessage(), message = null) }
            return
        }
        _state.update { it.copy(isBusy = true, message = null, error = null) }
        viewModelScope.launch {
            runCatching {
                val uid = currentUid ?: throw IllegalStateException("Nobody is signed in")
                val normalized = SettingsValidation.normalizedPhone(phoneRaw)
                val duplicate = contactDao.getAllForOwnerList(uid).any {
                    PhoneNormalization.normalize(it.phone) == normalized
                }
                check(!duplicate) { "duplicate" }
                contactDao.insert(
                    ContactEntity(
                        id = UUID.randomUUID().toString(),
                        name = name.trim(),
                        phone = normalized,
                        relationshipLabel = relationshipLabel.trim(),
                        ownerId = uid
                    )
                )
            }.onSuccess {
                _state.update {
                    it.copy(isBusy = false, message = UiMessage.Res(R.string.settings_contact_added), error = null)
                }
            }.onFailure { failure ->
                _state.update {
                    it.copy(
                        isBusy = false,
                        message = null,
                        error = if (failure.message == "duplicate") {
                            UiMessage.Res(R.string.flows_contact_duplicate_phone)
                        } else {
                            UiMessage.Res(R.string.settings_contact_add_failed)
                        }
                    )
                }
            }
        }
    }

    /**
     * Edits a trusted contact with one atomic UPDATE, keeping its id —
     * the buddy picker and SOS recipients read contacts by id.
     */
    fun updateContact(id: String, name: String, phoneRaw: String, relationshipLabel: String) {
        if (phoneHasLetters(phoneRaw)) {
            _state.update { it.copy(error = UiMessage.Res(R.string.flows_phone_letters), message = null) }
            return
        }
        val validationError = SettingsValidation.validateContact(name, phoneRaw)
        if (validationError != null) {
            _state.update { it.copy(error = validationError.toUiMessage(), message = null) }
            return
        }
        _state.update { it.copy(isBusy = true, message = null, error = null) }
        viewModelScope.launch {
            runCatching {
                val uid = currentUid ?: throw IllegalStateException("Nobody is signed in")
                val normalized = SettingsValidation.normalizedPhone(phoneRaw)
                val duplicate = contactDao.getAllForOwnerList(uid).any {
                    it.id != id && PhoneNormalization.normalize(it.phone) == normalized
                }
                check(!duplicate) { "duplicate" }
                val rows = contactDao.updateOwned(
                    id, uid, name.trim(), normalized, relationshipLabel.trim()
                )
                check(rows == 1) { "contact not found" }
            }.onSuccess {
                _state.update {
                    it.copy(isBusy = false, message = UiMessage.Res(R.string.settings_contact_updated), error = null)
                }
            }.onFailure { failure ->
                _state.update {
                    it.copy(
                        isBusy = false,
                        message = null,
                        error = if (failure.message == "duplicate") {
                            UiMessage.Res(R.string.flows_contact_duplicate_phone)
                        } else {
                            UiMessage.Res(R.string.settings_contact_update_failed)
                        }
                    )
                }
            }
        }
    }

    fun deleteContact(id: String) {
        _state.update { it.copy(isBusy = true, message = null, error = null) }
        viewModelScope.launch {
            runCatching {
                val uid = currentUid
                if (uid != null) contactDao.deleteOwned(id, uid) else contactDao.delete(id)
            }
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
     * cacheDir/exports/barsentinel-export.json, off the main thread. Every
     * envelope version, venue notes, compiler inputs/precautions
     * (dismissals included), profile, check-ins and acceptances are
     * included; contacts are a fresh owner-scoped DAO read, never the
     * possibly-stale UI state. Evidence is metadata only.
     */
    fun exportData() {
        _state.update { it.copy(isBusy = true, message = null, error = null) }
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val uid = currentUid ?: throw IllegalStateException("Nobody is signed in")
                    val envelopes = envelopeDao.getAllVersionsForOwner(uid)
                    val envelopeIds = envelopes.map { it.id }.distinct()
                    val timelineEvents = envelopeIds.flatMap { id ->
                        timelineDao.getAllList(id).map { event ->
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
                    val evidence = evidenceDao.getAllForOwnerList(uid).map { item ->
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
                    val incidents = incidentDao.getAllForOwnerList(uid).map { record ->
                        ExportIncident(
                            envelopeId = record.envelopeId,
                            category = record.category,
                            narrative = record.narrative,
                            outcome = record.outcome,
                            evidenceIdsCsv = record.evidenceIdsCsv
                        )
                    }
                    val contacts = contactDao.getAllForOwnerList(uid).map { contact ->
                        ExportContact(
                            id = contact.id,
                            name = contact.name,
                            phone = contact.phone,
                            relationshipLabel = contact.relationshipLabel
                        )
                    }
                    val venueNotes = venueDao?.getAllForOwnerList(uid).orEmpty().map { note ->
                        ExportVenueNote(
                            id = note.id, name = note.name, area = note.area, notes = note.notes,
                            lastVisitedEpochMillis = note.lastVisitedEpochMillis,
                            linkKind = note.linkKind, linkedId = note.linkedId,
                            createdAtEpochMillis = note.createdAtEpochMillis,
                            updatedAtEpochMillis = note.updatedAtEpochMillis
                        )
                    }
                    val compilerInputs = if (envelopeIds.isEmpty()) emptyList() else
                        compilerDao?.getInputsForEnvelopes(envelopeIds).orEmpty().map { input ->
                            ExportCompilerInput(
                                envelopeId = input.envelopeId,
                                envelopeVersion = input.envelopeVersion,
                                engagementType = input.engagementType,
                                venueFamiliarity = input.venueFamiliarity,
                                finishesAfterDark = input.finishesAfterDark,
                                durationMinutes = input.durationMinutes,
                                company = input.company,
                                counterparty = input.counterparty,
                                travel = input.travel,
                                connectivity = input.connectivity
                            )
                        }
                    val precautions = if (envelopeIds.isEmpty()) emptyList() else
                        compilerDao?.getPrecautionsForEnvelopes(envelopeIds).orEmpty().map { precaution ->
                            ExportPrecaution(
                                envelopeId = precaution.envelopeId,
                                envelopeVersion = precaution.envelopeVersion,
                                ruleId = precaution.ruleId,
                                level = precaution.level,
                                action = precaution.action,
                                triggerText = precaution.triggerText,
                                state = precaution.state,
                                stateReason = precaution.stateReason
                            )
                        }
                    val profile = userDao.getById(uid)?.let { user ->
                        ExportProfile(
                            id = user.id, displayName = user.displayName, email = user.email,
                            phone = user.phone, language = user.language, chamber = user.chamber,
                            practiceAreas = user.practiceAreas, enrolmentYear = user.enrolmentYear,
                            photoPath = user.photoPath, createdAtEpochMillis = user.createdAtEpochMillis
                        )
                    }
                    val checkIns = if (envelopeIds.isEmpty()) emptyList() else
                        checkInDao?.getForEnvelopes(envelopeIds).orEmpty().map { checkIn ->
                            ExportCheckIn(
                                envelopeId = checkIn.envelopeId,
                                timestampEpochMillis = checkIn.timestampEpochMillis,
                                source = checkIn.source,
                                deliveryState = checkIn.deliveryState
                            )
                        }
                    val acceptances = if (envelopeIds.isEmpty()) emptyList() else
                        acceptanceDao?.getForEnvelopes(envelopeIds).orEmpty().map { acceptance ->
                            ExportAcceptance(
                                envelopeId = acceptance.envelopeId,
                                envelopeVersion = acceptance.envelopeVersion,
                                buddyId = acceptance.buddyId,
                                decision = acceptance.decision,
                                timestampEpochMillis = acceptance.timestampEpochMillis
                            )
                        }
                    val json = ExportBuilder.build(
                        exportedAtEpochMillis = System.currentTimeMillis(),
                        settings = ExportSettings(
                            language = settingsStore.language,
                            defaultIntervalMinutes = settingsStore.defaultIntervalMinutes,
                            sosWindowSeconds = settingsStore.sosWindowSeconds,
                            ownPhone = settingsStore.ownPhone,
                            sosConfirmationMode = settingsStore.sosConfirmationMode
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
                                createdAtEpochMillis = envelope.createdAtEpochMillis,
                                ownerId = envelope.ownerId,
                                buddyId = envelope.buddyId,
                                secondContactId = envelope.secondContactId
                            )
                        },
                        timelineEvents = timelineEvents,
                        evidence = evidence,
                        incidents = incidents,
                        venueNotes = venueNotes,
                        compilerInputs = compilerInputs,
                        precautions = precautions,
                        profile = profile,
                        checkIns = checkIns,
                        acceptances = acceptances
                    )
                    val exportDir = File(cacheDir, "exports").apply { mkdirs() }
                    val file = File(exportDir, "barsentinel-export.json")
                    file.writeText(json)
                    file to file.length()
                }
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
     * Sign out, clearing the buddy mirrors/phone and stopping location
     * sharing BEFORE the session ends (afterwards Firestore writes are
     * denied). [onDone] runs the navigation-level sign-out.
     */
    fun signOut(onDone: () -> Unit) {
        if (_state.value.isBusy) return
        _state.update { it.copy(isBusy = true, message = null, error = null) }
        viewModelScope.launch {
            runCatching {
                val uid = currentUid
                val envelopeIds = if (uid == null) emptyList() else
                    envelopeDao.getAllVersionsForOwner(uid).map { it.id }.distinct()
                val context = appContext
                if (context != null) {
                    AccountCleanup.beforeSignOutOrDelete(context, buddyRepository, uid, envelopeIds)
                }
            }
            _state.update { it.copy(isBusy = false) }
            onDone()
        }
    }

    /**
     * Deletes everything. Buddy mirrors/phone and location sharing are
     * cleared first, while the account still exists to authorise the
     * Firestore writes; then the account is deleted. If the account
     * delete fails, local data is left untouched and the screen offers
     * deleting the local data on its own instead.
     */
    fun confirmDelete() {
        _state.update {
            it.copy(isBusy = true, message = null, error = null, deleteAccountFailed = false)
        }
        viewModelScope.launch {
            runCatching {
                val uid = currentUid
                val envelopeIds = if (uid == null) emptyList() else
                    envelopeDao.getAllVersionsForOwner(uid).map { it.id }.distinct()
                val context = appContext
                if (context != null) {
                    AccountCleanup.beforeSignOutOrDelete(context, buddyRepository, uid, envelopeIds)
                }
            }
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
        viewModelScope.launch {
            // Still clear mirrors/sharing first while signed in.
            runCatching {
                val uid = currentUid
                val envelopeIds = if (uid == null) emptyList() else
                    envelopeDao.getAllVersionsForOwner(uid).map { it.id }.distinct()
                val context = appContext
                if (context != null) {
                    AccountCleanup.beforeSignOutOrDelete(context, buddyRepository, uid, envelopeIds)
                }
            }
            clearLocalData()
        }
    }

    /**
     * Wipes everything local, off the main thread: all Room tables,
     * evidence + profile files, cached exports/PDFs, settings, chain
     * anchors, location-sharing switches and wizard drafts/revision.
     */
    private suspend fun clearLocalData() {
        runCatching {
            withContext(Dispatchers.IO) {
                database.clearAllTables()
                settingsStore.clearAll()
                chainHeadAnchor?.clearAll()
                val context = appContext
                if (context != null) {
                    AccountCleanup.clearLocalSharing(context)
                    File(context.filesDir, "evidence").deleteRecursively()
                    File(context.filesDir, "profile").deleteRecursively()
                    // Cached exports/PDFs/opened evidence, plus any
                    // legacy copies written to the cache root.
                    listOf("exports", "evidence-open", "sos-recordings").forEach { name ->
                        File(context.cacheDir, name).deleteRecursively()
                    }
                    context.cacheDir.listFiles()?.forEach { file ->
                        if (file.name.startsWith("barsentinel-export") ||
                            file.name.startsWith("incident-report-") ||
                            file.name.startsWith("evidence-open-") ||
                            file.extension == "pdf" || file.extension == "json"
                        ) file.deleteRecursively()
                    }
                    context.getSharedPreferences(
                        CompileDraftStore.PREFS_NAME, Context.MODE_PRIVATE
                    ).edit().clear().commit()
                    context.getSharedPreferences(
                        RevisionStore.PREFS_NAME, Context.MODE_PRIVATE
                    ).edit().clear().commit()
                }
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
            appContext,
            container.venueDao,
            container.database.compilerDao(),
            container.checkInDao,
            container.acceptanceDao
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

    val signedInUser = remember { app.container.authRepository.currentUser() }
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
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .padding(horizontal = 22.dp)
                    .padding(bottom = 32.dp)
            ) {
                Text(
                    stringResource(R.string.settings_title),
                    color = BentoInk,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(14.dp))

                // Focal tile: mustard avatar and white name on teal.
                BentoCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = BentoTeal,
                    contentColor = BentoOnTile
                ) {
                    val profileName = signedInUser?.displayName
                        ?.takeIf { it.isNotBlank() }
                        ?: signedInUser?.email.orEmpty()
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(BentoMustard),
                        contentAlignment = Alignment.Center
                    ) {
                        val initials = settingsInitials(profileName)
                        if (initials.isNotEmpty()) {
                            Text(
                                initials,
                                color = BentoMustardInk,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        } else {
                            Icon(
                                Icons.Filled.Person,
                                contentDescription = null,
                                tint = BentoMustardInk,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        if (profileName.isNotBlank()) {
                            Text(
                                profileName,
                                color = BentoOnTile,
                                fontSize = 20.sp,
                                lineHeight = 25.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                        }
                        Text(
                            stringResource(R.string.settings_subtitle),
                            color = BentoOnTileMuted,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))

                if (message != null) {
                    BentoColumnCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = BentoTealSoft,
                        contentColor = BentoTealDeep
                    ) {
                        Text(message.resolve(), color = BentoTealDeep, fontSize = 14.sp, lineHeight = 19.sp)
                        Spacer(modifier = Modifier.height(6.dp))
                        TextButton(onClick = { viewModel.clearFeedback() }) {
                            Text(stringResource(R.string.common_dismiss), color = TextSecondary, fontSize = 13.sp)
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }
                if (error != null) {
                    BentoColumnCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = BentoBrickSoft,
                        contentColor = DangerText
                    ) {
                        Text(error.resolve(), color = DangerText, fontSize = 14.sp, lineHeight = 19.sp)
                        Spacer(modifier = Modifier.height(6.dp))
                        TextButton(onClick = { viewModel.clearFeedback() }) {
                            Text(stringResource(R.string.common_dismiss), color = TextSecondary, fontSize = 13.sp)
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

                // Language and check-in reminders, one grouped tile.
                BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                    SettingsRowHeader(
                        icon = Icons.Filled.Language,
                        title = stringResource(R.string.settings_language)
                    )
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
                    SettingsDivider()
                    SettingsRowHeader(
                        icon = Icons.Filled.Notifications,
                        title = stringResource(R.string.settings_interval)
                    )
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

                // SOS window and confirmation, one grouped tile.
                BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                    SettingsRowHeader(
                        icon = Icons.Filled.Timer,
                        title = stringResource(R.string.settings_sos_window)
                    )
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
                    SettingsDivider()
                    // SOS confirmation: hold 3 seconds (recommended) or one tap.
                    SettingsRowHeader(
                        icon = Icons.Filled.Shield,
                        title = stringResource(R.string.settings_sos_confirmation)
                    )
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

                // My phone number and trusted contacts, one grouped tile.
                BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                    SettingsRowHeader(
                        icon = Icons.Filled.Phone,
                        title = stringResource(R.string.settings_phone)
                    )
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
                    BentoButton(
                        text = if (isBusy) stringResource(R.string.common_saving) else stringResource(R.string.settings_save_phone),
                        onClick = { viewModel.saveOwnPhone(phoneText) },
                        enabled = !isBusy
                    )
                    SettingsDivider()
                    SettingsRowHeader(
                        icon = Icons.Filled.Group,
                        title = stringResource(R.string.settings_contacts)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.settings_contacts_hint),
                        color = TextMuted,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    if (isLoading) {
                        CircularProgressIndicator(color = BentoTeal, modifier = Modifier.size(24.dp))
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
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(BentoMustardSoft),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        settingsInitials(contact.name),
                                        color = BentoMustardInk,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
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
                    BentoButton(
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

                // Export and delete, one grouped tile.
                BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                    SettingsRowHeader(
                        icon = Icons.Filled.Download,
                        title = stringResource(R.string.settings_export)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.flows_export_copy),
                        color = TextMuted,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    BentoButton(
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
                        BentoButton(
                            text = stringResource(R.string.settings_share_export),
                            containerColor = BentoMustard,
                            contentColor = BentoMustardInk,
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
                    SettingsDivider()
                    SettingsRowHeader(
                        icon = Icons.Filled.Delete,
                        title = stringResource(R.string.settings_delete),
                        chipColor = BentoBrickSoft,
                        chipContentColor = DangerText
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.flows_delete_copy),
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
                                stringResource(R.string.settings_delete_everything),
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
                        BentoButton(
                            text = if (isBusy) stringResource(R.string.settings_deleting) else stringResource(R.string.settings_delete_local_only),
                            onClick = { viewModel.deleteLocalDataOnly() },
                            enabled = !isBusy,
                            containerColor = BentoSlate,
                            contentColor = BentoOnTile
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))

                // Sign out
                BentoButton(
                    text = stringResource(R.string.settings_sign_out),
                    onClick = { viewModel.signOut(onSignOut) },
                    containerColor = BentoSlate,
                    contentColor = BentoOnTile
                )
                Spacer(modifier = Modifier.height(8.dp))
                if (isBusy) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(color = BentoTeal, modifier = Modifier.size(24.dp))
                    }
                }
            }
        }
    }

    val pendingDelete = contactPendingDelete
    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { contactPendingDelete = null },
            containerColor = BentoSurface,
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
            containerColor = BentoSurface,
            title = { Text(stringResource(R.string.settings_delete_title), color = TextPrimary) },
            text = {
                Text(
                    stringResource(R.string.flows_delete_copy),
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

/**
 * Section header inside a grouped white tile: icon chip and ink label.
 * The controls for the setting sit directly below and show the current
 * value themselves, so the header repeats nothing.
 */
@Composable
private fun SettingsRowHeader(
    icon: ImageVector,
    title: String,
    chipColor: Color = BentoTealSoft,
    chipContentColor: Color = BentoInk
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BentoIconChip(
            icon = icon,
            containerColor = chipColor,
            contentColor = chipContentColor
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            title,
            color = BentoInk,
            fontSize = 16.sp,
            lineHeight = 21.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun SettingsDivider() {
    Spacer(modifier = Modifier.height(18.dp))
    HorizontalDivider(color = BentoBorder)
    Spacer(modifier = Modifier.height(18.dp))
}

/** Up to two initials for avatar tiles; empty when unknown. */
private fun settingsInitials(name: String): String =
    name.trim()
        .split(Regex("\\s+"))
        .filter { it.isNotEmpty() }
        .take(2)
        .joinToString("") { it.first().uppercaseChar().toString() }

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
                color = if (isSelected) BentoTeal else BentoSurfaceMuted,
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    if (isSelected) BentoTeal else BentoBorder
                ),
                onClick = { if (enabled) onSelect(value) }
            ) {
                Text(
                    label,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    color = if (isSelected) BentoOnTile else TextPrimary,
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
            focusedContainerColor = BentoSurfaceMuted,
            unfocusedContainerColor = BentoSurfaceMuted,
            focusedIndicatorColor = BentoTeal,
            unfocusedIndicatorColor = BentoBorder,
            focusedLabelColor = BentoTeal,
            unfocusedLabelColor = TextMuted,
            cursorColor = BentoTeal
        ),
        shape = BarSentinelShapes.medium,
        modifier = Modifier.fillMaxWidth()
    )
}
