package com.barsentinel.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** A buddy's decision on an exact envelope version. Append-only: no update or delete. */
@Dao
interface AcceptanceDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(acceptance: AcceptanceEntity)

    @Query(
        "SELECT * FROM acceptances WHERE envelopeId = :envelopeId " +
            "AND envelopeVersion = :version ORDER BY timestampEpochMillis ASC"
    )
    suspend fun getByEnvelopeVersion(envelopeId: String, version: Int): List<AcceptanceEntity>

    @Query("SELECT * FROM acceptances WHERE envelopeId = :envelopeId ORDER BY timestampEpochMillis ASC")
    fun getByEnvelope(envelopeId: String): Flow<List<AcceptanceEntity>>
}
