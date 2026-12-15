package com.barsentinel.data.buddy

import android.content.Context
import com.barsentinel.data.local.BarSentinelDatabase
import com.barsentinel.data.local.EnvelopeDao
import com.barsentinel.data.local.EvidenceDao
import com.barsentinel.data.local.UserDao
import com.barsentinel.data.settings.SettingsStore
import com.barsentinel.di.AppContainer
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A local wipe that still owes work. Written (synchronously, with
 * commit) BEFORE the wipe starts and cleared only after it succeeds,
 * so if the account is already deleted — or the app dies mid-wipe —
 * the signed-out screen can offer to finish removing that account's
 * data from this phone without anyone signing in. Only the uid and
 * its envelope ids are stored; no account content.
 */
object PendingLocalWipe {
    private const val PREFS_NAME = "barsentinel_pending_wipe"
    private const val KEY_UID = "uid"
    private const val KEY_ENVELOPE_IDS = "envelope_ids"

    data class Marker(val uid: String, val envelopeIds: List<String>)

    fun mark(context: Context, uid: String, envelopeIds: List<String>) {
        if (uid.isBlank()) return
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_UID, uid)
            .putString(KEY_ENVELOPE_IDS, envelopeIds.distinct().joinToString(","))
            .commit()
    }

    fun pending(context: Context): Marker? {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val uid = prefs.getString(KEY_UID, null)?.takeIf { it.isNotBlank() }
            ?: return null
        val ids = prefs.getString(KEY_ENVELOPE_IDS, "").orEmpty()
            .split(",").filter { it.isNotBlank() }
        return Marker(uid, ids)
    }

    fun clear(context: Context, uid: String) {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getString(KEY_UID, null) == uid) {
            prefs.edit().clear().commit()
        }
    }
}

/**
 * Wipes ONLY one account's local data, off the main thread:
 * owner-scoped Room deletes (envelope-joined for tables without
 * ownerId), that account's vault/profile files, cached
 * exports/PDFs/opened evidence, its settings/draft/anchor/sharing
 * entries, and its notifications. Another account's rows, files and
 * preferences on this phone stay; the language choice stays.
 *
 * Shared by the You tab (delete) and the signed-out screen (finishing
 * a wipe whose account is already gone), so both run exactly the
 * same removal. Idempotent: re-running after a partial failure only
 * removes what is left.
 */
