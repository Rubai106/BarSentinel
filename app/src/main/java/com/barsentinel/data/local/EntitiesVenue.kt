package com.barsentinel.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * The advocate's own note about a place they visit — where to wait,
 * who to ask for, what to watch for. Written by the advocate, kept on
 * this phone, and never checked against any register.
 *
 * [lastVisitedEpochMillis] is a calendar date at UTC midnight (what
 * the Material3 date picker returns), or null when not set. Display
 * it in UTC so the date shown is the date picked, in any timezone.
 *
 * [linkKind] is "", "ENVELOPE" or "INCIDENT". When it names a kind,
 * [linkedId] is that record's id — an envelope id, or an incident's
 * envelope id (the incident record's primary key). The linked record
 * may later be gone; readers must say so plainly, never crash.
 */
@Entity(tableName = "venue_notes")
data class VenueNoteEntity(
    @PrimaryKey val id: String,
    val name: String,
    val area: String,
    val notes: String,
    val lastVisitedEpochMillis: Long?,
    val linkKind: String,
    val linkedId: String?,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
    /** Owning account uid (v5). "" only on unattributable legacy rows. */
    @ColumnInfo(defaultValue = "''")
    val ownerId: String = "",
    /**
     * Optional map pin (v6), picked by the advocate on the venue map.
     * Both null = no pin; readers must treat a half-set or
     * out-of-range pair as no pin, never guess the missing half.
     * Appended after ownerId so MIGRATION_5_6's columns land in the
     * same position as the entity.
     */
    val latitude: Double? = null,
    val longitude: Double? = null
)
