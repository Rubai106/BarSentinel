package com.barsentinel.ui.auth
import com.barsentinel.ui.UiMessage
import com.barsentinel.R

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import android.content.Context
import com.barsentinel.data.auth.AuthErrorCode
import com.barsentinel.data.buddy.AccountCleanup
import com.barsentinel.data.buddy.LocalDataWiper
import com.barsentinel.data.buddy.PendingLocalWipe
import com.barsentinel.data.buddy.BuddyRepository
import com.barsentinel.data.local.EnvelopeDao
import com.barsentinel.data.auth.AuthRepository
import com.barsentinel.data.auth.AuthResult
import com.barsentinel.data.auth.AuthState
import com.barsentinel.data.auth.PasswordResetResult
import com.barsentinel.data.auth.SignedInUser
import com.barsentinel.data.local.UserDao
import com.barsentinel.data.local.UserEntity
import com.barsentinel.data.settings.SettingsStore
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
 * stored by Firebase only — the app never stores it. The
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
    val isConfigured: Boolean = true,
    /** A previous deletion still owes a local wipe; finishable signed out. */
    val pendingLocalWipe: Boolean = false,
    val pendingWipeBusy: Boolean = false
)

class AuthViewModel(
    private val authRepository: AuthRepository,
    private val userDao: UserDao,
    private val buddyRepository: BuddyRepository? = null,
    private val envelopeDao: EnvelopeDao? = null,
    private val settingsStore: SettingsStore? = null,
    private val container: AppContainer? = null,
    private val appContext: Context? = null
) : ViewModel() {

    /** Uid whose profile row was ensured this session; avoids repeat writes. */
    private var ensuredProfileUid: String? = null

    private val _state = MutableStateFlow(
        AuthUiState(isConfigured = authRepository.isConfigured)
    )
    val state: StateFlow<AuthUiState> = _state.asStateFlow()

    init {
        refreshPendingWipe()
        viewModelScope.launch {
            authRepository.authState.collect { authState ->
                when (authState) {
                    AuthState.Loading -> _state.update {
                        it.copy(isAuthLoading = true)
                    }
                    AuthState.SignedOut -> {
                        val wasSignedIn = _state.value.signedInUser != null
                        ensuredProfileUid = null
                        _state.update { current ->
                            if (wasSignedIn) {
                                // Sign-out from anywhere resets the
                                // WHOLE form: the next account must
                                // not inherit name/email/passwords,
                                // mode or messages.
                                AuthUiState(
                                    isAuthLoading = false,
                                    isConfigured = current.isConfigured,
                                    pendingLocalWipe = current.pendingLocalWipe
                                )
                            } else {
                                current.copy(
                                    isAuthLoading = false,
                                    signedInUser = null
                                )
                            }
                        }
                    }
                    is AuthState.SignedIn -> {
                        // A fresh sign-in re-arms sign-out cleanup:
                        // the dedupe in AccountCleanup must not skip
                        // the next sign-out of this account.
                        AccountCleanup.onSignedIn(authState.user.uid)
                        // Safety settings resolve through this account
                        // (legacy globals migrate to it here).
                        settingsStore?.bindUser(authState.user.uid)
                        _state.update { current ->
                            current.copy(
                                isAuthLoading = false,
                                // Keep the richer profile name the
                                // sign-in flow resolved (form / Room)
                                // over Firebase's own record: the
                                // listener can fire after the sign-in
                                // flow already set the user.
                                signedInUser =
                                    if (current.signedInUser?.uid ==
                                        authState.user.uid
                                    ) {
                                        current.signedInUser
                                    } else {
                                        authState.user
                                    }
                            )
                        }
                        // Ensure/repair the profile row on entry,
                        // including a restored session that never
                        // went through the form this launch.
                        if (ensuredProfileUid != authState.user.uid) {
                            ensuredProfileUid = authState.user.uid
                            ensureProfileRow(authState.user)
                        }
                    }
                }
            }
        }
    }

    /**
     * Creates the profile row when missing and repairs blank
     * name/email from the signed-in account. Saved profile details
     * are never overwritten. Best-effort: a failure here must not
     * sign the advocate out; You/Profile entry retries it.
     */
    private suspend fun ensureProfileRow(user: SignedInUser) {
        runCatching {
            val existing = userDao.getById(user.uid)
            when {
                existing == null -> userDao.insert(
                    UserEntity(
                        id = user.uid,
                        displayName = user.displayName
                            ?.takeIf { it.isNotBlank() } ?: "Advocate",
                        email = user.email,
                        phone = settingsStore?.ownPhone(user.uid).orEmpty(),
                        language = settingsStore?.language ?: "en",
                        createdAtEpochMillis = System.currentTimeMillis()
                    )
                )
                existing.displayName.isBlank() || existing.email.isBlank() ->
                    userDao.update(
                        existing.copy(
                            displayName = existing.displayName.ifBlank {
                                user.displayName
                                    ?.takeIf { it.isNotBlank() } ?: "Advocate"
                            },
                            email = existing.email.ifBlank { user.email }
                        )
                    )
                else -> Unit
            }
        }
    }

    fun setMode(mode: AuthMode) {
        if (_state.value.isBusy) return
        _state.update {
            // Confirm never carries across modes: a password typed to
            // register must not linger into login (or back).
            it.copy(mode = mode, confirmPassword = "", error = null, notice = null)
        }
    }

    /** Re-reads the pending local-wipe marker (signed-out cleanup). */
    fun refreshPendingWipe() {
        val context = appContext ?: return
        val pending = PendingLocalWipe.pending(context) != null
        _state.update { it.copy(pendingLocalWipe = pending) }
    }

    /**
     * Finishes a local wipe a previous deletion left behind, without
     * signing in. Only that account's data on this phone is removed.
     */
    fun retryPendingWipe() {
        val context = appContext ?: return
        val appContainer = container ?: return
        if (_state.value.pendingWipeBusy) return
        val marker = PendingLocalWipe.pending(context) ?: run {
            refreshPendingWipe()
            return
        }
        _state.update { it.copy(pendingWipeBusy = true, error = null, notice = null) }
        viewModelScope.launch {
            runCatching {
                LocalDataWiper(context, appContainer)
                    .wipe(
                        marker.uid, marker.envelopeIds,
                        hasSignedInAccount =
                            authRepository.currentUser() != null
                    )
            }.onSuccess {
                PendingLocalWipe.clear(context, marker.uid)
                _state.update {
                    it.copy(
                        pendingWipeBusy = false,
                        pendingLocalWipe = false,
                        notice = UiMessage.Res(R.string.pending_wipe_done)
                    )
                }
            }.onFailure {
                _state.update {
                    it.copy(
                        pendingWipeBusy = false,
                        pendingLocalWipe = true,
                        error = UiMessage.Res(R.string.pending_wipe_failed)
                    )
                }
            }
        }
    }

    fun setDisplayName(name: String) {
        if (_state.value.isBusy) return
        _state.update { it.copy(displayName = name, error = null, notice = null) }
    }

    fun setEmail(email: String) {
        if (_state.value.isBusy) return
        _state.update { it.copy(email = email, error = null, notice = null) }
    }

    fun setPassword(password: String) {
        if (_state.value.isBusy) return
        _state.update { it.copy(password = password, error = null, notice = null) }
    }

    fun setConfirmPassword(password: String) {
        if (_state.value.isBusy) return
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
                runCatching {
                    authRepository.register(
                        current.displayName.trim(),
                        current.email.trim(),
                        current.password
                    )
                }.onSuccess { result ->
                    when (result) {
                        is AuthResult.SignedIn -> ensureProfileAndSignIn(result.user, isRegister = true)
                        is AuthResult.Failed -> _state.update {
                            it.copy(isBusy = false, password = "", confirmPassword = "", error = authErrorMessage(result.code))
                        }
                    }
                }.onFailure {
                    _state.update {
                        it.copy(isBusy = false, password = "", confirmPassword = "", error = authErrorMessage(AuthErrorCode.UNKNOWN))
                    }
                }
            }
        } else {
            if (!isEmailOk(current.email)) {
                _state.update { it.copy(error = UiMessage.Res(R.string.auth_error_email)) }
                return
            }
            // Login has no client-side minimum length: an existing
            // account's password is whatever it is, and the server
            // decides. Only an empty field is refused here. Register
            // keeps the min-8 check above.
            if (current.password.isEmpty()) {
                _state.update { it.copy(error = UiMessage.Res(R.string.auth_error_password_empty)) }
                return
            }
            _state.update { it.copy(isBusy = true, error = null, notice = null) }
            viewModelScope.launch {
                runCatching {
                    authRepository.logIn(current.email.trim(), current.password)
                }.onSuccess { result ->
                    when (result) {
                        is AuthResult.SignedIn -> ensureProfileAndSignIn(result.user, isRegister = false)
                        is AuthResult.Failed -> _state.update {
                            // Uniform login error: "no account" and
                            // "wrong password" read identically, so
                            // the form cannot enumerate accounts.
                            val code = if (result.code == AuthErrorCode.NO_ACCOUNT) {
                                AuthErrorCode.WRONG_CREDENTIALS
                            } else {
                                result.code
                            }
                            it.copy(isBusy = false, password = "", confirmPassword = "", error = authErrorMessage(code))
                        }
                    }
                }.onFailure {
                    _state.update {
                        it.copy(isBusy = false, password = "", confirmPassword = "", error = authErrorMessage(AuthErrorCode.UNKNOWN))
                    }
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
            runCatching {
                authRepository.sendPasswordReset(current.email.trim())
            }.onSuccess { result ->
                when (result) {
                    is PasswordResetResult.Sent -> _state.update {
                        it.copy(
                            isBusy = false,
                            password = "",
                            confirmPassword = "",
                            // Same wording whether or not an account
                            // exists for the address (no enumeration).
                            notice = UiMessage.Res(R.string.auth_notice_reset_maybe_sent, listOf(current.email.trim()))
                        )
                    }
                    is PasswordResetResult.Failed -> _state.update {
                        it.copy(isBusy = false, password = "", confirmPassword = "", error = authErrorMessage(result.code))
                    }
                }
            }.onFailure {
                _state.update {
                    it.copy(isBusy = false, password = "", confirmPassword = "", error = authErrorMessage(AuthErrorCode.UNKNOWN))
                }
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
        // A profile-row failure must never leave isBusy stuck on: the
        // advocate is signed in with Firebase either way, so say what
        // happened and let them retry instead of spinning forever.
        runCatching {
            val current = _state.value
            val displayName = when {
                isRegister -> current.displayName.trim()
                user.displayName?.isNotBlank() == true -> user.displayName
                else -> userDao.getById(user.uid)?.displayName ?: "Advocate"
            }
            settingsStore?.bindUser(user.uid)
            val existing = userDao.getById(user.uid)
            if (existing == null) {
                userDao.insert(
                    UserEntity(
                        id = user.uid,
                        displayName = displayName,
                        email = user.email,
                        phone = "",
                        language = settingsStore?.language ?: "en",
                        createdAtEpochMillis = System.currentTimeMillis()
                    )
                )
            } else if (existing.displayName.isBlank() ||
                existing.email.isBlank()
            ) {
                userDao.update(
                    existing.copy(
                        displayName = existing.displayName.ifBlank { displayName },
                        email = existing.email.ifBlank { user.email }
                    )
                )
            }
            ensuredProfileUid = user.uid
            displayName
        }.onSuccess { displayName ->
            _state.update {
                it.copy(
                    isBusy = false,
                    password = "",
                    confirmPassword = "",
                    signedInUser = user.copy(displayName = displayName)
                )
            }
        }.onFailure {
            _state.update {
                it.copy(
                    isBusy = false,
                    error = UiMessage.Res(R.string.auth_error_profile_save)
                )
            }
        }
    }

    /**
     * The one sign-out path. Buddy mirrors/phone and location sharing
     * are cleared BEFORE the session ends (afterwards Firestore writes
     * are denied) — the same cleanup Home and Settings run — then the
     * session ends. The You tab already ran this cleanup (and told
     * the advocate if it failed) before navigation reaches here;
     * [AccountCleanup] dedupes by uid, so this second call is a
     * no-op instead of a second round of Firestore writes.
     */
    fun signOut(context: Context) {
        viewModelScope.launch {
            runCatching {
                val uid = authRepository.currentUser()?.uid
                val envelopeIds = if (uid == null || envelopeDao == null) {
                    emptyList()
                } else {
                    envelopeDao.getAllVersionsForOwner(uid)
                        .map { it.id }.distinct()
                }
                val repo = buddyRepository
                if (repo != null) {
                    AccountCleanup.beforeSignOutOrDelete(context, repo, uid, envelopeIds)
                } else {
                    AccountCleanup.clearLocalSharing(context)
                }
            }
            settingsStore?.unbindUser(authRepository.currentUser()?.uid)
            authRepository.signOut()
            ensuredProfileUid = null
            // Whole form reset, mode included: nothing typed by the
            // previous account survives into the next sign-in.
            _state.value = AuthUiState(
                isAuthLoading = false,
                isConfigured = _state.value.isConfigured,
                pendingLocalWipe = _state.value.pendingLocalWipe
            )
            refreshPendingWipe()
        }
    }

    /**
     * A plain shape check, not a deliverability promise: one @, no
     * spaces, and a domain of non-empty dot-separated labels — so
     * "a@b." and "a@.com" are refused here instead of by Firebase.
     */
    private fun isEmailOk(email: String): Boolean {
        val trimmed = email.trim()
        if (trimmed.any { it.isWhitespace() }) return false
        val parts = trimmed.split('@')
        if (parts.size != 2 || parts[0].isEmpty()) return false
        val labels = parts[1].split('.')
        return labels.size >= 2 && labels.all { it.isNotEmpty() }
    }

    /** An auth failure code -> the message shown, in the current language. */
    private fun authErrorMessage(code: AuthErrorCode): UiMessage = UiMessage.Res(
        when (code) {
            AuthErrorCode.NOT_CONFIGURED -> R.string.auth_error_not_configured
            AuthErrorCode.NO_ACCOUNT -> R.string.auth_error_no_account
            AuthErrorCode.ACCOUNT_EXISTS -> R.string.auth_error_account_exists
            AuthErrorCode.WEAK_PASSWORD -> R.string.auth_error_weak_password
            AuthErrorCode.INVALID_EMAIL -> R.string.auth_error_email
            AuthErrorCode.WRONG_CREDENTIALS -> R.string.auth_error_wrong_credentials
            AuthErrorCode.TOO_MANY_TRIES -> R.string.auth_error_too_many_tries
            AuthErrorCode.NO_NETWORK -> R.string.auth_error_no_network
            AuthErrorCode.UNKNOWN -> R.string.auth_error_unknown
        }
    )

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
        return AuthViewModel(
            container.authRepository,
            container.userDao,
            container.buddyRepository,
            container.envelopeDao,
            container.settingsStore,
            container,
            container.appContext
        ) as T
    }
}
