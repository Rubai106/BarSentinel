package com.barsentinel.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.File
import com.barsentinel.data.auth.AuthRepository
import com.barsentinel.data.auth.FirebaseAuthRepository
import com.barsentinel.data.buddy.BuddyRepository
import com.barsentinel.data.buddy.FirestoreBuddyRepository
import com.barsentinel.data.nearby.FirestoreDiscoverableRepository
import com.barsentinel.data.evidence.EvidenceStore
import com.barsentinel.data.evidence.VaultKeyProvider
import com.barsentinel.data.settings.SettingsStore
import com.barsentinel.data.local.BarSentinelDatabase
import com.barsentinel.data.local.ChainHeadAnchor

/**
 * Explicit construction root. Phase 1 needs only the database; repositories
 * and use-cases are added here as each phase lands, so construction stays
 * visible in one file instead of scattered across ViewModels.
 */
class AppContainer(context: Context) {

    /** Application context, for signed-out local cleanup. */
    val appContext: Context = context.applicationContext

    val database: BarSentinelDatabase = Room.databaseBuilder(
        context.applicationContext,
        BarSentinelDatabase::class.java,
        BarSentinelDatabase.NAME
    ).addMigrations(
        BarSentinelDatabase.MIGRATION_1_2,
        BarSentinelDatabase.MIGRATION_2_3,
        BarSentinelDatabase.MIGRATION_3_4,
        BarSentinelDatabase.MIGRATION_4_5,
        BarSentinelDatabase.MIGRATION_5_6,
        BarSentinelDatabase.MIGRATION_6_7,
        BarSentinelDatabase.MIGRATION_7_8
    ).addCallback(object : RoomDatabase.Callback() {
        /**
         * Orphan evidence sweep on database open. The v7 -> v8
         * migration deletes practice evidence ROWS; their files
         * become orphans and are swept on the first open after the
         * upgrade (Room's Callback has no onMigrate, so onOpen is
         * the upgrade hook). Age-guarded exactly like the vault
         * orphan sweep, so an in-flight capture is never taken; a
         * younger orphan is removed by that sweep later.
         */
        override fun onOpen(db: SupportSQLiteDatabase) {
            runCatching {
                val known = mutableSetOf<String>()
                db.query("SELECT fileReference FROM evidence_items").use { cursor ->
                    while (cursor.moveToNext()) {
                        cursor.getString(0)?.let { known.add(File(it).name) }
                    }
                }
                EvidenceStore.sweepOrphans(
                    File(appContext.filesDir, "evidence"),
                    known,
                    ORPHAN_MIN_AGE_MILLIS
                )
            }
        }
    }).build()

    init {
        // Vault encryption (completion build, item 8): the vault key
        // comes from the Android Keystore. Without this, EvidenceStore
        // falls back to plaintext — so this is required, not optional.
        EvidenceStore.configureKeyProvider { VaultKeyProvider.getOrCreateKey() }
    }

    val envelopeDao get() = database.envelopeDao()
    val compilerDao get() = database.compilerDao()
    val userDao get() = database.userDao()
    val timelineDao get() = database.timelineDao()
    val contactDao get() = database.contactDao()
    val evidenceDao get() = database.evidenceDao()
    val outboxDao get() = database.outboxDao()
    val checkInDao get() = database.checkInDao()
    val acceptanceDao get() = database.acceptanceDao()
    val incidentDao get() = database.incidentDao()
    val venueDao get() = database.venueDao()

    /**
     * Chain-head anchor: the (sequence, hash) of the last timeline event
     * per envelope, kept in SharedPreferences apart from the database so
     * the verifier can catch events cut off the end of a chain.
     */
    val chainHeadAnchor = ChainHeadAnchor(context)

    /**
     * Firebase email + password auth (spec §14). Constructing it touches
     * nothing Firebase-related: if google-services.json is missing from
     * the build, the repository reports not-configured and every call
     * fails with a plain message instead of crashing. The password is
     * stored by Firebase only — the app never stores it.
     */
    val authRepository: AuthRepository = FirebaseAuthRepository(context)

    /**
     * Buddy proposals and envelope mirrors over Firestore (spec §11).
     * Same guard as auth: construction touches nothing Firebase-related;
     * without google-services.json every call fails with a plain
     * message instead of crashing.
     */
    val buddyRepository: BuddyRepository = FirestoreBuddyRepository(context)

    /**
     * Nearby-advocates discoverability over Firestore. Same guard as
     * auth/buddy: construction touches nothing Firebase-related.
     */
    val discoverableRepository = FirestoreDiscoverableRepository(context)

    /** App settings (language, defaults, SOS window, own phone). */
    val settingsStore = SettingsStore(context)

    private companion object {
        /** Same in-flight guard as the vault orphan sweep. */
        const val ORPHAN_MIN_AGE_MILLIS = 5 * 60_000L
    }
}
