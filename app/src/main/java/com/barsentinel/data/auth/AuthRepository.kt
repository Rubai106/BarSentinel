package com.barsentinel.data.auth

import kotlinx.coroutines.flow.StateFlow

/** The signed-in advocate, as the rest of the app sees them. */
data class SignedInUser(
    val uid: String,
    val email: String,
    val displayName: String?
)

/**
 * The sign-in state the app observes. Loading is its own state:
 * Firebase can report no current user while it is still restoring a
 * saved session, so "no user yet" must never be read as "signed out".
 * The first emission is always Loading; the restored session (or
 * SignedOut) follows, and every later change — including a sign-out
 * from another part of the app — is emitted too.
 */
sealed interface AuthState {
    data object Loading : AuthState
    data object SignedOut : AuthState
    data class SignedIn(val user: SignedInUser) : AuthState
}

/** Outcome of a sign-in attempt. Messages are plain-language, for the screen. */
sealed interface AuthResult {
    data class SignedIn(val user: SignedInUser) : AuthResult
    data class Failed(val message: String) : AuthResult
}

/** Outcome of asking Firebase to send a password-reset email. */
sealed interface PasswordResetResult {
    data object Sent : PasswordResetResult
    data class Failed(val message: String) : PasswordResetResult
}

/**
 * Registration and login, behind one interface (spec §14). The app's
 * screens talk only to this contract. Email + password: Firebase stores
 * the password (as a hash) — the app never sees or stores a password
 * anywhere, not in Room, not in logs. Registration and login are not
 * the same operation, and Firebase enforces the distinction itself:
 * registering an email that already has an account fails, and logging
 * in with an email that has none fails — the screens map those failures
 * to plain language instead of showing raw error codes.
 */
interface AuthRepository {
    /** The signed-in user, or null when nobody is signed in. */
    fun currentUser(): SignedInUser?

    /**
     * The sign-in state as a flow — the source of truth for whether
     * anyone is signed in. Screens must observe this instead of reading
     * [currentUser] once: that snapshot can be null while Firebase is
     * still restoring a saved session, and a one-shot read would show
     * the login screen to a returning user. [currentUser] stays as a
     * one-shot snapshot for call sites that need the user right now,
     * not as a source of truth.
     */
    val authState: StateFlow<AuthState>

    /** True when Firebase is configured on this build (google-services.json present). */
    val isConfigured: Boolean

    /** Creates an account with [email] and [password], setting the display name. */
    suspend fun register(displayName: String, email: String, password: String): AuthResult

    /** Signs in with [email] and [password]. */
    suspend fun logIn(email: String, password: String): AuthResult

    /** Sends Firebase's password-reset email to [email]. */
    suspend fun sendPasswordReset(email: String): PasswordResetResult

    /**
     * Deletes the currently signed-in account. Returns false when there
     * is no signed-in user or the delete fails.
     */
    suspend fun deleteCurrentUser(): Boolean

    fun signOut()
}
