package com.barsentinel.data.buddy

import android.content.Context
import com.barsentinel.data.draft.CompileDraftStore
import com.barsentinel.data.draft.RevisionStore
import com.barsentinel.data.local.LocationSharingStore
import com.barsentinel.data.location.LocationSharingServiceController
import com.barsentinel.data.nearby.FirestoreDiscoverableRepository
import com.barsentinel.data.settings.SettingsStore
import com.barsentinel.domain.settings.SosConfirmationMode
import java.io.File
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Sign-out / delete cleanup that must run BEFORE the account is
 * deleted or signed out (afterwards Firestore writes are denied).
 *
 * Sign-out ([beforeSignOutOrDelete]): clear mirror location+phones,
 * clear own phone, delete the discoverability listing, stop the
 * location foreground service, drop only THIS account's local
 * sharing switches, reset the account-specific safety settings to
 * defaults (language stays — it is a device preference), and clear
 * cached exports/PDFs/opened evidence and missed-check-in marks.
 * Another account's switches and drafts on the same phone are never
 * touched. A failed mirror clear keeps a
 * pending-clear marker so the sweep retries once this account signs
 * back in; the caller tells the advocate the clear may not have
 * landed (the listing stops being shown about 24 hours after its
 * last update either way).
 *
 * Delete ([purgeCloudData]): DELETE the cloud copies — proposals,
 * mirrors, users/{uid}, discoverability listing — while the account
 * still authorises the writes. Local data is wiped by the caller
 * only after the account deletion itself succeeds.
 *
 * Dedupe: the You tab runs sign-out cleanup and reports failure;
 * navigation then reaches AuthViewModel, which calls again. The
 * second call for the same uid is a no-op returning the first
 * result, until that account signs in again ([onSignedIn]).
 */
object AccountCleanup {

    private val mutex = Mutex()
    private val signOutResults = mutableMapOf<String, BuddyResult>()

    /** A fresh sign-in re-arms sign-out cleanup for [uid]. */
    fun onSignedIn(uid: String) {
        synchronized(signOutResults) { signOutResults.remove(uid) }
    }

    suspend fun beforeSignOutOrDelete(
        context: Context,
        buddyRepository: BuddyRepository,
        uid: String?,
        envelopeIds: List<String>
    ): BuddyResult = mutex.withLock {
        if (uid != null) {
            synchronized(signOutResults) { signOutResults[uid] }
                ?.let { return@withLock it }
        }
        val result = runSignOutCleanup(context, buddyRepository, uid, envelopeIds)
        if (uid != null) {
            synchronized(signOutResults) { signOutResults[uid] = result }
        }
        result
    }

    private suspend fun runSignOutCleanup(
        context: Context,
        buddyRepository: BuddyRepository,
        uid: String?,
        envelopeIds: List<String>
    ): BuddyResult {
        val appContext = context.applicationContext
        LocationSharingServiceController.stop(context)
        // Unconfigured build: no cloud copy can exist, so no failure
        // to warn about.
        var result: BuddyResult = if (uid != null && buddyRepository.isConfigured) {
            buddyRepository.clearMirrorsAndPhone(uid, envelopeIds)
        } else {
            BuddyResult.Ok
        }
        if (uid != null && buddyRepository.isConfigured) {
            val listing = FirestoreDiscoverableRepository(appContext).remove(uid)
            if (listing is FirestoreDiscoverableRepository.Result.Failed &&
                listing.error !=
                FirestoreDiscoverableRepository.NearbyError.NOT_CONFIGURED &&
                result is BuddyResult.Ok
            ) {
                // Surface it: the caller warns the listing may persist.
                result = BuddyResult.Failed(listing.error.name)
            }
        }
        val settings = SettingsStore(appContext)
        settings.setDiscoverable(null, showPhone = false)
        // Account-specific safety settings reset to defaults so the
        // next account does not inherit e.g. one-tap SOS confirmation.
        // Language stays: it is a device preference the login screen
        // itself needs. Own phone / show-phone are uid-scoped already.
        settings.defaultIntervalMinutes = 30
        settings.sosWindowSeconds = 5
        settings.sosConfirmationMode = SosConfirmationMode.HOLD
        clearLocalSharingFor(
            context, uid, envelopeIds,
            keepPendingClear = result is BuddyResult.Failed
        )
        clearCaches(appContext)
        clearMissedCheckInNotified(appContext)
        return result
    }

