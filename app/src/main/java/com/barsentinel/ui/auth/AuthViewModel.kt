package com.barsentinel.ui.auth
import com.barsentinel.ui.UiMessage
import com.barsentinel.R

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.barsentinel.data.auth.AuthRepository
import com.barsentinel.data.auth.AuthResult
import com.barsentinel.data.auth.AuthState
import com.barsentinel.data.auth.PasswordResetResult
import com.barsentinel.data.auth.SignedInUser
import com.barsentinel.data.local.UserDao
import com.barsentinel.data.local.UserEntity
import com.barsentinel.di.AppContainer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AuthMode { REGISTER, LOGIN }

/**
 * Registration and login (spec §14). Email + password: registration
 * collects a display name first; login does not. The password is
 * stored by Firebase only — the app never sees or stores it. The
 * signed-in user is held in state; Firebase itself persists the
 * session, so the advocate stays signed in across restarts until they
 * sign out. The session is observed through the repository's
 * auth-state flow, not read once at construction: Firebase can report
 * no current user while it is still restoring a saved session, so
 * Loading is its own state, distinct from signed out — a returning
 * user never briefly sees the login screen for a session that is
 * about to be restored.
 */
data class AuthUiState(
    val mode: AuthMode = AuthMode.REGISTER,
    val displayName: String = "",
    val email: String = "",
    val password: String = "",
    val confirmPassword: String = "",
    val isBusy: Boolean = false,
    val error: UiMessage? = null,
    /** Confirmation line (e.g. reset email sent), shown in green, not red. */
    val notice: UiMessage? = null,
    val signedInUser: SignedInUser? = null,
    val isAuthLoading: Boolean = true,
    val isConfigured: Boolean = true
)

