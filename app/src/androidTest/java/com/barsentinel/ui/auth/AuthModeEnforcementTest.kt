package com.barsentinel.ui.auth

import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.barsentinel.R
import com.barsentinel.data.auth.AuthErrorCode
import com.barsentinel.data.auth.AuthRepository
import com.barsentinel.data.auth.AuthResult
import com.barsentinel.data.auth.AuthState
import com.barsentinel.data.auth.PasswordResetResult
import com.barsentinel.data.auth.SignedInUser
import com.barsentinel.data.local.UserDao
import com.barsentinel.ui.UiMessage
import com.barsentinel.data.local.UserEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Minimal activity so the ViewModel's Main-dispatcher scope has a Looper. */
class AuthTestActivity : ComponentActivity()

/**
 * Fake repository: register / log in / password reset return the scripted
 * results, so the tests exercise the ViewModel's Register / Log in
 * enforcement without Firebase or the network. The auth-state flow
 * starts at the scripted state and can be driven by the test, so the
 * restoration tests can script Loading → SignedIn → SignedOut.
 */
private class FakeAuthRepository(
    var registerResult: AuthResult = AuthResult.Failed(AuthErrorCode.UNKNOWN),
    var logInResult: AuthResult = AuthResult.Failed(AuthErrorCode.UNKNOWN),
    var resetResult: PasswordResetResult = PasswordResetResult.Failed(AuthErrorCode.UNKNOWN),
    initialAuthState: AuthState = AuthState.SignedOut
) : AuthRepository {
    var registerCalled = false
    var logInCalled = false
    var resetCalled = false
    var deleteCalled = false
    var signedOut = false

    private val _authState = MutableStateFlow(initialAuthState)
    override val authState: StateFlow<AuthState> = _authState.asStateFlow()

    /** Drives the observed sign-in state, the way Firebase's listener would. */
    fun emitAuthState(state: AuthState) {
        _authState.value = state
    }

    override fun currentUser(): SignedInUser? = null
    override val isConfigured: Boolean = true

    override suspend fun register(displayName: String, email: String, password: String): AuthResult {
        registerCalled = true
        return registerResult
    }

    override suspend fun logIn(email: String, password: String): AuthResult {
        logInCalled = true
        return logInResult
    }

    override suspend fun sendPasswordReset(email: String): PasswordResetResult {
        resetCalled = true
        return resetResult
    }

    override suspend fun deleteCurrentUser(): Boolean {
        deleteCalled = true
        return true
    }

    override fun signOut() {
        signedOut = true
    }
}

private class FakeUserDao : UserDao {
    private val users = mutableMapOf<String, UserEntity>()

    override suspend fun insert(user: UserEntity) {
        users[user.id] = user
    }

    override suspend fun update(user: UserEntity) {
        users[user.id] = user
    }

    override suspend fun getById(id: String): UserEntity? = users[id]

    override suspend fun getByPhone(phone: String): UserEntity? =
        users.values.firstOrNull { it.phone == phone }
}

/**
 * Register / Log in enforcement (email + password). These tests run on a
 * device or emulator (`connectedDebugAndroidTest`); they cannot run on
 * the JVM, because the ViewModel needs the Android lifecycle.
 */
@RunWith(AndroidJUnit4::class)
class AuthModeEnforcementTest {

    private fun user() = SignedInUser(
        uid = "test-uid",
        email = "test@example.com",
        displayName = null
    )

    /**
     * Runs one submit and returns the terminal state — signed in, or
     * refused with an error — plus the fake and the profile store, so
     * the test can check what was called and what was stored.
     */
    private fun runSubmit(
        mode: AuthMode,
        registerResult: AuthResult = AuthResult.Failed(AuthErrorCode.UNKNOWN),
        logInResult: AuthResult = AuthResult.Failed(AuthErrorCode.UNKNOWN),
        displayName: String = "Test Advocate",
        email: String = "test@example.com",
        password: String = "password123",
        confirmPassword: String = "password123"
    ): Triple<AuthUiState, FakeAuthRepository, FakeUserDao> {
        val repo = FakeAuthRepository(registerResult, logInResult)
        val userDao = FakeUserDao()
        val viewModel = AuthViewModel(repo, userDao)
        val scenario = ActivityScenario.launch(AuthTestActivity::class.java)
        try {
            viewModel.setMode(mode)
            if (mode == AuthMode.REGISTER) viewModel.setDisplayName(displayName)
            viewModel.setEmail(email)
            viewModel.setPassword(password)
            viewModel.setConfirmPassword(confirmPassword)
            viewModel.submit()
            val final = runBlocking {
                withTimeout(10_000) {
                    viewModel.state.first { it.signedInUser != null || it.error != null }
                }
            }
            return Triple(final, repo, userDao)
        } finally {
            scenario.close()
        }
    }

