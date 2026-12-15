package com.barsentinel.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Stored protocol rows per envelope version: the answers and the
 * precautions compiled from them. The detail screen reads them as
 * the plan's protocol, the extend guard reads the answers, and
 * export carries both.
 */
@Dao
interface CompilerDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertInput(input: CompilerInputEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPrecautions(precautions: List<PrecautionEntity>)

    @Query("SELECT * FROM compiler_inputs WHERE envelopeId = :envelopeId AND envelopeVersion = :version")
    suspend fun getInput(envelopeId: String, version: Int): CompilerInputEntity?

    @Query("SELECT * FROM precautions WHERE envelopeId = :envelopeId AND envelopeVersion = :version")
    fun getPrecautions(envelopeId: String, version: Int): Flow<List<PrecautionEntity>>

    @Query("SELECT * FROM precautions WHERE envelopeId = :envelopeId AND envelopeVersion = :version")
    suspend fun getPrecautionsList(envelopeId: String, version: Int): List<PrecautionEntity>

    @Query("SELECT * FROM compiler_inputs WHERE envelopeId IN (:envelopeIds) ORDER BY envelopeId, envelopeVersion")
    suspend fun getInputsForEnvelopes(envelopeIds: List<String>): List<CompilerInputEntity>

    @Query("SELECT * FROM precautions WHERE envelopeId IN (:envelopeIds) ORDER BY envelopeId, envelopeVersion, ruleId")
    suspend fun getPrecautionsForEnvelopes(envelopeIds: List<String>): List<PrecautionEntity>
}
