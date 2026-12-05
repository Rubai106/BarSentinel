package com.barsentinel.data.auth

import android.app.Activity
import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.auth.ktx.auth
import com.google.firebase.ktx.Firebase
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Firebase phone authentication (spec §14): the advocate proves ownership
 * of a phone number by typing the 6-digit SMS code Firebase sends. There
 * is no password anywhere — nothing to forget, nothing to leak in a
 * database. The Firebase user id (uid) becomes the owner id on every
 * envelope the advocate saves.
 *
 * Safety notes:
 * - The repository touches Firebase at construction only to register
 *   the auth-state listener, and only when a Firebase app exists
 *   (google-services.json present): without it, [isConfigured] is
 *   false, no listener is registered, and every call fails with a plain
 *   message instead of crashing.
 * - SMS delivery depends on the network. The screens say so; the code
 *   never claims a code was delivered.
 * - Error messages are mapped to plain language where the cause is known.
 *   For an unknown failure the message includes Firebase's own detail in
 *   brackets, so a failed sign-in on the device names its real cause
 *   (reCAPTCHA, quota, app not authorised) instead of hiding it.
 */
class FirebaseAuthRepository(context: Context) : AuthRepository {

    private val appContext = context.applicationContext

    override val isConfigured: Boolean
        get() = FirebaseApp.getApps(appContext).isNotEmpty()

    private fun auth(): FirebaseAuth = Firebase.auth

    private fun toSignedInUser(user: FirebaseUser): SignedInUser = SignedInUser(
        uid = user.uid,
        phoneNumber = user.phoneNumber ?: "",
        displayName = user.displayName
    )

    /**
     * The observed sign-in state. Firebase's own auth-state listener
     * reports the restored session — [currentUser] can return null
     * while Firebase is still initialising, so the listener (not a
     * one-shot read) is what tells the app a returning user is signed
     * in. The first emission is Loading; the listener fires on
     * registration with the current state, and the explicit read in
     * init makes the first value deterministic even if that callback
     * is delivered a beat later.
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
                _authState.value = auth().currentUser?.let { AuthState.SignedIn(toSignedInUser(it)) }
                    ?: AuthState.SignedOut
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

    override suspend fun sendCode(
        activity: Activity,
        phoneNumber: String,
        resendToken: PhoneAuthProvider.ForceResendingToken?
    ): SendCodeResult {
        if (!isConfigured) {
            return SendCodeResult.Failed(
                "Firebase isn't set up on this build yet. Add google-services.json " +
                    "from your Firebase project to the app folder, then rebuild."
            )
        }
        return suspendCancellableCoroutine { continuation ->
            val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
                override fun onVerificationCompleted(credential: PhoneAuthCredential) {
                    if (continuation.isActive) continuation.resume(SendCodeResult.AutoVerified(credential))
                }

                override fun onVerificationFailed(exception: com.google.firebase.FirebaseException) {
                    if (continuation.isActive) {
                        continuation.resume(SendCodeResult.Failed(mapError(exception)))
                    }
                }

                override fun onCodeSent(
                    verificationId: String,
                    token: PhoneAuthProvider.ForceResendingToken
                ) {
                    if (continuation.isActive) {
                        continuation.resume(SendCodeResult.CodeSent(verificationId, token))
                    }
                }
            }
            val options = PhoneAuthOptions.newBuilder(auth())
                .setPhoneNumber(phoneNumber)
                .setTimeout(CODE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .setActivity(activity)
                .setCallbacks(callbacks)
                .apply { resendToken?.let { setForceResendingToken(it) } }
                .build()
            runCatching { PhoneAuthProvider.verifyPhoneNumber(options) }
                .onFailure { error ->
                    if (continuation.isActive) {
                        continuation.resume(SendCodeResult.Failed(mapError(error)))
                    }
                }
        }
    }

    override suspend fun confirmCode(verificationId: String, code: String): AuthResult {
        val credential = PhoneAuthProvider.getCredential(verificationId, code)
        return confirmCredential(credential)
    }

    override suspend fun confirmCredential(credential: PhoneAuthCredential): AuthResult {
        if (!isConfigured) {
            return AuthResult.Failed(
                "Firebase isn't set up on this build yet. Add google-services.json " +
                    "from your Firebase project to the app folder, then rebuild."
            )
        }
        return runCatching {
            val result = auth().signInWithCredential(credential).awaitTask()
            val user = result.user
                ?: return AuthResult.Failed("Sign-in finished without a user. Try again.")
            AuthResult.SignedIn(
                SignedInUser(
                    uid = user.uid,
                    phoneNumber = user.phoneNumber ?: "",
                    displayName = user.displayName
                ),
                isNewUser = result.additionalUserInfo?.isNewUser
            )
        }.getOrElse { error -> AuthResult.Failed(mapError(error)) }
    }

    override suspend fun deleteCurrentUser(): Boolean {
        if (!isConfigured) return false
        val user = runCatching { auth().currentUser }.getOrNull() ?: return false
        return runCatching { user.delete().awaitTask() }.isSuccess
    }

    override fun signOut() {
        runCatching { auth().signOut() }
    }

    private fun mapError(error: Throwable): String = when (error) {
        is FirebaseAuthInvalidCredentialsException ->
            "That code doesn't match. Check the SMS and try again."
        is FirebaseTooManyRequestsException ->
            "Too many tries. Wait a few minutes and try again."
        is com.google.firebase.FirebaseNetworkException ->
            "No network connection. Check your signal and try again."
        else -> {
            val detail = error.message.orEmpty()
            when {
                detail.contains("network", ignoreCase = true) ->
                    "No network connection. Check your signal and try again."
                detail.contains("quota", ignoreCase = true) ->
                    "SMS sending is temporarily unavailable. Firebase says: ${detail.trim()}"
                else -> "Sign-in failed (${error.javaClass.simpleName}: ${detail.trim()}). Try again."
            }
        }
    }

    private companion object {
        const val CODE_TIMEOUT_SECONDS = 60L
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
