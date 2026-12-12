package com.barsentinel.ui.profile

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.barsentinel.R
import com.barsentinel.data.auth.AuthRepository
import com.barsentinel.data.buddy.BuddyResult
import com.barsentinel.data.buddy.FirestoreBuddyRepository
import com.barsentinel.data.local.UserDao
import com.barsentinel.data.settings.SettingsStore
import com.barsentinel.domain.buddy.PhoneNormalization
import com.barsentinel.data.local.UserEntity
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.profile.ProfileValidation
import com.barsentinel.ui.UiMessage
import com.barsentinel.ui.toUiMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.time.Year
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Profile (completion build, job-list #4): the advocate's own photo,
 * name, phone and self-declared practice details. Room is the source
 * of truth; display name + phone are mirrored to users/{uid} so buddy
 * lookups and other screens can find the advocate. The photo lives
 * only in this phone's internal storage (filesDir/profile/) — it is
 * never uploaded anywhere.
 */
data class ProfileUiState(
    val displayName: String = "",
    val phone: String = "",
    val email: String = "",
    val chamber: String = "",
    val practiceAreas: String = "",
    val enrolmentYear: String = "",
    val photoPath: String = "",
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val message: UiMessage? = null,
    val messageIsError: Boolean = false,
    val notSignedIn: Boolean = false,
    /**
     * The profile exactly as saved in Room, with no auth-name or
     * Settings-phone fallback. The QR card is built from these only,
     * so it can never carry a name or number the advocate has not
     * saved into their profile.
     */
    val savedName: String = "",
    val savedPhone: String = "",
    val savedChamber: String = "",
    val savedPracticeAreas: String = "",
    val savedEnrolmentYear: String = ""
)

class ProfileViewModel(
    private val userDao: UserDao,
    private val authRepository: AuthRepository,
    private val buddyRepository: FirestoreBuddyRepository?,
    context: Context,
    private val settingsStore: SettingsStore? = null
) : ViewModel() {

    /**
     * Every photo file superseded during this edit — the saved photo
     * and each unsaved replacement in turn. All of them are deleted
     * once a save lands on a different photo, so replacing twice (or
     * replacing then removing) never orphans the middle file.
     */
    private val pendingPhotoDeletes = mutableSetOf<String>()

    /** Photo files created this edit that no save has adopted yet. */
    private val unsavedPhotoFiles = mutableSetOf<String>()

    /** The photo path Room currently points at. */
    private var savedPhotoPath: String = ""

    private val profileDir = File(context.filesDir, "profile")

    private val _state = MutableStateFlow(ProfileUiState())
    val state: StateFlow<ProfileUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val user = authRepository.currentUser()
            if (user == null) {
                _state.update { it.copy(isLoading = false, notSignedIn = true) }
                return@launch
            }
            val existing = userDao.getById(user.uid)
            // This account's own Settings number only — never a
            // number another account left on this phone.
            val settingsPhone = settingsStore?.ownPhone(user.uid).orEmpty()
            savedPhotoPath = existing?.photoPath ?: ""
            _state.update {
                it.copy(
                    displayName = existing?.displayName ?: user.displayName ?: "",
                    // Form prefill: profile row, falling back to this
                    // account's Settings own-phone when the row has none.
                    phone = existing?.phone?.takeIf { phone -> phone.isNotBlank() } ?: settingsPhone,
                    email = existing?.email ?: user.email,
                    chamber = existing?.chamber ?: "",
                    practiceAreas = existing?.practiceAreas ?: "",
                    enrolmentYear = existing?.enrolmentYear ?: "",
                    photoPath = existing?.photoPath ?: "",
                    savedName = existing?.displayName ?: "",
                    savedPhone = existing?.phone ?: "",
                    savedChamber = existing?.chamber ?: "",
                    savedPracticeAreas = existing?.practiceAreas ?: "",
                    savedEnrolmentYear = existing?.enrolmentYear ?: "",
                    isLoading = false
                )
            }
        }
    }

    fun clearFeedback() {
        _state.update { it.copy(message = null, messageIsError = false) }
    }

    /** A fresh file for the camera to write into. */
    fun newPhotoFile(): File {
        if (!profileDir.exists()) profileDir.mkdirs()
        return File(profileDir, "photo-${UUID.randomUUID()}.jpg")
    }

    /**
     * Called when the camera reports success. The file is checked
     * exactly like a gallery pick — present, non-empty, within the
     * size bound, really JPEG/PNG by magic bytes — before it becomes
     * the profile photo; a bad file is deleted, never kept.
     */
    fun onPhotoCaptured(file: File) {
        viewModelScope.launch {
            val problem = withContext(Dispatchers.IO) {
                when {
                    !file.exists() || file.length() == 0L ->
                        R.string.profile_photo_not_saved
                    file.length() > MAX_PHOTO_BYTES ->
                        R.string.flows_profile_photo_too_large
                    !hasImageMagic(file) -> R.string.flows_profile_photo_type
                    else -> null
                }
            }
            if (problem != null) {
                withContext(Dispatchers.IO) { deleteQuietly(file.absolutePath) }
                showMessage(UiMessage.Res(problem), isError = true)
                return@launch
            }
            replacePhoto(file.absolutePath)
        }
    }

    /** JPEG/PNG magic bytes, the same check the gallery path makes. */
    private fun hasImageMagic(file: File): Boolean = try {
        val head = ByteArray(4)
        val read = file.inputStream().use { it.read(head) }
        val isPng = read >= 4 &&
            head[0] == 0x89.toByte() && head[1] == 0x50.toByte() &&
            head[2] == 0x4E.toByte() && head[3] == 0x47.toByte()
        val isJpeg = read >= 3 &&
            head[0] == 0xFF.toByte() && head[1] == 0xD8.toByte() && head[2] == 0xFF.toByte()
        isPng || isJpeg
    } catch (_: Exception) {
        false
    }

    /**
     * Called with a gallery Uri: copy its bytes into internal storage.
     * Type-checked (JPEG/PNG only, by MIME and magic bytes), bounded
     * to [MAX_PHOTO_BYTES], and stored with the extension that matches
     * the real type.
     */
    fun onGalleryUri(resolver: ContentResolver, uri: Uri) {
        viewModelScope.launch {
            val mime = runCatching { resolver.getType(uri) }.getOrNull()
            if (mime != null && mime != "image/jpeg" && mime != "image/png") {
                showMessage(UiMessage.Res(R.string.flows_profile_photo_type), isError = true)
                return@launch
            }
            val bytes = try {
                withContext(Dispatchers.IO) {
                    resolver.openInputStream(uri)?.use { input ->
                        val buffer = ByteArray(MAX_PHOTO_BYTES + 1)
                        var total = 0
                        while (true) {
                            val read = input.read(buffer, total, buffer.size - total)
                            if (read < 0) break
                            total += read
                            if (total > MAX_PHOTO_BYTES) break
                        }
                        if (total > MAX_PHOTO_BYTES) null else buffer.copyOf(total)
                    }
                }
            } catch (_: Exception) {
                null
            }
            if (bytes == null) {
                // Null here is either unreadable or over the bound;
                // the size message covers the bound, read failure the rest.
                showMessage(UiMessage.Res(R.string.flows_profile_photo_too_large), isError = true)
                return@launch
            }
            val isPng = bytes.size >= 4 &&
                bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
                bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
            val isJpeg = bytes.size >= 3 &&
                bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()
            if (!isPng && !isJpeg) {
                showMessage(UiMessage.Res(R.string.flows_profile_photo_type), isError = true)
                return@launch
            }
            if (!profileDir.exists()) profileDir.mkdirs()
            val file = File(profileDir, "photo-${UUID.randomUUID()}.${if (isPng) "png" else "jpg"}")
            try {
                withContext(Dispatchers.IO) { file.writeBytes(bytes) }
            } catch (_: Exception) {
                deleteQuietly(file.absolutePath)
                showMessage(UiMessage.Res(R.string.profile_photo_not_saved), isError = true)
                return@launch
            }
            replacePhoto(file.absolutePath)
        }
    }

    fun removePhoto() {
        val oldPath = _state.value.photoPath
        _state.update { it.copy(photoPath = "") }
        if (oldPath.isNotBlank()) {
            pendingPhotoDeletes += oldPath
        }
    }

    private fun replacePhoto(newPath: String) {
        val oldPath = _state.value.photoPath
        _state.update { it.copy(photoPath = newPath) }
        unsavedPhotoFiles += newPath
        // Every superseded file — saved photo and earlier unsaved
        // replacements alike — is tracked, and deleted only after
        // the save that points at the new one succeeds (see save()).
        if (oldPath.isNotBlank() && oldPath != newPath) {
            pendingPhotoDeletes += oldPath
        }
    }

    override fun onCleared() {
        // Abandoning the edit: unsaved replacement files are orphans
        // (Room still points at the saved photo), so they go. The
        // saved photo itself is never touched here.
        if (!_state.value.isSaving) {
            for (path in unsavedPhotoFiles) {
                if (path != savedPhotoPath) deleteQuietly(path)
            }
        }
        super.onCleared()
    }

    private fun deleteQuietly(path: String) {
        if (path.isBlank()) return
        try {
            File(path).delete()
        } catch (_: Exception) {
            // A leftover photo file is harmless; the row no longer points at it.
        }
    }

    /** One primary action: validate, save locally, then mirror name + phone. */
    fun save(
        displayName: String,
        phone: String,
        chamber: String,
        practiceAreas: String,
        enrolmentYear: String
    ) {
        if (_state.value.isSaving) return
        // Dynamic cap: enrolment year may not be in the future. (The
        // fixed 2026 cap inside ProfileValidation is the i18n fixer's
        // file; this check keeps the rule correct every year.)
        val year = enrolmentYear.trim().toIntOrNull()
        if (year != null && year > Year.now().value) {
            showMessage(UiMessage.Res(R.string.flows_profile_year_future), isError = true)
            return
        }
        if (phone.any { it.isLetter() }) {
            showMessage(UiMessage.Res(R.string.flows_phone_letters), isError = true)
            return
        }
        val validationError = ProfileValidation.validateProfile(
            displayName, phone, chamber, practiceAreas, enrolmentYear
        )
        if (validationError != null) {
            showMessage(validationError.toUiMessage(), isError = true)
            return
        }
        val user = authRepository.currentUser()
        if (user == null) {
            _state.update { it.copy(notSignedIn = true) }
            return
        }
        // Normalise the same way buddy matching does, so the mirror,
        // Settings and the profile row all carry one form.
        val normalizedPhone = if (phone.isBlank()) "" else PhoneNormalization.normalize(phone)
        val trimmedName = displayName.trim()
        _state.update { it.copy(isSaving = true, message = null, messageIsError = false) }
        viewModelScope.launch {
            runCatching {
                val existing = userDao.getById(user.uid)
                val entity = (existing ?: UserEntity(
                    id = user.uid,
                    displayName = trimmedName,
                    email = user.email,
                    phone = normalizedPhone,
                    language = "en",
                    createdAtEpochMillis = System.currentTimeMillis()
                )).copy(
                    displayName = trimmedName,
                    email = user.email,
                    phone = normalizedPhone,
                    chamber = chamber.trim(),
                    practiceAreas = practiceAreas.trim(),
                    enrolmentYear = enrolmentYear.trim(),
                    photoPath = _state.value.photoPath
                )
                userDao.insert(entity)
                // Keep Settings in sync: one own-phone value everywhere.
                settingsStore?.setOwnPhone(user.uid, normalizedPhone)
                // Mirror name + phone for buddy lookups. A failure here
                // never loses the local save — the screen says so plainly.
                val remote = buddyRepository?.saveUserRecord(user.uid, trimmedName, normalizedPhone)
                remote as? BuddyResult.Failed
            }.onSuccess { remoteFailure ->
                // Save landed: every superseded photo file can go.
                for (path in pendingPhotoDeletes) {
                    if (path != _state.value.photoPath) deleteQuietly(path)
                }
                pendingPhotoDeletes.clear()
                savedPhotoPath = _state.value.photoPath
                unsavedPhotoFiles.remove(savedPhotoPath)
                _state.update {
                    it.copy(
                        isSaving = false,
                        displayName = trimmedName,
                        phone = normalizedPhone,
                        chamber = chamber.trim(),
                        practiceAreas = practiceAreas.trim(),
                        enrolmentYear = enrolmentYear.trim(),
                        savedName = trimmedName,
                        savedPhone = normalizedPhone,
                        savedChamber = chamber.trim(),
                        savedPracticeAreas = practiceAreas.trim(),
                        savedEnrolmentYear = enrolmentYear.trim(),
                        message = if (remoteFailure != null) {
                            UiMessage.Res(
                                R.string.profile_saved_local_only,
                                listOf(remoteFailure.message)
                            )
                        } else {
                            UiMessage.Res(R.string.profile_saved)
                        },
                        messageIsError = remoteFailure != null
                    )
                }
            }.onFailure {
                _state.update {
                    it.copy(
                        isSaving = false,
                        message = UiMessage.Res(R.string.profile_save_failed),
                        messageIsError = true
                    )
                }
            }
        }
    }

    fun showMessage(message: UiMessage, isError: Boolean) {
        _state.update { it.copy(message = message, messageIsError = isError) }
    }

    private companion object {
        const val MAX_PHOTO_BYTES = 10 * 1024 * 1024
    }
}

class ProfileViewModelFactory(
    private val container: AppContainer,
    private val context: Context
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(ProfileViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return ProfileViewModel(
            container.userDao,
            container.authRepository,
            container.buddyRepository as? FirestoreBuddyRepository,
            context.applicationContext,
            container.settingsStore
        ) as T
    }
}
