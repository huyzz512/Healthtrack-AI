package com.healthtrackai.app.core.database

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "journal_pending_operations",
    primaryKeys = ["accountId", "operationId"],
    indices = [Index(value = ["accountId", "kind", "createdAtEpochMillis"])],
)
data class JournalPendingOperationEntity(
    val accountId: String,
    val operationId: String,
    val kind: String,
    val idempotencyKey: String,
    val encryptedPayload: String,
    val createdAtEpochMillis: Long,
)
