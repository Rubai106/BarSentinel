package com.barsentinel.data.auth

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.auth.ktx.auth
import com.google.firebase.ktx.Firebase
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Firebase email + password authentication (spec §14). The advocate
 * registers with a name, an email and a password; Firebase stores the
 * password as a hash. The app never sees or stores a password anywhere
 * — not in Room, not in Firestore, not in logs. The Firebase user id
 * (uid) becomes the owner id on every envelope the advocate saves.
 *
 * Safety notes:
 * - The repository touches Firebase at construction only to register
 *   the auth-state listener, and only when a Firebase app exists
 *   (google-services.json present): without it, [isConfigured] is
 *   false, no listener is registered, and every call fails with a
 *   plain message instead of crashing.
 * - Failures are mapped to [AuthErrorCode]s. No English copy and no raw
 *   exception class or message ever reaches the screen: the display
 *   layer words each code in the advocate's language.
 */
class FirebaseAuthRepository(context: Context) : AuthRepository {

    private val appContext = context.applicationContext

    override val isConfigured: Boolean
        get() = FirebaseApp.getApps(appContext).isNotEmpty()

    private fun auth(): FirebaseAuth = Firebase.auth

    private fun toSignedInUser(user: FirebaseUser): SignedInUser = SignedInUser(
        uid = user.uid,
        email = user.email ?: "",
        displayName = user.displayName
    )

