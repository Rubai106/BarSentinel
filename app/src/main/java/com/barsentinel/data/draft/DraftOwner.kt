package com.barsentinel.data.draft

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.ktx.auth
import com.google.firebase.ktx.Firebase

/**
 * Which account a stored draft/revision belongs to. The wizard stores
 * are constructed without a uid at several call sites, so the signed-in
 * account is read at save/load time: draft slots are keyed by it (see
 * [CompileDraftStore]), so a second account on this phone never
 * inherits the first account's answers or dismissals — its slot is
 * simply absent, and the first account's slot is left untouched —
 * while the same account keeps its draft across sign-out/sign-in. The
 * revision target is stamped with it and an unstamped or other-account
 * target is treated as absent and cleared by the caller.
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
