package com.barsentinel.ui.auth

import android.app.Activity
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.barsentinel.data.auth.AuthRepository
import com.barsentinel.data.auth.AuthResult
import com.barsentinel.data.auth.AuthState
import com.barsentinel.data.auth.SendCodeResult
import com.barsentinel.data.auth.SignedInUser
import com.barsentinel.data.local.UserDao
import com.barsentinel.data.local.UserEntity
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthProvider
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

/** Minimal activity to hand to sendCode — the fake repository ignores it. */
class AuthTestActivity : ComponentActivity()

/**
 * Fake repository: sign-in always auto-verifies and returns the scripted
 * result, so the tests exercise the ViewModel's Register / Log in
 * enforcement without Firebase, SMS or the network. The auth-state flow
 * starts at the scripted state and can be driven by the test, so the
 * restoration tests can script Loading → SignedIn → SignedOut.
 */
private class FakeAuthRepository(
    var signInResult: AuthResult,
    var deleteResult: Boolean = true,
    initialAuthState: AuthState = AuthState.SignedOut
) : AuthRepository {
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

    override suspend fun sendCode(
        activity: Activity,
        phoneNumber: String,
        resendToken: PhoneAuthProvider.ForceResendingToken?
    ): SendCodeResult =
        SendCodeResult.AutoVerified(
            PhoneAuthProvider.getCredential("test-verification-id", "123456")
        )

    override suspend fun confirmCode(verificationId: String, code: String): AuthResult = signInResult

    override suspend fun confirmCredential(credential: PhoneAuthCredential): AuthResult = signInResult

    override suspend fun deleteCurrentUser(): Boolean {
        deleteCalled = true
        return deleteResult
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

    override suspend fun getById(id: String): UserEntity? = users[id]

    override suspend fun getByPhone(phone: String): UserEntity? =
        users.values.firstOrNull { it.phone == phone }
}

/**
 * Register / Log in enforcement (audit fix, third round). These tests run
 * on a device or emulator (`connectedDebugAndroidTest`); they cannot run
 * on the JVM, because the ViewModel needs the Android lifecycle and the
 * fake credential needs the Firebase classes.
 */
@RunWith(AndroidJUnit4::class)
class AuthModeEnforcementTest {

    private fun user(isNewUser: Boolean?) = SignedInUser(
        uid = "test-uid",
        phoneNumber = "+8801757007084",
        displayName = null
    )

    /**
     * Runs the sign-in flow once and returns the terminal state — signed
     * in, or refused with an error — plus the fake, so the test can check
     * whether the account was deleted or the session signed out.
     */
    private fun runFlow(
        mode: AuthMode,
        signInResult: AuthResult,
        deleteResult: Boolean = true
    ): Pair<AuthUiState, FakeAuthRepository> {
        val repo = FakeAuthRepository(signInResult, deleteResult)
        val viewModel = AuthViewModel(repo, FakeUserDao())
        val scenario = ActivityScenario.launch(AuthTestActivity::class.java)
        try {
            scenario.onActivity { activity ->
                viewModel.setMode(mode)
                if (mode == AuthMode.REGISTER) viewModel.setDisplayName("Test")
                viewModel.setPhone("01757007084")
                viewModel.sendCode(activity)
            }
            val final = runBlocking {
                withTimeout(10_000) {
                    viewModel.state.first { it.signedInUser != null || it.error != null }
                }
            }
            return final to repo
        } finally {
            scenario.close()
        }
    }

    @Test
    fun loginWithUnknownNumberDeletesAccountAndSaysRegisterFirst() {
        val (state, repo) = runFlow(
            AuthMode.LOGIN,
            AuthResult.SignedIn(user(true), isNewUser = true)
        )
        assertTrue(repo.deleteCalled)
        assertNull(state.signedInUser)
        assertEquals("No account with this number. Register first.", state.error)
    }

    @Test
    fun loginDeleteFailureSaysAccountExistsAndStaysOnLogin() {
        val (state, repo) = runFlow(
            AuthMode.LOGIN,
            AuthResult.SignedIn(user(true), isNewUser = true),
            deleteResult = false
        )
        assertTrue(repo.deleteCalled)
        assertTrue(repo.signedOut)
        assertNull(state.signedInUser)
        assertEquals(AuthMode.LOGIN, state.mode)
        assertEquals(AuthStep.ENTER_PHONE, state.step)
        assertEquals(
            "Couldn't remove the new account, so this number now has one. Log in with it instead.",
            state.error
        )
    }

    @Test
    fun registerWithExistingNumberSignsOutAndSaysLogIn() {
        val (state, repo) = runFlow(
            AuthMode.REGISTER,
            AuthResult.SignedIn(user(false), isNewUser = false)
        )
        assertTrue(repo.signedOut)
        assertNull(state.signedInUser)
        assertEquals("This number already has an account. Log in instead.", state.error)
    }

    @Test
    fun unknownIsNewUserFailsClosed() {
        val (state, repo) = runFlow(
            AuthMode.LOGIN,
            AuthResult.SignedIn(user(null), isNewUser = null)
        )
        assertTrue(repo.signedOut)
        assertFalse(repo.deleteCalled)
        assertNull(state.signedInUser)
        assertEquals(
            "Couldn't confirm whether this number has an account. Try again.",
            state.error
        )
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
            AuthResult.Failed("unused"),
            initialAuthState = AuthState.Loading
        )
        val viewModel = AuthViewModel(repo, FakeUserDao())

        // Loading on construction: no user yet, and not signed out.
        assertTrue(viewModel.state.value.isAuthLoading)
        assertNull(viewModel.state.value.signedInUser)

        // Firebase finishes restoring the session.
        val user = SignedInUser(
            uid = "test-uid",
            phoneNumber = "+8801757007084",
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
