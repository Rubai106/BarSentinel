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
    data class SignedIn(val user: SignedInUser) : AuthResult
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
 * screens talk only to this contract: registration and login are the same
 * phone-verification flow, and the only difference is whether a display
 * name is collected (registration) or an existing profile is loaded
 * (login). A future implementation (for example local accounts) can
 * replace the Firebase one without touching the screens.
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

    fun signOut()
}
