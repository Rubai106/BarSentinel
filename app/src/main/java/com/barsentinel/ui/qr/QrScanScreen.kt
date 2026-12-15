package com.barsentinel.ui.qr

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import com.barsentinel.R
import com.barsentinel.data.auth.AuthRepository
import com.barsentinel.data.local.ContactDao
import com.barsentinel.data.local.ContactEntity
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.qr.QrCard
import com.barsentinel.domain.qr.QrCardPayload
import com.barsentinel.domain.settings.SettingsValidation
import com.barsentinel.ui.UiMessage
import com.barsentinel.ui.toUiMessage
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoPill
import com.barsentinel.ui.components.ProfileAvatar
import com.barsentinel.ui.components.MessageRow
import com.barsentinel.ui.components.FactRow
import com.barsentinel.ui.components.DisclosureRow
import com.barsentinel.ui.resolve
import com.barsentinel.ui.theme.BentoBorder
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BarSentinelShapes
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoSlate
import com.barsentinel.ui.theme.BentoSurfaceMuted
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealDeep
import com.barsentinel.ui.theme.BentoTealSoft
import com.barsentinel.ui.theme.Danger
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.EnumMap
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Scan another advocate's QR card in person and add them as a trusted
 * contact. The card is self-declared — the screen labels it so, the name
 * and phone stay editable before saving, and nothing is added until the
 * one action on the review step is tapped.
 */

enum class QrScanPhase { Scanning, NotACard, Review, Added }

private class SelfContactException : Exception()

data class QrScanUiState(
    val phase: QrScanPhase = QrScanPhase.Scanning,
    val card: QrCard? = null,
    val message: UiMessage? = null,
    val messageIsError: Boolean = false,
    val isSaving: Boolean = false
)

class QrScanViewModel(
    private val contactDao: ContactDao,
    private val authRepository: AuthRepository? = null,
    private val userDao: com.barsentinel.data.local.UserDao? = null,
    private val settingsStore: com.barsentinel.data.settings.SettingsStore? = null
) : ViewModel() {

    private val _state = MutableStateFlow(QrScanUiState())
    val state: StateFlow<QrScanUiState> = _state.asStateFlow()

    /** One decode wins; later frames from the same scan are ignored. */
    fun onDecoded(text: String) {
        if (_state.value.phase != QrScanPhase.Scanning) return
        val card = QrCardPayload.parse(text)
        _state.update {
            if (card == null) {
                it.copy(phase = QrScanPhase.NotACard, card = null, message = null)
            } else {
                it.copy(phase = QrScanPhase.Review, card = card, message = null)
            }
        }
    }

    fun scanAgain() {
        _state.update {
            it.copy(phase = QrScanPhase.Scanning, card = null, message = null)
        }
    }

    fun onCameraFailed() {
        if (_state.value.phase != QrScanPhase.Scanning) return
        _state.update {
            it.copy(
                message = UiMessage.Res(R.string.qr_camera_failed),
                messageIsError = true
            )
        }
    }

    fun addAsTrustedContact(name: String, phone: String) {
        // One save at a time: a double tap must not insert twice.
        if (_state.value.isSaving) return
        val validationError = SettingsValidation.validateContact(name, phone)
        if (validationError != null) {
            _state.update {
                it.copy(message = validationError.toUiMessage(), messageIsError = true)
            }
            return
        }
        val trimmedName = name.trim()
        val normalizedPhone = SettingsValidation.normalizedPhone(phone)
        _state.update { it.copy(isSaving = true, message = null, messageIsError = false) }
        viewModelScope.launch {
            runCatching {
                val uid = authRepository?.currentUser()?.uid
                    ?: throw IllegalStateException("Nobody is signed in")
                // Never your own number: a self-contact makes you
                // your own buddy/SOS recipient.
                val ownNumbers = listOf(
                    userDao?.getById(uid)?.phone.orEmpty(),
                    settingsStore?.ownPhone(uid).orEmpty()
                ).map { SettingsValidation.normalizedPhone(it) }
                    .filter { it.isNotBlank() }
                if (normalizedPhone in ownNumbers) {
                    throw SelfContactException()
                }
                val alreadyThere = contactDao.getAllForOwnerList(uid).any { contact ->
                    SettingsValidation.normalizedPhone(contact.phone) == normalizedPhone
                }
                if (alreadyThere) {
                    false
                } else {
                    contactDao.insert(
                        ContactEntity(
                            id = UUID.randomUUID().toString(),
                            name = trimmedName,
                            phone = normalizedPhone,
                            relationshipLabel = "",
                            ownerId = uid
                        )
                    )
                    true
                }
            }.onSuccess { inserted ->
                _state.update {
                    if (inserted) {
                        it.copy(
                            phase = QrScanPhase.Added,
                            isSaving = false,
                            message = UiMessage.Res(
                                R.string.qr_added,
                                listOf(trimmedName)
                            ),
                            messageIsError = false
                        )
                    } else {
                        it.copy(
                            isSaving = false,
                            message = UiMessage.Res(R.string.qr_already_contact),
                            messageIsError = true
                        )
                    }
                }
            }.onFailure { error ->
                _state.update {
                    it.copy(
                        isSaving = false,
                        message = UiMessage.Res(
                            if (error is SelfContactException) {
                                R.string.contact_self_not_allowed
                            } else {
                                R.string.qr_add_failed
                            }
                        ),
                        messageIsError = true
                    )
                }
            }
        }
    }
}

