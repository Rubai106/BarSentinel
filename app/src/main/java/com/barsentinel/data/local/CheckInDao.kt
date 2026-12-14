package com.barsentinel.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** Check-ins recorded for an envelope, oldest first. Append-only: no update or delete. */
@Dao
interface CheckInDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(checkIn: CheckInEntity)

    @Query("SELECT * FROM check_ins WHERE envelopeId = :envelopeId ORDER BY timestampEpochMillis ASC")
    fun getByEnvelope(envelopeId: String): Flow<List<CheckInEntity>>

    @Query("SELECT COUNT(*) FROM check_ins WHERE envelopeId = :envelopeId")
    suspend fun countByEnvelope(envelopeId: String): Int

    @Query("SELECT * FROM check_ins WHERE envelopeId IN (:envelopeIds) ORDER BY timestampEpochMillis ASC")
    suspend fun getForEnvelopes(envelopeIds: List<String>): List<CheckInEntity>

    /** Practice-plan delete only (real check-ins are append-only). */
    @Query("DELETE FROM check_ins WHERE envelopeId = :envelopeId")
    suspend fun deleteByEnvelope(envelopeId: String): Int
}
