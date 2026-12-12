package com.barsentinel.data.draft

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.ktx.auth
import com.google.firebase.ktx.Firebase

/**
 * Which account a stored draft/revision belongs to. The wizard stores
 * are constructed without a uid at several call sites, so ownership is
 * stamped from the signed-in account at save time and checked at load
 * time: a second account on this phone never inherits the first
 * account's answers, dismissals or revision target, while the same
 * account keeps its draft across sign-out/sign-in. An unstamped
 * (pre-ownership) or other-account entry is treated as absent and
 * cleared by the caller.
 */
internal object DraftOwner {

    const val KEY_OWNER_UID = "owner_uid"

    fun currentUid(context: Context): String? {
        if (FirebaseApp.getApps(context.applicationContext).isEmpty()) return null
        return runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

    /** True only when [storedUid] is the currently signed-in account. */
    fun isCurrent(context: Context, storedUid: String?): Boolean {
        val current = currentUid(context) ?: return false
        return storedUid != null && storedUid == current
    }
}