    @Test
    fun loginWithUnknownEmailSaysRegisterFirst() {
        val (state, repo, _) = runSubmit(
            AuthMode.LOGIN,
            logInResult = AuthResult.Failed(AuthErrorCode.NO_ACCOUNT)
        )
        assertTrue(repo.logInCalled)
        assertFalse(repo.registerCalled)
        assertNull(state.signedInUser)
        assertEquals(UiMessage.Res(R.string.auth_error_no_account), state.error)
    }

    @Test
    fun registerWithExistingEmailSaysLogInInstead() {
        val (state, repo, _) = runSubmit(
            AuthMode.REGISTER,
            registerResult = AuthResult.Failed(AuthErrorCode.ACCOUNT_EXISTS)
        )
        assertTrue(repo.registerCalled)
        assertFalse(repo.logInCalled)
        assertNull(state.signedInUser)
        assertEquals(UiMessage.Res(R.string.auth_error_account_exists), state.error)
    }

    @Test
    fun registerSuccessSignsInWithTypedNameAndStoresProfile() {
        val (state, repo, userDao) = runSubmit(
            AuthMode.REGISTER,
            registerResult = AuthResult.SignedIn(user())
        )
        assertTrue(repo.registerCalled)
        assertEquals("Test Advocate", state.signedInUser?.displayName)
        val stored = runBlocking { userDao.getById("test-uid") }
        assertEquals("Test Advocate", stored?.displayName)
        assertEquals("test@example.com", stored?.email)
    }

    @Test
    fun wrongPasswordShowsPlainError() {
        val (state, repo, _) = runSubmit(
            AuthMode.LOGIN,
            logInResult = AuthResult.Failed(AuthErrorCode.WRONG_CREDENTIALS)
        )
        assertTrue(repo.logInCalled)
        assertNull(state.signedInUser)
        assertEquals(UiMessage.Res(R.string.auth_error_wrong_credentials), state.error)
    }

    @Test
    fun shortPasswordIsBlockedBeforeFirebase() {
        val repo = FakeAuthRepository()
        val viewModel = AuthViewModel(repo, FakeUserDao())
        val scenario = ActivityScenario.launch(AuthTestActivity::class.java)
        try {
            viewModel.setMode(AuthMode.REGISTER)
            viewModel.setDisplayName("Test Advocate")
            viewModel.setEmail("test@example.com")
            viewModel.setPassword("short")
            viewModel.setConfirmPassword("short")
            viewModel.submit()
            assertEquals(UiMessage.Res(R.string.auth_error_password_short), viewModel.state.value.error)
            assertFalse(repo.registerCalled)
            assertFalse(repo.logInCalled)
        } finally {
            scenario.close()
        }
    }

    @Test
    fun forgotPasswordSendsResetEmail() {
        val repo = FakeAuthRepository(resetResult = PasswordResetResult.Sent)
        val viewModel = AuthViewModel(repo, FakeUserDao())
        val scenario = ActivityScenario.launch(AuthTestActivity::class.java)
        try {
            viewModel.setMode(AuthMode.LOGIN)
            viewModel.setEmail("test@example.com")
            viewModel.forgotPassword()
            val final = runBlocking {
                withTimeout(10_000) {
                    viewModel.state.first { it.notice != null || it.error != null }
                }
            }
            assertTrue(repo.resetCalled)
            assertEquals(
                UiMessage.Res(R.string.auth_notice_reset_maybe_sent, listOf("test@example.com")),
                final.notice
            )
            assertNull(final.error)
        } finally {
            scenario.close()
        }
    }
}

/**
 * Session restoration (audit fix, fourth round). The ViewModel observes
 * the repository's auth-state flow: Loading is its own state, distinct
 * from signed out, so a returning user never briefly sees the login
 * screen while Firebase restores their session — and a later sign-out
 * is observed too. Runs on a device or emulator
 * (`connectedDebugAndroidTest`); the ViewModel needs the Android
 * lifecycle.
 */
@RunWith(AndroidJUnit4::class)
class AuthStateRestorationTest {

    @Test
    fun loadingIsDistinctFromSignedOutThenRestoresSession() {
        val repo = FakeAuthRepository(
            AuthResult.Failed(AuthErrorCode.UNKNOWN),
            initialAuthState = AuthState.Loading
        )
        val viewModel = AuthViewModel(repo, FakeUserDao())

        // Loading on construction: no user yet, and not signed out.
        assertTrue(viewModel.state.value.isAuthLoading)
        assertNull(viewModel.state.value.signedInUser)

        // Firebase finishes restoring the session.
        val user = SignedInUser(
            uid = "test-uid",
            email = "test@example.com",
            displayName = null
        )
        repo.emitAuthState(AuthState.SignedIn(user))
        val restored = runBlocking {
            withTimeout(10_000) {
                viewModel.state.first { !it.isAuthLoading }
            }
        }
        assertEquals(user, restored.signedInUser)

        // And a later sign-out is observed too.
        repo.emitAuthState(AuthState.SignedOut)
        val signedOut = runBlocking {
            withTimeout(10_000) {
                viewModel.state.first { it.signedInUser == null && !it.isAuthLoading }
            }
        }
        assertNull(signedOut.signedInUser)
    }
}
