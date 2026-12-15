package com.barsentinel.ui.sos

import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.resolve
import com.barsentinel.ui.appLocale
import com.barsentinel.ui.engagementLabel
import com.barsentinel.ui.PermissionHelp
import com.barsentinel.ui.rememberDirectCaller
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
import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.filled.Group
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
import androidx.compose.runtime.rememberUpdatedState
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
import com.barsentinel.domain.settings.SosConfirmationMode
import com.barsentinel.domain.sos.AudioRecording
import com.barsentinel.domain.sos.AudioStopReason
import com.barsentinel.domain.sos.VideoRecording
import com.barsentinel.domain.sos.VideoStopReason
import com.barsentinel.domain.sos.SmsOutbox
import com.barsentinel.domain.sos.SosMachine
import com.barsentinel.domain.sos.SosPhase
import com.barsentinel.domain.sos.SosRecipient
import com.barsentinel.domain.sos.SosHomeRules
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
    /** True when SOS fired but the microphone permission was denied. */
    val audioPermissionDenied: Boolean = false,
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
    /** Null until contacts load; 0 means nobody to text — SOS still fires and records. */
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
    /** Signed-in account id; null means SOS cannot arm until sign-in. */
    val ownerId: String? = null,
    /** "tap" (default when unset) or "hold", from Settings. */
    val confirmationMode: String = SosConfirmationMode.TAP,
    /** Cancel window in seconds (Settings, default 5). */
    val cancelWindowSeconds: Int = SosMachine.DEFAULT_WINDOW_SECONDS,
    /** When the confirmed SOS fired; null until SENT. */
    val sosSentAtEpochMillis: Long? = null,
    /** True when the SOS text carried a location fix; null until SENT. */
    val sosLocationShared: Boolean? = null,
    /** True after "I'm safe — end SOS" closed the SOS. */
    val sosEnded: Boolean = false,
    val sosEndedAtEpochMillis: Long? = null,
    /**
     * An ESCALATING envelope that already exists (left-over SOS),
     * independent of [envelope]/phase: the end-SOS surface shows
     * whenever this is non-null, even in IDLE (C1).
     */
    val escalatingEnvelope: EnvelopeEntity? = null
)

/** One SOS text in the outbox: queued is never shown as sent. */
data class SmsQueueItem(val recipientPhone: String, val state: String, val attempts: Int)

