package com.barsentinel.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

/**
 * Runtime entities (spec §8, §9, §13). The old escalations and
 * location_fixes tables were dropped in v5: nothing read or wrote
 * them.
 */

@Entity(
    tableName = "check_ins",
    indices = [Index(value = ["envelopeId"])]
)
data class CheckInEntity(
    @androidx.room.PrimaryKey(autoGenerate = true) val id: Long = 0,
    val envelopeId: String,
    val timestampEpochMillis: Long,
    /** APP (the only source written today). */
    val source: String,
    /** RECORDED: a local record, not a sent message — nothing was delivered. */
    val deliveryState: String
)

/** Outbox drained by WorkManager (Phase 4). State is user-visible: queued is never shown as sent. */
@Entity(
    tableName = "outbox_messages",
    indices = [Index(value = ["envelopeId"])]
)
data class OutboxMessageEntity(
    @androidx.room.PrimaryKey val id: String,
    val envelopeId: String,
    val kind: String,
    /** E.164 phone number this message goes to (item 7: added for the offline SMS queue). */
    @ColumnInfo(defaultValue = "''")
    val recipientPhone: String,
    /** The exact text to send (item 7: added for the offline SMS queue). */
    @ColumnInfo(defaultValue = "''")
    val body: String,
    val channelAttempts: Int,
    /** QUEUED, SENDING (claimed, lease in nextRetryAt), SENT, DELIVERED, FAILED. */
    val state: String,
    val nextRetryAtEpochMillis: Long?
)
