package com.barsentinel.data.auth

import android.app.Activity
import com.google.firebase.auth.PhoneAuthProvider

/** The signed-in advocate, as the rest of the app sees them. */
data class SignedInUser(
    val uid: String,
    val phoneNumber: String,
    val displayName: String?
)

/** Outcome of a sign-in attempt. Messages are plain-language, for the screen. */
sealed interface AuthResult {
    /**
     * [isNewUser] is true when this sign-in created the account — Firebase
     * phone sign-in creates an account on first use, so the screens need
     * this to enforce the Register / Log in distinction: logging in with
     * a number that had no account must not silently register it. It is
     * null when Firebase did not say whether the account is new; that
     * unknown must fail closed (ask to try again), never be read as
     * "existing account".
     */
    data class SignedIn(val user: SignedInUser, val isNewUser: Boolean? = null) : AuthResult
    data class Failed(val message: String) : AuthResult
}

/** Outcome of asking Firebase to send an SMS code. */
sealed interface SendCodeResult {
    /** The code was sent; keep the verification id and resend token for the next step. */
    data class CodeSent(
        val verificationId: String,
        val resendToken: PhoneAuthProvider.ForceResendingToken
    ) : SendCodeResult

    /** Firebase verified the number without an SMS (instant verification / auto-retrieval). */
    data class AutoVerified(val credential: com.google.firebase.auth.PhoneAuthCredential) : SendCodeResult

    data class Failed(val message: String) : SendCodeResult
}

/**
 * Registration and login, behind one interface (spec §14). The app's
 * screens talk only to this contract. Registration and login share the
 * same phone-verification flow, but they are not the same operation:
 * Register must refuse a number that already has an account, and Log in
 * must refuse a number that has none. Firebase phone sign-in creates an
 * account on first use, so the repository reports [AuthResult.SignedIn.isNewUser]
 * and the screens enforce the distinction — see [deleteCurrentUser].
 * A future implementation (for example local accounts) can replace the
 * Firebase one without touching the screens.
 */
interface AuthRepository {
    /** The signed-in user, or null when nobody is signed in. */
    fun currentUser(): SignedInUser?

    /** True when Firebase is configured on this build (google-services.json present). */
    val isConfigured: Boolean

    /** Sends the 6-digit SMS code to [phoneNumber] (E.164, e.g. +8801XXXXXXXXX). */
    suspend fun sendCode(
        activity: Activity,
        phoneNumber: String,
        resendToken: PhoneAuthProvider.ForceResendingToken? = null
    ): SendCodeResult

    /** Signs in with a typed 6-digit code and its verification id. */
    suspend fun confirmCode(verificationId: String, code: String): AuthResult

    /** Signs in with a credential Firebase verified automatically. */
    suspend fun confirmCredential(credential: com.google.firebase.auth.PhoneAuthCredential): AuthResult

    /**
     * Deletes the currently signed-in account. Used only when a Log in
     * attempt just created an account for a number that had none: the
     * attempt is refused and the fresh, empty account is removed so the
     * login leaves no trace. Returns false when there is no signed-in
     * user or the delete fails.
     */
    suspend fun deleteCurrentUser(): Boolean

    fun signOut()
}