class QrScanViewModelFactory(
    private val container: AppContainer
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(QrScanViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return QrScanViewModel(
            container.contactDao,
            container.authRepository,
            container.userDao,
            container.settingsStore
        ) as T
    }
}

private enum class CameraPermission { Unknown, Granted, Denied }

@Composable
fun QrScanScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as BarSentinelApp
    val viewModel: QrScanViewModel = viewModel(
        factory = QrScanViewModelFactory(app.container)
    )
    val state by viewModel.state.collectAsState()

    var permission by remember {
        mutableStateOf(
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                CameraPermission.Granted
            } else {
                CameraPermission.Unknown
            }
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permission = if (granted) CameraPermission.Granted else CameraPermission.Denied
    }
    LaunchedEffect(Unit) {
        if (permission == CameraPermission.Unknown) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }
    // Returning from the app-settings deep link: pick up a camera
    // permission granted there without making the user leave and
    // re-enter this screen.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME &&
                permission == CameraPermission.Denied &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                permission = CameraPermission.Granted
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground)
    ) {
        IconButton(onClick = onBack, modifier = Modifier.padding(start = 10.dp)) {
            Icon(
                Icons.Filled.ArrowBack,
                contentDescription = stringResource(R.string.common_back),
                tint = TextPrimary
            )
        }
        Column(
            modifier = Modifier
                // weight(1f), not fillMaxSize(): a fillMaxSize child of
                // this Column measures a full screen tall, so the bottom
                // (below the back button) could never be scrolled into
                // view. imePadding comes before the scroll so the
                // keyboard shrinks the viewport instead of covering it.
                .weight(1f)
                .align(Alignment.CenterHorizontally)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(
                stringResource(R.string.qr_scan_title),
                color = TextPrimary,
                fontSize = 30.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(16.dp))

            when {
                permission == CameraPermission.Denied -> {
                    MessageTile(
                        text = stringResource(R.string.qr_camera_denied),
                        isError = false,
                        isNotice = true
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    BentoButton(
                        text = stringResource(R.string.qr_camera_try_again),
                        onClick = {
                            permissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    BentoButton(
                        text = stringResource(R.string.qr_open_app_settings),
                        onClick = {
                            // Deep link to this app's system settings,
                            // where the camera permission can be turned
                            // on after a permanent denial.
                            val settingsIntent = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null)
                            )
                            runCatching { context.startActivity(settingsIntent) }
                        },
                        containerColor = BentoSurface,
                        contentColor = BentoTeal
                    )
                }
                state.phase == QrScanPhase.Scanning -> {
                    if (permission == CameraPermission.Granted) {
                        Box(
                            modifier = Modifier
                                .widthIn(max = 420.dp)
                                .fillMaxWidth()
                                .align(Alignment.CenterHorizontally)
                                .aspectRatio(3f / 4f)
                        ) {
                            QrCameraPreview(
                                onDecoded = viewModel::onDecoded,
                                onCameraFailed = viewModel::onCameraFailed,
                                modifier = Modifier.fillMaxSize()
                            )
                            BentoPill(
                                text = stringResource(R.string.qr_scan_hint),
                                containerColor = BentoSurface,
                                contentColor = BentoInk,
                                showDot = false,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(12.dp)
                            )
                        }
                    }
                    state.message?.let { message ->
                        Spacer(modifier = Modifier.height(12.dp))
                        MessageTile(text = message.resolve(), isError = state.messageIsError)
                    }
                }
                state.phase == QrScanPhase.NotACard -> {
                    MessageTile(
                        text = stringResource(R.string.qr_not_a_card),
                        isError = false,
                        isNotice = true
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    BentoButton(
                        text = stringResource(R.string.qr_scan_again),
                        onClick = viewModel::scanAgain
                    )
                }
                state.phase == QrScanPhase.Review -> {
                    val card = state.card
                    if (card != null) {
                        ReviewCard(
                            card = card,
                            message = state.message,
                            messageIsError = state.messageIsError,
                            isSaving = state.isSaving,
                            onAdd = viewModel::addAsTrustedContact
                        )
                    }
                }
                state.phase == QrScanPhase.Added -> {
                    state.message?.let { message ->
                        MessageTile(text = message.resolve(), isError = false)
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                    BentoButton(
                        text = stringResource(R.string.qr_done),
                        onClick = onBack
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    BentoButton(
                        text = stringResource(R.string.qr_scan_another),
                        onClick = viewModel::scanAgain,
                        containerColor = BentoSurface,
                        contentColor = BentoTeal
                    )
                }
            }
        }
    }
}

@Composable
private fun ReviewCard(
    card: QrCard,
    message: UiMessage?,
    messageIsError: Boolean,
    isSaving: Boolean,
    onAdd: (String, String) -> Unit
) {
    var nameText by remember(card) { mutableStateOf(card.name) }
    var phoneText by remember(card) { mutableStateOf(card.phone) }

    BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProfileAvatar(name = card.name, size = 48.dp)
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                card.name,
                color = BentoInk,
                fontSize = 17.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
        if (card.chamber.isNotBlank()) {
            FactRow(
                icon = Icons.Filled.Place,
                title = stringResource(R.string.profile_chamber_label),
                value = card.chamber,
                showDivider = card.practiceAreas.isNotBlank() || card.enrolmentYear.isNotBlank()
            )
        }
        if (card.practiceAreas.isNotBlank()) {
            FactRow(
                icon = Icons.Filled.Description,
                title = stringResource(R.string.profile_areas_label),
                value = card.practiceAreas,
                showDivider = card.enrolmentYear.isNotBlank()
            )
        }
        if (card.enrolmentYear.isNotBlank()) {
            FactRow(
                icon = Icons.Filled.Schedule,
                title = stringResource(R.string.profile_year_label),
                value = card.enrolmentYear
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        DisclosureRow(icon = Icons.Filled.Shield, text = stringResource(R.string.qr_not_verified))
    }
    Spacer(modifier = Modifier.height(12.dp))

    BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
        QrTextField(
            value = nameText,
            onValueChange = { nameText = it },
            label = stringResource(R.string.qr_name_label),
            enabled = !isSaving
        )
        Spacer(modifier = Modifier.height(12.dp))
        QrTextField(
            value = phoneText,
            onValueChange = { phoneText = it },
            label = stringResource(R.string.qr_phone_label),
            enabled = !isSaving,
            keyboardType = KeyboardType.Phone
        )
    }

    message?.let { shown ->
        Spacer(modifier = Modifier.height(12.dp))
        MessageTile(text = shown.resolve(), isError = messageIsError)
    }

    Spacer(modifier = Modifier.height(16.dp))
    BentoButton(
        text = if (isSaving) stringResource(R.string.common_saving)
        else stringResource(R.string.qr_add_contact),
        onClick = { onAdd(nameText, phoneText) },
        enabled = !isSaving
    )
}

@Composable
private fun MessageTile(text: String, isError: Boolean, isNotice: Boolean = false) {
    MessageRow(
        icon = when {
            isError -> Icons.Filled.WarningAmber
            isNotice -> Icons.Filled.Info
            else -> Icons.Filled.CheckCircle
        },
        title = text,
        containerColor = when {
            isError -> BentoBrickSoft
            isNotice -> BentoMustardSoft
            else -> BentoTealSoft
        },
        contentColor = when {
            isError -> Danger
            isNotice -> BentoMustardInk
            else -> BentoTealDeep
        }
    )
}

@Composable
private fun QrTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    enabled: Boolean,
    keyboardType: KeyboardType = KeyboardType.Text
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, color = TextMuted, fontSize = 14.sp, lineHeight = 20.sp) },
        singleLine = true,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = BentoInk,
            unfocusedTextColor = BentoInk,
            disabledTextColor = TextSecondary,
            focusedContainerColor = BentoSurface,
            unfocusedContainerColor = BentoSurfaceMuted,
            disabledContainerColor = BentoSurfaceMuted,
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

/**
 * CameraX preview + QR analysis, bound to the screen's lifecycle and torn
 * down with it. Analysis stops as soon as one code is delivered — the
 * screen leaves the scanning phase and this composable leaves with it.
 */
@Composable
private fun QrCameraPreview(
    onDecoded: (String) -> Unit,
    onCameraFailed: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember(context) { PreviewView(context) }

    DisposableEffect(lifecycleOwner, previewView) {
        val executor = Executors.newSingleThreadExecutor()
        val disposed = AtomicBoolean(false)
        var provider: ProcessCameraProvider? = null
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener(
            {
                if (disposed.get()) return@addListener
                try {
                    val cameraProvider = future.get()
                    provider = cameraProvider
                    val preview = Preview.Builder().build().also { built ->
                        built.setSurfaceProvider(previewView.surfaceProvider)
                    }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also { built ->
                            built.setAnalyzer(executor, QrAnalyzer(onDecoded))
                        }
                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis
                    )
                } catch (_: Exception) {
                    onCameraFailed()
                }
            },
            ContextCompat.getMainExecutor(context)
        )
        onDispose {
            disposed.set(true)
            provider?.unbindAll()
            executor.shutdown()
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(BentoSlate)
    )
}

/** Decodes one QR code from the Y plane of each camera frame. */
private class QrAnalyzer(
    private val onDecoded: (String) -> Unit
) : ImageAnalysis.Analyzer {

    private val delivered = AtomicBoolean(false)
    private val reader = MultiFormatReader()
    private val hints: Map<DecodeHintType, Any> = EnumMap<DecodeHintType, Any>(
        DecodeHintType::class.java
    ).apply {
        put(DecodeHintType.POSSIBLE_FORMATS, listOf(BarcodeFormat.QR_CODE))
        put(DecodeHintType.TRY_HARDER, true)
    }

    override fun analyze(image: ImageProxy) {
        try {
            if (delivered.get()) return
            val text = decode(image) ?: return
            if (delivered.compareAndSet(false, true)) {
                onDecoded(text)
            }
        } catch (_: Exception) {
            // A bad frame is not an error worth showing; the next one may read.
        } finally {
            image.close()
        }
    }

    private fun decode(image: ImageProxy): String? {
        val plane = image.planes.firstOrNull() ?: return null
        val width = image.width
        val height = image.height
        val buffer = plane.buffer
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride

        // Copy the Y plane into a tight width*height array, honouring the
        // row padding (and pixel stride) the camera may add.
        val luminance = ByteArray(width * height)
        if (pixelStride == 1 && rowStride == width) {
            buffer.rewind()
            buffer.get(luminance, 0, minOf(luminance.size, buffer.remaining()))
        } else if (pixelStride == 1) {
            for (row in 0 until height) {
                buffer.position(row * rowStride)
                buffer.get(luminance, row * width, width)
            }
        } else {
            for (row in 0 until height) {
                for (column in 0 until width) {
                    luminance[row * width + column] =
                        buffer.get(row * rowStride + column * pixelStride)
                }
            }
        }

        // Camera frames arrive in sensor orientation; rotate upright so a
        // portrait-held phone reads a portrait-held card.
        val rotation = ((image.imageInfo.rotationDegrees % 360) + 360) % 360
        val (upright, uprightWidth, uprightHeight) =
            rotateClockwise(luminance, width, height, rotation)

        val source = PlanarYUVLuminanceSource(
            upright,
            uprightWidth,
            uprightHeight,
            0,
            0,
            uprightWidth,
            uprightHeight,
            false
        )
        return try {
            reader.decode(BinaryBitmap(HybridBinarizer(source)), hints).text
        } catch (_: ReaderException) {
            null
        }
    }

    /** Rotates a tight luminance array clockwise by 0/90/180/270 degrees. */
    private fun rotateClockwise(
        data: ByteArray,
        width: Int,
        height: Int,
        degrees: Int
    ): Triple<ByteArray, Int, Int> = when (degrees) {
        90 -> {
            val rotated = ByteArray(data.size)
            for (y in 0 until height) {
                for (x in 0 until width) {
                    rotated[x * height + (height - 1 - y)] = data[y * width + x]
                }
            }
            Triple(rotated, height, width)
        }
        180 -> {
            val rotated = ByteArray(data.size)
            for (index in data.indices) {
                rotated[data.size - 1 - index] = data[index]
            }
            Triple(rotated, width, height)
        }
        270 -> {
            val rotated = ByteArray(data.size)
            for (y in 0 until height) {
                for (x in 0 until width) {
                    rotated[(width - 1 - x) * height + y] = data[y * width + x]
                }
            }
            Triple(rotated, height, width)
        }
        else -> Triple(data, width, height)
    }
}
