package com.barsentinel.data.buddy

import android.app.NotificationManager
import android.content.Context
import com.barsentinel.data.local.LocationSharingStore
import com.barsentinel.data.location.LocationSharingServiceController
import com.barsentinel.data.nearby.FirestoreDiscoverableRepository
import com.barsentinel.data.settings.SettingsStore
import com.barsentinel.data.sos.ShakeSosController
import com.barsentinel.data.sos.SmsRetryScheduler
import androidx.work.WorkManager
import java.security.MessageDigest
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
 * Another account's switches and legacy drafts on the same phone are never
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
        // Shake-to-SOS is per-account: stop it and clear this
        // account's keys so no shake opens SOS while signed out and
        // the next account does not inherit the choice.
        ShakeSosController.stopAndClear(appContext, uid)
        LocationSharingServiceController.stop(context)
        // No signed-in account remains after sign-out, so the
        // missed-check-in periodic work has nobody to watch for;
        // the next sign-in reschedules it (BarSentinelApp).
        MissedCheckInScheduler.cancel(appContext)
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
        // Safety settings are per-uid now: bind first so any legacy
        // global values migrate to THIS account, then unbind so the
        // next account reads its own (or defaults), never this one's
        // e.g. one-tap SOS confirmation. Language stays: it is a
        // device preference the login screen itself needs.
        if (uid != null) settings.bindUser(uid)
        settings.unbindUser(uid)
        clearLocalSharingFor(
            context, uid, envelopeIds,
            keepPendingClear = result is BuddyResult.Failed
        )
        clearCaches(appContext, uid, envelopeIds)
        cancelNotificationsFor(appContext, uid, envelopeIds)
        clearMissedCheckInNotified(appContext, uid, envelopeIds)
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
        // Cancel background work FIRST: a queued SOS text, a location
        // sweep or a missed-check-in run must not fire (or republish
        // into a mirror being purged) while deletion is in flight.
        // Remaining other-account work is rescheduled by the caller
        // once deletion settles (see rescheduleRemainingWorkers);
        // location publishing is deliberately not restarted here.
        cancelBackgroundWorkers(context)
        ShakeSosController.stopAndClear(context.applicationContext, uid)
        LocationSharingServiceController.stop(context)
        cancelNotificationsFor(context, uid, envelopeIds)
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
     * Cancels this account's posted notifications on sign-out/delete:
     * missed-check-in alerts for its own envelopes and for envelopes
     * it was watching (indexed per uid, as in
     * [clearMissedCheckInNotified]), plus the shake-to-SOS alert,
     * which names the previous account's SOS. Foreground-service
     * notifications are removed by stopping those services, not here.
     * Another account's missed-check-in alerts stay.
     */
    fun cancelNotificationsFor(
        context: Context,
        uid: String?,
        envelopeIds: List<String> = emptyList()
    ) {
        val manager = runCatching {
            context.applicationContext
                .getSystemService(Context.NOTIFICATION_SERVICE)
                as? NotificationManager
        }.getOrNull() ?: return
        val ids = envelopeIds.toMutableSet()
        if (uid != null) {
            val prefs = context.getSharedPreferences(
                MissedCheckInWorker.PREFS_NAME, Context.MODE_PRIVATE
            )
            val prefix = "watched:$uid:"
            prefs.all.keys.filter { it.startsWith(prefix) }
                .forEach { ids.add(it.removePrefix(prefix)) }
        }
        ids.forEach { id -> runCatching { manager.cancel(id.hashCode()) } }
        // ShakeSosService's alert notification id (its foreground
        // notification is the service's own to remove).
        runCatching { manager.cancel(SHAKE_ALERT_NOTIFICATION_ID) }
    }

    private const val SHAKE_ALERT_NOTIFICATION_ID = 4103

    /** Short stable tag naming this account's cache files, never the raw uid. */
    fun cacheTagFor(uid: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(uid.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(12)

    /** Cancels SMS-retry, location-sweep, missed-check-in and Watch-deadline work. */
    fun cancelBackgroundWorkers(context: Context) {
        // Both SMS chains (immediate + delayed) and every Watch-me
        // deadline firing: no text may fire after deletion.
        SmsRetryScheduler.cancelAll(context)
        WatchDeadlineScheduler.cancelAll(context)
        val manager = runCatching {
            WorkManager.getInstance(context.applicationContext)
        }.getOrNull() ?: return
        listOf(
            LocationSharingWorker.UNIQUE_WORK_NAME,
            MissedCheckInWorker.UNIQUE_WORK_NAME
        ).forEach { name -> runCatching { manager.cancelUniqueWork(name) } }
    }

    /**
     * After deletion settles, restart background work for whatever
     * OTHER accounts still have queued on this phone. The location
     * sweep only schedules when a sharing/pending-clear switch
     * remains, and the SMS drain no-ops on an empty queue, so this
     * never resurrects the deleted account's work. Missed-check-in
     * work restarts only when [hasSignedInAccount] — it watches the
     * signed-in account's proposals and is cancelled otherwise.
     */
    fun rescheduleRemainingWorkers(
        context: Context,
        hasSignedInAccount: Boolean
    ) {
        runCatching { LocationSharingScheduler.schedule(context) }
        // Missed-check-in watching needs a signed-in account; after
        // a deletion none remains, so cancel rather than reschedule
        // periodic work for nobody. A failed delete (account still
        // signed in) reschedules it.
        if (hasSignedInAccount) {
            runCatching { MissedCheckInScheduler.schedule(context) }
        } else {
            MissedCheckInScheduler.cancel(context)
        }
        runCatching { SmsRetryScheduler.enqueueNow(context) }
    }

    /**
     * This account's cached plaintext: its exports (uid-tagged, plus
     * the legacy untagged name), its incident PDFs (named by its
     * envelope ids), decrypted evidence-open copies, gallery import
     * temps, SOS recording temps and the osmdroid tile cache (tiles
     * reveal the areas viewed on the venue map). Transient temps
     * carry no owner in their names; they belong to whoever was
     * signed in and must not survive sign-out/deletion for the next
     * account to find. Another account's tagged exports and its
     * incident PDFs are left alone.
     */
    fun clearCaches(
        context: Context,
        uid: String? = null,
        envelopeIds: List<String> = emptyList(),
        evidenceIds: List<String> = emptyList()
    ) {
        val appContext = context.applicationContext
        val tag = uid?.let { cacheTagFor(it) }
        // Venue-map tiles + decrypted evidence copies + recording temps.
        listOf("osmdroid", "evidence-open", "sos-recordings").forEach { name ->
            File(appContext.cacheDir, name).deleteRecursively()
        }
        val incidentNames = envelopeIds.map { "incident-report-$it.pdf" }.toSet()
        File(appContext.cacheDir, "exports").listFiles()?.forEach { file ->
            val mine = uid == null ||
                (tag != null && file.name.contains("-$tag-")) ||
                file.name == "barsentinel-export.json" ||
                file.name in incidentNames ||
                evidenceIds.any { file.name.startsWith("evidence-open-$it") }
            if (mine) file.deleteRecursively()
        }
        appContext.cacheDir.listFiles()?.forEach { file ->
            val mine = file.name.startsWith("vault-gallery-") ||
                file.name.startsWith("incident-gallery-") ||
                file.name.startsWith("evidence-open-") ||
                (tag != null && file.name.startsWith("barsentinel-export-$tag-")) ||
                file.name == "barsentinel-export.json" ||
                file.name in incidentNames
            if (mine) file.deleteRecursively()
        }
    }

    /**
     * Missed-check-in "already notified" marks, scoped to [uid]:
     * marks for this account's own envelopes and for envelopes it
     * was watching (indexed per uid by the watching screen as
     * watched:<uid>:<envelopeId>). Another account's marks stay, so
     * it is not re-alerted for an episode it already saw.
     */
    fun clearMissedCheckInNotified(
        context: Context,
        uid: String?,
        envelopeIds: List<String> = emptyList()
    ) {
        val prefs = context.getSharedPreferences(
            MissedCheckInWorker.PREFS_NAME, Context.MODE_PRIVATE
        )
        val editor = prefs.edit()
        envelopeIds.forEach { editor.remove("notified:$it") }
        if (uid != null) {
            val prefix = "watched:$uid:"
            prefs.all.keys.filter { it.startsWith(prefix) }.forEach { key ->
                editor.remove("notified:" + key.removePrefix(prefix))
                editor.remove(key)
            }
        }
        editor.apply()
    }

    /**
     * This account's legacy compile-draft/revision preferences on
     * deletion, only when they are this account's
     * (ownership-stamped) or unstamped legacy entries. The wizard
     * that wrote them is gone (Direction A redesign); the literal
     * preference names stay here so data it left on the phone is
     * still wiped with the account.
     */
    fun clearDraftsIfOwnedBy(context: Context, uid: String) {
        val appContext = context.applicationContext
        listOf("compile_draft", "barsentinel_revision")
            .forEach { name ->
                val prefs = appContext.getSharedPreferences(name, Context.MODE_PRIVATE)
                val owner = prefs.getString("owner_uid", null)
                if (owner == uid || owner == null) {
                    prefs.edit().clear().commit()
                }
            }
    }
}
