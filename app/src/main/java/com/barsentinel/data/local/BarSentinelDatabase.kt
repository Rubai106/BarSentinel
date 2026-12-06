package com.barsentinel.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Room database (spec §13): all 13 entities, version 2. Schema export is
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
        IncidentRecordEntity::class
    ],
    version = 2,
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
    }
}
