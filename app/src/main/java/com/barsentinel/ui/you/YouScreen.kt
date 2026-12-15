package com.barsentinel.ui.you
import com.barsentinel.ui.resolve
import com.barsentinel.ui.formatFileSize
import com.barsentinel.ui.UiMessage
import com.barsentinel.ui.toUiMessage
import com.barsentinel.R
import androidx.compose.ui.res.stringResource
import android.app.Activity

import android.content.ClipData
import android.content.Context
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import com.barsentinel.ui.components.EyebrowLabel
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
import com.barsentinel.data.auth.AuthResult
import com.barsentinel.data.auth.DeleteAccountResult
import com.barsentinel.data.buddy.AccountCleanup
import com.barsentinel.data.buddy.LocalDataWiper
import com.barsentinel.data.buddy.PendingLocalWipe
import com.barsentinel.data.buddy.BuddyRepository
import com.barsentinel.data.buddy.BuddyResult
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
import com.barsentinel.data.local.UserEntity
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
import com.barsentinel.data.sos.ShakeSosController
import com.barsentinel.data.sos.ShakeSosSettings
import com.barsentinel.domain.settings.SosConfirmationMode
import com.barsentinel.ui.components.BentoCard
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.BentoIconChip
import com.barsentinel.ui.components.ProfileAvatar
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
import com.barsentinel.ui.theme.TextFaint
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary
import com.barsentinel.ui.theme.BarSentinelShapes
import com.barsentinel.ui.components.LoadingRow
import com.barsentinel.ui.components.MessageRow
import com.barsentinel.ui.components.FactRow
import com.barsentinel.ui.components.DisclosureRow
import com.barsentinel.widget.SosWidgetProvider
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
 * You (Direction A): profile header, safety settings, privacy and data,
 * app settings, then sign out and delete as red rows at the bottom.
 * Everything here is real: values persist in [SettingsStore] and Room,
 * the check-in default feeds the compiler, and export/delete touch the
 * real database.
 */
data class YouUiState(
    val language: String = "en",
    val defaultIntervalMinutes: Int = 30,
    val sosWindowSeconds: Int = 5,
    /** SOS confirmation mode: "hold" (default) or "tap". */
    val sosConfirmationMode: String = SosConfirmationMode.DEFAULT,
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
    val deleteDone: Boolean = false,
    /** Sign-out cleanup is running; the dialog stays up with progress. */
    val isSigningOut: Boolean = false,
    /** Sign-out cleanup failed; warn before proceeding anyway. */
    val signOutCleanupFailed: Boolean = false,
    /** Delete needs the password again (recent-login requirement). */
    val deleteNeedsPassword: Boolean = false,
    /** Account gone (or local-only chosen) but the local wipe failed; retryable. */
    val localWipeFailed: Boolean = false,
    /** Bumped on each successful contact add/update; the form clears only then. */
    val contactSavedCount: Int = 0,
    /** Profile header facts, from the saved profile row. */
    val profileName: String = "",
    val practiceAreas: String = "",
    val chamber: String = "",
    val photoPath: String = "",
    /** Nearby-advocates discoverability for this account. */
    val discoverable: Boolean = false
)