class AuthViewModel(
    private val authRepository: AuthRepository,
    private val userDao: UserDao
) : ViewModel() {

    private val _state = MutableStateFlow(
        AuthUiState(isConfigured = authRepository.isConfigured)
    )
    val state: StateFlow<AuthUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            authRepository.authState.collect { authState ->
                _state.update { current ->
                    when (authState) {
                        AuthState.Loading -> current.copy(isAuthLoading = true)
                        AuthState.SignedOut -> current.copy(
                            isAuthLoading = false,
                            signedInUser = null
                        )
                        is AuthState.SignedIn -> current.copy(
                            isAuthLoading = false,
                            // Keep the richer profile name the sign-in
                            // flow resolved (form / Room) over Firebase's
                            // own record: the listener can fire after
                            // the sign-in flow already set the user.
                            signedInUser = if (current.signedInUser?.uid == authState.user.uid) {
                                current.signedInUser
                            } else {
                                authState.user
                            }
                        )
                    }
                }
            }
        }
    }

    fun setMode(mode: AuthMode) {
        _state.update {
            it.copy(mode = mode, error = null, notice = null)
        }
    }

    fun setDisplayName(name: String) {
        _state.update { it.copy(displayName = name, error = null, notice = null) }
    }

    fun setEmail(email: String) {
        _state.update { it.copy(email = email, error = null, notice = null) }
    }

    fun setPassword(password: String) {
        _state.update { it.copy(password = password, error = null, notice = null) }
    }

    fun setConfirmPassword(password: String) {
        _state.update { it.copy(confirmPassword = password, error = null, notice = null) }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    /** One submit button for both modes: register or log in. */
    fun submit() {
        val current = _state.value
        if (current.isBusy) return
        if (current.mode == AuthMode.REGISTER) {
            if (current.displayName.trim().length < 2) {
                _state.update { it.copy(error = UiMessage.Res(R.string.auth_error_name)) }
                return
            }
            if (!isEmailOk(current.email)) {
                _state.update { it.copy(error = UiMessage.Res(R.string.auth_error_email)) }
                return
            }
            val passwordError = passwordError(current.password)
            if (passwordError != null) {
                _state.update { it.copy(error = passwordError) }
                return
            }
            if (current.password != current.confirmPassword) {
                _state.update { it.copy(error = UiMessage.Res(R.string.auth_error_password_mismatch)) }
                return
            }
            _state.update { it.copy(isBusy = true, error = null, notice = null) }
            viewModelScope.launch {
                when (val result = authRepository.register(
                    current.displayName.trim(),
                    current.email.trim(),
                    current.password
                )) {
                    is AuthResult.SignedIn -> ensureProfileAndSignIn(result.user, isRegister = true)
                    is AuthResult.Failed -> _state.update { it.copy(isBusy = false, error = UiMessage.Text(result.message)) }
                }
            }
        } else {
            if (!isEmailOk(current.email)) {
                _state.update { it.copy(error = UiMessage.Res(R.string.auth_error_email)) }
                return
            }
            val passwordError = passwordError(current.password)
            if (passwordError != null) {
                _state.update { it.copy(error = passwordError) }
                return
            }
            _state.update { it.copy(isBusy = true, error = null, notice = null) }
            viewModelScope.launch {
                when (val result = authRepository.logIn(current.email.trim(), current.password)) {
                    is AuthResult.SignedIn -> ensureProfileAndSignIn(result.user, isRegister = false)
                    is AuthResult.Failed -> _state.update { it.copy(isBusy = false, error = UiMessage.Text(result.message)) }
                }
            }
        }
    }

    /** Sends Firebase's password-reset email to the typed address. */
    fun forgotPassword() {
        val current = _state.value
        if (current.isBusy) return
        if (!isEmailOk(current.email)) {
            _state.update { it.copy(error = UiMessage.Res(R.string.auth_error_email_first)) }
            return
        }
        _state.update { it.copy(isBusy = true, error = null, notice = null) }
        viewModelScope.launch {
            when (val result = authRepository.sendPasswordReset(current.email.trim())) {
                is PasswordResetResult.Sent -> _state.update {
                    it.copy(
                        isBusy = false,
                        notice = UiMessage.Res(R.string.auth_notice_reset_sent, listOf(current.email.trim()))
                    )
                }
                is PasswordResetResult.Failed -> _state.update { it.copy(isBusy = false, error = UiMessage.Text(result.message)) }
            }
        }
    }

    /**
     * Makes sure the signed-in advocate has a profile row in Room, keyed
     * by the Firebase uid. Registration uses the name typed on the form;
     * login keeps the name already stored (or the Firebase display name,
     * or "Advocate" when neither exists). The row holds the name and the
     * email — never a password.
     */
    private suspend fun ensureProfileAndSignIn(user: SignedInUser, isRegister: Boolean) {
        val current = _state.value
        val displayName = when {
            isRegister -> current.displayName.trim()
            user.displayName?.isNotBlank() == true -> user.displayName
            else -> userDao.getById(user.uid)?.displayName ?: "Advocate"
        }
        if (userDao.getById(user.uid) == null) {
            userDao.insert(
                UserEntity(
                    id = user.uid,
                    displayName = displayName,
                    email = user.email,
                    phone = "",
                    language = "en",
                    createdAtEpochMillis = System.currentTimeMillis()
                )
            )
        }
        _state.update {
            it.copy(
                isBusy = false,
                password = "",
                confirmPassword = "",
                signedInUser = user.copy(displayName = displayName)
            )
        }
    }

    fun signOut() {
        authRepository.signOut()
        _state.update {
            it.copy(
                signedInUser = null,
                password = "",
                confirmPassword = "",
                error = null,
                notice = null
            )
        }
    }

    private fun isEmailOk(email: String): Boolean {
        val trimmed = email.trim()
        val at = trimmed.indexOf('@')
        return at > 0 && trimmed.indexOf('.', at) > at + 1
    }

    private fun passwordError(password: String): UiMessage? = when {
        password.isEmpty() -> UiMessage.Res(R.string.auth_error_password_empty)
        password.length < 8 -> UiMessage.Res(R.string.auth_error_password_short)
        else -> null
    }
}

class AuthViewModelFactory(
    private val container: AppContainer
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(AuthViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return AuthViewModel(container.authRepository, container.userDao) as T
    }
}
