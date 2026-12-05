package com.barsentinel.ui.auth

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.barsentinel.data.auth.AuthRepository
import com.barsentinel.data.auth.AuthResult
import com.barsentinel.data.auth.AuthState
import com.barsentinel.data.auth.SendCodeResult
import com.barsentinel.data.auth.SignedInUser
import com.barsentinel.data.local.UserDao
import com.barsentinel.data.local.UserEntity
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.auth.PhoneNumbers
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AuthMode { REGISTER, LOGIN }

enum class AuthStep { ENTER_PHONE, ENTER_CODE }

/**
 * Registration and login (spec §14, Milestone 2). One screen, two modes:
 * registration collects a display name first; login does not. Both prove
 * the number with the 6-digit SMS code Firebase sends. There is no
 * password anywhere. The signed-in user is held in state; Firebase itself
 * persists the session, so the advocate stays signed in across restarts
 * until they sign out. The session is observed through the repository's
 * auth-state flow, not read once at construction: Firebase can report no
 * current user while it is still restoring a saved session, so Loading
 * is its own state, distinct from signed out — a returning user never
 * briefly sees the login screen for a session that is about to be
 * restored.
 */
data class AuthUiState(
    val mode: AuthMode = AuthMode.REGISTER,
    val displayName: String = "",
    val phone: String = "",
    val code: String = "",
    val step: AuthStep = AuthStep.ENTER_PHONE,
    val verificationId: String? = null,
    val codeSentTo: String? = null,
    val isBusy: Boolean = false,
    val error: String? = null,
    val signedInUser: SignedInUser? = null,
    val isAuthLoading: Boolean = true,
    val isConfigured: Boolean = true
)

