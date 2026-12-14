package com.barsentinel.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** Envelope versions and lifecycle. Versions are never overwritten. */
@Dao
interface EnvelopeDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(envelope: EnvelopeEntity)

    @Update
    suspend fun update(envelope: EnvelopeEntity)

    @Query("SELECT * FROM envelopes WHERE id = :id AND version = :version")
    suspend fun getVersion(id: String, version: Int): EnvelopeEntity?

    @Query("SELECT * FROM envelopes WHERE id = :id ORDER BY version DESC")
    fun getAllVersions(id: String): Flow<List<EnvelopeEntity>>

    /** Latest versions owned by [ownerId] only — a second account sees none of the first's plans. */
    @Query(
        "SELECT * FROM envelopes e WHERE e.ownerId = :ownerId AND version = " +
            "(SELECT MAX(version) FROM envelopes WHERE id = e.id) ORDER BY createdAtEpochMillis DESC"
    )
    fun getLatestVersionsForOwner(ownerId: String): Flow<List<EnvelopeEntity>>

    /** Every version of every envelope the owner has (export). */
    @Query("SELECT * FROM envelopes WHERE ownerId = :ownerId ORDER BY id ASC, version ASC")
    suspend fun getAllVersionsForOwner(ownerId: String): List<EnvelopeEntity>

    @Query("SELECT * FROM envelopes WHERE id = :id ORDER BY version DESC LIMIT 1")
    suspend fun getLatestVersion(id: String): EnvelopeEntity?

    /**
     * Deletes every version of one PRACTICE plan (practice-plan
     * delete only; the caller re-checks isPractice on the fresh row
     * inside the same transaction). The isPractice condition is in
     * the query too, so this can never remove a real plan.
     */
    @Query(
        "DELETE FROM envelopes WHERE id = :id AND ownerId = :ownerId " +
            "AND isPractice = 1"
    )
    suspend fun deletePracticePlan(id: String, ownerId: String): Int
}

/** Append-only timeline access. No update; the one delete is practice-plan removal. */
@Dao
interface TimelineDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(event: TimelineEventEntity)

    @Query("SELECT * FROM timeline_events WHERE envelopeId = :envelopeId ORDER BY sequence ASC")
    fun getByEnvelope(envelopeId: String): Flow<List<TimelineEventEntity>>

    @Query("SELECT * FROM timeline_events WHERE envelopeId = :envelopeId ORDER BY sequence DESC LIMIT 1")
    suspend fun getLatest(envelopeId: String): TimelineEventEntity?

    /** All events for one envelope, in sequence order, as a one-shot list. */
    @Query("SELECT * FROM timeline_events WHERE envelopeId = :envelopeId ORDER BY sequence ASC")
    suspend fun getAllList(envelopeId: String): List<TimelineEventEntity>

    /**
     * Newest events across every envelope this account owns, for the Home
     * recent-activity preview. The join fans out over envelope versions,
     * so GROUP BY the event's own key collapses each event to one row.
     */
    @Query(
        "SELECT t.* FROM timeline_events t " +
            "INNER JOIN envelopes e ON t.envelopeId = e.id " +
            "WHERE e.ownerId = :ownerId " +
            "GROUP BY t.envelopeId, t.sequence " +
            "ORDER BY t.timestampEpochMillis DESC LIMIT :limit"
    )
    fun getRecentForOwner(ownerId: String, limit: Int): Flow<List<TimelineEventEntity>>

    /**
     * Practice-plan delete only: the whole practice chain goes with
     * its envelope (and its chain-head anchor is cleared by the
     * caller), rather than leaving orphaned events behind. Real
     * plans have no delete path — the caller guards on isPractice.
     */
    @Query("DELETE FROM timeline_events WHERE envelopeId = :envelopeId")
    suspend fun deleteByEnvelope(envelopeId: String): Int
}

@Dao
interface ContactDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(contact: ContactEntity)

    /** Owner-checked single read: another account's contact reads as absent. */
    @Query("SELECT * FROM contacts WHERE id = :id AND ownerId = :ownerId")
    suspend fun getByIdOwned(id: String, ownerId: String): ContactEntity?

    @Query("SELECT * FROM contacts WHERE ownerId = :ownerId ORDER BY name ASC")
    fun getAllForOwner(ownerId: String): Flow<List<ContactEntity>>

    @Query("SELECT * FROM contacts WHERE ownerId = :ownerId ORDER BY name ASC")
    suspend fun getAllForOwnerList(ownerId: String): List<ContactEntity>

    /** Atomic edit: one UPDATE, never delete+insert (a crash between them lost the contact). */
    @Query(
        "UPDATE contacts SET name = :name, phone = :phone, " +
            "relationshipLabel = :relationshipLabel WHERE id = :id AND ownerId = :ownerId"
    )
    suspend fun updateOwned(id: String, ownerId: String, name: String, phone: String, relationshipLabel: String): Int

    @Query("DELETE FROM contacts WHERE id = :id AND ownerId = :ownerId")
    suspend fun deleteOwned(id: String, ownerId: String): Int
}

