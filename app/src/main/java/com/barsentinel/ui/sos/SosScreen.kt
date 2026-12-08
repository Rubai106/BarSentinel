package com.barsentinel.ui.sos
import com.barsentinel.ui.resolve
import com.barsentinel.ui.engagementLabel
import com.barsentinel.ui.UiMessage
import com.barsentinel.R
import androidx.compose.ui.res.stringResource

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.room.withTransaction
import com.barsentinel.BarSentinelApp
import com.barsentinel.data.buddy.BuddyRepository
import com.barsentinel.data.evidence.EvidenceStore
import com.barsentinel.data.local.BarSentinelDatabase
import com.barsentinel.data.local.ChainHeadAnchor
import com.barsentinel.data.local.ContactDao
import com.barsentinel.data.local.EnvelopeDao
import com.barsentinel.data.local.EnvelopeEntity
import com.barsentinel.data.local.EvidenceDao
import com.barsentinel.data.local.EvidenceItemEntity
import com.barsentinel.data.local.OutboxDao
import com.barsentinel.data.local.TimelineWriter
import com.barsentinel.data.local.UserDao
import com.barsentinel.data.auth.AuthRepository
import com.barsentinel.data.settings.SettingsStore
import com.barsentinel.data.sos.SosAudioRecorder
import com.barsentinel.data.sos.SosSender
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.buddy.EnvelopeMirror
import com.barsentinel.domain.buddy.PhoneNormalization
import com.barsentinel.domain.envelope.EnvelopeLifecycle
import com.barsentinel.domain.evidence.EvidenceHash
import com.barsentinel.domain.sos.AudioRecording
import com.barsentinel.domain.sos.AudioStopReason
import com.barsentinel.domain.sos.SmsOutbox
import com.barsentinel.domain.sos.SosMachine
import com.barsentinel.domain.sos.SosPhase
import com.barsentinel.domain.sos.SosRecipient
import com.barsentinel.domain.sos.resolveSosRecipients
import com.barsentinel.domain.timeline.TimelineChain
import com.barsentinel.ui.vault.formatTime
import com.barsentinel.ui.components.GlassColumnCard
import com.barsentinel.ui.components.GoldButton
import com.barsentinel.ui.theme.Danger
import com.barsentinel.ui.theme.DangerText
import com.barsentinel.ui.theme.Navy500
import com.barsentinel.ui.theme.Navy700
import com.barsentinel.ui.theme.Navy800
import com.barsentinel.ui.theme.Navy900
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

/** Device-auth readiness, checked on the screen with BiometricManager. */
enum class LockState {
    UNKNOWN,
    READY,
    NONE_ENROLLED,
    NO_HARDWARE,
    UNAVAILABLE
}

/** SOS categories offered on the screen. */
val SOS_CATEGORIES = listOf(
    "Unsafe" to R.string.sos_category_unsafe,
    "Medical" to R.string.sos_category_medical,
    "Other" to R.string.sos_category_other
)

data class SosUiState(
    val envelope: EnvelopeEntity? = null,
    val buddyName: String? = null,
    val category: String = "Unsafe",
    val phase: SosPhase = SosPhase.IDLE,
    val holdProgress: Float = 0f,
    /** Seconds left in the cancel window while ARMED. */
    val cancelSecondsRemaining: Int = 0,
    val lockState: LockState = LockState.UNKNOWN,
    /** Null until the permission state has been checked. */
    val smsPermissionGranted: Boolean? = null,
    val locationPermissionGranted: Boolean? = null,
    /** Microphone, for SOS audio. Null until checked. */
    val audioPermissionGranted: Boolean? = null,
    /** True while SOS audio is recording. */
    val isRecordingAudio: Boolean = false,
    /** True when SOS fired but audio could not be recorded. */
    val audioUnavailable: Boolean = false,
    /** True once the SOS audio has been saved to the vault. */
    val audioSaved: Boolean = false,
    /** True once the user has answered the permission request at least once. */
    val permissionRequested: Boolean = false,
    /** Per-recipient SMS outbox state for this envelope: queued / sent / failed. Empty until SOS has fired. */
    val smsQueue: List<SmsQueueItem> = emptyList(),
    /** True while the biometric prompt should be showing. */
    val authRequested: Boolean = false,
    val isBusy: Boolean = false,
    val confirmation: UiMessage? = null,
    val error: UiMessage? = null,
    val isLoading: Boolean = true
)

/** One SOS text in the outbox: queued is never shown as sent. */
data class SmsQueueItem(val recipientPhone: String, val state: String, val attempts: Int)