class AuthViewModel(
    private val authRepository: AuthRepository,
    private val userDao: UserDao
) : ViewModel() {

    private var resendToken: PhoneAuthProvider.ForceResendingToken? = null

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
                            // own record, which has no display name for
                            // phone sign-in: the listener can fire after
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
            it.copy(mode = mode, step = AuthStep.ENTER_PHONE, code = "", verificationId = null, error = null)
        }
        resendToken = null
    }

    fun setDisplayName(name: String) {
        _state.update { it.copy(displayName = name, error = null) }
    }

    fun setPhone(phone: String) {
        _state.update { it.copy(phone = phone, error = null) }
    }

    fun setCode(code: String) {
        _state.update { it.copy(code = code.filter { char -> char.isDigit() }.take(6), error = null) }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    fun useDifferentNumber() {
        _state.update {
            it.copy(step = AuthStep.ENTER_PHONE, code = "", verificationId = null, error = null)
        }
        resendToken = null
    }

    /** Validates the form, then asks Firebase to send the SMS code. */
    fun sendCode(activity: Activity) {
        val current = _state.value
        if (current.isBusy) return
        val e164 = PhoneNumbers.normalizeToE164(current.phone)
        if (e164 == null) {
            _state.update { it.copy(error = "Enter a mobile number, like 01XXXXXXXXX.") }
            return
        }
        if (current.mode == AuthMode.REGISTER && current.displayName.trim().length < 2) {
            _state.update { it.copy(error = "Enter your name (at least 2 letters).") }
            return
        }
        _state.update { it.copy(isBusy = true, error = null) }
        viewModelScope.launch {
            when (val result = authRepository.sendCode(activity, e164, resendToken)) {
                is SendCodeResult.CodeSent -> {
                    resendToken = result.resendToken
                    _state.update {
                        it.copy(
                            isBusy = false,
                            step = AuthStep.ENTER_CODE,
                            verificationId = result.verificationId,
                            codeSentTo = e164
                        )
                    }
                }
                is SendCodeResult.AutoVerified -> completeSignIn(result.credential)
                is SendCodeResult.Failed -> {
                    _state.update { it.copy(isBusy = false, error = result.message) }
                }
            }
        }
    }

    /** Sends the code again to the same number. */
    fun resendCode(activity: Activity) {
        sendCode(activity)
    }

    /** Verifies the typed 6-digit code and signs in. */
    fun confirmCode() {
        val current = _state.value
        if (current.isBusy) return
        if (current.code.length != 6) {
            _state.update { it.copy(error = "The code is 6 digits.") }
            return
        }
        val verificationId = current.verificationId ?: return
        _state.update { it.copy(isBusy = true, error = null) }
        viewModelScope.launch {
            when (val result = authRepository.confirmCode(verificationId, current.code)) {
                is AuthResult.SignedIn -> ensureProfileAndSignIn(result.user, result.isNewUser)
                is AuthResult.Failed -> _state.update { it.copy(isBusy = false, error = result.message) }
            }
        }
    }

    private suspend fun completeSignIn(credential: PhoneAuthCredential) {
        when (val result = authRepository.confirmCredential(credential)) {
            is AuthResult.SignedIn -> ensureProfileAndSignIn(result.user, result.isNewUser)
            is AuthResult.Failed -> _state.update { it.copy(isBusy = false, error = result.message) }
        }
    }

    /**
     * Enforces the Register / Log in distinction, then makes sure the
     * signed-in advocate has a profile row in Room, keyed by the Firebase
     * uid. Firebase phone sign-in creates an account on first use, so a
     * Log in with a number that had no account would otherwise silently
     * register it: in that case the fresh, empty account is deleted and
     * the advocate is told to register first. If the delete itself fails
     * (for example no network), the account still exists — the app signs
     * out and says so, switching back to Log in so the advocate can sign
     * in with the account that now exists, instead of being told it does
     * not exist. When Firebase does not say whether the account is new,
     * that unknown fails closed: sign out and ask to try again, never
     * treat it as an existing account. Registering with a number that
     * already has an account signs straight back out and says to log in
     * instead. Registration uses the name typed on the form; login keeps
     * the name already stored (or the Firebase display name, or
     * "Advocate" when neither exists).
     */
    private suspend fun ensureProfileAndSignIn(user: SignedInUser, isNewUser: Boolean?) {
        val current = _state.value
        if (isNewUser == null) {
            authRepository.signOut()
            _state.update {
                it.copy(isBusy = false, error = "Couldn't confirm whether this number has an account. Try again.")
            }
            return
        }
        if (current.mode == AuthMode.LOGIN && isNewUser) {
            val deleted = authRepository.deleteCurrentUser()
            if (deleted) {
                _state.update {
                    it.copy(isBusy = false, error = "No account with this number. Register first.")
                }
            } else {
                authRepository.signOut()
                resendToken = null
                _state.update {
                    it.copy(
                        isBusy = false,
                        mode = AuthMode.LOGIN,
                        step = AuthStep.ENTER_PHONE,
                        code = "",
                        verificationId = null,
                        error = "Couldn't remove the new account, so this number now has one. Log in with it instead."
                    )
                }
            }
            return
        }
        if (current.mode == AuthMode.REGISTER && !isNewUser) {
            authRepository.signOut()
            _state.update {
                it.copy(isBusy = false, error = "This number already has an account. Log in instead.")
            }
            return
        }
        val displayName = when {
            current.mode == AuthMode.REGISTER -> current.displayName.trim()
            user.displayName?.isNotBlank() == true -> user.displayName
            else -> userDao.getById(user.uid)?.displayName ?: "Advocate"
        }
        if (userDao.getById(user.uid) == null) {
            userDao.insert(
                UserEntity(
                    id = user.uid,
                    displayName = displayName,
                    phone = user.phoneNumber,
                    language = "en",
                    createdAtEpochMillis = System.currentTimeMillis()
                )
            )
        }
        _state.update {
            it.copy(
                isBusy = false,
                signedInUser = user.copy(displayName = displayName)
            )
        }
    }

    fun signOut() {
        authRepository.signOut()
        resendToken = null
        _state.update {
            it.copy(
                signedInUser = null,
                step = AuthStep.ENTER_PHONE,
                code = "",
                verificationId = null,
                codeSentTo = null,
                error = null
            )
        }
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
