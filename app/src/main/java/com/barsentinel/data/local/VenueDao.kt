package com.barsentinel.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Venue notes, local-only. A new note is inserted; an edited note is
 * saved with the atomic owner-checked [updateOwned], which never
 * touches createdAt and returns 0 when the row is gone or another
 * account's — no re-read-then-REPLACE race can resurrect a deleted
 * note or take over another account's. Display order is the domain
 * sort (last visited, then updated), applied by the ViewModel, so
 * these queries stay plain reads.
 */
@Dao
interface VenueDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(note: VenueNoteEntity)

    /**
     * Atomic owner-checked update of an existing note. Returns the
     * rows changed: 1 when saved, 0 when the note was deleted since
     * the form opened or belongs to another account.
     */
    @Query(
        "UPDATE venue_notes SET name = :name, area = :area, " +
            "notes = :notes, lastVisitedEpochMillis = :lastVisitedEpochMillis, " +
            "linkKind = :linkKind, linkedId = :linkedId, " +
            "latitude = :latitude, longitude = :longitude, " +
            "updatedAtEpochMillis = :updatedAtEpochMillis " +
            "WHERE id = :id AND ownerId = :ownerId"
    )
    suspend fun updateOwned(
        id: String,
        ownerId: String,
        name: String,
        area: String,
        notes: String,
        lastVisitedEpochMillis: Long?,
        linkKind: String,
        linkedId: String?,
        latitude: Double?,
        longitude: Double?,
        updatedAtEpochMillis: Long
    ): Int

    /** Owner-checked single read: another account's note reads as absent. */
    @Query("SELECT * FROM venue_notes WHERE id = :id AND ownerId = :ownerId")
    suspend fun getByIdOwned(id: String, ownerId: String): VenueNoteEntity?

    @Query("SELECT * FROM venue_notes WHERE ownerId = :ownerId")
    fun getAllForOwner(ownerId: String): Flow<List<VenueNoteEntity>>

    @Query("SELECT * FROM venue_notes WHERE ownerId = :ownerId")
    suspend fun getAllForOwnerList(ownerId: String): List<VenueNoteEntity>

    @Query("DELETE FROM venue_notes WHERE id = :id AND ownerId = :ownerId")
    suspend fun deleteOwned(id: String, ownerId: String): Int

    /** Unlinks notes pointing at a deleted practice plan; the notes stay. */
    @Query(
        "UPDATE venue_notes SET linkKind = '', linkedId = NULL " +
            "WHERE linkedId = :envelopeId AND ownerId = :ownerId"
    )
    suspend fun clearLinkToEnvelope(envelopeId: String, ownerId: String): Int
}
