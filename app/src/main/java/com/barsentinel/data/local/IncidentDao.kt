package com.barsentinel.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Guided incident records (spec §13). One record per envelope:
 * [IncidentRecordEntity.envelopeId] is the primary key, so saving a
 * second report for the same envelope replaces the earlier one
 * (REPLACE) instead of adding a second row. Records are local-only —
 * nothing here submits a report anywhere.
 */
@Dao
interface IncidentDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(record: IncidentRecordEntity)

    @Query("SELECT * FROM incident_records ORDER BY envelopeId ASC")
    fun getAll(): Flow<List<IncidentRecordEntity>>

    @Query("SELECT * FROM incident_records WHERE envelopeId = :envelopeId")
    suspend fun getByEnvelope(envelopeId: String): IncidentRecordEntity?

    @Query("SELECT * FROM incident_records WHERE ownerId = :ownerId ORDER BY envelopeId ASC")
    fun getAllForOwner(ownerId: String): Flow<List<IncidentRecordEntity>>

    @Query("SELECT * FROM incident_records WHERE ownerId = :ownerId ORDER BY envelopeId ASC")
    suspend fun getAllForOwnerList(ownerId: String): List<IncidentRecordEntity>
}
