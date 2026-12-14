package com.barsentinel.ui.sos

import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.resolve
import com.barsentinel.ui.appLocale
import com.barsentinel.ui.engagementLabel
import com.barsentinel.ui.UiMessage
import com.barsentinel.R
import androidx.compose.ui.res.stringResource

import android.Manifest
import android.app.Activity
import android.app.KeyguardManager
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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import com.barsentinel.ui.components.EyebrowLabel
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Emergency
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Call
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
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
import com.barsentinel.data.sos.SosVideoRecorder
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.buddy.EnvelopeMirror
import com.barsentinel.domain.buddy.PhoneNormalization
import com.barsentinel.domain.envelope.EnvelopeLifecycle
import com.barsentinel.domain.practice.PracticeMode
import com.barsentinel.domain.settings.SosConfirmationMode
import com.barsentinel.domain.sos.AudioRecording
import com.barsentinel.domain.sos.AudioStopReason
import com.barsentinel.domain.sos.VideoRecording
import com.barsentinel.domain.sos.VideoStopReason
import com.barsentinel.domain.sos.SmsOutbox
import com.barsentinel.domain.sos.SosMachine
import com.barsentinel.domain.sos.SosPhase
import com.barsentinel.domain.sos.SosRecipient
import com.barsentinel.domain.sos.resolveSosRecipients
import com.barsentinel.domain.sos.SosMessageTemplate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.barsentinel.domain.timeline.TimelineChain
import com.barsentinel.ui.vault.formatTime
import com.barsentinel.ui.components.BentoCard
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.BentoIconChip
import com.barsentinel.ui.components.BentoPill
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoFaint
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoSlate
import com.barsentinel.ui.theme.BentoSos
import com.barsentinel.ui.theme.BentoSosDeep
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoSurfaceMuted
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealSoft
import com.barsentinel.ui.theme.LocalReducedMotion
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.components.LoadingRow
import com.barsentinel.ui.components.MessageRow
import com.barsentinel.ui.components.FactRow
import com.barsentinel.ui.components.DisclosureRow
import com.barsentinel.ui.components.PracticeBanner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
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
    /** Camera, for SOS video. Null until checked. */
    val cameraPermissionGranted: Boolean? = null,
    /** True while SOS video is recording. */
    val isRecordingVideo: Boolean = false,
    /** True when SOS fired but video could not be recorded. */
    val videoUnavailable: Boolean = false,
    /** True when SOS fired but the camera permission was denied. */
    val videoPermissionDenied: Boolean = false,
    /** True once the SOS video has been saved to the vault. */
    val videoSaved: Boolean = false,
    /** True once the user has answered the permission request at least once. */
    val permissionRequested: Boolean = false,
    val permissionRequestedTypes: Set<String> = emptySet(),
    /** Null until contacts load; 0 blocks arming. */
    val recipientCount: Int? = null,
    val locationApproximate: Boolean = false,
    /** Per-recipient SMS outbox state for this envelope: queued / sent / failed. Empty until SOS has fired. */
    val smsQueue: List<SmsQueueItem> = emptyList(),
    /** True while the biometric prompt should be showing. */
    val authRequested: Boolean = false,
    val isBusy: Boolean = false,
    val confirmation: UiMessage? = null,
    val error: UiMessage? = null,
    val isLoading: Boolean = true,
    /** The routed plan is not live/escalating: show no-live for it, never a substitute. */
    val targetNotLive: Boolean = false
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
 * the local timeline record. Firing moves the envelope LIVE ->
 * ESCALATING in Room (re-SOS from ESCALATING stays possible), and
 * the SOS record lives in the timeline and the mirror.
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
    private val outboxDao: OutboxDao,
    private val targetEnvelopeId: String? = null
) : ViewModel() {

    private val machine = SosMachine(windowSeconds = settingsStore.sosWindowSeconds)

    /** The SOS confirmation mode from Settings: "hold" (default) or "tap". Read live, so a change made in Settings applies the next time this screen opens. */
    val sosConfirmationMode: String
        get() = settingsStore.sosConfirmationMode

    private val _state = MutableStateFlow(SosUiState())
    val state: StateFlow<SosUiState> = _state.asStateFlow()

    /**
     * Recording saves run here, not viewModelScope: leaving the screen
     * stops+saves, and the ViewModel may be cleared before the save
     * lands — the vault save and temp-file cleanup must still finish.
     */
    private val saveScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var armJob: Job? = null
    private var sendJob: Job? = null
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
    private var audioOwnerId: String? = null
    private var audioIsPractice: Boolean = false
    private var audioStartedAt: Long = 0L
    private var audioGeneration: Int = 0

    // SOS video (finish-everything build, job-list #13). Same shape as
    // audio: the recorder writes to a temp file first; only a finished
    // recording is copied into the vault through EvidenceStore, hashed
    // at capture and logged exactly like other vault evidence. The
    // video carries no audio track — the .m4a is the sound — so the two
    // recorders never fight over the microphone. CameraX binds to the
    // SOS screen's lifecycle, which the screen hands over once.
    private val videoRecording = VideoRecording()
    private val videoRecorder = SosVideoRecorder()
    private var videoTempFile: File? = null
    private var videoRecordingId: String? = null
    private var videoEnvelopeId: String? = null
    private var videoOwnerId: String? = null
    private var videoIsPractice: Boolean = false
    private var videoStartedAt: Long = 0L
    private var videoGeneration: Int = 0
    private var videoLifecycleOwner: LifecycleOwner? = null
    private var videoStartJob: Job? = null
    /** Stop requested while CameraX is still starting: honoured the moment start lands. */
    private var pendingVideoStopReason: VideoStopReason? = null

    init {
        // Sweep stale plaintext recording temps (kill mid-recording).
        saveScope.launch(Dispatchers.IO) {
            runCatching {
                val cutoff = System.currentTimeMillis() - 60 * 60_000L
                File(appContext.cacheDir, "sos-recordings").listFiles()
                    ?.forEach { if (it.lastModified() < cutoff) it.delete() }
            }
        }
        viewModelScope.launch {
            // Owner-scoped: SOS only ever arms on this account's plans.
            val uid = authRepository.currentUser()?.uid
            if (uid == null) {
                _state.update { it.copy(isLoading = false) }
                return@launch
            }
            envelopeDao.getLatestVersionsForOwner(uid).collect { versions ->
                // A routed target is the only plan this screen may
                // arm: if it is not LIVE/ESCALATING, show no-live
                // for that plan — never substitute a different one.
                // Without a target, LIVE before ESCALATING, and a
                // real plan before a practice plan within each tier.
                fun pick(status: String): EnvelopeEntity? =
                    versions.firstOrNull {
                        it.status == status && !it.isPractice
                    } ?: versions.firstOrNull { it.status == status }
                val chosen = if (targetEnvelopeId != null) {
                    versions.firstOrNull { envelope ->
                        envelope.id == targetEnvelopeId &&
                            (envelope.status == EnvelopeLifecycle.LIVE ||
                                envelope.status == EnvelopeLifecycle.ESCALATING)
                    }
                } else {
                    pick(EnvelopeLifecycle.LIVE)
                        ?: pick(EnvelopeLifecycle.ESCALATING)
                }
                val currentEnvelope = _state.value.envelope
                if (chosen != null) {
                    if (_state.value.phase == SosPhase.IDLE ||
                        currentEnvelope == null
                    ) {
                        _state.update {
                            it.copy(
                                envelope = chosen, isLoading = false,
                                targetNotLive = false
                            )
                        }
                    } else {
                        _state.update { it.copy(isLoading = false) }
                    }
                    if (chosen.id != currentEnvelope?.id ||
                        chosen.version != currentEnvelope?.version
                    ) {
                        loadBuddy(chosen)
                        observeQueue(chosen.id)
                        loadRecipientCount(chosen)
                    }
                } else if (_state.value.phase == SosPhase.IDLE) {
                    // No armable plan (or the routed one closed):
                    // clear any stale snapshot so SOS cannot arm on it.
                    _state.update {
                        it.copy(
                            envelope = null, isLoading = false,
                            recipientCount = null,
                            targetNotLive = targetEnvelopeId != null
                        )
                    }
                } else {
                    _state.update { it.copy(isLoading = false) }
                }
            }
        }
        viewModelScope.launch {
            val uid = authRepository.currentUser()?.uid
            if (uid != null) {
                contactDao.getAllForOwner(uid).collect {
                    _state.value.envelope?.let { loadRecipientCount(it) }
                }
            }
        }
    }

    /** The advocate's own number: profile first, then the per-account setting. */
    private suspend fun ownPhone(envelope: EnvelopeEntity): String? =
        userDao.getById(envelope.ownerId)?.phone?.takeIf { it.isNotBlank() }
            ?: settingsStore.ownPhone(envelope.ownerId).takeIf { it.isNotBlank() }

    private fun loadRecipientCount(envelope: EnvelopeEntity) {
        viewModelScope.launch {
            val count = if (envelope.isPractice) {
                // Practice texts only the advocate's own number, or
                // nobody. Contacts are not even read.
                PracticeMode.sosRecipients(
                    isPractice = true,
                    ownName = "",
                    ownPhone = ownPhone(envelope),
                    realRecipients = emptyList()
                ).size
            } else {
                val buddy = envelope.buddyId?.let {
                    contactDao.getByIdOwned(it, envelope.ownerId)
                }
                val contacts = contactDao.getAllForOwnerList(envelope.ownerId)
                PracticeMode.validRealRecipients(
                    resolveSosRecipients(
                        buddy?.name, buddy?.phone,
                        contacts.map { SosRecipient(it.name, it.phone) }
                    ),
                    ownPhone = ownPhone(envelope)
                ).size
            }
            _state.update { it.copy(recipientCount = count) }
        }
    }

    /** Recipients resolved fresh for one envelope, with their sources. */
    private data class ResolvedSos(
        val recipients: List<SosRecipient>,
        val buddyPhone: String?,
        val trustedContacts: List<com.barsentinel.data.local.ContactEntity>
    )

    private suspend fun resolveRecipientsFor(
        envelope: EnvelopeEntity,
        advocateName: String
    ): ResolvedSos {
        if (envelope.isPractice) {
            // Practice: contacts are not even read.
            return ResolvedSos(
                recipients = PracticeMode.sosRecipients(
                    isPractice = true,
                    ownName = advocateName,
                    ownPhone = ownPhone(envelope),
                    realRecipients = emptyList()
                ),
                buddyPhone = null,
                trustedContacts = emptyList()
            )
        }
        val buddy = envelope.buddyId?.let {
            contactDao.getByIdOwned(it, envelope.ownerId)
        }
        val trusted = contactDao.getAllForOwnerList(envelope.ownerId)
        val recipients = PracticeMode.validRealRecipients(
            resolveSosRecipients(
                buddy?.name, buddy?.phone,
                trusted.map { SosRecipient(it.name, it.phone) }
            ),
            ownPhone = ownPhone(envelope)
        )
        return ResolvedSos(recipients, buddy?.phone, trusted)
    }

    private fun smsPermissionNow(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext, Manifest.permission.SEND_SMS
        ) == PackageManager.PERMISSION_GRANTED

    /**
     * Re-reads the envelope and re-resolves recipients. Returns the
     * fresh envelope + recipients, or an error string resource: the
     * plan must be the same id/version/owner, still LIVE/ESCALATING
     * and not past end + grace; a real SOS needs at least one valid
     * recipient and the SEND_SMS permission right now.
     */
    private suspend fun validateArm(
        snapshot: EnvelopeEntity
    ): Triple<EnvelopeEntity?, ResolvedSos?, Int?> {
        val fresh = runCatching {
            envelopeDao.getLatestVersion(snapshot.id)
        }.getOrNull()
        val now = System.currentTimeMillis()
        if (fresh == null || fresh.id != snapshot.id ||
            fresh.version != snapshot.version ||
            fresh.ownerId != snapshot.ownerId ||
            fresh.isPractice != snapshot.isPractice ||
            (fresh.status != EnvelopeLifecycle.LIVE &&
                fresh.status != EnvelopeLifecycle.ESCALATING) ||
            now > fresh.expectedEndEpochMillis +
                fresh.graceMinutes.coerceAtLeast(0) * 60_000L
        ) {
            return Triple(null, null, R.string.sos_plan_not_live_anymore)
        }
        val resolved = resolveRecipientsFor(fresh, advocateName = "")
        _state.update {
            it.copy(
                envelope = fresh,
                recipientCount = resolved.recipients.size,
                smsPermissionGranted = smsPermissionNow()
            )
        }
        if (!fresh.isPractice && resolved.recipients.isEmpty()) {
            return Triple(fresh, resolved, R.string.sos_no_contacts)
        }
        val practiceNoText = fresh.isPractice && resolved.recipients.isEmpty()
        if (!smsPermissionNow() && !practiceNoText) {
            return Triple(fresh, resolved, R.string.sos_no_permission)
        }
        return Triple(fresh, resolved, null)
    }

    /** Accessibility arm: same device-auth gate as tap/hold. */
    fun accessibilityArm() {
        tapStarted()
    }

    private fun loadBuddy(envelope: EnvelopeEntity) {
        viewModelScope.launch {
            // The practice sentinel is not a contact; the screen
            // labels it practice instead of naming a buddy.
            val buddy = if (envelope.isPractice) {
                null
            } else {
                envelope.buddyId?.let { buddyId ->
                    contactDao.getByIdOwned(buddyId, envelope.ownerId)
                }
            }
            _state.update { it.copy(buddyName = buddy?.name) }
        }
    }

    /** Watches this envelope's SMS outbox rows, so queued / sent / failed is visible on screen. */
    private fun observeQueue(envelopeId: String) {
        queueJob?.cancel()
        queueJob = viewModelScope.launch {
            outboxDao.observeByEnvelope(envelopeId).collect { rows ->
                val latestBatchMillis = rows.maxOfOrNull {
                    SmsOutbox.batchMillisFromId(it.id)
                } ?: 0L
                if (latestBatchMillis > 0L) {
                    runCatching {
                        outboxDao.pruneTerminalExceptBatch(
                            envelopeId, SmsOutbox.batchIdPrefix(latestBatchMillis)
                        )
                    }
                }
                val displayRows = if (latestBatchMillis > 0L) {
                    rows.filter {
                        SmsOutbox.batchMillisFromId(it.id) == latestBatchMillis
                    }
                } else rows
                _state.update { state ->
                    state.copy(
                        smsQueue = displayRows.map { row ->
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

    fun onPermissionsResult(smsGranted: Boolean, locationGranted: Boolean, audioGranted: Boolean, cameraGranted: Boolean) {
        _state.update {
            it.copy(
                smsPermissionGranted = smsGranted,
                locationPermissionGranted = locationGranted,
                audioPermissionGranted = audioGranted,
                cameraPermissionGranted = cameraGranted,
                permissionRequested = true
            )
        }
    }

    fun onPermissionResult(type: String, granted: Boolean) {
        _state.update { state ->
            val types = state.permissionRequestedTypes + type
            when (type) {
                "sms" -> state.copy(
                    smsPermissionGranted = granted,
                    permissionRequested = true, permissionRequestedTypes = types
                )
                "location" -> state.copy(
                    locationPermissionGranted = granted,
                    permissionRequestedTypes = types
                )
                "audio" -> state.copy(
                    audioPermissionGranted = granted,
                    permissionRequestedTypes = types
                )
                "camera" -> state.copy(
                    cameraPermissionGranted = granted,
                    permissionRequestedTypes = types
                )
                else -> state
            }
        }
    }

    fun setLocationApproximate(approximate: Boolean) {
        _state.update { it.copy(locationApproximate = approximate) }
    }

    /** The once-on-open check: records the state without counting as the user having answered. */
    fun setInitialPermissions(smsGranted: Boolean, locationGranted: Boolean, audioGranted: Boolean, cameraGranted: Boolean) {
        _state.update {
            it.copy(
                smsPermissionGranted = smsGranted,
                locationPermissionGranted = locationGranted,
                audioPermissionGranted = audioGranted,
                cameraPermissionGranted = cameraGranted
            )
        }
    }

    /** The microphone-only request answered: audio starts only from a confirmed SOS. */
    fun onAudioPermissionResult(granted: Boolean) {
        _state.update { it.copy(audioPermissionGranted = granted) }
    }

    /** The camera-only request answered: video starts only from a confirmed SOS. */
    fun onCameraPermissionResult(granted: Boolean) {
        _state.update { it.copy(cameraPermissionGranted = granted) }
    }

    /** The screen hands over its lifecycle so CameraX can bind video to it. */
    fun setVideoLifecycleOwner(lifecycleOwner: LifecycleOwner) {
        videoLifecycleOwner = lifecycleOwner
    }

    fun setCategory(category: String) {
        val currentPhase = _state.value.phase
        if (currentPhase != SosPhase.IDLE) return
        _state.update { it.copy(category = category) }
    }

    /** The hold button is pressed. Re-validates the plan/recipients, then starts the 3-second hold. */
    fun holdStarted() {
        val currentState = _state.value
        val currentEnvelope = currentState.envelope
        if (currentEnvelope == null || currentState.targetNotLive) return
        if (currentState.lockState != LockState.READY) return
        if (currentState.isBusy || currentState.phase != SosPhase.IDLE) return
        if (armJob?.isActive == true) return
        armJob = viewModelScope.launch {
            val (fresh, _, errorRes) = validateArm(currentEnvelope)
            if (_state.value.phase != SosPhase.IDLE) return@launch
            if (errorRes != null || fresh == null) {
                _state.update {
                    it.copy(
                        error = UiMessage.Res(
                            errorRes ?: R.string.sos_plan_not_live_anymore
                        ),
                        targetNotLive = fresh == null
                    )
                }
                return@launch
            }
            if (!machine.startHold(System.currentTimeMillis())) return@launch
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
    }

    /** The hold button is released before the 3 seconds are up: back to IDLE, nothing armed. */
    fun holdReleased() {
        armJob?.cancel()
        holdJob?.cancel()
        holdTickerJob?.cancel()
        if (machine.releaseHold()) {
            _state.update { it.copy(phase = SosPhase.IDLE, holdProgress = 0f) }
        }
    }

    /** A single tap starts SOS (the "tap" confirmation mode). Re-validates, then straight to the device-auth gate. */
    fun tapStarted() {
        val currentState = _state.value
        val currentEnvelope = currentState.envelope
        if (currentEnvelope == null || currentState.targetNotLive) return
        if (currentState.lockState != LockState.READY) return
        if (currentState.isBusy || currentState.phase != SosPhase.IDLE) return
        if (armJob?.isActive == true) return
        armJob = viewModelScope.launch {
            val (fresh, _, errorRes) = validateArm(currentEnvelope)
            if (_state.value.phase != SosPhase.IDLE) return@launch
            if (errorRes != null || fresh == null) {
                _state.update {
                    it.copy(
                        error = UiMessage.Res(
                            errorRes ?: R.string.sos_plan_not_live_anymore
                        ),
                        targetNotLive = fresh == null
                    )
                }
                return@launch
            }
            if (!machine.tapToAuthenticate(System.currentTimeMillis())) return@launch
            _state.update { it.copy(phase = SosPhase.AUTHENTICATING, holdProgress = 0f, error = null, confirmation = null, authRequested = true) }
        }
    }

    /** The screen has launched the biometric prompt; clear the request flag. */
    fun authPromptLaunched() {
        _state.update { it.copy(authRequested = false) }
    }

    /** Device auth succeeded: re-validate, then arm SOS and start the cancel countdown. */
    fun authSucceeded() {
        val snapshot = _state.value.envelope
        if (snapshot == null || machine.phase != SosPhase.AUTHENTICATING) return
        if (armJob?.isActive == true) return
        armJob = viewModelScope.launch {
            val (fresh, _, errorRes) = validateArm(snapshot)
            if (machine.phase != SosPhase.AUTHENTICATING) return@launch
            if (errorRes != null || fresh == null) {
                machine.authFailed()
                _state.update {
                    it.copy(
                        phase = SosPhase.IDLE,
                        holdProgress = 0f,
                        authRequested = false,
                        error = UiMessage.Res(
                            errorRes ?: R.string.sos_plan_not_live_anymore
                        ),
                        targetNotLive = fresh == null
                    )
                }
                return@launch
            }
            val now = System.currentTimeMillis()
            if (!machine.authSucceeded(now)) return@launch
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
        // Same for video: a cancelled SOS discards it.
        stopVideoRecording(VideoStopReason.SOS_CANCELLED)
        _state.update {
            it.copy(
                phase = SosPhase.CANCELLED,
                cancelSecondsRemaining = 0,
                confirmation = UiMessage.Res(R.string.sos_cancelled)
            )
        }
    }

    /** The window expired while ARMED: re-validate, then send, record, mirror. */
    private fun sendSos() {
        val snapshot = _state.value.envelope
        if (snapshot == null) return
        if (machine.phase != SosPhase.ARMED) return
        if (sendJob?.isActive == true) return
        _state.update { it.copy(isBusy = true, error = null, confirmation = null) }
        sendJob = viewModelScope.launch {
            // Abort before SMS/recording if the plan closed or
            // changed, recipients vanished, or permission was revoked.
            val (fresh, resolved, errorRes) = validateArm(snapshot)
            if (machine.phase != SosPhase.ARMED) {
                _state.update { it.copy(isBusy = false) }
                return@launch
            }
            if (errorRes != null || fresh == null || resolved == null) {
                countdownJob?.cancel()
                machine.cancel()
                _state.update {
                    it.copy(
                        isBusy = false,
                        phase = SosPhase.CANCELLED,
                        cancelSecondsRemaining = 0,
                        confirmation = UiMessage.Res(
                            errorRes ?: R.string.sos_plan_not_live_anymore
                        )
                    )
                }
                return@launch
            }
            val currentEnvelope = fresh
            val recipients = resolved.recipients
            val trustedContacts = resolved.trustedContacts
            val buddyPhone = resolved.buddyPhone
            val isPractice = currentEnvelope.isPractice
            // Confirmed and validated: recording starts NOW, in
            // parallel with SMS/mirror — not after them.
            machine.markSent()
            startAudioRecording(currentEnvelope)
            videoStartJob = viewModelScope.launch {
                startVideoRecording(currentEnvelope)
            }
            val now = System.currentTimeMillis()
            val signedInUser = authRepository.currentUser()
            val advocateUid = signedInUser?.uid ?: currentEnvelope.ownerId
            val advocateName = when {
                signedInUser?.displayName?.isNotBlank() == true -> signedInUser.displayName
                signedInUser != null -> userDao.getById(signedInUser.uid)?.displayName ?: "Advocate"
                else -> "Advocate"
            }
            // Practice recipient name is the advocate's own name.
            val sendRecipients = if (isPractice) {
                recipients.map { it.copy(name = advocateName) }
            } else {
                recipients
            }
            val category = _state.value.category
            val categoryLabel = SOS_CATEGORIES.firstOrNull { it.first == category }
                ?.second?.let { appContext.getString(it) } ?: category
            val template = SosMessageTemplate(
                template = appContext.getString(
                    if (isPractice) {
                        R.string.practice_sos_template
                    } else {
                        R.string.sos_sms_template
                    }
                ),
                locationUnavailable = appContext.getString(
                    R.string.sos_sms_location_unavailable
                ),
                locationApproximate = appContext.getString(
                    R.string.sos_sms_location_approximate
                )
            )
            // A throw from the send path must not lose the record: the
            // timeline event, ESCALATING status and mirror below are
            // written either way, with the failure stated accurately.
            // Zero real recipients was already refused in
            // validateArm above, before anything was sent/recorded.
            var sendThrew = false
            var permissionLost = false
            val result = if (sendRecipients.isNotEmpty() && !smsPermissionNow()) {
                // SEND_SMS revoked after arming: checked again
                // immediately before dispatch.
                permissionLost = true
                null
            } else runCatching {
                sosSender.sendSos(
                    advocateName, category, sendRecipients,
                    envelopeId = currentEnvelope.id,
                    template = template,
                    categoryLabel = categoryLabel,
                    locale = appLocale(appContext),
                    locationApproximate = _state.value.locationApproximate
                )
            }.getOrElse {
                sendThrew = true
                null
            }
            val locationNote = when {
                permissionLost -> "; SMS permission was off, no text sent"
                sendThrew -> "; send failed with an error, no text confirmed sent"
                result?.location == null -> "; location unavailable"
                else -> ""
            }
            val detail = (if (isPractice) "Practice SOS " else "SOS ") +
                "$category: ${result?.sentCount ?: 0} of " +
                "${result?.attemptedCount ?: sendRecipients.size} " +
                "texts sent, ${result?.queuedCount ?: 0} queued, " +
                "${result?.failedCount ?: 0} failed$locationNote"
            // Local record first: the timeline is the record of what this phone did.
            // The status change and the timeline event are one Room transaction:
            // an SOS that leaves the envelope LIVE with an SOS event (or the
            // reverse) would be a half-recorded alert.
            var planChangedDuringSend = false
            val recordResult = runCatching {
                val event = database.withTransaction {
                    // Re-read inside the transaction: never resurrect
                    // a closed plan or overwrite a newer version with
                    // the stale whole row.
                    val freshRow = envelopeDao.getLatestVersion(currentEnvelope.id)
                    if (freshRow == null || freshRow.ownerId != currentEnvelope.ownerId) {
                        planChangedDuringSend = true
                        return@withTransaction null
                    }
                    if (freshRow.version == currentEnvelope.version &&
                        (freshRow.status == EnvelopeLifecycle.LIVE ||
                            freshRow.status == EnvelopeLifecycle.ESCALATING)
                    ) {
                        envelopeDao.update(
                            freshRow.copy(status = EnvelopeLifecycle.ESCALATING)
                        )
                    } else {
                        planChangedDuringSend = true
                    }
                    timelineWriter.recordEvent(
                        envelopeId = currentEnvelope.id,
                        eventType = TimelineChain.SOS,
                        canonicalPayload = TimelineChain.statusPayload(
                            EnvelopeLifecycle.ESCALATING, detail
                        ),
                        timestampEpochMillis = now
                    )
                }
                if (event != null) {
                    chainHeadAnchor?.put(event.envelopeId, event.sequence, event.eventHash)
                }
            }
            // Mirror, best effort: a Firestore failure never blocks
            // the local record. Practice writes no mirror at all.
            if (PracticeMode.usesFirestore(isPractice)) runCatching {
                // The mirror read is bounded: offline with nothing cached
                // the listener never emits, and without the timeout the
                // send path would hang here and SOS audio/video (which
                // start after this block) would never start. A timeout
                // reads as "no mirror" — downstream already handles null,
                // and the repo's null-filtered merge means a timeout
                // false-null can no longer wipe mirror fields.
                val existingMirror = withTimeoutOrNull(3_000L) { buddyRepository.observeMirror(currentEnvelope.id).first() }
                val sosLocation = result?.location
                val mirror = if (existingMirror != null) {
                    // No fix: clear any stale shared location so it
                    // never poses as the SOS location.
                    existingMirror.copy(
                        status = EnvelopeLifecycle.ESCALATING,
                        sosAtEpochMillis = now,
                        sosCategory = category,
                        lastKnownLat = sosLocation?.latitude,
                        lastKnownLng = sosLocation?.longitude,
                        locationUpdatedAtEpochMillis =
                            if (sosLocation != null) now else null,
                        locationAccuracyMeters = sosLocation?.accuracyMeters,
                        graceMinutes = currentEnvelope.graceMinutes,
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
                        lastKnownLat = sosLocation?.latitude,
                        lastKnownLng = sosLocation?.longitude,
                        locationUpdatedAtEpochMillis =
                            if (sosLocation != null) now else null,
                        locationAccuracyMeters = sosLocation?.accuracyMeters,
                        graceMinutes = currentEnvelope.graceMinutes,
                        advocatePhone = signedInUser?.let { userDao.getById(it.uid)?.phone }
                            ?.takeIf { it.isNotBlank() },
                        trustedContactPhone = trustedContacts
                            .filter { it.phone.isNotBlank() }
                            .firstOrNull { contact ->
                                PhoneNormalization.normalize(contact.phone) !=
                                    PhoneNormalization.normalize(buddyPhone ?: "")
                            }?.phone,
                        updatedAtEpochMillis = now
                    )
                }
                buddyRepository.updateMirror(mirror, includeLocation = true)
            }
            val sentCount = result?.sentCount ?: 0
            val attemptedCount = result?.attemptedCount ?: sendRecipients.size
            val confirmation: UiMessage = when {
                isPractice && attemptedCount == 0 ->
                    UiMessage.Res(R.string.practice_sos_none_sent)
                isPractice && sentCount == attemptedCount ->
                    UiMessage.Res(R.string.practice_sos_sent_own)
                isPractice && (result?.queuedCount ?: 0) > 0 ->
                    UiMessage.Res(R.string.practice_sos_queued_own)
                isPractice ->
                    UiMessage.Res(R.string.practice_sos_failed_own)
                permissionLost -> UiMessage.Res(R.string.sos_no_permission)
                sendThrew -> UiMessage.Res(R.string.sos_send_failed)
                attemptedCount == 0 -> UiMessage.Res(R.string.sos_no_contacts)
                sentCount == attemptedCount && sentCount == 1 -> UiMessage.Res(R.string.sos_alert_sent_one)
                sentCount == attemptedCount -> UiMessage.Res(
                    R.string.sos_alert_sent_many,
                    listOf(sentCount)
                )
                sentCount == 0 && (result?.queuedCount ?: 0) > 0 -> UiMessage.Res(
                    R.string.smsqueue_queued_count,
                    listOf(result?.queuedCount ?: 0, attemptedCount)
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
                    // Coded messages only — never raw exception text.
                    error = if (recordResult.isFailure || planChangedDuringSend) {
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
    private fun startAudioRecording(envelope: EnvelopeEntity) {
        val envelopeId = envelope.id
        if (_state.value.audioPermissionGranted != true) {
            _state.update { it.copy(audioUnavailable = true) }
            return
        }
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        if (!audioRecording.start(
                sosConfirmed = true, // window expired = confirmed SOS
                envelopeId = envelopeId,
                nowEpochMillis = now,
                nonce = id.take(8)
            )
        ) {
            _state.update { it.copy(audioUnavailable = true) }
            return
        }
        val tempDir = File(appContext.cacheDir, "sos-recordings").apply { mkdirs() }
        val tempFile = File(tempDir, audioRecording.fileName ?: "sos-audio-$id.m4a")
        if (!audioRecorder.start(tempFile)) {
            tempFile.delete()
            audioRecording.stop(AudioStopReason.SOS_CANCELLED)
            audioRecording.reset()
            _state.update { it.copy(audioUnavailable = true) }
            return
        }
        audioTempFile = tempFile
        audioRecordingId = id
        audioEnvelopeId = envelopeId
        audioOwnerId = envelope.ownerId
        audioIsPractice = envelope.isPractice
        audioStartedAt = now
        val generation = ++audioGeneration
        _state.update { it.copy(isRecordingAudio = true, audioUnavailable = false) }
        viewModelScope.launch {
            delay(AudioRecording.MAX_DURATION_MILLIS)
            // Generation guard: an old timer must never stop a
            // newer recording.
            if (audioGeneration == generation && audioRecordingId == id &&
                _state.value.isRecordingAudio
            ) {
                stopAudioRecording(AudioStopReason.USER_STOP)
            }
        }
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
        val shouldSave = audioRecording.shouldSave(reason)
        val id = audioRecordingId
        val envelopeId = audioEnvelopeId
        val ownerId = audioOwnerId
        val isPractice = audioIsPractice
        val startedAt = audioStartedAt
        // Reset now, from captured values: a late save must not
        // reset a newer recording's state machine.
        audioRecording.reset()
        if (!shouldSave || tempFile == null || recordedFile == null) {
            tempFile?.delete()
            return
        }
        if (id == null || envelopeId == null || ownerId.isNullOrBlank()) {
            tempFile.delete()
            _state.update { it.copy(audioUnavailable = true) }
            return
        }
        saveScope.launch {
            // NonCancellable: leaving the screen (which stops+saves)
            // must not cancel the vault save half-way and strand the
            // plaintext temp file.
            withContext(NonCancellable) {
            runCatching {
                check(tempFile.length() > 0L) { "Empty SOS audio recording" }
                val (file, hash) = EvidenceStore.saveEvidenceFileStreaming(
                    evidenceDir, id, tempFile, AudioRecording.AUDIO_EXTENSION
                )
                val now = System.currentTimeMillis()
                evidenceDao.insert(
                    EvidenceItemEntity(
                        id = id,
                        envelopeId = envelopeId,
                        type = "AUDIO",
                        fileReference = file.name,
                        sha256 = hash,
                        capturedAtEpochMillis = now,
                        accessLogReference = "Captured ${formatTime(appContext, startedAt)} — " +
                            if (isPractice) "Practice SOS audio" else "SOS audio",
                        ownerId = ownerId
                    )
                )
                _state.update { it.copy(audioSaved = true) }
            }.onFailure {
                _state.update { it.copy(audioUnavailable = true) }
            }
            tempFile.delete()
            }
        }
    }

    /**
     * Starts SOS video recording. Only called once SOS is confirmed
     * (machine SENT): the VideoRecording state machine refuses to start
     * from anything else, so video can never record outside SOS. Needs
     * the camera permission; without it SOS still works, video just
     * does not record, and the screen says so plainly. Suspends while
     * CameraX binds and the recording starts. The video carries no
     * audio track — the SOS audio recorder owns the microphone.
     */
    private suspend fun startVideoRecording(envelope: EnvelopeEntity) {
        val envelopeId = envelope.id
        val lifecycleOwner = videoLifecycleOwner
        if (_state.value.cameraPermissionGranted != true) {
            _state.update { it.copy(videoPermissionDenied = true) }
            return
        }
        if (lifecycleOwner == null) {
            _state.update { it.copy(videoUnavailable = true) }
            return
        }
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        if (!videoRecording.start(
                sosConfirmed = true, // window expired = confirmed SOS
                envelopeId = envelopeId,
                nowEpochMillis = now,
                nonce = id.take(8)
            )
        ) {
            _state.update { it.copy(videoUnavailable = true) }
            return
        }
        val tempDir = File(appContext.cacheDir, "sos-recordings").apply { mkdirs() }
        val tempFile = File(tempDir, videoRecording.fileName ?: "sos-video-$id.mp4")
        // Publish the temp file before the async start so a stop/leave
        // during start can clean it up instead of orphaning it.
        videoTempFile = tempFile
        videoRecordingId = id
        videoEnvelopeId = envelopeId
        videoOwnerId = envelope.ownerId
        videoIsPractice = envelope.isPractice
        videoStartedAt = now
        val generation = ++videoGeneration
        if (!videoRecorder.start(lifecycleOwner, tempFile, appContext)) {
            tempFile.delete()
            if (videoTempFile == tempFile) videoTempFile = null
            pendingVideoStopReason = null
            videoRecording.stop(VideoStopReason.SOS_CANCELLED)
            videoRecording.reset()
            _state.update { it.copy(videoUnavailable = true, isRecordingVideo = false) }
            return
        }
        _state.update { it.copy(isRecordingVideo = true, videoUnavailable = false, videoPermissionDenied = false) }
        // Stop was requested while CameraX was starting (user stop, or
        // leaving the screen): honour it now — stop+save or discard,
        // never orphan-record.
        pendingVideoStopReason?.let { reason ->
            pendingVideoStopReason = null
            stopVideoRecording(reason)
            return
        }
        viewModelScope.launch {
            delay(VideoRecording.MAX_DURATION_MILLIS)
            if (videoGeneration == generation && videoRecordingId == id &&
                _state.value.isRecordingVideo
            ) {
                stopVideoRecording(VideoStopReason.USER_STOP)
            }
        }
    }

    /**
     * Stops SOS video. User stop and envelope close save the recording
     * into the vault — same flow as other evidence: EvidenceStore file,
     * SHA-256 at capture, access log, linked to the envelope. A cancelled
     * SOS discards it. No-op when nothing is recording. The CameraX stop
     * is asynchronous (it waits for the recording to finalize), so the
     * save runs in the scope; the state machine stops synchronously so
     * the indicator clears at once.
     */
    fun stopVideoRecording(reason: VideoStopReason) {
        if (videoStartJob?.isActive == true && !videoRecorder.isRecording) {
            // Start still in flight: queue the stop; startVideoRecording
            // applies it as soon as recording actually begins (or
            // discards cleanly if start fails).
            pendingVideoStopReason = reason
            _state.update { it.copy(isRecordingVideo = false) }
            return
        }
        if (!videoRecording.stop(reason)) return
        val tempFile = videoTempFile
        videoTempFile = null
        _state.update { it.copy(isRecordingVideo = false) }
        val shouldSave = videoRecording.shouldSave(reason)
        val id = videoRecordingId
        val envelopeId = videoEnvelopeId
        val ownerId = videoOwnerId
        val isPractice = videoIsPractice
        val startedAt = videoStartedAt
        videoRecording.reset()
        saveScope.launch {
            withContext(NonCancellable) {
            val recordedFile = videoRecorder.stop()
            if (!shouldSave || tempFile == null || recordedFile == null) {
                tempFile?.delete()
                if (shouldSave) {
                    _state.update { it.copy(videoUnavailable = true) }
                }
                return@withContext
            }
            if (id == null || envelopeId == null || ownerId.isNullOrBlank()) {
                tempFile.delete()
                _state.update { it.copy(videoUnavailable = true) }
                return@withContext
            }
            runCatching {
                check(tempFile.length() > 0L) { "Empty SOS video recording" }
                val (file, hash) = EvidenceStore.saveEvidenceFileStreaming(
                    evidenceDir, id, tempFile, VideoRecording.VIDEO_EXTENSION
                )
                val now = System.currentTimeMillis()
                evidenceDao.insert(
                    EvidenceItemEntity(
                        id = id,
                        envelopeId = envelopeId,
                        type = "VIDEO",
                        fileReference = file.name,
                        sha256 = hash,
                        capturedAtEpochMillis = now,
                        accessLogReference = "Captured ${formatTime(appContext, startedAt)} — " +
                            if (isPractice) "Practice SOS video" else "SOS video",
                        ownerId = ownerId
                    )
                )
                _state.update { it.copy(videoSaved = true) }
            }.onFailure {
                _state.update { it.copy(videoUnavailable = true) }
            }
            tempFile.delete()
            }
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
        // Same for the camera: never leave it recording after the screen
        // is gone.
        // Always release, even mid-start: release() cancels a start
        // still in flight so the camera cannot begin recording after
        // the screen is gone.
        videoRecorder.release()
        videoTempFile?.delete()
        videoTempFile = null
        super.onCleared()
    }

    /** After SENT or CANCELLED, allow a fresh SOS. */
    fun reset() {
        if (!machine.reset()) return
        // Save any recording still running from the previous SOS so a
        // fresh SOS can record again instead of colliding with it.
        stopAudioRecording(AudioStopReason.USER_STOP)
        stopVideoRecording(VideoStopReason.USER_STOP)
        _state.update {
            it.copy(
                phase = SosPhase.IDLE,
                holdProgress = 0f,
                cancelSecondsRemaining = 0,
                confirmation = null,
                error = null,
                audioSaved = false,
                audioUnavailable = false,
                videoSaved = false,
                videoUnavailable = false,
                videoPermissionDenied = false
            )
        }
    }
}

class SosViewModelFactory(
    private val container: AppContainer,
    private val appContext: Context,
    private val targetEnvelopeId: String? = null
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
            outboxDao = container.outboxDao,
            targetEnvelopeId = targetEnvelopeId
        ) as T
    }
}

/**
 * SOS screen (Feature 2). Takes navigation callbacks as parameters —
 * the coordinator wires it into NavGraph. Route
 * "sos?envelopeId={envelopeId}" takes an optional target envelope;
 * without one the screen finds the current LIVE (else ESCALATING)
 * envelope itself.
 *
 * Honest copy throughout: SMS delivery is not guaranteed, 999 opens
 * the dialler and does not call by itself, and no emergency-service
 * response is promised.
 */
@Composable
fun SosScreen(
    onBack: () -> Unit,
    onStartEnvelope: () -> Unit,
    envelopeId: String? = null
) {
    val context = LocalContext.current
    val app = context.applicationContext as BarSentinelApp
    val viewModel: SosViewModel = viewModel(
        factory = SosViewModelFactory(
            app.container, context.applicationContext, envelopeId
        )
    )
    val state by viewModel.state.collectAsState()
    val stateValue = state
    val envelope = stateValue.envelope
    val phase = stateValue.phase
    val lockState = stateValue.lockState
    val smsGranted = stateValue.smsPermissionGranted
    val authRequested = stateValue.authRequested
    val lifecycleOwner = LocalLifecycleOwner.current

    // Biometric prompt cancellation + generation: leaving the screen
    // cancels the prompt and late callbacks are ignored.
    val biometricSignal = remember { arrayOfNulls<CancellationSignal>(1) }
    val biometricGeneration = remember { intArrayOf(0) }
    val credentialGeneration = remember { intArrayOf(-1) }
    var intentFailed by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        onDispose {
            biometricGeneration[0]++
            biometricSignal[0]?.cancel()
            biometricSignal[0] = null
        }
    }

    // Separate, honestly labelled permission requests.
    val smsPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> viewModel.onPermissionResult("sms", granted) }
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val fine = results[Manifest.permission.ACCESS_FINE_LOCATION] == true
        val coarse = results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        viewModel.setLocationApproximate(!fine && coarse)
        viewModel.onPermissionResult("location", fine || coarse)
    }

    // Microphone on its own: asked when texting is already allowed but
    // the mic is not, so SOS audio is not silently missing.
    val audioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onPermissionResult("audio", granted)
    }

    // Camera on its own: same pattern as the microphone, so SOS video
    // is not silently missing when texting is already allowed.
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onPermissionResult("camera", granted)
    }

    // API 26-27 device-credential confirmation (PIN/pattern/password):
    // the platform BiometricPrompt needs API 28+, so older phones arm
    // through KeyguardManager's confirm-credential intent instead.
    val confirmCredentialLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (credentialGeneration[0] != biometricGeneration[0]) {
            return@rememberLauncherForActivityResult
        }
        credentialGeneration[0] = -1
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.authSucceeded()
        } else {
            viewModel.authFailed()
        }
    }

    // CameraX binds video to this screen's lifecycle: hand it over once.
    LaunchedEffect(lifecycleOwner) {
        viewModel.setVideoLifecycleOwner(lifecycleOwner)
    }

    // Leaving the screen closes the envelope for audio: stop the
    // recording and save it to the vault.
    DisposableEffect(Unit) {
        onDispose {
            viewModel.stopAudioRecording(AudioStopReason.ENVELOPE_CLOSED)
            viewModel.stopVideoRecording(VideoStopReason.ENVELOPE_CLOSED)
        }
    }

    // Device-auth + permissions rechecked on every resume (H11/M14):
    // setting a screen lock in Settings and returning must unlock SOS.
    fun recheckLockAndPermissions() {
        val checkedLockState = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            // API 26-27: no platform BiometricPrompt, but a secure lock
            // screen can still confirm the device credential.
            val keyguard = context.getSystemService(KeyguardManager::class.java)
            if (keyguard?.isDeviceSecure == true) {
                LockState.READY
            } else {
                LockState.NONE_ENROLLED
            }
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
        val cameraCheck = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        viewModel.setInitialPermissions(smsCheck, locationCheck, audioCheck, cameraCheck)
        val coarseCheck = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!locationCheck && coarseCheck) {
            viewModel.onPermissionResult("location", true)
        }
        viewModel.setLocationApproximate(!locationCheck && coarseCheck)
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) recheckLockAndPermissions()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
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
        val generation = ++biometricGeneration[0]
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            val keyguard = context.getSystemService(KeyguardManager::class.java)
            val confirmIntent = keyguard?.createConfirmDeviceCredentialIntent(
                context.getString(R.string.sos_confirm_title),
                context.getString(R.string.sos_confirm_subtitle)
            )
            if (confirmIntent == null) {
                viewModel.authFailed()
            } else {
                credentialGeneration[0] = generation
                runCatching { confirmCredentialLauncher.launch(confirmIntent) }
                    .onFailure {
                        if (biometricGeneration[0] == generation) {
                            viewModel.authFailed()
                        }
                    }
            }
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
        biometricSignal[0] = cancellationSignal
        val prompt = promptBuilder.build()
        prompt.authenticate(
            cancellationSignal,
            ContextCompat.getMainExecutor(context),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(
                    result: BiometricPrompt.AuthenticationResult
                ) {
                    if (biometricGeneration[0] != generation) return
                    biometricSignal[0] = null
                    viewModel.authSucceeded()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (biometricGeneration[0] != generation) return
                    biometricSignal[0] = null
                    viewModel.authFailed()
                }
            }
        )
    }

    fun openDialler() {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:999")))
        }.onFailure { intentFailed = true }
    }

    fun openSecuritySettings() {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
        }.onFailure { intentFailed = true }
    }

    fun requestSmsPermission() {
        smsPermissionLauncher.launch(Manifest.permission.SEND_SMS)
    }
    fun requestLocationPermission() {
        locationPermissionLauncher.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        )
    }
    fun openAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        )
        runCatching { context.startActivity(intent) }
            .onFailure { intentFailed = true }
    }

    val isPractice = envelope?.isPractice == true && !stateValue.targetNotLive
    // Practice with no own number sends no text: no SMS permission
    // or recipient is needed to rehearse the rest of the flow.
    val practiceNoText = isPractice && stateValue.recipientCount == 0
    val smsReady = smsGranted == true || practiceNoText
    val recipientsReady = envelope != null && PracticeMode.canArmSos(
        envelope.isPractice, stateValue.recipientCount ?: 0
    )

    val holdEnabled = envelope != null && !stateValue.targetNotLive &&
        lockState == LockState.READY &&
        smsReady &&
        recipientsReady &&
        !stateValue.isBusy &&
        (phase == SosPhase.IDLE || phase == SosPhase.HOLDING)

    val tapEnabled = envelope != null && !stateValue.targetNotLive &&
        lockState == LockState.READY &&
        smsReady &&
        recipientsReady &&
        !stateValue.isBusy &&
        phase == SosPhase.IDLE

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            IconButton(onClick = onBack, modifier = Modifier.align(Alignment.Start).padding(start = 10.dp)) {
                Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back), tint = TextPrimary)
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp)
                    .padding(bottom = 32.dp)
            ) {
                Text(
                    stringResource(R.string.sos_title),
                    color = TextPrimary,
                    fontSize = 30.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(16.dp))
                if (isPractice) {
                    PracticeBanner(
                        detail = when (stateValue.recipientCount) {
                            0 -> stringResource(R.string.practice_sos_none)
                            null -> null
                            else -> stringResource(R.string.practice_sos_own)
                        }
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }

                if (intentFailed) {
                    MessageRow(
                        icon = Icons.Filled.WarningAmber,
                        title = stringResource(R.string.sos_intent_failed),
                        containerColor = BentoBrickSoft,
                        contentColor = BentoBrick
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
                if (stateValue.isLoading) {
                    LoadingRow(stringResource(R.string.common_loading))
                } else if (envelope == null || stateValue.targetNotLive) {
                    stateValue.error?.let { error ->
                        MessageRow(
                            icon = Icons.Filled.WarningAmber,
                            title = error.resolve(),
                            containerColor = BentoBrickSoft,
                            contentColor = BentoBrick
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                    MessageRow(
                        icon = Icons.Filled.Emergency,
                        title = stringResource(R.string.sos_no_live),
                        body = stringResource(R.string.sos_no_live_hint),
                        actionLabel = stringResource(R.string.sos_start_envelope),
                        onAction = onStartEnvelope,
                        containerColor = BentoTeal,
                        contentColor = BentoOnTile
                    )
                } else {
                    val liveEnvelope = envelope
                    BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                        FactRow(
                            icon = Icons.Filled.Description,
                            title = stringResource(R.string.sos_plan_label),
                            value = engagementLabel(liveEnvelope.type) + " · " + liveEnvelope.areaLabel,
                            showDivider = isPractice ||
                                stateValue.buddyName != null ||
                                stateValue.locationApproximate
                        )
                        val buddyName = stateValue.buddyName
                        if (isPractice) {
                            FactRow(
                                icon = Icons.Filled.Group,
                                title = stringResource(R.string.envelope_detail_buddy),
                                value = stringResource(
                                    R.string.practice_buddy_name
                                ),
                                showDivider = stateValue.locationApproximate
                            )
                        } else if (buddyName != null) {
                            FactRow(
                                icon = Icons.Filled.Group,
                                title = stringResource(R.string.envelope_detail_buddy),
                                value = buddyName,
                                showDivider = stateValue.locationApproximate
                            )
                        }
                        if (stateValue.locationApproximate) {
                            FactRow(
                                icon = Icons.Filled.LocationOn,
                                title = stringResource(R.string.sos_accuracy_label),
                                subtitle = stringResource(R.string.location_sharing_approximate),
                                value = stringResource(R.string.sos_accuracy_approximate)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))

                    if (lockState == LockState.NONE_ENROLLED ||
                        lockState == LockState.NO_HARDWARE
                    ) {
                        MessageRow(
                            icon = Icons.Filled.Lock,
                            title = stringResource(R.string.sos_lock_title),
                            body = stringResource(R.string.sos_lock_body),
                            actionLabel = stringResource(R.string.sos_open_security),
                            onAction = { openSecuritySettings() }
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    if (lockState == LockState.UNAVAILABLE) {
                        MessageRow(
                            icon = Icons.Filled.WarningAmber,
                            title = stringResource(R.string.sos_auth_unavailable_title),
                            body = stringResource(R.string.sos_auth_unavailable_body)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    if (smsGranted == false && !practiceNoText) {
                        MessageRow(
                            icon = Icons.Filled.Sms,
                            title = stringResource(R.string.sos_sms_title),
                            body = if (stateValue.permissionRequested) {
                                stringResource(R.string.sos_sms_body_off)
                            } else {
                                stringResource(R.string.sos_sms_body_first)
                            },
                            actionLabel = stringResource(R.string.sos_sms_allow),
                            onAction = { requestSmsPermission() }
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    if (!isPractice && stateValue.recipientCount == 0 &&
                        (phase == SosPhase.IDLE || phase == SosPhase.HOLDING)
                    ) {
                        MessageRow(
                            icon = Icons.Filled.Group,
                            title = stringResource(R.string.sos_no_recipients_title),
                            body = stringResource(R.string.sos_no_recipients_body)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    if (stateValue.locationPermissionGranted == false &&
                        (phase == SosPhase.IDLE || phase == SosPhase.HOLDING)
                    ) {
                        MessageRow(
                            icon = Icons.Filled.LocationOn,
                            title = stringResource(R.string.sos_location_permission_title),
                            body = stringResource(R.string.sos_location_permission_body),
                            actionLabel = stringResource(R.string.sos_location_allow),
                            onAction = { requestLocationPermission() },
                            containerColor = BentoSurface,
                            contentColor = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }


                    // Microphone for SOS audio: only asked for once texting
                    // is sorted, so the request stays in context. Without
                    // it SOS still texts — audio just does not record.
                    if (smsGranted == true && stateValue.audioPermissionGranted == false &&
                        (phase == SosPhase.IDLE || phase == SosPhase.HOLDING)
                    ) {
                        MessageRow(
                            icon = Icons.Filled.Mic,
                            title = stringResource(R.string.sos_audio_permission_title),
                            body = stringResource(R.string.sos_audio_permission_body),
                            actionLabel = stringResource(R.string.sos_audio_allow),
                            onAction = { audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                            containerColor = BentoSurface,
                            contentColor = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    // Camera for SOS video: only asked for once texting
                    // is sorted, so the request stays in context. Without
                    // it SOS still texts — video just does not record.
                    if (smsGranted == true && stateValue.cameraPermissionGranted == false &&
                        (phase == SosPhase.IDLE || phase == SosPhase.HOLDING)
                    ) {
                        MessageRow(
                            icon = Icons.Filled.Videocam,
                            title = stringResource(R.string.sos_video_permission_title),
                            body = stringResource(R.string.sos_video_permission_body),
                            actionLabel = stringResource(R.string.sos_video_allow),
                            onAction = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                            containerColor = BentoSurface,
                            contentColor = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    // One settings door for every denied permission.
                    if ((smsGranted == false && "sms" in stateValue.permissionRequestedTypes) ||
                        (stateValue.locationPermissionGranted == false &&
                            "location" in stateValue.permissionRequestedTypes) ||
                        (stateValue.audioPermissionGranted == false &&
                            "audio" in stateValue.permissionRequestedTypes) ||
                        (stateValue.cameraPermissionGranted == false &&
                            "camera" in stateValue.permissionRequestedTypes)
                    ) {
                        DisclosureRow(
                            icon = Icons.Filled.Info,
                            text = stringResource(R.string.sos_permission_denied_settings)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        BentoButton(
                            text = stringResource(R.string.common_open_app_settings),
                            onClick = { openAppSettings() },
                            containerColor = BentoSurfaceMuted,
                            contentColor = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    if (phase == SosPhase.ARMED) {
                        BentoColumnCard(
                            modifier = Modifier.fillMaxWidth(),
                            containerColor = BentoSos,
                            contentColor = BentoOnTile
                        ) {
                            Text(
                                stringResource(R.string.sos_sending_in, stateValue.cancelSecondsRemaining),
                                color = BentoOnTile,
                                fontSize = 24.sp,
                                lineHeight = 30.sp,
                                fontWeight = FontWeight.ExtraBold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = when {
                                    isPractice &&
                                        stateValue.recipientCount == 0 ->
                                        stringResource(
                                            R.string.practice_sos_cancel_none
                                        )
                                    isPractice ->
                                        stringResource(
                                            R.string.practice_sos_cancel_own
                                        )
                                    else ->
                                        stringResource(R.string.sos_sending_hint)
                                },
                                color = BentoOnTile,
                                fontSize = 13.sp,
                                lineHeight = 17.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            BentoButton(
                                text = stringResource(R.string.sos_cancel_button),
                                onClick = { viewModel.cancelSos() },
                                containerColor = BentoSurface,
                                contentColor = BentoSosDeep
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    if (phase == SosPhase.AUTHENTICATING) {
                        LoadingRow(stringResource(R.string.sos_confirming))
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    val confirmation = stateValue.confirmation
                    if (confirmation != null &&
                        (phase == SosPhase.SENT || phase == SosPhase.CANCELLED)
                    ) {
                        val confirmationColor =
                            if (phase == SosPhase.SENT) BentoTeal else BentoSlate
                        BentoColumnCard(
                            modifier = Modifier.fillMaxWidth(),
                            containerColor = confirmationColor,
                            contentColor = BentoOnTile
                        ) {
                            Text(
                                confirmation.resolve(),
                                color = BentoOnTile,
                                fontSize = 16.sp,
                                lineHeight = 21.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                stringResource(R.string.sos_sms_not_guaranteed),
                                color = BentoOnTile,
                                fontSize = 13.sp, lineHeight = 17.sp
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            BentoButton(
                                text = stringResource(R.string.sos_send_again),
                                onClick = { viewModel.reset() },
                                containerColor = BentoSurface,
                                contentColor = confirmationColor
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            BentoButton(
                                text = stringResource(R.string.common_back),
                                onClick = onBack,
                                containerColor = BentoSurface,
                                contentColor = confirmationColor
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    // SMS outbox: queued / sent / failed per recipient.
                    // Queued is never shown as sent.
                    if (phase == SosPhase.SENT && stateValue.smsQueue.isNotEmpty()) {
                        BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                stringResource(R.string.smsqueue_title),
                                color = TextPrimary,
                                fontSize = 17.sp,
                                lineHeight = 22.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            if (stateValue.smsQueue.any { it.state == SmsOutbox.STATE_QUEUED }) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    stringResource(R.string.smsqueue_queued),
                                    color = TextMuted,
                                    fontSize = 13.sp,
                                    lineHeight = 17.sp
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            for (item in stateValue.smsQueue) {
                                val queueColors = when (item.state) {
                                    SmsOutbox.STATE_SENT, SmsOutbox.STATE_DELIVERED ->
                                        BentoTealSoft to BentoTeal
                                    SmsOutbox.STATE_FAILED ->
                                        BentoBrickSoft to BentoBrick
                                    else ->
                                        BentoMustardSoft to BentoMustardInk
                                }
                                Text(
                                    item.recipientPhone,
                                    color = TextPrimary,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                BentoPill(
                                    text = stringResource(
                                        when (item.state) {
                                            SmsOutbox.STATE_SENT, SmsOutbox.STATE_DELIVERED -> R.string.smsqueue_sent
                                            SmsOutbox.STATE_FAILED -> R.string.smsqueue_failed
                                            else -> R.string.smsqueue_queued_pill
                                        }
                                    ),
                                    containerColor = queueColors.first,
                                    contentColor = queueColors.second,
                                    showDot = false
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    // SOS audio: a visible indicator while recording, with
                    // a stop button. Recording started when SOS was
                    // confirmed; stopping here saves it to the vault.
                    if (stateValue.isRecordingAudio) {
                        BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                            FactRow(icon = Icons.Filled.Mic, title = stringResource(R.string.sos_audio_recording))
                            Spacer(modifier = Modifier.height(12.dp))
                            BentoButton(
                                text = stringResource(R.string.sos_audio_stop),
                                onClick = { viewModel.stopAudioRecording(AudioStopReason.USER_STOP) },
                                containerColor = BentoBrick,
                                contentColor = BentoOnTile
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    if (stateValue.isRecordingAudio || stateValue.isRecordingVideo) {
                        DisclosureRow(icon = Icons.Filled.Info, text = stringResource(R.string.sos_recording_leave_note))
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    if (phase == SosPhase.SENT && stateValue.audioSaved) {
                        DisclosureRow(
                            icon = Icons.Filled.Info,
                            text = stringResource(R.string.sos_audio_saved),
                            containerColor = BentoTealSoft,
                            contentColor = BentoTeal
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    if (phase == SosPhase.SENT && stateValue.audioUnavailable) {
                        DisclosureRow(
                            icon = Icons.Filled.Info,
                            text = stringResource(R.string.sos_audio_unavailable),
                            containerColor = BentoBrickSoft,
                            contentColor = BentoBrick
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    // SOS video: a visible indicator while recording, with
                    // a stop button. Recording started when SOS was
                    // confirmed; stopping here saves it to the vault.
                    // No camera preview: the indicator is the requirement,
                    // and skipping PreviewView keeps the lifecycle simple.
                    if (stateValue.isRecordingVideo) {
                        BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                            FactRow(icon = Icons.Filled.Videocam, title = stringResource(R.string.sos_video_recording))
                            Spacer(modifier = Modifier.height(12.dp))
                            BentoButton(
                                text = stringResource(R.string.sos_video_stop),
                                onClick = { viewModel.stopVideoRecording(VideoStopReason.USER_STOP) },
                                containerColor = BentoBrick,
                                contentColor = BentoOnTile
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    if (phase == SosPhase.SENT && stateValue.videoSaved) {
                        DisclosureRow(
                            icon = Icons.Filled.Info,
                            text = stringResource(R.string.sos_video_saved),
                            containerColor = BentoTealSoft,
                            contentColor = BentoTeal
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    if (phase == SosPhase.SENT && stateValue.videoUnavailable) {
                        DisclosureRow(
                            icon = Icons.Filled.Info,
                            text = stringResource(R.string.sos_video_unavailable),
                            containerColor = BentoBrickSoft,
                            contentColor = BentoBrick
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    if (phase == SosPhase.SENT && stateValue.videoPermissionDenied) {
                        DisclosureRow(
                            icon = Icons.Filled.Info,
                            text = stringResource(R.string.sos_video_permission_denied),
                            containerColor = BentoBrickSoft,
                            contentColor = BentoBrick
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    val error = stateValue.error
                    if (error != null) {
                        MessageRow(icon = Icons.Filled.WarningAmber, title = error.resolve(), containerColor = BentoBrickSoft, contentColor = BentoBrick)
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    if (phase == SosPhase.IDLE || phase == SosPhase.HOLDING) {
                        EyebrowLabel(stringResource(R.string.sos_what_help))
                        Spacer(modifier = Modifier.height(8.dp))
                        // Category tiles: a 2-column bento grid, white
                        // tiles, the chosen one filled teal.
                        val categoryEnabled = !stateValue.isBusy && phase == SosPhase.IDLE
                        SOS_CATEGORIES.chunked(2).forEach { rowCategories ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Max),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowCategories.forEach { (category, categoryRes) ->
                                    val selectedCategory = stateValue.category == category
                                    val categoryLabel = stringResource(categoryRes)
                                    BentoCard(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .heightIn(min = 64.dp)
                                            .semantics(mergeDescendants = true) {
                                                role = Role.RadioButton
                                                selected = selectedCategory
                                                contentDescription = categoryLabel
                                            },
                                        onClick = if (categoryEnabled) {
                                            { viewModel.setCategory(category) }
                                        } else {
                                            null
                                        },
                                        containerColor = when {
                                            selectedCategory -> BentoTeal
                                            categoryEnabled -> BentoSurface
                                            else -> BentoSurfaceMuted
                                        },
                                        contentColor = when {
                                            selectedCategory -> BentoOnTile
                                            categoryEnabled -> TextPrimary
                                            else -> TextMuted
                                        }
                                    ) {
                                        Text(
                                            stringResource(categoryRes),
                                            color = when {
                                                selectedCategory -> BentoOnTile
                                                categoryEnabled -> TextPrimary
                                                else -> TextMuted
                                            },
                                            fontSize = 15.sp,
                                            lineHeight = 20.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.fillMaxWidth(),
                                            minLines = 2,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (rowCategories.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                        }
                        Spacer(modifier = Modifier.height(12.dp))

                        // The SOS button. Hold mode: press and keep holding
                        // for 3 seconds to arm SOS. Tap mode: one tap starts
                        // SOS — the device-auth gate and cancel window that
                        // follow are exactly the same as the hold path.
                        val isTapMode = viewModel.sosConfirmationMode == SosConfirmationMode.TAP
                        val sosButtonLabel = if (phase == SosPhase.HOLDING) {
                            stringResource(R.string.sos_keep_holding, (stateValue.holdProgress * 100).toInt())
                        } else if (isTapMode) {
                            stringResource(R.string.sos_tap_to_arm)
                        } else {
                            stringResource(R.string.sos_hold_to_arm)
                        }
                        val sosButtonEnabled = if (isTapMode) tapEnabled else holdEnabled
                        // Responsive hold button: 220dp at normal scale, but
                        // it must never be cut off on a narrow phone or
                        // clipped by its own label at a large font scale, so
                        // it grows with the font scale (capped) and shrinks
                        // to fit the available width.
                        val sosButtonSize = minOf(
                            220.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.4f),
                            ((LocalConfiguration.current.screenWidthDp.dp - 44.dp) * 0.8f)
                                .coerceAtLeast(160.dp)
                        ).coerceAtLeast(160.dp)
                        // Quiet hold progress in the white ring; reduced
                        // motion snaps instead of smoothing.
                        val reducedMotion = LocalReducedMotion.current
                        val animatedHoldProgress by animateFloatAsState(
                            targetValue = stateValue.holdProgress,
                            animationSpec = if (reducedMotion) {
                                snap()
                            } else {
                                tween(durationMillis = 120)
                            },
                            label = "sosHoldProgress"
                        )
                        val armLabel = stringResource(R.string.sos_arm_accessibility)
                        Box(
                            modifier = Modifier
                                .size(sosButtonSize)
                                .align(Alignment.CenterHorizontally)
                                .shadow(6.dp, CircleShape)
                                .clip(CircleShape)
                                .background(BentoOnTile)
                                .semantics(mergeDescendants = true) {
                                    role = Role.Button
                                    contentDescription = sosButtonLabel
                                    stateDescription = if (phase == SosPhase.HOLDING) {
                                        "${(stateValue.holdProgress * 100).toInt()}%"
                                    } else {
                                        sosButtonLabel
                                    }
                                    // Hold mode must not be bypassable by a
                                    // plain accessibility click: long-click
                                    // only. Tap mode is one tap by design.
                                    if (isTapMode) {
                                        onClick(label = armLabel) {
                                            if (sosButtonEnabled) {
                                                viewModel.accessibilityArm()
                                                true
                                            } else false
                                        }
                                    } else {
                                        onLongClick(label = armLabel) {
                                            if (sosButtonEnabled) {
                                                viewModel.accessibilityArm()
                                                true
                                            } else false
                                        }
                                    }
                                }
                                .then(
                                    if (isTapMode) {
                                        Modifier.clickable(enabled = tapEnabled) { viewModel.tapStarted() }
                                    } else {
                                        Modifier.pointerInput(holdEnabled) {
                                            detectTapGestures(
                                                onPress = {
                                                    viewModel.holdStarted()
                                                    tryAwaitRelease()
                                                    viewModel.holdReleased()
                                                }
                                            )
                                        }
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!isTapMode) {
                                val ringColor =
                                    if (sosButtonEnabled) BentoSosDeep else BentoFaint
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val stroke = 10.dp.toPx()
                                    val inset = stroke / 2f
                                    drawArc(
                                        color = ringColor,
                                        startAngle = -90f,
                                        sweepAngle = 360f *
                                            animatedHoldProgress.coerceIn(0f, 1f),
                                        useCenter = false,
                                        topLeft = Offset(inset, inset),
                                        size = Size(
                                            this.size.width - stroke,
                                            this.size.height - stroke
                                        ),
                                        style = Stroke(
                                            width = stroke,
                                            cap = StrokeCap.Round
                                        )
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(sosButtonSize - 20.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (sosButtonEnabled) BentoSos else BentoFaint
                                    )
                                    .padding(horizontal = 24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    sosButtonLabel,
                                    color = BentoOnTile,
                                    fontSize = 19.sp,
                                    lineHeight = 24.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(20.dp))
                    }

                    // The 999 dialler is always available: ACTION_DIAL
                    // opens the dialler, it never calls by itself.
                    BentoButton(
                        text = stringResource(R.string.sos_call_999),
                        onClick = { openDialler() },
                        containerColor = BentoSurface,
                        contentColor = BentoBrick
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    BentoColumnCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = BentoSlate,
                        contentColor = BentoOnTile
                    ) {
                        // SMS honesty before arming; after sending, the
                        // confirmation tile above carries this line instead.
                        if (phase != SosPhase.SENT && phase != SosPhase.CANCELLED) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                BentoIconChip(icon = Icons.Filled.Sms, containerColor = BentoSurface, contentColor = BentoSlate)
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    stringResource(R.string.sos_sms_not_guaranteed),
                                    color = BentoOnTile,
                                    fontSize = 13.sp,
                                    lineHeight = 17.sp,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BentoIconChip(icon = Icons.Filled.Call, containerColor = BentoSurface, contentColor = BentoSlate)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                stringResource(R.string.sos_dialler_note),
                                color = BentoOnTile,
                                fontSize = 13.sp,
                                lineHeight = 17.sp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BentoIconChip(icon = Icons.Filled.Shield, containerColor = BentoSurface, contentColor = BentoSlate)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                stringResource(R.string.sos_no_response_promised),
                                color = BentoOnTile,
                                fontSize = 13.sp,
                                lineHeight = 17.sp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}
