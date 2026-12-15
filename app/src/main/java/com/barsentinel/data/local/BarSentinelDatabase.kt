package com.barsentinel.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Room database (spec §13), version 8. Schema export is on and the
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
 * MIGRATION_6_7 appended envelopes.isPractice INTEGER NOT NULL
 * DEFAULT 0 as the last column; MIGRATION_7_8 recreates envelopes
 * without it (practice mode removed, Direction A redesign), so the
 * v8 table is the v7 table minus that last column, with the same
 * primary key and the same ownerId/buddyId indices Room generates
 * for EnvelopeEntity.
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
    version = 8,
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

        /**
         * v7 -> v8 (15 Dec 2026, practice mode removed): envelopes
         * loses isPractice. Practice plans go with it — every row
         * with isPractice = 1 is deleted, with its dependent rows
         * in timeline_events, compiler_inputs, precautions,
         * acceptances, check_ins, outbox_messages, evidence_items
         * and incident_records, and venue notes linked to one are
         * unlinked (the notes stay). Real plans are copied across
         * column for column; their timeline hash chains and vault
         * rows are untouched.
         *
         * compiler_inputs/precautions are kept, not dropped: the
         * envelope detail still reads the stored precautions as
         * the plan's protocol, the extend guard reads the stored
         * answers, and export carries both.
         *
         * Evidence FILES the deleted practice evidence rows named
         * are swept by the Room onOpen callback AppContainer
         * registers (first open after this upgrade; age-guarded,
         * like the vault orphan sweep);
         * any younger orphan is removed by that vault sweep later.
         * Residual a migration cannot reach:
         * per-envelope SharedPreferences entries for a practice
         * plan (chain-head anchor, sharing switch, proposal ids)
         * stay until the account wipe clears them — they name an
         * envelope that no longer exists and read as absent.
         * The builder must register this migration
         * (AppContainer.addMigrations) or Room will refuse the
         * upgrade.
         */
        val MIGRATION_7_8: Migration = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val practiceIds =
                    "(SELECT id FROM envelopes WHERE isPractice = 1)"
                // Venue notes pointing at a practice plan (or at an
                // incident on one) are unlinked, never deleted.
                db.execSQL(
                    "UPDATE venue_notes SET linkKind = '', linkedId = NULL " +
                        "WHERE linkedId IN " + practiceIds
                )
                // Dependent rows first, children before envelopes.
                listOf(
                    "timeline_events", "compiler_inputs", "precautions",
                    "acceptances", "check_ins", "outbox_messages",
                    "evidence_items", "incident_records"
                ).forEach { table ->
                    db.execSQL(
                        "DELETE FROM " + table +
                            " WHERE envelopeId IN " + practiceIds
                    )
                }
                // Recreate envelopes without isPractice. Column
                // order, types, nullability, primary key and index
                // names match EnvelopeEntity exactly, so a migrated
                // database and a fresh v8 install describe the same
                // schema to Room.
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `envelopes_new` (" +
                        "`id` TEXT NOT NULL, " +
                        "`ownerId` TEXT NOT NULL, " +
                        "`version` INTEGER NOT NULL, " +
                        "`status` TEXT NOT NULL, " +
                        "`type` TEXT NOT NULL, " +
                        "`venueCategory` TEXT NOT NULL, " +
                        "`areaLabel` TEXT NOT NULL, " +
                        "`startEpochMillis` INTEGER NOT NULL, " +
                        "`expectedEndEpochMillis` INTEGER NOT NULL, " +
                        "`intervalMinutes` INTEGER NOT NULL, " +
                        "`graceMinutes` INTEGER NOT NULL, " +
                        "`tier` TEXT NOT NULL, " +
                        "`rulesetVersion` TEXT NOT NULL, " +
                        "`buddyId` TEXT, " +
                        "`secondContactId` TEXT, " +
                        "`createdAtEpochMillis` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`, `version`))"
                )
                db.execSQL(
                    "INSERT INTO envelopes_new (" +
                        "id, ownerId, version, status, type, venueCategory, " +
                        "areaLabel, startEpochMillis, expectedEndEpochMillis, " +
                        "intervalMinutes, graceMinutes, tier, rulesetVersion, " +
                        "buddyId, secondContactId, createdAtEpochMillis) " +
                        "SELECT id, ownerId, version, status, type, " +
                        "venueCategory, areaLabel, startEpochMillis, " +
                        "expectedEndEpochMillis, intervalMinutes, " +
                        "graceMinutes, tier, rulesetVersion, buddyId, " +
                        "secondContactId, createdAtEpochMillis " +
                        // Zombie edge: an id that ever held a practice
                        // row is excluded ENTIRELY, even if a real row
                        // shares the id — its dependent rows were
                        // already deleted above by id, so copying the
                        // real row back would resurrect a plan whose
                        // timeline/vault links are gone.
                        "FROM envelopes WHERE isPractice = 0 " +
                        "AND id NOT IN " + practiceIds
                )
                db.execSQL("DROP TABLE envelopes")
                db.execSQL("ALTER TABLE envelopes_new RENAME TO envelopes")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_envelopes_ownerId` " +
                        "ON `envelopes` (`ownerId`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_envelopes_buddyId` " +
                        "ON `envelopes` (`buddyId`)"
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