class YouViewModel(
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
        YouUiState(
            language = settingsStore.language,
            defaultIntervalMinutes = settingsStore.defaultIntervalMinutes,
            sosWindowSeconds = settingsStore.sosWindowSeconds,
            sosConfirmationMode = settingsStore.sosConfirmationMode,
            // Blank until the profile row is read: showing the stored
            // mirror first could resurrect a number that was cleared.
            ownPhone = ""
        )
    )
    val state: StateFlow<YouUiState> = _state.asStateFlow()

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
        refreshProfile()
    }

    /**
     * Re-reads the profile header, own phone and discoverability.
     * Called on entry/resume: Profile and Nearby edits land while this
     * tab's ViewModel is kept, so a one-time init read goes stale.
     *
     * Own phone single source of truth: the profile row. When a row
     * exists its phone is the truth — blank means cleared, and the
     * SettingsStore mirror is cleared with it instead of resurrecting
     * the old number. The mirror is only a fallback when there is no
     * profile row at all. The editor lives on the Profile screen; You
     * only shows the value.
     */
    fun refreshProfile() {
        viewModelScope.launch {
            val uid = currentUid ?: return@launch
            // Safety settings resolve through this account from here.
            settingsStore.bindUser(uid)
            // Ensure/repair the profile row on entry: a missing row
            // (registration interrupted, row deleted) is recreated
            // from the signed-in account, and blank name/email are
            // repaired — never overwriting saved profile details.
            val profile = runCatching {
                val existing = userDao.getById(uid)
                val authUser = authRepository.currentUser()
                when {
                    existing == null -> {
                        val created = UserEntity(
                            id = uid,
                            displayName = authUser?.displayName
                                ?.takeIf { it.isNotBlank() } ?: "Advocate",
                            email = authUser?.email.orEmpty(),
                            phone = settingsStore.ownPhone(uid),
                            language = settingsStore.language,
                            createdAtEpochMillis = System.currentTimeMillis()
                        )
                        userDao.insert(created)
                        created
                    }
                    existing.displayName.isBlank() || existing.email.isBlank() -> {
                        val repaired = existing.copy(
                            displayName = existing.displayName.ifBlank {
                                authUser?.displayName
                                    ?.takeIf { it.isNotBlank() } ?: "Advocate"
                            },
                            email = existing.email.ifBlank {
                                authUser?.email.orEmpty()
                            }
                        )
                        userDao.update(repaired)
                        repaired
                    }
                    else -> existing
                }
            }.getOrNull()
            val ownPhone = if (profile != null) {
                if (settingsStore.ownPhone(uid) != profile.phone) {
                    settingsStore.setOwnPhone(uid, profile.phone)
                }
                profile.phone
            } else {
                settingsStore.ownPhone(uid)
            }
            _state.update {
                it.copy(
                    ownPhone = ownPhone,
                    profileName = profile?.displayName
                        ?.takeIf { name -> name.isNotBlank() }
                        ?: authRepository.currentUser()?.displayName.orEmpty(),
                    practiceAreas = profile?.practiceAreas.orEmpty(),
                    chamber = profile?.chamber.orEmpty(),
                    photoPath = profile?.photoPath.orEmpty(),
                    discoverable = settingsStore.isDiscoverable(uid),
                    language = settingsStore.language,
                    defaultIntervalMinutes = settingsStore.defaultIntervalMinutes,
                    sosWindowSeconds = settingsStore.sosWindowSeconds,
                    sosConfirmationMode = settingsStore.sosConfirmationMode
                )
            }
        }
    }

    /** Letters (or stray symbols) in a phone field, checked before save. */
    private fun phoneHasLetters(raw: String): Boolean =
        raw.trim().any { it.isLetter() }

    fun clearFeedback() {
        _state.update { it.copy(message = null, error = null) }
    }

    /** The share sheet could not be opened for the prepared export. */
    fun showExportShareFailed() {
        _state.update {
            it.copy(
                message = null,
                error = UiMessage.Res(R.string.settings_export_failed)
            )
        }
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
                // Never your own number: a self-contact makes you
                // your own buddy/SOS recipient.
                val ownNumbers = listOf(
                    userDao.getById(uid)?.phone.orEmpty(),
                    settingsStore.ownPhone(uid)
                ).map { PhoneNormalization.normalize(it) }
                    .filter { it.isNotBlank() }
                check(normalized !in ownNumbers) { "self" }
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
                    it.copy(
                        isBusy = false,
                        contactSavedCount = it.contactSavedCount + 1,
                        message = UiMessage.Res(R.string.settings_contact_added),
                        error = null
                    )
                }
            }.onFailure { failure ->
                _state.update {
                    it.copy(
                        isBusy = false,
                        message = null,
                        error = if (failure.message == "self") {
                            UiMessage.Res(R.string.contact_self_not_allowed)
                        } else if (failure.message == "duplicate") {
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
                val ownNumbers = listOf(
                    userDao.getById(uid)?.phone.orEmpty(),
                    settingsStore.ownPhone(uid)
                ).map { PhoneNormalization.normalize(it) }
                    .filter { it.isNotBlank() }
                check(normalized !in ownNumbers) { "self" }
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
                    it.copy(
                        isBusy = false,
                        contactSavedCount = it.contactSavedCount + 1,
                        message = UiMessage.Res(R.string.settings_contact_updated),
                        error = null
                    )
                }
            }.onFailure { failure ->
                _state.update {
                    it.copy(
                        isBusy = false,
                        message = null,
                        error = if (failure.message == "self") {
                            UiMessage.Res(R.string.contact_self_not_allowed)
                        } else if (failure.message == "duplicate") {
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
                // No uid, no delete: an unscoped delete could remove
                // another account's contact.
                val uid = currentUid ?: throw IllegalStateException("Nobody is signed in")
                check(contactDao.deleteOwned(id, uid) == 1) { "contact not found" }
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
        if (_state.value.isBusy) return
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
                            updatedAtEpochMillis = note.updatedAtEpochMillis,
                            latitude = note.latitude,
                            longitude = note.longitude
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
                            ownPhone = settingsStore.ownPhone(uid),
                            sosConfirmationMode = settingsStore.sosConfirmationMode,
                            discoverable = settingsStore.isDiscoverable(uid),
                            discoverableShowPhone =
                                settingsStore.discoverableShowPhone(uid),
                            shakeSosEnabled = appContext?.let {
                                ShakeSosSettings.isEnabled(it)
                            } ?: false,
                            shakeSosSensitivity = appContext?.let {
                                ShakeSosSettings.sensitivity(it)
                            } ?: ShakeSosSettings.DEFAULT_SENSITIVITY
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
                    // Unique uid-tagged name (cleanup can scope to
                    // this account), written to a temp file and
                    // renamed atomically: a share never reads a
                    // half-written export, and two exports never
                    // overwrite each other mid-share.
                    val tag = AccountCleanup.cacheTagFor(uid)
                    val file = File(
                        exportDir,
                        "barsentinel-export-$tag-${UUID.randomUUID()}.json"
                    )
                    val temp = File(exportDir, ".${file.name}.tmp")
                    try {
                        temp.writeText(json)
                        check(temp.renameTo(file)) { "export rename failed" }
                    } finally {
                        if (temp.exists()) temp.delete()
                    }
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

    /** Deletes the prepared export copy from the app cache, on request. */
    fun deleteCachedExport() {
        val file = _state.value.exportFile ?: return
        viewModelScope.launch {
            val deleted = withContext(Dispatchers.IO) {
                !file.exists() || (file.delete() && !file.exists())
            }
            _state.update {
                if (deleted) {
                    it.copy(
                        exportFile = null, exportSizeBytes = 0L,
                        message = UiMessage.Res(R.string.you_export_cache_deleted),
                        error = null
                    )
                } else {
                    it.copy(
                        message = null,
                        error = UiMessage.Res(R.string.you_export_cache_delete_failed)
                    )
                }
            }
        }
    }

    /**
     * Retries a local wipe that failed after the account was deleted
     * (or local-only deletion was chosen). Uses the pending marker,
     * so it works even though nobody is signed in any more; the
     * signed-out screen offers the same retry.
     */
    fun retryLocalWipe() {
        if (_state.value.isBusy) return
        val context = appContext ?: return
        val marker = PendingLocalWipe.pending(context) ?: return
        _state.update { it.copy(isBusy = true, message = null, error = null) }
        viewModelScope.launch {
            clearLocalData(
                marker.uid, marker.envelopeIds,
                hasSignedInAccount = currentUid != null
            )
        }
    }

    /**
     * Sign out, clearing the buddy mirrors/phone and stopping location
     * sharing BEFORE the session ends (afterwards Firestore writes are
     * denied). If cleanup fails the advocate is told first — shared
     * location/phone may persist and a listing can stay visible about
     * 24 hours — and only proceeds on [force]. [onDone] runs the
     * navigation-level sign-out (AuthViewModel's repeat cleanup call
     * is deduped in AccountCleanup).
     */
    /** Envelope ids that may exist in Firestore, for mirror/proposal cleanup. */
    private suspend fun cloudEnvelopeIds(uid: String): List<String> =
        envelopeDao.getAllVersionsForOwner(uid)
            .map { it.id }
            .distinct()

    /**
     * A delete that failed after the cloud purge may have partly
     * landed must NOT restart location publishing: the mirror may be
     * deleted or unbound, and publishing would recreate it without a
     * buddy binding. Sharing switches become pending-clear markers
     * (the sweep clears, never publishes) and only SMS/missed work
     * for remaining accounts is rescheduled.
     */
    private fun stopSharingAfterFailedDelete(
        context: Context?,
        uid: String,
        envelopeIds: List<String>
    ) {
        if (context == null) return
        AccountCleanup.clearLocalSharingFor(
            context, uid, envelopeIds, keepPendingClear = true
        )
        // The delete failed, so this account is still signed in and
        // its missed-check-in watching resumes.
        AccountCleanup.rescheduleRemainingWorkers(
            context, hasSignedInAccount = true
        )
    }

    fun signOut(onDone: () -> Unit, force: Boolean = false) {
        if (_state.value.isBusy && !force) return
        _state.update {
            it.copy(isBusy = true, isSigningOut = true, message = null, error = null)
        }
        viewModelScope.launch {
            val result = runCatching {
                val uid = currentUid
                val envelopeIds = if (uid == null) emptyList() else
                    cloudEnvelopeIds(uid)
                val context = appContext
                if (context != null) {
                    AccountCleanup.beforeSignOutOrDelete(
                        context, buddyRepository, uid, envelopeIds
                    )
                } else {
                    BuddyResult.Ok
                }
            }.getOrElse { BuddyResult.Failed("cleanup_failed") }
            if (result is BuddyResult.Failed && !force) {
                _state.update {
                    it.copy(
                        isBusy = false, isSigningOut = false,
                        signOutCleanupFailed = true
                    )
                }
                return@launch
            }
            _state.update {
                it.copy(isBusy = false, isSigningOut = false, signOutCleanupFailed = false)
            }
            onDone()
        }
    }

    fun dismissSignOutWarning() {
        _state.update { it.copy(signOutCleanupFailed = false) }
    }

    fun dismissDeletePassword() {
        _state.update { it.copy(deleteNeedsPassword = false, isBusy = false) }
    }

    /**
     * Deletes everything, in an order that never destroys sharing
     * state for a deletion that then fails:
     * 1. Re-authenticate first when Firebase will demand a recent
     *    login (prompt via [YouUiState.deleteNeedsPassword]).
     * 2. Purge the cloud copies (proposals, mirrors, phone record,
     *    listing) while the account still authorises the writes. On
     *    failure nothing else is touched: deleting the account then
     *    would strand the residue forever.
     * 3. Delete the account; only on success wipe this account's
     *    local data (never another account's).
     */
    fun confirmDelete(password: String? = null) {
        if (_state.value.isBusy) return
        _state.update {
            it.copy(
                isBusy = true, message = null, error = null,
                deleteAccountFailed = false, deleteNeedsPassword = false
            )
        }
        viewModelScope.launch {
            val uid = currentUid
            if (uid == null) {
                _state.update {
                    it.copy(
                        isBusy = false, deleteAccountFailed = true,
                        error = UiMessage.Res(R.string.settings_delete_failed)
                    )
                }
                return@launch
            }
            if (password != null) {
                val reauth = runCatching { authRepository.reauthenticate(password) }
                    .getOrElse { AuthResult.Failed(com.barsentinel.data.auth.AuthErrorCode.UNKNOWN) }
                if (reauth is AuthResult.Failed) {
                    _state.update {
                        it.copy(
                            isBusy = false, deleteNeedsPassword = true,
                            error = UiMessage.Res(R.string.auth_error_wrong_credentials)
                        )
                    }
                    return@launch
                }
            } else if (authRepository.needsReauthForDelete()) {
                _state.update { it.copy(isBusy = false, deleteNeedsPassword = true) }
                return@launch
            }
            val allEnvelopes = envelopeDao.getAllVersionsForOwner(uid)
            val envelopeIds = allEnvelopes.map { it.id }.distinct()
            val cloudIds = allEnvelopes.map { it.id }.distinct()
            val context = appContext
            val purge = if (context == null) {
                BuddyResult.Failed("no_context")
            } else {
                runCatching {
                    AccountCleanup.purgeCloudData(context, buddyRepository, uid, cloudIds)
                }.getOrElse { BuddyResult.Failed("purge") }
            }
            if (purge is BuddyResult.Failed) {
                stopSharingAfterFailedDelete(context, uid, envelopeIds)
                _state.update {
                    it.copy(
                        isBusy = false, deleteAccountFailed = true,
                        error = UiMessage.Res(R.string.you_delete_cloud_failed)
                    )
                }
                return@launch
            }
            when (runCatching { authRepository.deleteCurrentUserResult() }
                .getOrElse {
                    DeleteAccountResult.Failed(
                        com.barsentinel.data.auth.AuthErrorCode.UNKNOWN
                    )
                }) {
                DeleteAccountResult.Deleted -> clearLocalData(uid, envelopeIds)
                DeleteAccountResult.NeedsReauth -> {
                    stopSharingAfterFailedDelete(context, uid, envelopeIds)
                    _state.update {
                        it.copy(
                            isBusy = false, deleteNeedsPassword = true,
                            error = UiMessage.Res(R.string.you_delete_reauth_needed)
                        )
                    }
                }
                is DeleteAccountResult.Failed -> {
                    stopSharingAfterFailedDelete(context, uid, envelopeIds)
                    _state.update {
                        it.copy(
                            isBusy = false, deleteAccountFailed = true,
                            error = UiMessage.Res(R.string.settings_delete_failed)
                        )
                    }
                }
            }
        }
    }

    /** Deletes only this account's data on this phone, after the account delete failed. */
    fun deleteLocalDataOnly() {
        if (_state.value.isBusy) return
        _state.update { it.copy(isBusy = true, message = null, error = null) }
        viewModelScope.launch {
            val uid = currentUid
            val envelopeIds = if (uid == null) emptyList() else
                envelopeDao.getAllVersionsForOwner(uid).map { it.id }.distinct()
            // Best-effort cloud purge while still signed in; local
            // deletion proceeds either way, as the advocate chose it.
            val context = appContext
            if (context != null && uid != null) {
                runCatching {
                    AccountCleanup.purgeCloudData(
                        context, buddyRepository, uid, cloudEnvelopeIds(uid)
                    )
                }
            }
            // Local-only deletion: the account itself remains
            // signed in, so missed-check-in watching resumes.
            clearLocalData(uid, envelopeIds, hasSignedInAccount = true)
        }
    }

    /**
     * Wipes ONLY [uid]'s local data via [LocalDataWiper] (shared with
     * the signed-out retry). The pending-wipe marker is written
     * first and cleared only on success: if this fails after the
     * account itself is deleted, the marker lets the signed-out
     * screen finish the job without a sign-in.
     */
    private suspend fun clearLocalData(
        uid: String?,
        envelopeIds: List<String>,
        hasSignedInAccount: Boolean = false
    ) {
        val context = appContext
        if (uid == null || context == null) {
            _state.update {
                it.copy(
                    isBusy = false, message = null,
                    localWipeFailed = uid != null,
                    error = UiMessage.Res(R.string.settings_delete_local_failed)
                )
            }
            return
        }
        PendingLocalWipe.mark(context, uid, envelopeIds)
        runCatching {
            LocalDataWiper(
                context, database, evidenceDao, userDao, envelopeDao,
                settingsStore
            ).wipe(uid, envelopeIds, hasSignedInAccount)
        }.onSuccess {
            PendingLocalWipe.clear(context, uid)
            _state.update {
                it.copy(
                    isBusy = false, deleteDone = true,
                    deleteAccountFailed = false, deleteNeedsPassword = false,
                    localWipeFailed = false,
                    exportFile = null, exportSizeBytes = 0L
                )
            }
        }.onFailure {
            _state.update {
                it.copy(
                    isBusy = false,
                    message = null,
                    localWipeFailed = true,
                    error = UiMessage.Res(R.string.settings_delete_local_failed)
                )
            }
        }
    }
}

class YouViewModelFactory(
    private val container: AppContainer,
    private val cacheDir: File,
    private val appContext: Context
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(YouViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return YouViewModel(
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
fun YouScreen(
    onOpenProfile: () -> Unit,
    onOpenQrCard: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenNearby: () -> Unit,
    onOpenDirectory: () -> Unit = {},
    onSignOut: () -> Unit,
    /** Open with the trusted-contacts row expanded (Buddy signpost). */
    expandContacts: Boolean = false
) {
    val context = LocalContext.current
    val app = context.applicationContext as BarSentinelApp
    val viewModel: YouViewModel = viewModel(
        factory = YouViewModelFactory(app.container, context.cacheDir, context.applicationContext)
    )
    val state by viewModel.state.collectAsState()

    var expandedRow by rememberSaveable {
        mutableStateOf<String?>(if (expandContacts) ROW_CONTACTS else null)
    }
    var contactName by rememberSaveable { mutableStateOf("") }
    var contactPhone by rememberSaveable { mutableStateOf("") }
    var contactLabel by rememberSaveable { mutableStateOf("") }
    // The edited contact by id, saveable: holding the entity in
    // plain remember lost it on rotation while the typed fields
    // stayed, so Save would add a duplicate instead of updating.
    var editingContactId by rememberSaveable { mutableStateOf<String?>(null) }
    val editingContact = state.contacts.firstOrNull { it.id == editingContactId }
    var contactPendingDelete by remember { mutableStateOf<ContactEntity?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showSignOutConfirm by remember { mutableStateOf(false) }
    var deletePassword by remember { mutableStateOf("") }

    val editing = editingContact
    // Seed the form once per edited contact: re-seeding on every
    // recomposition/rotation would overwrite typed corrections.
    var seededContactId by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(editing) {
        val contact = editing
        if (contact != null && seededContactId != contact.id) {
            contactName = contact.name
            contactPhone = contact.phone
            contactLabel = contact.relationshipLabel
            seededContactId = contact.id
        }
        if (contact == null) seededContactId = null
    }
    LaunchedEffect(expandContacts) {
        if (expandContacts) expandedRow = ROW_CONTACTS
    }
    LaunchedEffect(state.deleteDone) {
        if (state.deleteDone) onSignOut()
    }
    // The contact form clears only after the async save succeeds; a
    // failure (duplicate, write error) keeps what was typed.
    LaunchedEffect(state.contactSavedCount) {
        if (state.contactSavedCount > 0) {
            editingContactId = null
            contactName = ""
            contactPhone = ""
            contactLabel = ""
        }
    }
    // Re-read header/phone/discoverability on entry and resume.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refreshProfile()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun toggle(row: String) {
        expandedRow = if (expandedRow == row) null else row
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground)
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = 560.dp)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(top = 14.dp, bottom = 24.dp)
        ) {
            Text(
                stringResource(R.string.nav_you),
                color = BentoInk,
                fontSize = 28.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(16.dp))

            // Profile header: tap to edit, QR button to the identity card.
            BentoCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = BentoTeal,
                contentColor = BentoOnTile,
                onClick = onOpenProfile
            ) {
                ProfileAvatar(
                    name = state.profileName,
                    photoPath = state.photoPath,
                    size = 48.dp
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.profileName.ifBlank {
                            stringResource(R.string.you_profile_name_fallback)
                        },
                        color = BentoOnTile,
                        fontSize = 20.sp,
                        lineHeight = 25.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitle = listOf(state.practiceAreas, state.chamber, state.ownPhone)
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                    if (subtitle.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            subtitle,
                            color = BentoOnTileMuted,
                            fontSize = 13.sp,
                            lineHeight = 17.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = BentoSurface,
                    contentColor = BentoTeal,
                    onClick = onOpenQrCard,
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Filled.QrCode,
                            contentDescription = stringResource(R.string.you_qr_card),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))

            val message = state.message
            if (message != null) {
                MessageRow(
                    icon = Icons.Filled.CheckCircle,
                    title = message.resolve(),
                    actionLabel = stringResource(R.string.common_dismiss),
                    onAction = { viewModel.clearFeedback() },
                    containerColor = BentoTealSoft,
                    contentColor = BentoTealDeep
                )
                Spacer(modifier = Modifier.height(12.dp))
            }
            val error = state.error
            if (error != null) {
                MessageRow(
                    icon = Icons.Filled.WarningAmber,
                    title = error.resolve(),
                    actionLabel = stringResource(R.string.common_dismiss),
                    onAction = { viewModel.clearFeedback() },
                    containerColor = BentoBrickSoft,
                    contentColor = DangerText
                )
                Spacer(modifier = Modifier.height(12.dp))
            }

            // SAFETY
            EyebrowLabel(stringResource(R.string.you_section_safety))
            Spacer(modifier = Modifier.height(8.dp))
            BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                YouRow(
                    icon = Icons.Filled.Group,
                    title = stringResource(R.string.settings_contacts),
                    value = if (state.contacts.isEmpty()) null else state.contacts.size.toString(),
                    expanded = expandedRow == ROW_CONTACTS,
                    onClick = { toggle(ROW_CONTACTS) }
                )
                if (expandedRow == ROW_CONTACTS) {
                    Spacer(modifier = Modifier.height(6.dp))
                    if (state.isLoading) {
                        LoadingRow(stringResource(R.string.common_loading))
                    } else if (state.contacts.isEmpty()) {
                        FactRow(icon = Icons.Filled.Group, title = stringResource(R.string.settings_no_contacts))
                    } else {
                        state.contacts.forEach { contact ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ProfileAvatar(
                                    name = contact.name,
                                    size = 48.dp,
                                    containerColor = BentoMustardSoft,
                                    contentColor = BentoMustardInk
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        contact.name,
                                        color = TextPrimary,
                                        fontSize = 15.sp,
                                        lineHeight = 20.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        contact.phone,
                                        color = TextSecondary,
                                        fontSize = 13.sp,
                                        lineHeight = 17.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (contact.relationshipLabel.isNotBlank()) {
                                        Text(
                                            contact.relationshipLabel,
                                            color = TextMuted,
                                            fontSize = 12.sp, lineHeight = 16.sp
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { editingContactId = contact.id },
                                    enabled = !state.isBusy
                                ) {
                                    Icon(
                                        Icons.Filled.Edit,
                                        contentDescription = stringResource(
                                            R.string.settings_edit_contact, contact.name
                                        ),
                                        tint = TextSecondary
                                    )
                                }
                                IconButton(
                                    onClick = { contactPendingDelete = contact },
                                    enabled = !state.isBusy
                                ) {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = stringResource(
                                            R.string.settings_remove_contact, contact.name
                                        ),
                                        tint = DangerText
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    YouTextField(
                        value = contactName,
                        onValueChange = { contactName = it },
                        label = stringResource(R.string.settings_name_label),
                        placeholder = stringResource(R.string.settings_name_placeholder)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    YouTextField(
                        value = contactPhone,
                        onValueChange = { contactPhone = it },
                        label = stringResource(R.string.settings_phone_label),
                        placeholder = stringResource(R.string.settings_phone_placeholder),
                        keyboardType = KeyboardType.Phone
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    YouTextField(
                        value = contactLabel,
                        onValueChange = { contactLabel = it },
                        label = stringResource(R.string.settings_who_label),
                        placeholder = stringResource(R.string.settings_who_placeholder)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    val editingId = editing?.id
                    BentoButton(
                        text = if (editingId != null) {
                            if (state.isBusy) stringResource(R.string.common_saving)
                            else stringResource(R.string.settings_save_changes)
                        } else {
                            if (state.isBusy) stringResource(R.string.settings_adding)
                            else stringResource(R.string.settings_add_contact)
                        },
                        onClick = {
                            // Fields stay until the save succeeds (see
                            // contactSavedCount); clearing here would
                            // lose the typed contact on any failure.
                            if (editingId != null) {
                                viewModel.updateContact(
                                    editingId, contactName, contactPhone, contactLabel
                                )
                            } else {
                                viewModel.addContact(contactName, contactPhone, contactLabel)
                            }
                        },
                        enabled = !state.isBusy
                    )
                    if (editingId != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        TextButton(
                            onClick = {
                                editingContactId = null
                                contactName = ""
                                contactPhone = ""
                                contactLabel = ""
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Text(
                                stringResource(R.string.settings_cancel_edit),
                                color = TextSecondary,
                                fontSize = 14.sp, lineHeight = 20.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                YouDivider()
                YouRow(
                    icon = Icons.Filled.Notifications,
                    title = stringResource(R.string.settings_interval),
                    value = if (expandedRow == ROW_INTERVAL) null else stringResource(
                        R.string.common_minutes, state.defaultIntervalMinutes
                    ),
                    expanded = expandedRow == ROW_INTERVAL,
                    onClick = { toggle(ROW_INTERVAL) }
                )
                if (expandedRow == ROW_INTERVAL) {
                    Spacer(modifier = Modifier.height(6.dp))
                    DisclosureRow(
                        icon = Icons.Filled.Notifications,
                        text = stringResource(R.string.settings_interval_hint)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    ChoiceChips(
                        options = listOf(15, 30, 45, 60).map { minutes ->
                            minutes.toString() to stringResource(R.string.common_minutes, minutes)
                        },
                        selected = state.defaultIntervalMinutes.toString(),
                        enabled = !state.isBusy,
                        onSelect = { value ->
                            value.toIntOrNull()?.let { viewModel.setDefaultInterval(it) }
                        }
                    )
                }
                YouDivider()
                YouRow(
                    icon = Icons.Filled.Shield,
                    title = stringResource(R.string.settings_sos_confirmation),
                    value = if (expandedRow == ROW_SOS_CONFIRMATION) {
                        null
                    } else if (state.sosConfirmationMode == SosConfirmationMode.TAP) {
                        stringResource(R.string.you_sos_tap_value)
                    } else {
                        stringResource(R.string.you_sos_hold_value)
                    },
                    expanded = expandedRow == ROW_SOS_CONFIRMATION,
                    onClick = { toggle(ROW_SOS_CONFIRMATION) }
                )
                if (expandedRow == ROW_SOS_CONFIRMATION) {
                    Spacer(modifier = Modifier.height(6.dp))
                    DisclosureRow(
                        icon = Icons.Filled.Shield,
                        text = stringResource(R.string.settings_sos_confirmation_hint)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    ChoiceChips(
                        options = listOf(
                            SosConfirmationMode.HOLD to
                                stringResource(R.string.settings_sos_confirmation_hold),
                            SosConfirmationMode.TAP to
                                stringResource(R.string.settings_sos_confirmation_tap)
                        ),
                        selected = state.sosConfirmationMode,
                        enabled = !state.isBusy,
                        onSelect = { mode -> viewModel.setSosConfirmationMode(mode) }
                    )
                }
                YouDivider()
                YouRow(
                    icon = Icons.Filled.Timer,
                    title = stringResource(R.string.settings_sos_window),
                    value = if (expandedRow == ROW_SOS_WINDOW) null else stringResource(R.string.common_seconds, state.sosWindowSeconds),
                    expanded = expandedRow == ROW_SOS_WINDOW,
                    onClick = { toggle(ROW_SOS_WINDOW) }
                )
                if (expandedRow == ROW_SOS_WINDOW) {
                    Spacer(modifier = Modifier.height(12.dp))
                    ChoiceChips(
                        options = listOf(3, 5, 10).map { seconds ->
                            seconds.toString() to stringResource(R.string.common_seconds, seconds)
                        },
                        selected = state.sosWindowSeconds.toString(),
                        enabled = !state.isBusy,
                        onSelect = { value ->
                            value.toIntOrNull()?.let { viewModel.setSosWindow(it) }
                        }
                    )
                }
                YouDivider()
                // Real switch, real state: re-read on resume (the
                // service can turn itself off) and the controller's
                // return value decides what the switch shows, so it
                // never claims shake is on when it is not.
                var shakeOn by remember {
                    mutableStateOf(ShakeSosSettings.isEnabled(context))
                }
                var shakeStartFailed by remember { mutableStateOf(false) }
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            shakeOn = ShakeSosSettings.isEnabled(context)
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }
                YouSwitchRow(
                    icon = Icons.Filled.Vibration,
                    title = stringResource(R.string.you_shake_sos),
                    checked = shakeOn,
                    onCheckedChange = { want ->
                        shakeOn = ShakeSosController.setEnabled(context, want)
                        shakeStartFailed = want && !shakeOn
                    }
                )
                Spacer(modifier = Modifier.height(6.dp))
                DisclosureRow(
                    icon = Icons.Filled.Vibration,
                    text = stringResource(R.string.you_shake_sos_hint)
                )
                if (shakeStartFailed) {
                    Spacer(modifier = Modifier.height(6.dp))
                    DisclosureRow(
                        icon = Icons.Filled.Vibration,
                        text = stringResource(R.string.shake_sos_start_failed)
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                // Widget: no in-app on/off state exists to switch, so
                // this is an action row (pin request where the
                // launcher supports it), never a fake toggle.
                YouRow(
                    icon = Icons.Filled.Widgets,
                    title = stringResource(R.string.you_widget_title),
                    value = stringResource(R.string.you_widget_add),
                    expanded = false,
                    onClick = {
                        runCatching {
                            val manager = AppWidgetManager.getInstance(context)
                            if (manager.isRequestPinAppWidgetSupported) {
                                manager.requestPinAppWidget(
                                    ComponentName(context, SosWidgetProvider::class.java),
                                    null, null
                                )
                            }
                        }
                    }
                )
                Spacer(modifier = Modifier.height(6.dp))
                DisclosureRow(
                    icon = Icons.Filled.Widgets,
                    text = stringResource(R.string.you_widget_hint)
                )
                YouDivider()
                YouRow(
                    icon = Icons.Filled.Place,
                    title = stringResource(R.string.you_discoverability),
                    value = if (state.discoverable) {
                        stringResource(R.string.you_on)
                    } else {
                        stringResource(R.string.you_off)
                    },
                    expanded = false,
                    onClick = onOpenNearby
                )
            }
            Spacer(modifier = Modifier.height(20.dp))

            // PRIVACY & DATA
            EyebrowLabel(stringResource(R.string.you_section_privacy_data))
            Spacer(modifier = Modifier.height(8.dp))
            BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                YouRow(
                    icon = Icons.Filled.Shield,
                    title = stringResource(R.string.home_privacy),
                    value = null,
                    expanded = false,
                    onClick = onOpenPrivacy
                )
                YouDivider()
                YouRow(
                    icon = Icons.Filled.Notifications,
                    title = stringResource(R.string.you_directory),
                    value = null,
                    expanded = false,
                    onClick = onOpenDirectory
                )
                Spacer(modifier = Modifier.height(6.dp))
                DisclosureRow(
                    icon = Icons.Filled.Notifications,
                    text = stringResource(R.string.you_directory_hint)
                )
                YouDivider()
                YouRow(
                    icon = Icons.Filled.Download,
                    title = stringResource(R.string.settings_export),
                    value = null,
                    expanded = expandedRow == ROW_EXPORT,
                    onClick = { toggle(ROW_EXPORT) }
                )
                if (expandedRow == ROW_EXPORT) {
                    Spacer(modifier = Modifier.height(6.dp))
                    FactRow(Icons.Filled.Folder, stringResource(R.string.export_included_t), subtitle = stringResource(R.string.export_included_b), showDivider = true)
                    FactRow(Icons.Filled.CloudOff, stringResource(R.string.export_excluded_t), subtitle = stringResource(R.string.export_excluded_b), showDivider = true)
                    FactRow(Icons.Filled.Share, stringResource(R.string.export_share_t), subtitle = stringResource(R.string.export_share_b))
                    Spacer(modifier = Modifier.height(12.dp))
                    BentoButton(
                        text = if (state.isBusy) {
                            stringResource(R.string.settings_preparing)
                        } else {
                            stringResource(R.string.settings_prepare_export)
                        },
                        onClick = { viewModel.exportData() },
                        enabled = !state.isBusy
                    )
                    val readyFile = state.exportFile
                    if (readyFile != null) {
                        Spacer(modifier = Modifier.height(12.dp))
                        FactRow(
                            icon = Icons.Filled.CheckCircle,
                            title = stringResource(
                                R.string.settings_export_ready_line,
                                readyFile.name,
                                formatFileSize(state.exportSizeBytes)
                            )
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        BentoButton(
                            text = stringResource(R.string.settings_share_export),
                            containerColor = BentoMustard,
                            contentColor = BentoMustardInk,
                            onClick = {
                                // No app to share to (or the file is
                                // gone) must say so, not crash.
                                runCatching {
                                    val uri = FileProvider.getUriForFile(
                                        context,
                                        "com.barsentinel.fileprovider",
                                        readyFile
                                    )
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "application/json"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        // ClipData carries the URI grant
                                        // to the chooser's chosen app;
                                        // EXTRA_STREAM alone loses it
                                        // on some Android versions.
                                        clipData = ClipData.newRawUri(
                                            "BarSentinel export", uri
                                        )
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(
                                        Intent.createChooser(
                                            shareIntent,
                                            context.getString(R.string.settings_share_export)
                                        )
                                    )
                                }.onFailure { viewModel.showExportShareFailed() }
                            },
                            enabled = !state.isBusy
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        BentoButton(
                            text = stringResource(R.string.you_export_delete_cached),
                            containerColor = BentoSlate,
                            contentColor = BentoOnTile,
                            onClick = { viewModel.deleteCachedExport() },
                            enabled = !state.isBusy
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(20.dp))

            // APP
            EyebrowLabel(stringResource(R.string.you_section_app))
            Spacer(modifier = Modifier.height(8.dp))
            BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                YouRow(
                    icon = Icons.Filled.Language,
                    title = stringResource(R.string.settings_language),
                    value = if (expandedRow == ROW_LANGUAGE) {
                        null
                    } else if (state.language == "bn") {
                        stringResource(R.string.settings_language_bn)
                    } else {
                        stringResource(R.string.settings_language_en)
                    },
                    expanded = expandedRow == ROW_LANGUAGE,
                    onClick = { toggle(ROW_LANGUAGE) }
                )
                if (expandedRow == ROW_LANGUAGE) {
                    Spacer(modifier = Modifier.height(12.dp))
                    ChoiceChips(
                        options = listOf(
                            "en" to stringResource(R.string.settings_language_en),
                            "bn" to stringResource(R.string.settings_language_bn)
                        ),
                        selected = state.language,
                        enabled = !state.isBusy,
                        onSelect = { code ->
                            viewModel.setLanguage(code)
                            // MainActivity is a plain ComponentActivity, so
                            // recreate explicitly to re-read resources.
                            (context as? Activity)?.recreate()
                        }
                    )
                }
            }
            Spacer(modifier = Modifier.height(20.dp))

            // Sign out and delete: red rows at the very bottom.
            BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                YouDestructiveRow(
                    icon = Icons.Filled.ExitToApp,
                    title = stringResource(R.string.settings_sign_out),
                    enabled = !state.isBusy,
                    onClick = { showSignOutConfirm = true }
                )
                YouDivider()
                YouDestructiveRow(
                    icon = Icons.Filled.Delete,
                    title = stringResource(R.string.you_delete_account),
                    enabled = !state.isBusy,
                    onClick = { showDeleteConfirm = true }
                )
                if (state.localWipeFailed) {
                    Spacer(modifier = Modifier.height(12.dp))
                    DisclosureRow(icon = Icons.Filled.Info, text = stringResource(R.string.pending_wipe_body))
                    Spacer(modifier = Modifier.height(12.dp))
                    BentoButton(
                        text = if (state.isBusy) {
                            stringResource(R.string.settings_deleting)
                        } else {
                            stringResource(R.string.pending_wipe_retry)
                        },
                        onClick = { viewModel.retryLocalWipe() },
                        enabled = !state.isBusy,
                        containerColor = BentoSlate,
                        contentColor = BentoOnTile
                    )
                }
                if (state.deleteAccountFailed) {
                    Spacer(modifier = Modifier.height(12.dp))
                    DisclosureRow(icon = Icons.Filled.Info, text = stringResource(R.string.settings_account_still_there))
                    Spacer(modifier = Modifier.height(12.dp))
                    BentoButton(
                        text = if (state.isBusy) {
                            stringResource(R.string.settings_deleting)
                        } else {
                            stringResource(R.string.settings_delete_local_only)
                        },
                        onClick = { viewModel.deleteLocalDataOnly() },
                        enabled = !state.isBusy,
                        containerColor = BentoSlate,
                        contentColor = BentoOnTile
                    )
                }
            }
            if (state.isBusy) {
                Spacer(modifier = Modifier.height(12.dp))
                LoadingRow(stringResource(R.string.common_loading))
            }
        }
    }

    val pendingDelete = contactPendingDelete
    if (pendingDelete != null) {
        AlertDialog(
            modifier = Modifier.safeDrawingPadding().imePadding(),
            properties = DialogProperties(decorFitsSystemWindows = false),
            onDismissRequest = { contactPendingDelete = null },
            containerColor = BentoSurface,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    stringResource(R.string.settings_remove_title, pendingDelete.name),
                    color = TextPrimary
                )
            },
            text = {
                Text(stringResource(R.string.settings_remove_body), color = TextSecondary)
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteContact(pendingDelete.id)
                        contactPendingDelete = null
                    }
                ) { Text(stringResource(R.string.settings_remove), color = DangerText, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { contactPendingDelete = null }) {
                    Text(stringResource(R.string.settings_keep), color = TextSecondary, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    if (showSignOutConfirm) {
        AlertDialog(
            modifier = Modifier.safeDrawingPadding().imePadding(),
            properties = DialogProperties(decorFitsSystemWindows = false),
            // While cleanup runs the dialog stays: dismissing it would
            // hide that sign-out is still working.
            onDismissRequest = {
                if (!state.isSigningOut) {
                    showSignOutConfirm = false
                    viewModel.dismissSignOutWarning()
                }
            },
            containerColor = BentoSurface,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(stringResource(R.string.you_sign_out_title), color = TextPrimary)
            },
            text = {
                if (state.isSigningOut) {
                    LoadingRow(stringResource(R.string.you_signing_out))
                } else if (state.signOutCleanupFailed) {
                    Text(
                        stringResource(R.string.you_sign_out_cleanup_failed),
                        color = TextSecondary
                    )
                } else {
                    Text(stringResource(R.string.you_sign_out_body), color = TextSecondary)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.signOut(
                            onSignOut,
                            force = state.signOutCleanupFailed
                        )
                    },
                    enabled = !state.isSigningOut
                ) {
                    Text(
                        stringResource(
                            if (state.signOutCleanupFailed) {
                                R.string.you_sign_out_anyway
                            } else {
                                R.string.settings_sign_out
                            }
                        ),
                        color = DangerText,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showSignOutConfirm = false
                        viewModel.dismissSignOutWarning()
                    },
                    enabled = !state.isSigningOut
                ) {
                    Text(stringResource(R.string.common_cancel), color = TextSecondary, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            modifier = Modifier.safeDrawingPadding().imePadding(),
            properties = DialogProperties(decorFitsSystemWindows = false),
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = BentoSurface,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(stringResource(R.string.settings_delete_title), color = TextPrimary)
            },
            text = {
                Column {
                    FactRow(Icons.Filled.Smartphone, stringResource(R.string.delete_phone_t), subtitle = stringResource(R.string.delete_phone_b), showDivider = true)
                    FactRow(Icons.Filled.CloudOff, stringResource(R.string.delete_cloud_t), subtitle = stringResource(R.string.delete_cloud_b), showDivider = true)
                    FactRow(Icons.Filled.WarningAmber, stringResource(R.string.delete_undo_t))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        viewModel.confirmDelete()
                    }
                ) { Text(stringResource(R.string.settings_delete_everything), color = DangerText, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(R.string.settings_keep_data), color = TextSecondary, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    if (state.deleteNeedsPassword) {
        AlertDialog(
            modifier = Modifier.safeDrawingPadding().imePadding(),
            properties = DialogProperties(decorFitsSystemWindows = false),
            onDismissRequest = {
                deletePassword = ""
                viewModel.dismissDeletePassword()
            },
            containerColor = BentoSurface,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(stringResource(R.string.you_delete_password_title), color = TextPrimary)
            },
            text = {
                Column {
                    Text(
                        stringResource(R.string.you_delete_password_body),
                        color = TextSecondary
                    )
                    val deleteError = state.error
                    if (deleteError != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        MessageRow(
                            icon = Icons.Filled.WarningAmber,
                            title = deleteError.resolve(),
                            containerColor = BentoBrickSoft,
                            contentColor = BentoInk
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = deletePassword,
                        onValueChange = { deletePassword = it },
                        label = {
                            Text(
                                stringResource(R.string.auth_password_label),
                                color = TextMuted, fontSize = 14.sp, lineHeight = 20.sp
                            )
                        },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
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
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val password = deletePassword
                        deletePassword = ""
                        viewModel.confirmDelete(password)
                    },
                    enabled = deletePassword.isNotEmpty() && !state.isBusy
                ) {
                    Text(
                        stringResource(R.string.settings_delete_everything),
                        color = DangerText,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        deletePassword = ""
                        viewModel.dismissDeletePassword()
                    },
                    enabled = !state.isBusy
                ) {
                    Text(stringResource(R.string.common_cancel), color = TextSecondary, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

private const val ROW_CONTACTS = "contacts"
private const val ROW_INTERVAL = "interval"
private const val ROW_SOS_CONFIRMATION = "sos_confirmation"
private const val ROW_SOS_WINDOW = "sos_window"
private const val ROW_EXPORT = "export"
private const val ROW_LANGUAGE = "language"

/** Settings toggle row: icon chip, title, and a real Switch. */
@Composable
private fun YouSwitchRow(
    icon: ImageVector,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BentoIconChip(
            icon = icon,
            containerColor = BentoTealSoft,
            contentColor = BentoTeal
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            title,
            color = BentoInk,
            fontSize = 15.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.semantics { contentDescription = title },
            colors = SwitchDefaults.colors(
                checkedThumbColor = BentoOnTile,
                checkedTrackColor = BentoTeal,
                checkedBorderColor = BentoTeal,
                uncheckedThumbColor = BentoOnTile,
                uncheckedTrackColor = BentoBorder,
                uncheckedBorderColor = BentoBorder
            )
        )
    }
}

/** Grouped settings row: icon chip, title, current value, chevron. */
@Composable
private fun YouRow(
    icon: ImageVector,
    title: String,
    value: String?,
    expanded: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = Color.Transparent,
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BentoIconChip(
                icon = icon,
                containerColor = BentoTealSoft,
                contentColor = BentoTeal
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                title,
                color = BentoInk,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (value != null) {
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    value,
                    color = TextMuted,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    // Cap: a long value ellipsises instead of
                    // crushing the row title at 200% font.
                    modifier = Modifier.widthIn(max = 150.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Icon(
                if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = TextFaint
            )
        }
    }
}

@Composable
private fun YouDestructiveRow(
    icon: ImageVector,
    title: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Surface(
        color = Color.Transparent,
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BentoIconChip(
                icon = icon,
                containerColor = BentoBrickSoft,
                contentColor = DangerText
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                title,
                color = DangerText,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun YouDivider() {
    Spacer(modifier = Modifier.height(8.dp))
    HorizontalDivider(color = BentoBorder)
    Spacer(modifier = Modifier.height(8.dp))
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
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        // One radio group: screen readers announce "selected, radio
        // button" per chip instead of plain buttons.
        modifier = Modifier.selectableGroup()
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
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .selectable(
                        selected = isSelected,
                        enabled = enabled,
                        role = Role.RadioButton,
                        onClick = { onSelect(value) }
                    )
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        label,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        color = if (isSelected) BentoOnTile else TextPrimary,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun YouTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    keyboardType: KeyboardType = KeyboardType.Text
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, color = TextMuted, fontSize = 14.sp, lineHeight = 20.sp) },
        placeholder = { Text(placeholder, color = TextFaint, fontSize = 14.sp, lineHeight = 20.sp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary,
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