@Dao
interface EvidenceDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(item: EvidenceItemEntity)

    @Query("SELECT * FROM evidence_items WHERE envelopeId = :envelopeId ORDER BY capturedAtEpochMillis ASC")
    fun getByEnvelope(envelopeId: String): Flow<List<EvidenceItemEntity>>

    /** Owner-checked single read: another account's item reads as absent. */
    @Query("SELECT * FROM evidence_items WHERE id = :id AND ownerId = :ownerId")
    suspend fun getByIdOwned(id: String, ownerId: String): EvidenceItemEntity?

    /** Owner-checked access-log append. Returns rows updated. */
    @Query(
        "UPDATE evidence_items SET accessLogReference = :accessLog " +
            "WHERE id = :id AND ownerId = :ownerId"
    )
    suspend fun updateAccessLogOwned(id: String, ownerId: String, accessLog: String): Int

    @Query("SELECT * FROM evidence_items WHERE id = :id")
    suspend fun getById(id: String): EvidenceItemEntity?

    /**
     * Every owner's file references, for the vault orphan sweep only:
     * it must know all rows' files so it never deletes another
     * account's evidence. References only — no item content.
     */
    @Query("SELECT fileReference FROM evidence_items")
    suspend fun getAllFileReferences(): List<String>

    /** Appends to the item's local access log (e.g. a "Viewed …" line). */
    @Query("UPDATE evidence_items SET accessLogReference = :accessLog WHERE id = :id")
    suspend fun updateAccessLog(id: String, accessLog: String)

    @Query("SELECT * FROM evidence_items WHERE ownerId = :ownerId ORDER BY capturedAtEpochMillis DESC")
    fun getAllForOwner(ownerId: String): Flow<List<EvidenceItemEntity>>

    @Query("SELECT * FROM evidence_items WHERE ownerId = :ownerId ORDER BY capturedAtEpochMillis DESC")
    suspend fun getAllForOwnerList(ownerId: String): List<EvidenceItemEntity>

    /** Practice-plan delete only; the caller deletes the named files too. */
    @Query("DELETE FROM evidence_items WHERE envelopeId = :envelopeId AND ownerId = :ownerId")
    suspend fun deleteByEnvelopeOwned(envelopeId: String, ownerId: String): Int

    /** File references bound to one envelope (practice-plan delete). */
    @Query("SELECT fileReference FROM evidence_items WHERE envelopeId = :envelopeId AND ownerId = :ownerId")
    suspend fun getFileReferencesByEnvelopeOwned(envelopeId: String, ownerId: String): List<String>

    /** Re-attach an item to another envelope (or "unfiled"), owner-checked. */
    @Query("UPDATE evidence_items SET envelopeId = :envelopeId WHERE id = :id AND ownerId = :ownerId")
    suspend fun reassignOwned(id: String, ownerId: String, envelopeId: String): Int
}

@Dao
interface OutboxDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(message: OutboxMessageEntity)

    /**
     * QUEUED plus SENDING rows whose claim lease expired (process
     * died mid-send). SOS texts only (kind = SmsOutbox.KIND_SOS_SMS):
     * the retry worker drains nothing else, so no other kind may
     * enter its pending set or its retry schedule.
     */
    @Query(
        "SELECT * FROM outbox_messages WHERE kind = 'SOS_SMS' " +
            "AND state IN ('QUEUED','SENDING') " +
            "ORDER BY nextRetryAtEpochMillis ASC"
    )
    suspend fun getPending(): List<OutboxMessageEntity>

    /** Atomic claim: only one drain wins a QUEUED/expired-SENDING row. Returns rows claimed. */
    @Query(
        "UPDATE outbox_messages SET state = 'SENDING', nextRetryAtEpochMillis = :leaseUntil " +
            "WHERE id = :id AND (state = 'QUEUED' OR " +
            "(state = 'SENDING' AND (nextRetryAtEpochMillis IS NULL OR nextRetryAtEpochMillis <= :now)))"
    )
    suspend fun claim(id: String, now: Long, leaseUntil: Long): Int

    /** Earliest SOS-text retry, same kind filter as [getPending]. */
    @Query(
        "SELECT MIN(nextRetryAtEpochMillis) FROM outbox_messages " +
            "WHERE kind = 'SOS_SMS' AND state IN ('QUEUED','SENDING')"
    )
    suspend fun earliestPendingRetryAt(): Long?

    /** Prune terminal rows from older SOS batches (latest batch kept for display). */
    @Query(
        "DELETE FROM outbox_messages WHERE envelopeId = :envelopeId " +
            "AND state IN ('SENT','DELIVERED','FAILED') AND id NOT LIKE :keepPrefix || '%'"
    )
    suspend fun pruneTerminalExceptBatch(envelopeId: String, keepPrefix: String): Int

    @Query("UPDATE outbox_messages SET state = :state, channelAttempts = :attempts WHERE id = :id")
    suspend fun updateState(id: String, state: String, attempts: Int)

    /**
     * One retry step: new state, attempt count, and when the next retry
     * is due (null once the row is SENT or FAILED). Used by SmsRetryWorker.
     */
    @Query(
        "UPDATE outbox_messages SET state = :state, channelAttempts = :attempts, " +
            "nextRetryAtEpochMillis = :nextRetryAtEpochMillis WHERE id = :id"
    )
    suspend fun updateRetry(
        id: String,
        state: String,
        attempts: Int,
        nextRetryAtEpochMillis: Long?
    )

    /** Every outbox row for one envelope, oldest retry-due first: the SOS screen's queue state. */
    @Query("SELECT * FROM outbox_messages WHERE envelopeId = :envelopeId ORDER BY nextRetryAtEpochMillis ASC")
    fun observeByEnvelope(envelopeId: String): Flow<List<OutboxMessageEntity>>

    /** One-shot list of the queued rows for one envelope, oldest first. */
    @Query(
        "SELECT * FROM outbox_messages WHERE envelopeId = :envelopeId AND state = 'QUEUED' " +
            "ORDER BY nextRetryAtEpochMillis ASC"
    )
    suspend fun getQueuedByEnvelope(envelopeId: String): List<OutboxMessageEntity>

    /** Practice-plan delete only: queued practice texts go with the plan. */
    @Query("DELETE FROM outbox_messages WHERE envelopeId = :envelopeId")
    suspend fun deleteByEnvelope(envelopeId: String): Int
}
