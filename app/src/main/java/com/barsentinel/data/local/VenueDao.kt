package com.barsentinel.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Venue notes, local-only. Saving an edited note replaces its row
 * (REPLACE on the id); the form preserves createdAt itself. Display
 * order is the domain sort (last visited, then updated), applied by
 * the ViewModel, so this query stays a plain read.
 */
@Dao
interface VenueDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(note: VenueNoteEntity)

    @Query("SELECT * FROM venue_notes")
    fun getAll(): Flow<List<VenueNoteEntity>>

    @Query("SELECT * FROM venue_notes WHERE id = :id")
    suspend fun getById(id: String): VenueNoteEntity?

    @Query("DELETE FROM venue_notes WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT * FROM venue_notes WHERE ownerId = :ownerId")
    fun getAllForOwner(ownerId: String): Flow<List<VenueNoteEntity>>

    @Query("SELECT * FROM venue_notes WHERE ownerId = :ownerId")
    suspend fun getAllForOwnerList(ownerId: String): List<VenueNoteEntity>

    @Query("DELETE FROM venue_notes WHERE id = :id AND ownerId = :ownerId")
    suspend fun deleteOwned(id: String, ownerId: String): Int
}