/**
 * SOS (Feature 2). The flow is: hold 3 seconds -> device-auth gate ->
 * cancel window (length from Settings) -> send one SMS per recipient
 * from this phone, with a fresh location fix when one can be had.
 *
 * Cancelling during the window sends nothing and records nothing.
 * The mirror update is best effort: a Firestore failure never blocks
 * the local timeline record. The envelope's Room status is not changed
 * here — EnvelopeLifecycle defines no LIVE -> ESCALATING transition,
 * and the SOS record lives in the timeline and the mirror.
 */
class SosViewModel(
    private val database: BarSentinelDatabase,
    private val envelopeDao: EnvelopeDao,
    private val contactDao: ContactDao,
    private val userDao: UserDao,
    private val evidenceDao: EvidenceDao,
    private val appContext: Context,
    private val timelineWriter: TimelineWriter,
    private val chainHeadAnchor: ChainHeadAnchor?,
    private val buddyRepository: BuddyRepository,
    private val authRepository: AuthRepository,
    private val settingsStore: SettingsStore,
    private val sosSender: SosSender,
    private val outboxDao: OutboxDao
) : ViewModel() {

    private val machine = SosMachine(windowSeconds = settingsStore.sosWindowSeconds)

    private val _state = MutableStateFlow(SosUiState())
    val state: StateFlow<SosUiState> = _state.asStateFlow()

    private var holdJob: Job? = null
    private var holdTickerJob: Job? = null
    private var countdownJob: Job? = null
    private var queueJob: Job? = null

    // SOS audio (completion build, job-list #13). The recorder writes to a
    // temp file first; only a finished recording is copied into the vault
    // through EvidenceStore, hashed at capture and logged exactly like
    // other vault evidence.
    private val audioRecording = AudioRecording()
    private val audioRecorder = SosAudioRecorder()
    private val evidenceDir = File(appContext.filesDir, "evidence")
    private var audioTempFile: File? = null
    private var audioRecordingId: String? = null
    private var audioEnvelopeId: String? = null

    init {
        viewModelScope.launch {
            envelopeDao.getLatestVersions().collect { versions ->
                val live = versions.firstOrNull { envelope ->
                    envelope.status == EnvelopeLifecycle.LIVE
                }
                val currentEnvelope = _state.value.envelope
                // Only a LIVE envelope replaces the one in flight: once SOS
                // fires the envelope becomes ESCALATING, so a later emission
                // has no LIVE envelope — clearing it here would blank the
                // screen mid-flow.
                if (live != null) {
                    _state.update { it.copy(envelope = live, isLoading = false) }
                    if (live.id != currentEnvelope?.id) {
                        loadBuddy(live)
                        observeQueue(live.id)
                    }
                } else {
                    _state.update { it.copy(isLoading = false) }
                }
            }
        }
    }

    private fun loadBuddy(envelope: EnvelopeEntity) {
        viewModelScope.launch {
            val buddy = envelope.buddyId?.let { buddyId -> contactDao.getById(buddyId) }
            _state.update { it.copy(buddyName = buddy?.name) }
        }
    }

    /** Watches this envelope's SMS outbox rows, so queued / sent / failed is visible on screen. */
    private fun observeQueue(envelopeId: String) {
        queueJob?.cancel()
        queueJob = viewModelScope.launch {
            outboxDao.observeByEnvelope(envelopeId).collect { rows ->
                _state.update { state ->
                    state.copy(
                        smsQueue = rows.map { row ->
                            SmsQueueItem(
                                recipientPhone = row.recipientPhone,
                                state = row.state,
                                attempts = row.channelAttempts
                            )
                        }
                    )
                }
            }
        }
    }

    fun setLockState(lockState: LockState) {
        _state.update { it.copy(lockState = lockState) }
    }

    fun onPermissionsResult(smsGranted: Boolean, locationGranted: Boolean, audioGranted: Boolean) {
        _state.update {
            it.copy(
                smsPermissionGranted = smsGranted,
                locationPermissionGranted = locationGranted,
                audioPermissionGranted = audioGranted,
                permissionRequested = true
            )
        }
    }

    /** The once-on-open check: records the state without counting as the user having answered. */
    fun setInitialPermissions(smsGranted: Boolean, locationGranted: Boolean, audioGranted: Boolean) {
        _state.update {
            it.copy(
                smsPermissionGranted = smsGranted,
                locationPermissionGranted = locationGranted,
                audioPermissionGranted = audioGranted
            )
        }
    }

    /** The microphone-only request answered: audio starts only from a confirmed SOS. */
    fun onAudioPermissionResult(granted: Boolean) {
        _state.update { it.copy(audioPermissionGranted = granted) }
    }

    fun setCategory(category: String) {
        val currentPhase = _state.value.phase
        if (currentPhase != SosPhase.IDLE) return
        _state.update { it.copy(category = category) }
    }

    /** The hold button is pressed. Starts the 3-second hold; only from IDLE with a live envelope. */
    fun holdStarted() {
        val currentState = _state.value
        val currentEnvelope = currentState.envelope
        if (currentEnvelope == null) return
        if (currentState.lockState != LockState.READY) return
        if (currentState.smsPermissionGranted != true) return
        if (currentState.isBusy || currentState.phase != SosPhase.IDLE) return
        if (!machine.startHold(System.currentTimeMillis())) return
        _state.update { it.copy(phase = SosPhase.HOLDING, holdProgress = 0f, error = null, confirmation = null) }
        holdTickerJob?.cancel()
        holdTickerJob = viewModelScope.launch {
            while (machine.phase == SosPhase.HOLDING) {
                val progress = machine.holdProgress(System.currentTimeMillis())
                _state.update { it.copy(holdProgress = progress) }
                delay(100L)
            }
        }
        holdJob?.cancel()
        holdJob = viewModelScope.launch {
            delay(SosMachine.HOLD_MILLIS)
            if (machine.completeHold(System.currentTimeMillis())) {
                _state.update {
                    it.copy(phase = SosPhase.AUTHENTICATING, holdProgress = 1f, authRequested = true)
                }
            }
        }
    }

    /** The hold button is released before the 3 seconds are up: back to IDLE, nothing armed. */
    fun holdReleased() {
        holdJob?.cancel()
        holdTickerJob?.cancel()
        if (machine.releaseHold()) {
            _state.update { it.copy(phase = SosPhase.IDLE, holdProgress = 0f) }
        }
    }

    /** The screen has launched the biometric prompt; clear the request flag. */
    fun authPromptLaunched() {
        _state.update { it.copy(authRequested = false) }
    }

    /** Device auth succeeded: arm SOS and start the cancel countdown. */
    fun authSucceeded() {
        val now = System.currentTimeMillis()
        if (!machine.authSucceeded(now)) return
        _state.update {
            it.copy(
                phase = SosPhase.ARMED,
                cancelSecondsRemaining = machine.windowSeconds,
                authRequested = false
            )
        }
        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            while (machine.phase == SosPhase.ARMED) {
                val remainingMillis = machine.cancelWindowRemainingMillis(System.currentTimeMillis())
                val remainingSeconds = ((remainingMillis + 999L) / 1_000L).toInt()
                _state.update { it.copy(cancelSecondsRemaining = remainingSeconds) }
                if (machine.windowExpired(System.currentTimeMillis())) break
                delay(250L)
            }
            if (machine.phase == SosPhase.ARMED) {
                sendSos()
            }
        }
    }

    /** Device auth failed, errored, or was cancelled: back to IDLE, nothing sent. */
    fun authFailed() {
        if (!machine.authFailed()) return
        _state.update {
            it.copy(
                phase = SosPhase.IDLE,
                holdProgress = 0f,
                authRequested = false,
                error = UiMessage.Res(R.string.sos_auth_failed)
            )
        }
    }

    /** Cancel during the window: nothing is sent and nothing is recorded. */
    fun cancelSos() {
        countdownJob?.cancel()
        if (!machine.cancel()) return
        // Defensive: recording only starts once SOS is confirmed, so it
        // cannot be running while ARMED — but a recording that somehow is
        // running must stop, and a cancelled SOS discards its audio.
        stopAudioRecording(AudioStopReason.SOS_CANCELLED)
        _state.update {
            it.copy(
                phase = SosPhase.CANCELLED,
                cancelSecondsRemaining = 0,
                confirmation = UiMessage.Res(R.string.sos_cancelled)
            )
        }
    }

    /** The window expired while ARMED: send, record, mirror. */
    private fun sendSos() {
        val currentState = _state.value
        val currentEnvelope = currentState.envelope
        if (currentEnvelope == null) return
        if (machine.phase != SosPhase.ARMED) return
        if (currentState.smsPermissionGranted != true) {
            // Permission was revoked after arming: do not send, do not record.
            countdownJob?.cancel()
            if (machine.cancel()) {
                _state.update {
                    it.copy(
                        phase = SosPhase.CANCELLED,
                        confirmation = UiMessage.Res(R.string.sos_no_permission)
                    )
                }
            }
            return
        }
        _state.update { it.copy(isBusy = true, error = null, confirmation = null) }
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val signedInUser = authRepository.currentUser()
            val advocateUid = signedInUser?.uid ?: currentEnvelope.ownerId
            val advocateName = when {
                signedInUser?.displayName?.isNotBlank() == true -> signedInUser.displayName
                signedInUser != null -> userDao.getById(signedInUser.uid)?.displayName ?: "Advocate"
                else -> "Advocate"
            }
            val buddy = currentEnvelope.buddyId?.let { buddyId -> contactDao.getById(buddyId) }
            val trustedContacts = contactDao.getAll().first()
            val trustedRecipients = trustedContacts.map { contact ->
                SosRecipient(name = contact.name, phoneNormalized = contact.phone)
            }
            val recipients = resolveSosRecipients(buddy?.name, buddy?.phone, trustedRecipients)
            val category = _state.value.category
            val result = runCatching {
                sosSender.sendSos(advocateName, category, recipients, envelopeId = currentEnvelope.id)
            }.getOrElse { error ->
                // The send itself failed: leave ARMED, or the screen would
                // sit on "Sending in 0 seconds" with no countdown running.
                machine.cancel()
                _state.update {
                    it.copy(
                        isBusy = false,
                        phase = SosPhase.CANCELLED,
                        error = UiMessage.Res(
                            R.string.sos_send_failed_reason,
                            listOf(error.message ?: "unknown error")
                        )
                    )
                }
                return@launch
            }
            val locationNote = if (result.location == null) "; location unavailable" else ""
            val detail = "SOS $category: ${result.sentCount} of ${result.attemptedCount} texts sent$locationNote"
            // Local record first: the timeline is the record of what this phone did.
            // The status change and the timeline event are one Room transaction:
            // an SOS that leaves the envelope LIVE with an SOS event (or the
            // reverse) would be a half-recorded alert.
            val recordResult = runCatching {
                val event = database.withTransaction {
                    envelopeDao.update(currentEnvelope.copy(status = EnvelopeLifecycle.ESCALATING))
                    timelineWriter.recordEvent(
                        envelopeId = currentEnvelope.id,
                        eventType = TimelineChain.SOS,
                        canonicalPayload = TimelineChain.statusPayload(
                            EnvelopeLifecycle.ESCALATING, detail
                        ),
                        timestampEpochMillis = now
                    )
                }
                chainHeadAnchor?.put(event.envelopeId, event.sequence, event.eventHash)
            }
            // Mirror, best effort: a Firestore failure never blocks the local record.
            runCatching {
                val existingMirror = buddyRepository.observeMirror(currentEnvelope.id).first()
                val mirror = if (existingMirror != null) {
                    existingMirror.copy(
                        status = EnvelopeLifecycle.ESCALATING,
                        sosAtEpochMillis = now,
                        sosCategory = category,
                        lastKnownLat = result.location?.latitude,
                        lastKnownLng = result.location?.longitude,
                        updatedAtEpochMillis = now
                    )
                } else {
                    EnvelopeMirror(
                        envelopeId = currentEnvelope.id,
                        advocateUid = advocateUid,
                        buddyUid = null,
                        status = EnvelopeLifecycle.ESCALATING,
                        sosAtEpochMillis = now,
                        sosCategory = category,
                        lastKnownLat = result.location?.latitude,
                        lastKnownLng = result.location?.longitude,
                        advocatePhone = signedInUser?.let { userDao.getById(it.uid)?.phone }
                            ?.takeIf { it.isNotBlank() },
                        trustedContactPhone = trustedContacts
                            .filter { it.phone.isNotBlank() }
                            .firstOrNull { contact ->
                                PhoneNormalization.normalize(contact.phone) !=
                                    PhoneNormalization.normalize(buddy?.phone ?: "")
                            }?.phone,
                        updatedAtEpochMillis = now
                    )
                }
                buddyRepository.updateMirror(mirror)
            }
            machine.markSent()
            // SOS is confirmed: start audio recording. The 3-second hold
            // above is untouched — this only runs after SOS has fired.
            startAudioRecording(currentEnvelope.id)
            val sentCount = result.sentCount
            val attemptedCount = result.attemptedCount
            val confirmation: UiMessage = when {
                attemptedCount == 0 -> UiMessage.Res(R.string.sos_no_contacts)
                sentCount == attemptedCount && sentCount == 1 -> UiMessage.Res(R.string.sos_alert_sent_one)
                sentCount == attemptedCount -> UiMessage.Res(
                    R.string.sos_alert_sent_many,
                    listOf(sentCount)
                )
                sentCount == 0 && result.queuedCount > 0 -> UiMessage.Res(
                    R.string.smsqueue_queued_count,
                    listOf(result.queuedCount, result.attemptedCount)
                )
                sentCount == 0 -> UiMessage.Res(R.string.sos_alert_failed)
                else -> UiMessage.Res(
                    R.string.sos_alert_partial,
                    listOf(sentCount, attemptedCount, attemptedCount - sentCount)
                )
            }
            _state.update {
                it.copy(
                    isBusy = false,
                    phase = SosPhase.SENT,
                    // The collect above no longer delivers this envelope once
                    // it stops being LIVE, so keep the state in step here.
                    envelope = currentEnvelope.copy(status = EnvelopeLifecycle.ESCALATING),
                    confirmation = confirmation,
                    error = if (recordResult.isFailure) {
                        UiMessage.Res(R.string.sos_record_failed)
                    } else {
                        null
                    }
                )
            }
        }
    }

    /**
     * Starts SOS audio recording. Only called once SOS is confirmed
     * (machine SENT): the AudioRecording state machine refuses to start
     * from anything else, so audio can never record outside SOS. Needs
     * the microphone permission; without it SOS still works, audio just
     * does not record, and the screen says so.
     */
    private fun startAudioRecording(envelopeId: String) {
        if (_state.value.audioPermissionGranted != true) {
            _state.update { it.copy(audioUnavailable = true) }
            return
        }
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        if (!audioRecording.start(
                sosConfirmed = machine.phase == SosPhase.SENT,
                envelopeId = envelopeId,
                nowEpochMillis = now,
                nonce = id.take(8)
            )
        ) {
            _state.update { it.copy(audioUnavailable = true) }
            return
        }
        val tempFile = File(appContext.cacheDir, audioRecording.fileName ?: "sos-audio-$id.m4a")
        if (!audioRecorder.start(tempFile)) {
            audioRecording.stop(AudioStopReason.SOS_CANCELLED)
            audioRecording.reset()
            _state.update { it.copy(audioUnavailable = true) }
            return
        }
        audioTempFile = tempFile
        audioRecordingId = id
        audioEnvelopeId = envelopeId
        _state.update { it.copy(isRecordingAudio = true, audioUnavailable = false) }
    }

    /**
     * Stops SOS audio. User stop and envelope close save the recording
     * into the vault — same flow as other evidence: EvidenceStore file,
     * SHA-256 at capture, access log, linked to the envelope. A cancelled
     * SOS discards it. No-op when nothing is recording.
     */
    fun stopAudioRecording(reason: AudioStopReason) {
        if (!audioRecording.stop(reason)) return
        val tempFile = audioTempFile
        audioTempFile = null
        val recordedFile = audioRecorder.stop()
        _state.update { it.copy(isRecordingAudio = false) }
        if (!audioRecording.shouldSave(reason) || tempFile == null || recordedFile == null) {
            tempFile?.delete()
            audioRecording.reset()
            return
        }
        val id = audioRecordingId ?: return
        val envelopeId = audioEnvelopeId ?: return
        viewModelScope.launch {
            runCatching {
                val bytes = EvidenceStore.readBytes(tempFile)
                if (bytes.isEmpty()) return@runCatching
                val file = EvidenceStore.saveEvidenceFile(
                    evidenceDir, id, bytes, AudioRecording.AUDIO_EXTENSION
                )
                val now = System.currentTimeMillis()
                evidenceDao.insert(
                    EvidenceItemEntity(
                        id = id,
                        envelopeId = envelopeId,
                        type = "AUDIO",
                        fileReference = file.name,
                        sha256 = EvidenceHash.sha256Hex(bytes),
                        capturedAtEpochMillis = now,
                        accessLogReference = "Captured ${formatTime(now)} — SOS audio"
                    )
                )
                _state.update { it.copy(audioSaved = true) }
            }.onFailure {
                _state.update { it.copy(audioUnavailable = true) }
            }
            tempFile.delete()
            audioRecording.reset()
        }
    }

    override fun onCleared() {
        // The screen is gone: never leave the microphone running. The
        // vault save needs a live scope, so a recording cut off here is
        // discarded, not saved — leaving the screen normally stops and
        // saves it first (see the screen's DisposableEffect).
        if (audioRecorder.isRecording) {
            audioRecorder.release()
            audioTempFile?.delete()
            audioTempFile = null
        }
        super.onCleared()
    }

    /** After SENT or CANCELLED, allow a fresh SOS. */
    fun reset() {
        if (!machine.reset()) return
        _state.update {
            it.copy(
                phase = SosPhase.IDLE,
                holdProgress = 0f,
                cancelSecondsRemaining = 0,
                confirmation = null,
                error = null
            )
        }
    }
}

