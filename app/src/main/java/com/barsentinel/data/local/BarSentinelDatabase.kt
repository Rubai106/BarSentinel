package com.barsentinel.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Room database (spec §13): 13 spec entities + venue notes, version 4. Schema export is
 * off for Phase 1; from the first release onward, migrations are tested and
 * the timeline and vault must survive every upgrade intact.
 */
@Database(
    entities = [
        UserEntity::class,
        ContactEntity::class,
        EnvelopeEntity::class,
        CompilerInputEntity::class,
        PrecautionEntity::class,
        AcceptanceEntity::class,
        CheckInEntity::class,
        EscalationEntity::class,
        LocationFixEntity::class,
        TimelineEventEntity::class,
        EvidenceItemEntity::class,
        OutboxMessageEntity::class,
        IncidentRecordEntity::class,
        VenueNoteEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class BarSentinelDatabase : RoomDatabase() {
    abstract fun envelopeDao(): EnvelopeDao
    abstract fun compilerDao(): CompilerDao
    abstract fun userDao(): UserDao
    abstract fun timelineDao(): TimelineDao
    abstract fun contactDao(): ContactDao
    abstract fun evidenceDao(): EvidenceDao
    abstract fun outboxDao(): OutboxDao
    abstract fun checkInDao(): CheckInDao
    abstract fun acceptanceDao(): AcceptanceDao
    abstract fun incidentDao(): IncidentDao
    abstract fun venueDao(): VenueDao

    companion object {
        const val NAME = "barsentinel.db"

        /**
         * v1 -> v2 (Dec 2026, password auth): the profile row gains the
         * sign-in email. Existing rows get an empty email; the phone
         * column stays for compatibility. No other table changes.
         */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE users ADD COLUMN email TEXT NOT NULL DEFAULT ''")
            }
        }

        /**
         * v2 -> v3 (Dec 2026, profile + outbox): the profile row gains the
         * self-declared practice fields and the local photo path, and the
         * outbox gains the recipient phone and message body it needs to
         * send queued SMS. Existing rows get empty values. No other table
         * changes. The database builder must register this migration
         * (AppContainer.addMigrations) or Room will refuse the upgrade.
         */
        /**
         * v3 -> v4 (Dec 2026, venue notes): one new table for the
         * advocate's own venue records. Additive only — no existing
         * table is touched, so the timeline hash chain and vault
         * survive the upgrade exactly as they were.
         */
        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `venue_notes` (" +
                        "`id` TEXT NOT NULL, " +
                        "`name` TEXT NOT NULL, " +
                        "`area` TEXT NOT NULL, " +
                        "`notes` TEXT NOT NULL, " +
                        "`lastVisitedEpochMillis` INTEGER, " +
                        "`linkKind` TEXT NOT NULL, " +
                        "`linkedId` TEXT, " +
                        "`createdAtEpochMillis` INTEGER NOT NULL, " +
                        "`updatedAtEpochMillis` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`))"
                )
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE users ADD COLUMN chamber TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE users ADD COLUMN practiceAreas TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE users ADD COLUMN enrolmentYear TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE users ADD COLUMN photoPath TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE outbox_messages ADD COLUMN recipientPhone TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE outbox_messages ADD COLUMN body TEXT NOT NULL DEFAULT ''")
            }
        }
    }
}