/**
 * SOS, always armed (Direction A redesign). No plan is needed: the
 * recipients are the trusted contacts (the circle), plus the buddy
 * contact when a Watch-me envelope is LIVE. The flow is: tap (or
 * hold, per Settings) -> device-auth gate -> 5-second cancel window
 * (length from Settings, default 5) -> send one SMS per recipient
 * from this phone, with a fresh location fix when one can be had,
 * and start audio + video recording to the vault.
 *
 * Cancelling during the window sends nothing and records nothing.
 * On a confirmed fire with no LIVE/ESCALATING envelope, an internal
 * SOS-session envelope (type "SOS", ESCALATING) is created first, so
 * the timeline, evidence, outbox and mirror machinery works exactly
 * as it does for a Watch-me plan. With a live envelope, firing moves
 * it LIVE -> ESCALATING (re-SOS from ESCALATING stays possible).
 * The mirror update is best effort: a Firestore failure never blocks
 * the local timeline record.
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

    /**
     * The SOS confirmation mode: "tap" is the redesign default (one
     * tap, then the 5-second cancel window); "hold" only when the
     * advocate explicitly picked it in Settings. SettingsStore still
     * reports its legacy hold default for an unset value, so an
     * unset per-account key reads as tap here until the coordinator
     * flips SosConfirmationMode.DEFAULT — an explicit choice is
     * always respected either way.
     */
    private fun confirmationModeFor(uid: String?): String {
        if (uid.isNullOrBlank()) return SosConfirmationMode.TAP
        val prefs = appContext.getSharedPreferences(
            "barsentinel_settings", Context.MODE_PRIVATE
        )
        return if (prefs.contains("sos_confirmation_mode:$uid")) {
            settingsStore.sosConfirmationMode
        } else {
            SosConfirmationMode.TAP
        }
    }

    private val _state = MutableStateFlow(SosUiState())
    val state: StateFlow<SosUiState> = _state.asStateFlow()

    /**
     * App-scoped work that must finish even if the screen/ViewModel
     * goes away: the cancel countdown, the send itself (timeline,
     * mirror, outbox), recording timers and vault saves. Leaving
     * mid-send must never lose the SOS record (C3).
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
            // Owner-scoped: SOS only ever arms for this account.
            // A LIVE (else ESCALATING) Watch-me envelope is used when
            // one exists; with none, SOS stays armed on the circle
            // alone and a session envelope is created at fire time.
            // A routed target that is no longer live never blocks
            // SOS — the live envelope (or the circle) is used instead.
            val uid = authRepository.currentUser()?.uid
            if (uid == null) {
                _state.update { it.copy(isLoading = false, ownerId = null) }
                return@launch
            }
            _state.update {
                it.copy(
                    ownerId = uid,
                    confirmationMode = confirmationModeFor(uid),
                    cancelWindowSeconds = machine.windowSeconds
                )
            }
            loadRecipientCount(uid, _state.value.envelope)
            envelopeDao.getLatestVersionsForOwner(uid).collect { versions ->
                val chosen = pickForSos(versions)
                val escalating = versions.firstOrNull {
                    it.status == EnvelopeLifecycle.ESCALATING &&
                        !SosHomeRules.isStaleEscalating(
                            it.status, it.expectedEndEpochMillis,
                            it.graceMinutes, System.currentTimeMillis()
                        )
                }
                _state.update { it.copy(escalatingEnvelope = escalating) }
                val currentEnvelope = _state.value.envelope
                if (_state.value.phase == SosPhase.IDLE) {
                    _state.update {
                        it.copy(envelope = chosen, isLoading = false)
                    }
                    if (chosen?.id != currentEnvelope?.id ||
                        chosen?.version != currentEnvelope?.version
                    ) {
                        if (chosen != null) {
                            loadBuddy(chosen)
                            observeQueue(chosen.id)
                        } else {
                            _state.update {
                                it.copy(buddyName = null, smsQueue = emptyList())
                            }
                            queueJob?.cancel()
                        }
                        loadRecipientCount(uid, chosen)
                    }
                } else {
                    // Armed/sent: keep the snapshot this SOS is using;
                    // validateArm re-reads fresh state before sending.
                    _state.update { it.copy(isLoading = false) }
                }
            }
        }
        viewModelScope.launch {
            val uid = authRepository.currentUser()?.uid
            if (uid != null) {
                contactDao.getAllForOwner(uid).collect {
                    if (_state.value.phase == SosPhase.IDLE) {
                        loadRecipientCount(uid, _state.value.envelope)
                    }
                }
            }
        }
    }

    /** LIVE before ESCALATING; a plan past end + grace no longer counts as live. */
    private fun pickLiveEnvelope(
        versions: List<EnvelopeEntity>,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): EnvelopeEntity? {
        fun usable(envelope: EnvelopeEntity): Boolean =
            nowEpochMillis <= envelope.expectedEndEpochMillis +
                envelope.graceMinutes.coerceAtLeast(0) * 60_000L
        return versions.firstOrNull {
            it.status == EnvelopeLifecycle.LIVE && usable(it)
        } ?: versions.firstOrNull {
            it.status == EnvelopeLifecycle.ESCALATING && usable(it)
        }
    }

    /** The routed envelope when it is live, else any live envelope, else null (circle-only SOS). */
    private fun pickForSos(versions: List<EnvelopeEntity>): EnvelopeEntity? {
        val routed = targetEnvelopeId?.let { target ->
            versions.firstOrNull { it.id == target }
        }
        if (routed != null && pickLiveEnvelope(listOf(routed)) != null) {
            return routed
        }
        return pickLiveEnvelope(versions)
    }

    /** The advocate's own number: profile first, then the per-account setting. */
    private suspend fun ownPhone(ownerId: String): String? =
        userDao.getById(ownerId)?.phone?.takeIf { it.isNotBlank() }
            ?: settingsStore.ownPhone(ownerId).takeIf { it.isNotBlank() }

    /**
     * SOS recipients, validated: normalised numbers with 10-15 digits
     * only, de-duplicated, and never the advocate's own number
     * (texting yourself is not an alert). Applied when the count is
     * shown and again at send time, so the two can never disagree.
     */
    private fun validSosRecipients(
        recipients: List<SosRecipient>,
        ownPhone: String?
    ): List<SosRecipient> = SosHomeRules.validRecipients(recipients, ownPhone)

    private var recipientLoadSequence = 0

    private fun loadRecipientCount(ownerId: String, envelope: EnvelopeEntity?) {
        // Sequenced: contacts and envelope collectors both trigger
        // loads; only the newest result may land, so a slow stale
        // load can never overwrite a fresher count.
        val sequence = ++recipientLoadSequence
        viewModelScope.launch {
            val resolved = resolveRecipientsFor(ownerId, envelope)
            if (sequence == recipientLoadSequence) {
                _state.update { it.copy(recipientCount = resolved.recipients.size) }
            }
        }
    }

    /** Recipients resolved fresh, with their sources. */
    private data class ResolvedSos(
        val recipients: List<SosRecipient>,
        val buddyPhone: String?,
        val trustedContacts: List<com.barsentinel.data.local.ContactEntity>
    )

    /**
     * Recipients are always the trusted contacts (the circle); when a
     * Watch-me envelope is live, its buddy contact goes first. With no
     * envelope the circle alone is the recipient list.
     */
    private suspend fun resolveRecipientsFor(
        ownerId: String,
        envelope: EnvelopeEntity?
    ): ResolvedSos {
        val buddy = envelope?.buddyId?.let {
            contactDao.getByIdOwned(it, ownerId)
        }
        val trusted = contactDao.getAllForOwnerList(ownerId)
        val recipients = validSosRecipients(
            resolveSosRecipients(
                buddy?.name, buddy?.phone,
                trusted.map { SosRecipient(it.name, it.phone) }
            ),
            ownPhone = ownPhone(ownerId)
        )
        return ResolvedSos(recipients, buddy?.phone, trusted)
    }

    private fun smsPermissionNow(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext, Manifest.permission.SEND_SMS
        ) == PackageManager.PERMISSION_GRANTED

    private fun audioPermissionNow(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

    private fun cameraPermissionNow(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext, Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

    /**
     * Re-reads the live envelope (if any) and re-resolves recipients.
     * Returns the envelope to fire on — null means "no plan: create
     * the SOS-session envelope at confirmed fire" — plus recipients,
     * or an error string resource. The only refusal is no signed-in
     * account (the record needs an owner). No recipients and no
     * SEND_SMS permission never block SOS: it still fires, records
     * audio/video, writes the timeline record and offers 999; the
     * texts queue or plainly do not go out, and the screen says so.
     * It never needs a plan.
     */
    private suspend fun validateArm(
    ): Triple<EnvelopeEntity?, ResolvedSos?, Int?> {
        val uid = authRepository.currentUser()?.uid
            ?: return Triple(null, null, R.string.sos_redesign_sign_in_body)
        val versions = runCatching {
            envelopeDao.getLatestVersionsForOwner(uid).first()
        }.getOrDefault(emptyList())
        val live = pickForSos(versions)
        val resolved = resolveRecipientsFor(uid, live)
        _state.update {
            it.copy(
                ownerId = uid,
                envelope = if (it.phase == SosPhase.SENT) it.envelope else live,
                recipientCount = resolved.recipients.size,
                smsPermissionGranted = smsPermissionNow(),
                confirmationMode = confirmationModeFor(uid),
                cancelWindowSeconds = machine.windowSeconds
            )
        }
        return Triple(live, resolved, null)
    }

    /**
     * The internal SOS-session envelope for a no-plan SOS: ESCALATING
     * from birth, two hours long, first circle contact as buddyId, so
     * timeline/evidence/outbox/mirror work unchanged.
     */
    private suspend fun createSosSessionEnvelope(
        ownerId: String,
        firstContactId: String?,
        nowEpochMillis: Long
    ): EnvelopeEntity {
        val session = EnvelopeEntity(
            id = UUID.randomUUID().toString(),
            ownerId = ownerId,
            version = 1,
            status = EnvelopeLifecycle.ESCALATING,
            type = "SOS",
            venueCategory = "",
            areaLabel = "",
            startEpochMillis = nowEpochMillis,
            expectedEndEpochMillis = nowEpochMillis + 2 * 60 * 60_000L,
            intervalMinutes = 30,
            graceMinutes = 0,
            tier = "",
            rulesetVersion = "",
            buddyId = firstContactId,
            secondContactId = null,
            createdAtEpochMillis = nowEpochMillis
        )
        envelopeDao.insert(session)
        return session
    }

    /** Accessibility arm: same device-auth gate as tap/hold. */
    fun accessibilityArm() {
        tapStarted()
    }

    private fun loadBuddy(envelope: EnvelopeEntity) {
        viewModelScope.launch {
            val buddy = envelope.buddyId?.let { buddyId ->
                contactDao.getByIdOwned(buddyId, envelope.ownerId)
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

    /** Category is optional and never blocks SOS; it can still change during the cancel window. */
    fun setCategory(category: String) {
        val currentPhase = _state.value.phase
        if (currentPhase != SosPhase.IDLE &&
            currentPhase != SosPhase.HOLDING &&
            currentPhase != SosPhase.ARMED
        ) return
        _state.update { it.copy(category = category) }
    }

    /** The hold button is pressed. Re-validates, then starts the 3-second hold. No plan, recipients or SMS permission needed. */
    fun holdStarted() {
        val currentState = _state.value
        if (currentState.ownerId == null) return
        if (currentState.lockState != LockState.READY) return
        if (currentState.isBusy || currentState.phase != SosPhase.IDLE) return
        if (armJob?.isActive == true) return
        armJob = viewModelScope.launch {
            val (_, _, errorRes) = validateArm()
            if (_state.value.phase != SosPhase.IDLE) return@launch
            if (errorRes != null) {
                _state.update {
                    it.copy(error = UiMessage.Res(errorRes))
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
        if (currentState.ownerId == null) return
        if (currentState.lockState != LockState.READY) return
        if (currentState.isBusy || currentState.phase != SosPhase.IDLE) return
        if (armJob?.isActive == true) return
        armJob = viewModelScope.launch {
            val (_, _, errorRes) = validateArm()
            if (_state.value.phase != SosPhase.IDLE) return@launch
            if (errorRes != null) {
                _state.update {
                    it.copy(error = UiMessage.Res(errorRes))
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
        if (machine.phase != SosPhase.AUTHENTICATING) return
        if (armJob?.isActive == true) return
        armJob = viewModelScope.launch {
            val (_, _, errorRes) = validateArm()
            if (machine.phase != SosPhase.AUTHENTICATING) return@launch
            if (errorRes != null) {
                machine.authFailed()
                _state.update {
                    it.copy(
                        phase = SosPhase.IDLE,
                        holdProgress = 0f,
                        authRequested = false,
                        error = UiMessage.Res(errorRes)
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
            countdownJob = saveScope.launch {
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

    /**
     * Auth prompt cancelled by the advocate, or interrupted by a
     * configuration change (rotation) that strands the prompt:
     * reset to IDLE silently so SOS can be tapped again — never
     * leave the machine stuck in AUTHENTICATING (C2).
     */
    fun cancelAuth() {
        if (!machine.authFailed()) return
        _state.update {
            it.copy(
                phase = SosPhase.IDLE,
                holdProgress = 0f,
                authRequested = false
            )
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
        if (machine.phase != SosPhase.ARMED) return
        if (sendJob?.isActive == true) return
        _state.update { it.copy(isBusy = true, error = null, confirmation = null) }
        sendJob = saveScope.launch {
            // Abort before SMS/recording only if nobody is signed in
            // (the record needs an owner). Empty circle and SMS
            // permission off never abort: recording, the record and
            // 999 still work, and the texts queue or plainly do not
            // go out. A plan closing during the countdown never
            // aborts SOS either: the circle-only session envelope
            // takes over.
            val (fresh, resolved, errorRes) = validateArm()
            if (machine.phase != SosPhase.ARMED) {
                _state.update { it.copy(isBusy = false) }
                return@launch
            }
            if (errorRes != null || resolved == null) {
                countdownJob?.cancel()
                machine.cancel()
                _state.update {
                    it.copy(
                        isBusy = false,
                        phase = SosPhase.CANCELLED,
                        cancelSecondsRemaining = 0,
                        confirmation = UiMessage.Res(
                            errorRes
                                ?: R.string.sos_redesign_sign_in_body
                        )
                    )
                }
                return@launch
            }
            val ownerId = _state.value.ownerId
            if (ownerId == null) {
                countdownJob?.cancel()
                machine.cancel()
                _state.update {
                    it.copy(
                        isBusy = false,
                        phase = SosPhase.CANCELLED,
                        cancelSecondsRemaining = 0,
                        confirmation = UiMessage.Res(
                            R.string.sos_redesign_sign_in_body
                        )
                    )
                }
                return@launch
            }
            // Confirmed fire: with no live envelope, create the
            // internal SOS-session envelope now — never earlier, so a
            // cancelled countdown leaves no record behind.
            val currentEnvelope = fresh ?: runCatching {
                createSosSessionEnvelope(
                    ownerId = ownerId,
                    firstContactId = resolved.trustedContacts.firstOrNull()?.id,
                    nowEpochMillis = System.currentTimeMillis()
                )
            }.getOrElse {
                countdownJob?.cancel()
                machine.cancel()
                _state.update {
                    it.copy(
                        isBusy = false,
                        phase = SosPhase.CANCELLED,
                        cancelSecondsRemaining = 0,
                        error = UiMessage.Res(R.string.sos_redesign_record_failed_none)
                    )
                }
                return@launch
            }
            if (fresh == null) {
                observeQueue(currentEnvelope.id)
                _state.update { it.copy(envelope = currentEnvelope, buddyName = null) }
            }
            val recipients = resolved.recipients
            val trustedContacts = resolved.trustedContacts
            val buddyPhone = resolved.buddyPhone
            // Confirmed and validated: recording starts NOW, in
            // parallel with SMS/mirror — not after them.
            machine.markSent()
            startAudioRecording(currentEnvelope)
            videoStartJob = saveScope.launch {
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
            val sendRecipients = recipients
            val category = _state.value.category
            val categoryLabel = SOS_CATEGORIES.firstOrNull { it.first == category }
                ?.second?.let { appContext.getString(it) } ?: category
            val template = SosMessageTemplate(
                template = appContext.getString(R.string.sos_sms_template),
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
            // Recording already started above, whatever happens here.
            // Without SEND_SMS the dispatch fails per recipient and
            // each text lands in the outbox QUEUED — never shown as
            // sent. That first failed dispatch counts as one attempt;
            // the retry worker then defers the row without burning
            // more attempts until permission is granted (ending the
            // SOS cancels the queue). With zero recipients nothing is
            // attempted; the sender still reads a location fix for
            // the mirror.
            val smsPermissionOff = !smsPermissionNow()
            var sendThrew = false
            val result = runCatching {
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
                sendRecipients.isEmpty() ->
                    "; no recipients, no text sent"
                smsPermissionOff && (result?.sentCount ?: 0) == 0 ->
                    "; SMS permission was off, no text sent"
                sendThrew -> "; send failed with an error, no text confirmed sent"
                result?.location == null -> "; location unavailable"
                else -> ""
            }
            val detail = "SOS " +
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
            // the local record.
            runCatching {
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
                        nextCheckInDueEpochMillis =
                            currentEnvelope.expectedEndEpochMillis,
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
                sendThrew -> UiMessage.Res(R.string.sos_send_failed)
                attemptedCount == 0 ->
                    UiMessage.Res(R.string.sos_fired_no_recipients)
                smsPermissionOff && sentCount == 0 &&
                    (result?.queuedCount ?: 0) > 0 -> UiMessage.Res(
                    R.string.sos_fired_sms_queued_no_permission,
                    listOf(result?.queuedCount ?: 0, attemptedCount)
                )
                smsPermissionOff && sentCount == 0 ->
                    UiMessage.Res(R.string.sos_no_permission)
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
                    sosSentAtEpochMillis = now,
                    sosLocationShared = result?.location != null,
                    sosEnded = false,
                    sosEndedAtEpochMillis = null,
                    confirmation = confirmation,
                    // Coded messages only — never raw exception text.
                    error = if (recordResult.isFailure || planChangedDuringSend) {
                        // Copy matches what actually happened: texts
                        // out vs nothing sent are different facts.
                        UiMessage.Res(
                            if (sentCount > 0) {
                                R.string.sos_redesign_record_failed_sent
                            } else {
                                R.string.sos_redesign_record_failed_none
                            }
                        )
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
        // Read the real permission at fire time: the UI state can be
        // stale (granted in Settings, or revoked since the resume
        // check), and stale state must not silently kill recording.
        val audioGranted = audioPermissionNow()
        _state.update { it.copy(audioPermissionGranted = audioGranted) }
        if (!audioGranted) {
            _state.update {
                it.copy(audioUnavailable = true, audioPermissionDenied = true)
            }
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
        audioStartedAt = now
        val generation = ++audioGeneration
        _state.update { it.copy(isRecordingAudio = true, audioUnavailable = false, audioPermissionDenied = false) }
        saveScope.launch {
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
                        accessLogReference = "Captured ${formatTime(appContext, startedAt)} — SOS audio",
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
        val cameraGranted = cameraPermissionNow()
        _state.update { it.copy(cameraPermissionGranted = cameraGranted) }
        if (!cameraGranted) {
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
        saveScope.launch {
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
                        accessLogReference = "Captured ${formatTime(appContext, startedAt)} — SOS video",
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
        // Screen gone for good (not a rotation — that keeps the
        // ViewModel): stop any live recording and SAVE it via
        // saveScope, which outlives this ViewModel. Discarding here
        // would lose evidence the advocate may need; the stop paths
        // are no-ops when nothing is recording, and a cancelled SOS
        // has already discarded its recording explicitly.
        stopAudioRecording(AudioStopReason.ENVELOPE_CLOSED)
        stopVideoRecording(VideoStopReason.ENVELOPE_CLOSED)
        super.onCleared()
    }

    /**
     * "I'm safe — end SOS": stops recording (saved to the vault),
     * closes the envelope ESCALATING -> CLOSED_SOS with a timeline
     * event, cancels still-queued SOS texts, and clears the mirror
     * (SOS fields, location, next check-in), best effort.
     *
     * Reachable from SENT (this session's SOS) and from IDLE with a
     * left-over ESCALATING envelope (C1) — ending an SOS must never
     * require sending a new one first.
     */
    fun endSos() {
        val current = _state.value
        val snapshot = when {
            current.phase == SosPhase.SENT && !current.sosEnded ->
                current.envelope ?: current.escalatingEnvelope
            current.phase == SosPhase.IDLE && !current.sosEnded ->
                current.escalatingEnvelope
            else -> null
        } ?: return
        if (current.isBusy) return
        stopAudioRecording(AudioStopReason.USER_STOP)
        stopVideoRecording(VideoStopReason.USER_STOP)
        _state.update { it.copy(isBusy = true) }
        saveScope.launch {
            val now = System.currentTimeMillis()
            var recordFailed = false
            val closeResult = runCatching {
                val event = database.withTransaction {
                    val freshRow = envelopeDao.getLatestVersion(snapshot.id)
                    if (freshRow == null ||
                        freshRow.ownerId != snapshot.ownerId ||
                        freshRow.status != EnvelopeLifecycle.ESCALATING
                    ) {
                        return@withTransaction null
                    }
                    envelopeDao.update(
                        freshRow.copy(status = EnvelopeLifecycle.CLOSED_SOS)
                    )
                    timelineWriter.recordEvent(
                        envelopeId = snapshot.id,
                        eventType = TimelineChain.CLOSED,
                        canonicalPayload = TimelineChain.statusPayload(
                            EnvelopeLifecycle.CLOSED_SOS,
                            "SOS ended — advocate marked safe"
                        ),
                        timestampEpochMillis = now
                    )
                }
                if (event != null) {
                    chainHeadAnchor?.put(
                        event.envelopeId, event.sequence, event.eventHash
                    )
                }
            }
            recordFailed = closeResult.isFailure
            // Queued texts that have not gone out are cancelled, so
            // nobody gets an SOS after the advocate marked safe.
            runCatching { outboxDao.cancelQueuedForEnvelope(snapshot.id) }
            // Mirror, best effort: closed status with SOS fields,
            // location and next check-in explicitly deleted, so no
            // coordinates or stale sosAt outlive the SOS. A mirror
            // read timeout still writes the minimal clear merge
            // (field deletes only, buddy binding omitted/preserved).
            runCatching {
                val read = withTimeoutOrNull(3_000L) {
                    MirrorReadSentinel(
                        buddyRepository.observeMirror(snapshot.id).first()
                    )
                }
                val existingMirror = read?.mirror
                val cleared = (existingMirror ?: EnvelopeMirror(
                    envelopeId = snapshot.id,
                    advocateUid = snapshot.ownerId,
                    status = EnvelopeLifecycle.CLOSED_SOS,
                    updatedAtEpochMillis = now
                )).copy(
                    status = EnvelopeLifecycle.CLOSED_SOS,
                    sosAtEpochMillis = null,
                    sosCategory = null,
                    nextCheckInDueEpochMillis = null,
                    lastKnownLat = null,
                    lastKnownLng = null,
                    sharingOn = false,
                    locationUpdatedAtEpochMillis = null,
                    locationAccuracyMeters = null,
                    updatedAtEpochMillis = now
                )
                buddyRepository.updateMirror(
                    cleared,
                    includeLocation = true,
                    clearLocation = true,
                    clearSos = true
                )
            }
            _state.update {
                it.copy(
                    isBusy = false,
                    sosEnded = true,
                    sosEndedAtEpochMillis = now,
                    escalatingEnvelope = null,
                    envelope = it.envelope?.copy(
                        status = EnvelopeLifecycle.CLOSED_SOS
                    ),
                    error = if (recordFailed) {
                        UiMessage.Res(
                            R.string.sos_redesign_end_record_failed
                        )
                    } else {
                        it.error
                    }
                )
            }
        }
    }

    /** Sentinel distinguishing mirror-read timeout from no document. */
    private data class MirrorReadSentinel(val mirror: EnvelopeMirror?)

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
                audioPermissionDenied = false,
                videoSaved = false,
                videoUnavailable = false,
                videoPermissionDenied = false,
                sosSentAtEpochMillis = null,
                sosLocationShared = null,
                sosEnded = false,
                sosEndedAtEpochMillis = null,
                // A closed SOS session is not a live plan: the next
                // SOS re-checks for a live envelope, else the circle.
                envelope = it.envelope?.takeIf { envelope ->
                    envelope.status == EnvelopeLifecycle.LIVE ||
                        envelope.status == EnvelopeLifecycle.ESCALATING
                }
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
 * SOS screen, always armed (Direction A). Takes navigation callbacks
 * as parameters — the coordinator wires it into NavGraph. Route
 * "sos?envelopeId={envelopeId}" takes an optional target envelope;
 * a live target (or any LIVE/ESCALATING Watch-me envelope) is used
 * when one exists, and with no plan SOS still fires to the circle.
 * [onStartEnvelope] is kept for the existing NavGraph call site; SOS
 * no longer needs it and the coordinator may drop it.
 *
 * Honest copy throughout: SMS delivery is not guaranteed, 999 opens
 * the dialler and does not call by itself, and no emergency-service
 * response is promised.
 */
@Composable
fun SosScreen(
    onBack: () -> Unit,
    onStartEnvelope: () -> Unit,
    envelopeId: String? = null,
    onOpenCircle: () -> Unit = {}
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
    var backWarning by remember { mutableStateOf<Int?>(null) }
    val currentPhase by rememberUpdatedState(phase)
    DisposableEffect(Unit) {
        onDispose {
            biometricGeneration[0]++
            biometricSignal[0]?.cancel()
            biometricSignal[0] = null
            // Rotation/leaving strands the device-auth prompt: its
            // callback will never land (generation bumped), so reset
            // AUTHENTICATING to IDLE instead of bricking SOS (C2).
            if (currentPhase == SosPhase.AUTHENTICATING) {
                viewModel.cancelAuth()
            }
        }
    }

    // Back while ARMED/mid-send/authenticating is blocked with a
    // warning (C3): Cancel SOS is the way out of the countdown, and
    // leaving mid-send could strand the record. The send itself is
    // app-scoped, so this is belt-and-braces, not the only guard.
    val backBlocked = phase == SosPhase.ARMED ||
        phase == SosPhase.AUTHENTICATING ||
        phase == SosPhase.HOLDING ||
        (stateValue.isBusy && phase != SosPhase.SENT)
    BackHandler(enabled = backBlocked) {
        backWarning = if (phase == SosPhase.ARMED) {
            R.string.sos_redesign_back_blocked
        } else {
            R.string.sos_redesign_back_sending
        }
    }

    // Separate, honestly labelled permission requests.
    val smsPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            PermissionHelp.clearAsked(context, Manifest.permission.SEND_SMS)
        }
        viewModel.onPermissionResult("sms", granted)
    }
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val fine = results[Manifest.permission.ACCESS_FINE_LOCATION] == true
        val coarse = results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (fine) {
            PermissionHelp.clearAsked(
                context, Manifest.permission.ACCESS_FINE_LOCATION
            )
        }
        if (coarse) {
            PermissionHelp.clearAsked(
                context, Manifest.permission.ACCESS_COARSE_LOCATION
            )
        }
        viewModel.setLocationApproximate(!fine && coarse)
        viewModel.onPermissionResult("location", fine || coarse)
    }

    // Microphone on its own: asked when texting is already allowed but
    // the mic is not, so SOS audio is not silently missing.
    val audioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            PermissionHelp.clearAsked(
                context, Manifest.permission.RECORD_AUDIO
            )
        }
        viewModel.onPermissionResult("audio", granted)
    }

    // Camera on its own: same pattern as the microphone, so SOS video
    // is not silently missing when texting is already allowed.
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            PermissionHelp.clearAsked(context, Manifest.permission.CAMERA)
        }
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

    // Leaving the screen stops recording and saves it to the vault
    // — but a configuration change (rotation) is not leaving: the
    // ViewModel and recorders survive it, so recording continues
    // across rotation during SENT (C3).
    DisposableEffect(Unit) {
        onDispose {
            val activity = context as? Activity
            if (activity?.isChangingConfigurations != true) {
                viewModel.stopAudioRecording(AudioStopReason.ENVELOPE_CLOSED)
                viewModel.stopVideoRecording(VideoStopReason.ENVELOPE_CLOSED)
            }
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
        if (smsCheck) {
            PermissionHelp.clearAsked(context, Manifest.permission.SEND_SMS)
        }
        if (locationCheck) {
            PermissionHelp.clearAsked(
                context, Manifest.permission.ACCESS_FINE_LOCATION
            )
        }
        if (audioCheck) {
            PermissionHelp.clearAsked(
                context, Manifest.permission.RECORD_AUDIO
            )
        }
        if (cameraCheck) {
            PermissionHelp.clearAsked(context, Manifest.permission.CAMERA)
        }
        val coarseCheck = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (coarseCheck) {
            PermissionHelp.clearAsked(
                context, Manifest.permission.ACCESS_COARSE_LOCATION
            )
        }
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

    val directCaller = rememberDirectCaller()
    fun openDialler() {
        directCaller.call("999") { intentFailed = true }
    }

    fun openSecuritySettings() {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
        }.onFailure { intentFailed = true }
    }

    fun requestSmsPermission() {
        PermissionHelp.onAllowTapped(context, Manifest.permission.SEND_SMS) {
            smsPermissionLauncher.launch(Manifest.permission.SEND_SMS)
        }
    }
    fun requestLocationPermission() {
        val permissions = listOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        PermissionHelp.onAllowTapped(context, permissions) {
            locationPermissionLauncher.launch(permissions.toTypedArray())
        }
    }
    fun requestAudioPermission() {
        PermissionHelp.onAllowTapped(
            context, Manifest.permission.RECORD_AUDIO
        ) {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    fun requestCameraPermission() {
        PermissionHelp.onAllowTapped(context, Manifest.permission.CAMERA) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // Always armed: no plan is required, and neither are SMS
    // permission or a non-empty circle — SOS still fires, records
    // and writes its record, with the texts queued or plainly not
    // sent. The gates that stay are a signed-in account (the record
    // needs an owner) and a device lock for the auth gate.
    val holdEnabled = stateValue.ownerId != null &&
        lockState == LockState.READY &&
        !stateValue.isBusy &&
        (phase == SosPhase.IDLE || phase == SosPhase.HOLDING)

    val tapEnabled = stateValue.ownerId != null &&
        lockState == LockState.READY &&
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
                } else if (stateValue.ownerId == null) {
                    MessageRow(
                        icon = Icons.Filled.Lock,
                        title = stringResource(R.string.sos_redesign_sign_in_title),
                        body = stringResource(R.string.sos_redesign_sign_in_body),
                        containerColor = BentoTeal,
                        contentColor = BentoOnTile
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    BentoButton(
                        text = stringResource(R.string.sos_call_999),
                        onClick = { openDialler() },
                        containerColor = BentoSurface,
                        contentColor = BentoBrick
                    )
                } else {
                    // Left-over active SOS (C1): end it here,
                    // without sending a new SOS first.
                    if (phase == SosPhase.IDLE &&
                        stateValue.escalatingEnvelope != null &&
                        !stateValue.sosEnded
                    ) {
                        MessageRow(
                            icon = Icons.Filled.WarningAmber,
                            title = stringResource(
                                R.string.sos_redesign_active_title
                            ),
                            body = stringResource(
                                R.string.sos_redesign_active_body
                            ),
                            actionLabel = stringResource(
                                R.string.sos_redesign_im_safe
                            ),
                            onAction = { viewModel.endSos() },
                            containerColor = BentoBrickSoft,
                            contentColor = BentoBrick
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                    if (phase == SosPhase.IDLE && stateValue.sosEnded) {
                        MessageRow(
                            icon = Icons.Filled.Shield,
                            title = stringResource(
                                R.string.sos_redesign_ended_title
                            ),
                            body = stringResource(
                                R.string.sos_redesign_ended_body,
                                formatTime(
                                    context,
                                    stateValue.sosEndedAtEpochMillis
                                        ?: System.currentTimeMillis()
                                )
                            ),
                            containerColor = BentoTealSoft,
                            contentColor = BentoTeal
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                    backWarning?.let { warningRes ->
                        MessageRow(
                            icon = Icons.Filled.WarningAmber,
                            title = stringResource(warningRes),
                            containerColor = BentoBrickSoft,
                            contentColor = BentoBrick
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
                                text = stringResource(R.string.sos_sending_hint),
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
                        BentoButton(
                            text = stringResource(
                                R.string.sos_redesign_cancel_auth
                            ),
                            onClick = {
                                biometricGeneration[0]++
                                biometricSignal[0]?.cancel()
                                biometricSignal[0] = null
                                viewModel.cancelAuth()
                            },
                            containerColor = BentoSurface,
                            contentColor = BentoBrick
                        )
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
                                if (stateValue.sosEnded) {
                                    stringResource(R.string.sos_redesign_ended_title)
                                } else {
                                    confirmation.resolve()
                                },
                                color = BentoOnTile,
                                fontSize = 16.sp,
                                lineHeight = 21.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                if (stateValue.sosEnded) {
                                    stringResource(
                                        R.string.sos_redesign_ended_body,
                                        formatTime(
                                            context,
                                            stateValue.sosEndedAtEpochMillis
                                                ?: System.currentTimeMillis()
                                        )
                                    )
                                } else {
                                    stringResource(R.string.sos_sms_not_guaranteed)
                                },
                                color = BentoOnTile,
                                fontSize = 13.sp, lineHeight = 17.sp
                            )
                            if (phase == SosPhase.SENT && !stateValue.sosEnded) {
                                Spacer(modifier = Modifier.height(12.dp))
                                BentoButton(
                                    text = stringResource(
                                        R.string.sos_redesign_im_safe
                                    ),
                                    onClick = { viewModel.endSos() },
                                    enabled = !stateValue.isBusy,
                                    containerColor = BentoSurface,
                                    contentColor = confirmationColor
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            BentoButton(
                                text = stringResource(R.string.sos_send_again),
                                onClick = { viewModel.reset() },
                                containerColor = BentoSurface,
                                contentColor = confirmationColor
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    // Honest status rows with times: facts only —
                    // what this phone did, and when. SMS and
                    // recording claims derive from actual queue /
                    // recorder state, stated once (no duplicate
                    // recording cards below). Nobody is dispatched
                    // and no response is promised.
                    val sosSentAt = stateValue.sosSentAtEpochMillis
                    if (phase == SosPhase.SENT && sosSentAt != null) {
                        val queue = stateValue.smsQueue
                        val textSent = queue.any {
                            it.state == SmsOutbox.STATE_SENT ||
                                it.state == SmsOutbox.STATE_DELIVERED
                        }
                        val smsTitleRes = when {
                            queue.isEmpty() &&
                                stateValue.recipientCount == 0 ->
                                R.string.sos_redesign_status_sms_none
                            queue.isEmpty() && smsGranted == false ->
                                R.string.sos_redesign_status_sms_no_permission
                            queue.isEmpty() ->
                                // Rows not observed yet; the queue
                                // card below carries the per-person
                                // truth as soon as they land.
                                R.string.sos_redesign_status_sms_queued
                            queue.all {
                                it.state == SmsOutbox.STATE_SENT ||
                                    it.state == SmsOutbox.STATE_DELIVERED
                            } -> R.string.sos_redesign_status_sms
                            queue.any {
                                it.state == SmsOutbox.STATE_SENT ||
                                    it.state == SmsOutbox.STATE_DELIVERED
                            } -> R.string.sos_redesign_status_sms_partial
                            queue.any { it.state == SmsOutbox.STATE_QUEUED } ->
                                R.string.sos_redesign_status_sms_queued
                            else -> R.string.sos_redesign_status_sms_failed
                        }
                        BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                stringResource(
                                    if (textSent) {
                                        R.string.sos_redesign_help_sent
                                    } else {
                                        R.string.sos_redesign_status_title_recorded
                                    }
                                ),
                                color = TextPrimary,
                                fontSize = 17.sp,
                                lineHeight = 22.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            FactRow(
                                icon = Icons.Filled.Sms,
                                title = stringResource(smsTitleRes),
                                value = formatTime(
                                    context, sosSentAt
                                ),
                                showDivider = true
                            )
                            FactRow(
                                icon = Icons.Filled.LocationOn,
                                title = stringResource(
                                    if (stateValue.sosLocationShared == true) {
                                        R.string.sos_redesign_status_location_shared
                                    } else {
                                        R.string.sos_redesign_status_location_unavailable
                                    }
                                ),
                                value = formatTime(
                                    context, sosSentAt
                                ),
                                showDivider = true
                            )
                            // Recording: exactly one statement of
                            // what is (or is not) recording.
                            when {
                                stateValue.isRecordingAudio &&
                                    stateValue.isRecordingVideo -> FactRow(
                                    icon = Icons.Filled.Mic,
                                    title = stringResource(
                                        R.string.sos_redesign_status_recording
                                    ),
                                    subtitle = stringResource(
                                        R.string.sos_recording_leave_note
                                    )
                                )
                                stateValue.isRecordingAudio -> FactRow(
                                    icon = Icons.Filled.Mic,
                                    title = stringResource(
                                        R.string.sos_redesign_status_recording_audio
                                    ),
                                    subtitle = stringResource(
                                        R.string.sos_recording_leave_note
                                    )
                                )
                                stateValue.isRecordingVideo -> FactRow(
                                    icon = Icons.Filled.Videocam,
                                    title = stringResource(
                                        R.string.sos_redesign_status_recording_video
                                    ),
                                    subtitle = stringResource(
                                        R.string.sos_recording_leave_note
                                    )
                                )
                                stateValue.audioSaved ||
                                    stateValue.videoSaved -> FactRow(
                                    icon = Icons.Filled.Description,
                                    title = stringResource(
                                        R.string.sos_redesign_status_recording_saved
                                    )
                                )
                                stateValue.audioUnavailable ||
                                    stateValue.audioPermissionDenied ||
                                    stateValue.videoUnavailable ||
                                    stateValue.videoPermissionDenied -> FactRow(
                                    icon = Icons.Filled.WarningAmber,
                                    title = stringResource(
                                        R.string.sos_redesign_status_recording_unavailable
                                    )
                                )
                            }
                            if (stateValue.audioPermissionDenied &&
                                stateValue.audioPermissionGranted == false
                            ) {
                                Spacer(modifier = Modifier.height(12.dp))
                                MessageRow(
                                    icon = Icons.Filled.Mic,
                                    title = stringResource(
                                        R.string.sos_audio_permission_title
                                    ),
                                    body = stringResource(
                                        R.string.sos_recording_audio_denied_body
                                    ),
                                    actionLabel = stringResource(
                                        R.string.sos_audio_allow
                                    ),
                                    onAction = { requestAudioPermission() }
                                )
                            }
                            if (stateValue.videoPermissionDenied &&
                                stateValue.cameraPermissionGranted == false
                            ) {
                                Spacer(modifier = Modifier.height(12.dp))
                                MessageRow(
                                    icon = Icons.Filled.Videocam,
                                    title = stringResource(
                                        R.string.sos_video_permission_title
                                    ),
                                    body = stringResource(
                                        R.string.sos_recording_video_denied_body
                                    ),
                                    actionLabel = stringResource(
                                        R.string.sos_video_allow
                                    ),
                                    onAction = { requestCameraPermission() }
                                )
                            }
                            if (stateValue.isRecordingAudio) {
                                Spacer(modifier = Modifier.height(8.dp))
                                BentoButton(
                                    text = stringResource(
                                        R.string.sos_audio_stop
                                    ),
                                    onClick = {
                                        viewModel.stopAudioRecording(
                                            AudioStopReason.USER_STOP
                                        )
                                    },
                                    containerColor = BentoBrick,
                                    contentColor = BentoOnTile
                                )
                            }
                            if (stateValue.isRecordingVideo) {
                                Spacer(modifier = Modifier.height(8.dp))
                                BentoButton(
                                    text = stringResource(
                                        R.string.sos_video_stop
                                    ),
                                    onClick = {
                                        viewModel.stopVideoRecording(
                                            VideoStopReason.USER_STOP
                                        )
                                    },
                                    containerColor = BentoBrick,
                                    contentColor = BentoOnTile
                                )
                            }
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
                                    SmsOutbox.STATE_CANCELLED ->
                                        BentoSurfaceMuted to TextMuted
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
                                            SmsOutbox.STATE_CANCELLED ->
                                                R.string.sos_redesign_queue_cancelled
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

                    val error = stateValue.error
                    if (error != null) {
                        MessageRow(icon = Icons.Filled.WarningAmber, title = error.resolve(), containerColor = BentoBrickSoft, contentColor = BentoBrick)
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    if (stateValue.recipientCount == null &&
                        phase == SosPhase.IDLE
                    ) {
                        LoadingRow(
                            stringResource(
                                R.string.sos_redesign_checking_circle
                            )
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    if (phase == SosPhase.IDLE || phase == SosPhase.HOLDING ||
                        phase == SosPhase.ARMED
                    ) {
                        EyebrowLabel(stringResource(R.string.sos_what_help))
                        Spacer(modifier = Modifier.height(8.dp))
                        // Category tiles: a 2-column bento grid, white
                        // tiles, the chosen one filled teal.
                        val categoryEnabled = !stateValue.isBusy && phase != SosPhase.HOLDING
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

                        if (phase == SosPhase.IDLE || phase == SosPhase.HOLDING) {
                        // The SOS button. Hold mode: press and keep holding
                        // for 3 seconds to arm SOS. Tap mode: one tap starts
                        // SOS — the device-auth gate and cancel window that
                        // follow are exactly the same as the hold path.
                        val isTapMode = stateValue.confirmationMode == SosConfirmationMode.TAP
                        val sosButtonLabel = if (phase == SosPhase.HOLDING) {
                            stringResource(R.string.sos_keep_holding, (stateValue.holdProgress * 100).toInt())
                        } else if (isTapMode) {
                            stringResource(
                                R.string.sos_redesign_button_tap,
                                stateValue.cancelWindowSeconds
                            )
                        } else {
                            stringResource(R.string.sos_redesign_button_hold)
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
                                    textAlign = TextAlign.Center,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(20.dp))
                        }
                    }

                    // 999 calls directly once CALL_PHONE is allowed;
                    // without it the number opens in the dialler.
                    BentoButton(
                        text = stringResource(R.string.sos_call_999),
                        onClick = { openDialler() },
                        containerColor = BentoSurface,
                        contentColor = BentoBrick
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    val liveEnvelope = envelope?.takeIf { it.type != "SOS" }
                    BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                        if (liveEnvelope != null) {
                            FactRow(
                                icon = Icons.Filled.Description,
                                title = stringResource(R.string.sos_plan_label),
                                value = engagementLabel(liveEnvelope.type) +
                                    if (liveEnvelope.areaLabel.isBlank()) {
                                        ""
                                    } else {
                                        " · " + liveEnvelope.areaLabel
                                    },
                                showDivider = stateValue.buddyName != null ||
                                    stateValue.locationApproximate
                            )
                            val buddyName = stateValue.buddyName
                            if (buddyName != null) {
                                FactRow(
                                    icon = Icons.Filled.Group,
                                    title = stringResource(R.string.envelope_detail_buddy),
                                    value = buddyName,
                                    showDivider = stateValue.locationApproximate
                                )
                            }
                        } else {
                            // No plan: SOS is still armed, on the circle.
                            FactRow(
                                icon = Icons.Filled.Shield,
                                title = stringResource(
                                    R.string.sos_redesign_no_plan_title
                                ),
                                subtitle = stringResource(
                                    R.string.sos_redesign_no_plan_body
                                ),
                                value = when (val count = stateValue.recipientCount) {
                                    null -> null
                                    0 -> stringResource(
                                        R.string.sos_redesign_circle_empty
                                    )
                                    else -> stringResource(
                                        R.string.sos_redesign_circle_count, count
                                    )
                                },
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

                    if ((phase == SosPhase.IDLE || phase == SosPhase.HOLDING) &&
                        (lockState == LockState.NONE_ENROLLED ||
                        lockState == LockState.NO_HARDWARE)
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

                    if (lockState == LockState.UNAVAILABLE &&
                        (phase == SosPhase.IDLE || phase == SosPhase.HOLDING)
                    ) {
                        MessageRow(
                            icon = Icons.Filled.WarningAmber,
                            title = stringResource(R.string.sos_auth_unavailable_title),
                            body = stringResource(R.string.sos_auth_unavailable_body)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    if (smsGranted == false &&
                        phase != SosPhase.CANCELLED
                    ) {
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

                    if (stateValue.recipientCount == 0 &&
                        (phase == SosPhase.IDLE ||
                            phase == SosPhase.HOLDING ||
                            phase == SosPhase.SENT)
                    ) {
                        MessageRow(
                            icon = Icons.Filled.Group,
                            title = stringResource(R.string.sos_no_recipients_title),
                            body = stringResource(R.string.sos_no_recipients_body),
                            actionLabel = stringResource(
                                R.string.sos_redesign_add_circle
                            ),
                            onAction = onOpenCircle
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    // Location, microphone and camera cards are
                    // always visible in IDLE when missing — never
                    // collapsed behind a setup toggle, which is how
                    // recording stayed invisible. SOS fires without
                    // them; each card says what is missing, and its
                    // Allow tap opens the system dialog or, once
                    // permanently denied, app Settings.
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

                    if (stateValue.audioPermissionGranted == false &&
                        (phase == SosPhase.IDLE || phase == SosPhase.HOLDING)
                    ) {
                        MessageRow(
                            icon = Icons.Filled.Mic,
                            title = stringResource(R.string.sos_audio_permission_title),
                            body = stringResource(R.string.sos_audio_permission_body),
                            actionLabel = stringResource(R.string.sos_audio_allow),
                            onAction = { requestAudioPermission() },
                            containerColor = BentoSurface,
                            contentColor = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    if (stateValue.cameraPermissionGranted == false &&
                        (phase == SosPhase.IDLE || phase == SosPhase.HOLDING)
                    ) {
                        MessageRow(
                            icon = Icons.Filled.Videocam,
                            title = stringResource(R.string.sos_video_permission_title),
                            body = stringResource(R.string.sos_video_permission_body),
                            actionLabel = stringResource(R.string.sos_video_allow),
                            onAction = { requestCameraPermission() },
                            containerColor = BentoSurface,
                            contentColor = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }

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