class LocalDataWiper(
    private val appContext: Context,
    private val database: BarSentinelDatabase,
    private val evidenceDao: EvidenceDao,
    private val userDao: UserDao,
    private val envelopeDao: EnvelopeDao,
    private val settingsStore: SettingsStore
) {
    constructor(context: Context, container: AppContainer) : this(
        context.applicationContext,
        container.database,
        container.evidenceDao,
        container.userDao,
        container.envelopeDao,
        container.settingsStore
    )

    /**
     * Runs the wipe for [uid]. Envelope ids still in Room are unioned
     * with [knownEnvelopeIds] (from the pending marker), so a retry
     * after the envelope rows already went still clears their
     * anchors, caches and notifications. Throws on failure; the
     * caller keeps the pending marker in that case.
     */
    suspend fun wipe(
        uid: String,
        knownEnvelopeIds: List<String>,
        hasSignedInAccount: Boolean = false
    ) {
        require(uid.isNotBlank()) { "no uid" }
        val envelopeIds = (knownEnvelopeIds +
            envelopeDao.getAllVersionsForOwner(uid).map { it.id }).distinct()
        withContext(Dispatchers.IO) {
            val context = appContext
            // Background work first: no queued SOS text, location
            // sweep or missed-check-in run may fire mid-wipe.
            if (context != null) {
                AccountCleanup.cancelBackgroundWorkers(context)
                AccountCleanup.cancelNotificationsFor(context, uid, envelopeIds)
            }
            // Files first, while the rows naming them still
            // exist — and verified gone before any row is
            // deleted, so a failed file delete can be retried
            // instead of stranding vault files with no row.
            val evidenceItems = evidenceDao.getAllForOwnerList(uid)
            val evidenceIds = evidenceItems.map { it.id }
            val photoPath = userDao.getById(uid)?.photoPath.orEmpty()
            if (context != null) {
                val evidenceDir = File(context.filesDir, "evidence")
                val evidenceRoot = evidenceDir.canonicalPath
                evidenceItems.forEach { item ->
                    // fileReference is a bare file name: resolve
                    // it inside filesDir/evidence, never as a
                    // path of its own, and check containment.
                    val name = File(item.fileReference).name
                    if (name.isBlank()) return@forEach
                    val file = File(evidenceDir, name)
                    check(
                        file.canonicalPath.startsWith(
                            evidenceRoot + File.separator
                        )
                    ) { "evidence file outside vault" }
                    if (file.exists()) {
                        check(file.delete() && !file.exists()) {
                            "evidence file delete failed"
                        }
                    }
                }
                // Orphan camera plaintext (capture whose row
                // never landed): sweep files no remaining row
                // names, age-guarded so another account's
                // in-flight capture is not taken.
                val otherRefs = evidenceDao.getAllFileReferences()
                    .map { File(it).name }.toSet() -
                    evidenceItems.map { File(it.fileReference).name }.toSet()
                com.barsentinel.data.evidence.EvidenceStore.sweepOrphans(
                    evidenceDir, otherRefs, 5 * 60_000L
                )
                // Profile photo + superseded photos: this
                // account's current photo goes; unreferenced
                // photo files older than the in-flight guard go
                // too, another account's saved photo stays.
                val profileDir = File(context.filesDir, "profile")
                val profileRoot = profileDir.canonicalPath
                if (photoPath.isNotBlank()) {
                    val photo = File(photoPath)
                    if (photo.canonicalPath.startsWith(
                            profileRoot + File.separator
                        ) && photo.exists()
                    ) {
                        check(photo.delete() && !photo.exists()) {
                            "profile photo delete failed"
                        }
                    }
                }
                val db0 = database.openHelper.readableDatabase
                val keptPhotos = mutableSetOf<String>()
                db0.query(
                    "SELECT photoPath FROM users WHERE id != ?",
                    arrayOf(uid)
                ).use { cursor ->
                    while (cursor.moveToNext()) {
                        cursor.getString(0)?.takeIf { it.isNotBlank() }
                            ?.let { keptPhotos.add(File(it).name) }
                    }
                }
                val cutoff = System.currentTimeMillis() - 5 * 60_000L
                profileDir.listFiles()?.forEach { file ->
                    if (file.name !in keptPhotos &&
                        file.lastModified() < cutoff
                    ) {
                        file.delete()
                    }
                }
            }
            val db = database.openHelper.writableDatabase
            db.beginTransaction()
            try {
                val byEnvelope = "envelopeId IN " +
                    "(SELECT id FROM envelopes WHERE ownerId = ?)"
                listOf(
                    "timeline_events", "compiler_inputs", "precautions",
                    "acceptances", "check_ins", "outbox_messages"
                ).forEach { table ->
                    db.execSQL("DELETE FROM $table WHERE $byEnvelope", arrayOf(uid))
                }
                db.execSQL(
                    "DELETE FROM evidence_items WHERE ownerId = ? OR $byEnvelope",
                    arrayOf(uid, uid)
                )
                db.execSQL(
                    "DELETE FROM incident_records WHERE ownerId = ? OR $byEnvelope",
                    arrayOf(uid, uid)
                )
                db.execSQL("DELETE FROM venue_notes WHERE ownerId = ?", arrayOf(uid))
                db.execSQL("DELETE FROM contacts WHERE ownerId = ?", arrayOf(uid))
                db.execSQL("DELETE FROM envelopes WHERE ownerId = ?", arrayOf(uid))
                db.execSQL("DELETE FROM users WHERE id = ?", arrayOf(uid))
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            if (context != null) {
                AccountCleanup.clearLocalSharingFor(context, uid, envelopeIds)
                AccountCleanup.clearCaches(
                    context, uid, envelopeIds, evidenceIds
                )
                AccountCleanup.clearDraftsIfOwnedBy(context, uid)
                // This account's settings entries only; language and
                // other accounts' entries stay.
                val settingsPrefs = context.getSharedPreferences(
                    "barsentinel_settings", Context.MODE_PRIVATE
                )
                val editor = settingsPrefs.edit()
                    .remove("own_phone:$uid")
                    .remove("discoverable_show_phone:$uid")
                if (settingsPrefs.getString("discoverable_uid", null) == uid) {
                    editor.remove("discoverable_uid")
                }
                settingsPrefs.all.keys
                    .filter { key ->
                        envelopeIds.any { key.startsWith("proposal:$it:") }
                    }
                    .forEach { editor.remove(it) }
                editor.apply()
                settingsStore.clearSafetySettingsFor(uid)
                // Chain anchors for this account's envelopes only.
                val anchorPrefs = context.getSharedPreferences(
                    "barsentinel_chain_heads", Context.MODE_PRIVATE
                )
                val anchorEditor = anchorPrefs.edit()
                envelopeIds.forEach { id ->
                    anchorEditor.remove("$id:sequence").remove("$id:hash")
                }
                anchorEditor.apply()
                AccountCleanup.clearMissedCheckInNotified(
                    context, uid, envelopeIds
                )
                // Restart work other accounts still have queued.
                // Missed-check-in work only when an account remains
                // signed in (local-only deletion, a retry while
                // signed in); after a real deletion none does.
                AccountCleanup.rescheduleRemainingWorkers(
                    context, hasSignedInAccount = hasSignedInAccount
                )
            }
        }
    }
}