class SosViewModelFactory(
    private val container: AppContainer,
    private val appContext: Context
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(SosViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return SosViewModel(
            database = container.database,
            envelopeDao = container.envelopeDao,
            contactDao = container.contactDao,
            userDao = container.userDao,
            evidenceDao = container.evidenceDao,
            appContext = appContext,
            timelineWriter = TimelineWriter(container.timelineDao),
            chainHeadAnchor = container.chainHeadAnchor,
            buddyRepository = container.buddyRepository,
            authRepository = container.authRepository,
            settingsStore = container.settingsStore,
            sosSender = SosSender(appContext, container.outboxDao),
            outboxDao = container.outboxDao
        ) as T
    }
}

/**
 * SOS screen (Feature 2). Takes navigation callbacks as parameters —
 * the coordinator wires it into NavGraph. Route "sos" has no arguments:
 * the screen finds the current LIVE envelope itself.
 *
 * Honest copy throughout: SMS delivery is not guaranteed, 999 opens
 * the dialler and does not call by itself, and no emergency-service
 * response is promised.
 */
@Composable
fun SosScreen(
    onBack: () -> Unit,
    onStartEnvelope: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as BarSentinelApp
    val viewModel: SosViewModel = viewModel(
        factory = SosViewModelFactory(app.container, context.applicationContext)
    )
    val state by viewModel.state.collectAsState()
    val stateValue = state
    val envelope = stateValue.envelope
    val phase = stateValue.phase
    val lockState = stateValue.lockState
    val smsGranted = stateValue.smsPermissionGranted
    val authRequested = stateValue.authRequested

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val smsResult = results[Manifest.permission.SEND_SMS] == true
        val locationResult = results[Manifest.permission.ACCESS_FINE_LOCATION] == true
        val audioResult = results[Manifest.permission.RECORD_AUDIO] == true
        viewModel.onPermissionsResult(smsResult, locationResult, audioResult)
    }

    // Microphone on its own: asked when texting is already allowed but
    // the mic is not, so SOS audio is not silently missing.
    val audioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onAudioPermissionResult(granted)
    }

    // Leaving the screen closes the envelope for audio: stop the
    // recording and save it to the vault.
    DisposableEffect(Unit) {
        onDispose { viewModel.stopAudioRecording(AudioStopReason.ENVELOPE_CLOSED) }
    }

    // Device-auth readiness, checked once when the screen opens.
    LaunchedEffect(Unit) {
        val checkedLockState = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            // The platform prompt the gate uses needs API 28+.
            LockState.UNAVAILABLE
        } else {
            val biometricManager = BiometricManager.from(context)
            val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
            when (biometricManager.canAuthenticate(authenticators)) {
                BiometricManager.BIOMETRIC_SUCCESS -> LockState.READY
                BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> LockState.NONE_ENROLLED
                BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE,
                BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> LockState.NO_HARDWARE
                else -> LockState.UNAVAILABLE
            }
        }
        viewModel.setLockState(checkedLockState)
        val smsCheck = ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) ==
            PackageManager.PERMISSION_GRANTED
        val locationCheck = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val audioCheck = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        viewModel.setInitialPermissions(smsCheck, locationCheck, audioCheck)
    }

    // The biometric prompt, launched when the hold completes and auth is due.
    // The platform prompt, not the androidx one: MainActivity is a plain
    // ComponentActivity, not a FragmentActivity, and the androidx prompt
    // only takes a FragmentActivity or a Fragment. The platform prompt
    // takes any Context and offers the same gate — strong biometrics or
    // the device credential (PIN / pattern / password).
    LaunchedEffect(authRequested) {
        if (!authRequested) return@LaunchedEffect
        viewModel.authPromptLaunched()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            viewModel.authFailed()
            return@LaunchedEffect
        }
        val promptBuilder = BiometricPrompt.Builder(context)
            .setTitle(context.getString(R.string.sos_confirm_title))
            .setSubtitle(context.getString(R.string.sos_confirm_subtitle))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            promptBuilder.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
        } else {
            @Suppress("DEPRECATION")
            promptBuilder.setDeviceCredentialAllowed(true)
        }
        val cancellationSignal = CancellationSignal()
        val prompt = promptBuilder.build()
        prompt.authenticate(
            cancellationSignal,
            ContextCompat.getMainExecutor(context),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(
                    result: BiometricPrompt.AuthenticationResult
                ) {
                    viewModel.authSucceeded()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    viewModel.authFailed()
                }
            }
        )
    }

    fun openDialler() {
        val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:999"))
        context.startActivity(dialIntent)
    }

    fun openSecuritySettings() {
        val settingsIntent = Intent(Settings.ACTION_SECURITY_SETTINGS)
        context.startActivity(settingsIntent)
    }

    fun requestSosPermissions() {
        permissionLauncher.launch(
            arrayOf(
                Manifest.permission.SEND_SMS,
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.RECORD_AUDIO
            )
        )
    }

    val holdEnabled = envelope != null &&
        lockState == LockState.READY &&
        smsGranted == true &&
        !stateValue.isBusy &&
        (phase == SosPhase.IDLE || phase == SosPhase.HOLDING)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Navy700, Navy800, Navy900)))
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            IconButton(onClick = onBack) {
                Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back), tint = TextPrimary)
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp)
                    .padding(bottom = 24.dp)
            ) {
                Text(
                    stringResource(R.string.sos_title),
                    color = TextPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    stringResource(R.string.sos_intro),
                    color = TextSecondary,
                    fontSize = 14.sp
                )
                Spacer(modifier = Modifier.height(18.dp))

                if (stateValue.isLoading) {
                    Text(stringResource(R.string.common_loading), color = TextSecondary, fontSize = 14.sp)
                } else if (envelope == null) {
                    GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            stringResource(R.string.sos_no_live),
                            color = TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            stringResource(R.string.sos_no_live_hint),
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        GoldButton(text = stringResource(R.string.sos_start_envelope), onClick = onStartEnvelope)
                    }
                } else {
                    val liveEnvelope = envelope
                    Text(
                        stringResource(
                            R.string.sos_live_envelope,
                            engagementLabel(liveEnvelope.type),
                            liveEnvelope.areaLabel
                        ),
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                    val buddyName = stateValue.buddyName
                    if (buddyName != null) {
                        Text(
                            stringResource(R.string.sos_buddy, buddyName),
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(18.dp))

                    if (lockState == LockState.NONE_ENROLLED ||
                        lockState == LockState.NO_HARDWARE
                    ) {
                        GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                stringResource(R.string.sos_lock_title),
                                color = TextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                stringResource(R.string.sos_lock_body),
                                color = TextSecondary,
                                fontSize = 13.sp
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            GoldButton(text = stringResource(R.string.sos_open_security), onClick = { openSecuritySettings() })
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                    }

                    if (lockState == LockState.UNAVAILABLE) {
                        GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                stringResource(R.string.sos_auth_unavailable_title),
                                color = TextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                stringResource(R.string.sos_auth_unavailable_body),
                                color = TextSecondary,
                                fontSize = 13.sp
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                    }

                    if (smsGranted == false) {
                        GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                stringResource(R.string.sos_sms_title),
                                color = TextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                if (stateValue.permissionRequested) {
                                    stringResource(R.string.sos_sms_body_off)
                                } else {
                                    stringResource(R.string.sos_sms_body_first)
                                },
                                color = TextSecondary,
                                fontSize = 13.sp
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            GoldButton(
                                text = stringResource(R.string.sos_allow_permissions),
                                onClick = { requestSosPermissions() }
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                    }

                    // Microphone for SOS audio: only asked for once texting
                    // is sorted, so the request stays in context. Without
                    // it SOS still texts — audio just does not record.
                    if (smsGranted == true && stateValue.audioPermissionGranted == false) {
                        GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                stringResource(R.string.sos_audio_permission_title),
                                color = TextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                stringResource(R.string.sos_audio_permission_body),
                                color = TextSecondary,
                                fontSize = 13.sp
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            GoldButton(
                                text = stringResource(R.string.sos_audio_allow),
                                onClick = { audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                    }

                    if (phase == SosPhase.ARMED) {
                        GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                stringResource(R.string.sos_sending_in, stateValue.cancelSecondsRemaining),
                                color = TextPrimary,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.ExtraBold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                stringResource(R.string.sos_sending_hint),
                                color = TextSecondary,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            GoldButton(text = stringResource(R.string.sos_cancel_button), onClick = { viewModel.cancelSos() })
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                    }

                    if (phase == SosPhase.AUTHENTICATING) {
                        Text(
                            stringResource(R.string.sos_confirming),
                            color = TextSecondary,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                    }

                    val confirmation = stateValue.confirmation
                    if (confirmation != null &&
                        (phase == SosPhase.SENT || phase == SosPhase.CANCELLED)
                    ) {
                        GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                confirmation.resolve(),
                                color = TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                stringResource(R.string.sos_sms_not_guaranteed),
                                color = TextSecondary,
                                fontSize = 13.sp
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            GoldButton(text = stringResource(R.string.common_back), onClick = onBack)
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                    }

                    // SMS outbox: queued / sent / failed per recipient.
                    // Queued is never shown as sent.
                    if (phase == SosPhase.SENT && stateValue.smsQueue.isNotEmpty()) {
                        GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                stringResource(R.string.smsqueue_title),
                                color = TextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            for (item in stateValue.smsQueue) {
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    Text(item.recipientPhone, color = TextSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                    Text(
                                        stringResource(
                                            when (item.state) {
                                                SmsOutbox.STATE_SENT, SmsOutbox.STATE_DELIVERED -> R.string.smsqueue_sent
                                                SmsOutbox.STATE_FAILED -> R.string.smsqueue_failed
                                                else -> R.string.smsqueue_queued
                                            }
                                        ),
                                        color = TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                            }
                            if (stateValue.smsQueue.any { it.state == SmsOutbox.STATE_QUEUED }) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(stringResource(R.string.smsqueue_offline_note), color = TextSecondary, fontSize = 13.sp)
                            }
                            if (stateValue.smsQueue.any { it.state == SmsOutbox.STATE_FAILED }) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(stringResource(R.string.smsqueue_failed_note), color = DangerText, fontSize = 13.sp)
                            }
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                    }

                    // SOS audio: a visible indicator while recording, with
                    // a stop button. Recording started when SOS was
                    // confirmed; stopping here saves it to the vault.
                    if (stateValue.isRecordingAudio) {
                        GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(Danger)
                                )
                                Text(
                                    stringResource(R.string.sos_audio_recording),
                                    color = TextPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(50))
                                    .background(Danger)
                                    .clickable {
                                        viewModel.stopAudioRecording(AudioStopReason.USER_STOP)
                                    }
                                    .padding(vertical = 15.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    stringResource(R.string.sos_audio_stop),
                                    color = TextPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                    }

                    if (phase == SosPhase.SENT && stateValue.audioSaved) {
                        Text(
                            stringResource(R.string.sos_audio_saved),
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                    }

                    if (phase == SosPhase.SENT && stateValue.audioUnavailable) {
                        Text(
                            stringResource(R.string.sos_audio_unavailable),
                            color = DangerText,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                    }

                    val error = stateValue.error
                    if (error != null) {
                        Text(
                            error.resolve(),
                            color = DangerText,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                    }

                    if (phase == SosPhase.IDLE || phase == SosPhase.HOLDING) {
                        Text(
                            stringResource(R.string.sos_what_help),
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            for ((category, categoryRes) in SOS_CATEGORIES) {
                                val selectedCategory = stateValue.category == category
                                FilterChip(
                                    selected = selectedCategory,
                                    onClick = { viewModel.setCategory(category) },
                                    enabled = !stateValue.isBusy && phase == SosPhase.IDLE,
                                    label = { Text(stringResource(categoryRes)) }
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(18.dp))

                        // The hold control. No reusable hold button survives
                        // in the codebase (the old one went with the demo
                        // code), so the hold lives here: press and keep
                        // holding for 3 seconds to arm SOS.
                        val holdLabel = if (phase == SosPhase.HOLDING) {
                            stringResource(R.string.sos_keep_holding, (stateValue.holdProgress * 100).toInt())
                        } else {
                            stringResource(R.string.sos_hold_to_arm)
                        }
                        Box(
                            modifier = Modifier
                                .size(220.dp)
                                .align(Alignment.CenterHorizontally)
                                .clip(CircleShape)
                                .background(
                                    if (holdEnabled) Danger else Navy500
                                )
                                .pointerInput(holdEnabled) {
                                    detectTapGestures(
                                        onPress = {
                                            viewModel.holdStarted()
                                            tryAwaitRelease()
                                            viewModel.holdReleased()
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                holdLabel,
                                color = TextPrimary,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.ExtraBold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 24.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        LinearProgressIndicator(
                            progress = { stateValue.holdProgress },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                    }

                    // The 999 dialler is always available: ACTION_DIAL
                    // opens the dialler, it never calls by itself.
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(50))
                            .background(Danger)
                            .clickable { openDialler() }
                            .padding(vertical = 15.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            stringResource(R.string.sos_call_999),
                            color = TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center
                        )
                    }
                    Spacer(modifier = Modifier.height(18.dp))
                    Text(
                        stringResource(R.string.sos_dialler_note),
                        color = TextMuted,
                        fontSize = 12.sp
                    )
                    Text(
                        stringResource(R.string.sos_no_response_promised),
                        color = TextMuted,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}
