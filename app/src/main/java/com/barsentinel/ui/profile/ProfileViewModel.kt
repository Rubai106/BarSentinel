package com.barsentinel.ui.profile

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.barsentinel.BarSentinelApp
import com.barsentinel.R
import com.barsentinel.data.auth.AuthRepository
import com.barsentinel.data.buddy.BuddyResult
import com.barsentinel.data.buddy.FirestoreBuddyRepository
import com.barsentinel.data.local.UserDao
import com.barsentinel.data.local.UserEntity
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.profile.ProfileValidation
import com.barsentinel.ui.UiMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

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
    val notSignedIn: Boolean = false
)

class ProfileViewModel(
    private val userDao: UserDao,
    private val authRepository: AuthRepository,
    private val buddyRepository: FirestoreBuddyRepository?,
    context: Context
) : ViewModel() {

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
            _state.update {
                it.copy(
                    displayName = existing?.displayName ?: user.displayName ?: "",
                    phone = existing?.phone ?: "",
                    email = existing?.email ?: user.email,
                    chamber = existing?.chamber ?: "",
                    practiceAreas = existing?.practiceAreas ?: "",
                    enrolmentYear = existing?.enrolmentYear ?: "",
                    photoPath = existing?.photoPath ?: "",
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

    /** Called when the camera reports success: keep the file, drop the old photo. */
    fun onPhotoCaptured(file: File) {
        if (!file.exists()) {
            showMessage(UiMessage.Res(R.string.profile_photo_not_saved), isError = true)
            return
        }
        replacePhoto(file.absolutePath)
    }

    /** Called with a gallery Uri: copy its bytes into internal storage. */
    fun onGalleryUri(resolver: ContentResolver, uri: Uri) {
        viewModelScope.launch {
            val bytes = try {
                resolver.openInputStream(uri)?.use { it.readBytes() }
            } catch (_: Exception) {
                null
            }
            if (bytes == null) {
                showMessage(UiMessage.Res(R.string.profile_gallery_read_failed), isError = true)
                return@launch
            }
            if (!profileDir.exists()) profileDir.mkdirs()
            val file = File(profileDir, "photo-${UUID.randomUUID()}.jpg")
            try {
                file.writeBytes(bytes)
            } catch (_: Exception) {
                showMessage(UiMessage.Res(R.string.profile_photo_not_saved), isError = true)
                return@launch
            }
            replacePhoto(file.absolutePath)
        }
    }

    fun removePhoto() {
        val oldPath = _state.value.photoPath
        _state.update { it.copy(photoPath = "") }
        deleteQuietly(oldPath)
    }

    private fun replacePhoto(newPath: String) {
        val oldPath = _state.value.photoPath
        _state.update { it.copy(photoPath = newPath) }
        if (oldPath != newPath) deleteQuietly(oldPath)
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
        val validationError = ProfileValidation.validateProfile(
            displayName, phone, chamber, practiceAreas, enrolmentYear
        )
        if (validationError != null) {
            showMessage(UiMessage.Text(validationError), isError = true)
            return
        }
        val user = authRepository.currentUser()
        if (user == null) {
            _state.update { it.copy(notSignedIn = true) }
            return
        }
        val normalizedPhone = ProfileValidation.normalizedPhone(phone)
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
                // Mirror name + phone for buddy lookups. A failure here
                // never loses the local save — the screen says so plainly.
                val remote = buddyRepository?.saveUserRecord(user.uid, trimmedName, normalizedPhone)
                remote as? BuddyResult.Failed
            }.onSuccess { remoteFailure ->
                _state.update {
                    it.copy(
                        isSaving = false,
                        displayName = trimmedName,
                        phone = normalizedPhone,
                        chamber = chamber.trim(),
                        practiceAreas = practiceAreas.trim(),
                        enrolmentYear = enrolmentYear.trim(),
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
            context.applicationContext
        ) as T
    }
}