    /**
     * Delete-my-data cloud purge, before the account is deleted.
     * Returns the first failure; the caller must not delete the
     * account on failure, or the residue could never be removed.
     */
    suspend fun purgeCloudData(
        context: Context,
        buddyRepository: BuddyRepository,
        uid: String,
        envelopeIds: List<String>
    ): BuddyResult = mutex.withLock {
        LocationSharingServiceController.stop(context)
        if (!buddyRepository.isConfigured) return@withLock BuddyResult.Ok
        var result: BuddyResult = if (buddyRepository is FirestoreBuddyRepository) {
            buddyRepository.purgeAccountData(uid, envelopeIds)
        } else {
            buddyRepository.clearMirrorsAndPhone(uid, envelopeIds)
        }
        val listing = FirestoreDiscoverableRepository(context.applicationContext)
            .remove(uid)
        if (listing is FirestoreDiscoverableRepository.Result.Failed &&
            listing.error !=
            FirestoreDiscoverableRepository.NearbyError.NOT_CONFIGURED &&
            result is BuddyResult.Ok
        ) {
            result = BuddyResult.Failed(listing.error.name)
        }
        result
    }

    /**
     * Local-only sharing cleanup for [uid]'s envelopes (safe after
     * account deletion too). Other accounts' switches stay. When
     * [keepPendingClear] (mirror clear failed at sign-out), this
     * account's ids become pending-clear markers instead of vanishing,
     * so the sweep can finish the clear after the next sign-in.
     */
    fun clearLocalSharingFor(
        context: Context,
        uid: String?,
        envelopeIds: List<String>,
        keepPendingClear: Boolean = false
    ) {
        LocationSharingServiceController.stop(context)
        val store = LocationSharingStore(context.applicationContext)
        val mine = (envelopeIds +
            (store.sharingEnvelopeIds() + store.pendingClearEnvelopeIds())
                .filter { uid != null && store.advocateUid(it) == uid }
            ).distinct()
        mine.forEach { envelopeId ->
            if (keepPendingClear) {
                store.markPendingClear(envelopeId, uid)
            } else {
                store.remove(envelopeId)
            }
        }
        if (store.sharingEnvelopeIds().isEmpty() &&
            store.pendingClearEnvelopeIds().isEmpty()
        ) {
            LocationSharingScheduler.cancel(context)
        } else {
            LocationSharingScheduler.schedule(context)
        }
    }

    /**
     * Stops the location service and reschedules/cancels the sweep
     * from whatever sharing/pending-clear switches remain. It does
     * NOT clear any switch — that is [clearLocalSharingFor], scoped
     * to one account.
     */
    fun clearLocalSharing(context: Context) {
        LocationSharingServiceController.stop(context)
        val store = LocationSharingStore(context.applicationContext)
        if (store.sharingEnvelopeIds().isEmpty() &&
            store.pendingClearEnvelopeIds().isEmpty()
        ) {
            LocationSharingScheduler.cancel(context)
        } else {
            LocationSharingScheduler.schedule(context)
        }
    }

    /**
     * Cached exports, incident PDFs and opened-evidence copies are
     * this account's data in plaintext: they never survive sign-out
     * or deletion for the next account to find.
     */
    fun clearCaches(context: Context) {
        val appContext = context.applicationContext
        listOf("exports", "evidence-open").forEach { name ->
            File(appContext.cacheDir, name).deleteRecursively()
        }
        appContext.cacheDir.listFiles()?.forEach { file ->
            if (file.name.startsWith("barsentinel-export") ||
                file.name.startsWith("incident-report-") ||
                file.name.startsWith("evidence-open-") ||
                file.extension == "pdf" || file.extension == "json"
            ) {
                file.deleteRecursively()
            }
        }
    }

    /** Missed-check-in "already notified" marks name watched envelopes. */
    private fun clearMissedCheckInNotified(context: Context) {
        context.getSharedPreferences(
            MissedCheckInWorker.PREFS_NAME, Context.MODE_PRIVATE
        ).edit().clear().apply()
    }

    /**
     * This account's draft/revision on deletion, only when they are
     * this account's (ownership-stamped) or unstamped legacy entries.
     * Sign-out keeps them for the same account's return; the stores
     * themselves refuse another account's entries.
     */
    fun clearDraftsIfOwnedBy(context: Context, uid: String) {
        val appContext = context.applicationContext
        listOf(CompileDraftStore.PREFS_NAME, RevisionStore.PREFS_NAME)
            .forEach { name ->
                val prefs = appContext.getSharedPreferences(name, Context.MODE_PRIVATE)
                val owner = prefs.getString("owner_uid", null)
                if (owner == uid || owner == null) {
                    prefs.edit().clear().commit()
                }
            }
    }
}
