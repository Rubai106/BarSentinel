package com.barsentinel.data.buddy

import android.content.Context
import com.barsentinel.data.local.LocationSharingStore
import com.barsentinel.data.location.LocationSharingServiceController
import com.barsentinel.data.nearby.FirestoreDiscoverableRepository
import com.barsentinel.data.settings.SettingsStore

/**
 * Sign-out / delete cleanup that must run BEFORE the account is
 * deleted or signed out (afterwards Firestore writes are denied):
 * clear mirror location+phones, clear own phone, stop the location
 * foreground service, clear the local sharing switches, and delete
 * the nearby-advocates listing so a signed-out advocate is never
 * still discoverable.
 *
 * Settings call site needed (SettingsScreen is another fixer's):
 * in confirmDelete() before authRepository.deleteCurrentUser(), and
 * in the sign-out action before authRepository.signOut():
 *   AccountCleanup.beforeSignOutOrDelete(
 *       context, buddyRepository, uid, envelopeIds)
 * envelopeIds = all local envelope ids (latest versions).
 */
object AccountCleanup {

    suspend fun beforeSignOutOrDelete(
        context: Context,
        buddyRepository: BuddyRepository,
        uid: String?,
        envelopeIds: List<String>
    ): BuddyResult {
        LocationSharingServiceController.stop(context)
        val result = if (uid != null) {
            buddyRepository.clearMirrorsAndPhone(uid, envelopeIds)
        } else {
            BuddyResult.Ok
        }
        if (uid != null) {
            // Best effort, like the mirror clear: the listing also
            // stops being shown once it goes stale (24h) if this
            // delete cannot land.
            FirestoreDiscoverableRepository(context.applicationContext).remove(uid)
        }
        SettingsStore(context.applicationContext).setDiscoverable(null, showPhone = false)
        LocationSharingStore(context.applicationContext).clearAll()
        LocationSharingScheduler.cancel(context)
        return result
    }

    /** Local-only part (safe after account deletion too). */
    fun clearLocalSharing(context: Context) {
        LocationSharingServiceController.stop(context)
        LocationSharingStore(context.applicationContext).clearAll()
        LocationSharingScheduler.cancel(context)
    }
}