    /**
     * The observed sign-in state. Firebase's own auth-state listener
     * reports the restored session — [currentUser] can return null
     * while Firebase is still initialising, so the listener (not a
     * one-shot read) is what tells the app a returning user is signed
     * in. The first emission is Loading and stays Loading until the
     * listener's first callback: reading currentUser synchronously at
     * construction can return null while a saved session is still
     * being restored, and emitting SignedOut from that read would
     * flash the login screen at a returning user. Only an
     * unconfigured build (no session can exist) resolves at once.
     */
    private val _authState = MutableStateFlow<AuthState>(AuthState.Loading)
    override val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val authStateListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        _authState.value = firebaseAuth.currentUser?.let { AuthState.SignedIn(toSignedInUser(it)) }
            ?: AuthState.SignedOut
    }

    init {
        if (isConfigured) {
            runCatching {
                auth().addAuthStateListener(authStateListener)
            }.onFailure {
                _authState.value = AuthState.SignedOut
            }
        } else {
            _authState.value = AuthState.SignedOut
        }
    }

    override fun currentUser(): SignedInUser? {
        if (!isConfigured) return null
        val user = runCatching { auth().currentUser }.getOrNull() ?: return null
        return toSignedInUser(user)
    }

    override suspend fun register(displayName: String, email: String, password: String): AuthResult {
        if (!isConfigured) {
            return AuthResult.Failed(AuthErrorCode.NOT_CONFIGURED)
        }
        return runCatching {
            val result = auth().createUserWithEmailAndPassword(email, password).awaitTask()
            val user = result.user
                ?: return AuthResult.Failed(AuthErrorCode.UNKNOWN)
            // The display name is best effort: the profile row in Room
            // carries the name the advocate typed, so a failed profile
            // update never blocks registration.
            runCatching {
                user.updateProfile(
                    UserProfileChangeRequest.Builder().setDisplayName(displayName).build()
                ).awaitTask()
            }
            AuthResult.SignedIn(toSignedInUser(user).copy(displayName = displayName))
        }.getOrElse { error ->
            AuthResult.Failed(mapError(error, invalidCredentials = AuthErrorCode.INVALID_EMAIL))
        }
    }

    override suspend fun logIn(email: String, password: String): AuthResult {
        if (!isConfigured) {
            return AuthResult.Failed(AuthErrorCode.NOT_CONFIGURED)
        }
        return runCatching {
            val result = auth().signInWithEmailAndPassword(email, password).awaitTask()
            val user = result.user
                ?: return AuthResult.Failed(AuthErrorCode.UNKNOWN)
            AuthResult.SignedIn(toSignedInUser(user))
        }.getOrElse { error ->
            // Uniform login error: no-account and wrong-password are
            // the same code, so login cannot enumerate accounts.
            val code = mapError(
                error, invalidCredentials = AuthErrorCode.WRONG_CREDENTIALS
            )
            AuthResult.Failed(
                if (code == AuthErrorCode.NO_ACCOUNT) {
                    AuthErrorCode.WRONG_CREDENTIALS
                } else {
                    code
                }
            )
        }
    }

    override suspend fun sendPasswordReset(email: String): PasswordResetResult {
        if (!isConfigured) {
            return PasswordResetResult.Failed(AuthErrorCode.NOT_CONFIGURED)
        }
        return runCatching {
            auth().sendPasswordResetEmail(email).awaitTask()
            PasswordResetResult.Sent
        }.getOrElse { error ->
            val code = mapError(error, invalidCredentials = AuthErrorCode.INVALID_EMAIL)
            // No account enumeration: "no account for this email" is
            // reported exactly like a sent reset, and the screen's
            // wording ("if an account uses…") covers both honestly.
            if (code == AuthErrorCode.NO_ACCOUNT) {
                PasswordResetResult.Sent
            } else {
                PasswordResetResult.Failed(code)
            }
        }
    }

    override suspend fun deleteCurrentUser(): Boolean =
        deleteCurrentUserResult() is DeleteAccountResult.Deleted

    override suspend fun deleteCurrentUserResult(): DeleteAccountResult {
        if (!isConfigured) {
            return DeleteAccountResult.Failed(AuthErrorCode.NOT_CONFIGURED)
        }
        val user = runCatching { auth().currentUser }.getOrNull()
            ?: return DeleteAccountResult.Failed(AuthErrorCode.NO_ACCOUNT)
        return runCatching {
            user.delete().awaitTask()
            DeleteAccountResult.Deleted
        }.getOrElse { error ->
            if (error is FirebaseAuthRecentLoginRequiredException) {
                DeleteAccountResult.NeedsReauth
            } else {
                DeleteAccountResult.Failed(
                    mapError(error, invalidCredentials = AuthErrorCode.WRONG_CREDENTIALS)
                )
            }
        }
    }

    override fun needsReauthForDelete(): Boolean {
        if (!isConfigured) return false
        val user = runCatching { auth().currentUser }.getOrNull() ?: return false
        val lastSignIn = user.metadata?.lastSignInTimestamp ?: 0L
        // Firebase demands a recent login (about five minutes) for
        // account deletion. Unknown/old sign-in: ask for the password
        // up front instead of failing after cleanup has run.
        return lastSignIn <= 0L ||
            System.currentTimeMillis() - lastSignIn > REAUTH_AFTER_MILLIS
    }

    override suspend fun reauthenticate(password: String): AuthResult {
        if (!isConfigured) return AuthResult.Failed(AuthErrorCode.NOT_CONFIGURED)
        val user = runCatching { auth().currentUser }.getOrNull()
            ?: return AuthResult.Failed(AuthErrorCode.NO_ACCOUNT)
        val email = user.email?.takeIf { it.isNotBlank() }
            ?: return AuthResult.Failed(AuthErrorCode.NO_ACCOUNT)
        return runCatching {
            user.reauthenticate(
                EmailAuthProvider.getCredential(email, password)
            ).awaitTask()
            AuthResult.SignedIn(toSignedInUser(user))
        }.getOrElse { error ->
            AuthResult.Failed(
                mapError(error, invalidCredentials = AuthErrorCode.WRONG_CREDENTIALS)
            )
        }
    }

    private companion object {
        const val REAUTH_AFTER_MILLIS = 4 * 60_000L
    }

    override fun signOut() {
        runCatching { auth().signOut() }
    }

    /**
     * Maps a Firebase failure to a code. [invalidCredentials] is what an
     * invalid-credentials failure means for the calling operation: a
     * malformed email on register/reset, wrong email-or-password on
     * login. Unknown failures stay UNKNOWN — the exception's class and
     * message are never shown to the advocate.
     */
    private fun mapError(error: Throwable, invalidCredentials: AuthErrorCode): AuthErrorCode =
        when (error) {
            is FirebaseAuthInvalidUserException -> AuthErrorCode.NO_ACCOUNT
            is FirebaseAuthUserCollisionException -> AuthErrorCode.ACCOUNT_EXISTS
            is FirebaseAuthWeakPasswordException -> AuthErrorCode.WEAK_PASSWORD
            is FirebaseAuthInvalidCredentialsException -> invalidCredentials
            is FirebaseTooManyRequestsException -> AuthErrorCode.TOO_MANY_TRIES
            is com.google.firebase.FirebaseNetworkException -> AuthErrorCode.NO_NETWORK
            else -> if (error.message.orEmpty().contains("network", ignoreCase = true)) {
                AuthErrorCode.NO_NETWORK
            } else {
                AuthErrorCode.UNKNOWN
            }
        }
}

/** Awaits a Firebase [com.google.android.gms.tasks.Task] without the play-services coroutines dependency. */
suspend fun <T> com.google.android.gms.tasks.Task<T>.awaitTask(): T =
    suspendCancellableCoroutine { continuation ->
        addOnCompleteListener { task ->
            if (task.isSuccessful) {
                continuation.resume(task.result)
            } else {
                continuation.resumeWithException(
                    task.exception ?: IllegalStateException("Sign-in failed")
                )
            }
        }
    }
