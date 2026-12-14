package com.barsentinel.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Room database (spec §13), version 7. Schema export is on and the
 * build passes room.schemaLocation to KSP (app/schemas), but no
 * generated schema JSON is committed yet — app/schemas holds only
 * .gitkeep, and the JSON can only be produced by a real Room/KSP
 * build, never written by hand. Until a build generates and commits
 * it, migration correctness rests on the column-by-column check
 * below, not on exported schemas.
 *
 * Migration/entity agreement (checked column by column): every
 * column a migration adds with DEFAULT '' (users.email/chamber/
 * practiceAreas/enrolmentYear/photoPath, outbox_messages.
 * recipientPhone/body, contacts/evidence_items/incident_records/
 * venue_notes.ownerId) carries a matching
 * @ColumnInfo(defaultValue = "''") on the entity, so a migrated
 * database and a fresh install describe the same schema to Room.
 * MIGRATION_3_4's venue_notes CREATE matches VenueNoteEntity
 * (types, nullability, primary key) apart from ownerId, which
 * MIGRATION_4_5 appends, and latitude/longitude, which
 * MIGRATION_5_6 appends after it — the same positions as the
 * entity. The v6 columns are nullable REAL with no default,
 * matching the entity's Double? fields with no defaultValue.
 * MIGRATION_6_7 appends envelopes.isPractice INTEGER NOT NULL
 * DEFAULT 0 as the last column, matching EnvelopeEntity's last
 * field with @ColumnInfo(defaultValue = "0").
 *
 * Migrations are additive where possible; the timeline hash chain and
 * vault must survive every upgrade intact (v5 never touches
 * timeline_events or evidence file contents).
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
        TimelineEventEntity::class,
        EvidenceItemEntity::class,
        OutboxMessageEntity::class,
        IncidentRecordEntity::class,
        VenueNoteEntity::class
    ],
    version = 7,
    exportSchema = true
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

        /**
         * v4 -> v5 (wave 2, owner scoping + dead tables):
         * - contacts / evidence_items / incident_records / venue_notes
         *   gain ownerId. Evidence and incidents backfill from their
         *   envelope's owner; contacts and venue notes backfill from
         *   the sole user row when exactly one account exists on the
         *   device, otherwise stay "" (unattributable, shown to nobody
         *   by the owner-scoped queries rather than leaked).
         * - escalations and location_fixes are dropped: no code read
         *   or wrote them (escalation state lives in the mirror/SOS
         *   flow, location in LocationSharingStore + Firestore).
         * timeline_events is untouched, so hash chains verify as before.
         * The builder must register this migration
         * (AppContainer.addMigrations) or Room will refuse the upgrade.
         */
        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE contacts ADD COLUMN ownerId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE evidence_items ADD COLUMN ownerId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE incident_records ADD COLUMN ownerId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE venue_notes ADD COLUMN ownerId TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    "UPDATE evidence_items SET ownerId = COALESCE(" +
                        "(SELECT ownerId FROM envelopes WHERE envelopes.id = evidence_items.envelopeId LIMIT 1), '')"
                )
                db.execSQL(
                    "UPDATE incident_records SET ownerId = COALESCE(" +
                        "(SELECT ownerId FROM envelopes WHERE envelopes.id = incident_records.envelopeId LIMIT 1), '')"
                )
                db.execSQL(
                    "UPDATE contacts SET ownerId = (SELECT id FROM users LIMIT 1) " +
                        "WHERE (SELECT COUNT(*) FROM users) = 1"
                )
                db.execSQL(
                    "UPDATE venue_notes SET ownerId = (SELECT id FROM users LIMIT 1) " +
                        "WHERE (SELECT COUNT(*) FROM users) = 1"
                )
                db.execSQL("DROP TABLE IF EXISTS escalations")
                db.execSQL("DROP TABLE IF EXISTS location_fixes")
            }
        }

        /**
         * v5 -> v6 (14 Dec 2026, venue map pin): venue_notes gains
         * optional latitude/longitude for the pin the advocate drops
         * on the map picker. Nullable, no default: existing notes
         * simply have no pin. Additive only — no other table is
         * touched. The builder must register this migration
         * (AppContainer.addMigrations) or Room will refuse the upgrade.
         */
        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE venue_notes ADD COLUMN latitude REAL")
                db.execSQL("ALTER TABLE venue_notes ADD COLUMN longitude REAL")
            }
        }

        /**
         * v6 -> v7 (14 Dec 2026, practice mode): envelopes gains
         * isPractice. Existing plans are real plans, so every row
         * gets 0; a practice plan is only ever created as one.
         * Additive only — no other table is touched, so the
         * timeline hash chain and vault survive exactly as they
         * were. The builder must register this migration
         * (AppContainer.addMigrations) or Room will refuse the
         * upgrade.
         */
        val MIGRATION_6_7: Migration = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE envelopes ADD COLUMN isPractice INTEGER NOT NULL DEFAULT 0"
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
