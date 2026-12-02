package com.healthtrackai.app.core.database

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "reminder_cache",
    primaryKeys = ["accountId", "reminderId"],
)
data class ReminderCacheEntity(
    val accountId: String,
    val reminderId: String,
    val encryptedPayload: String,
    val updatedAtEpochMillis: Long,
)

@Entity(
    tableName = "reminder_pending_operations",
    primaryKeys = ["accountId", "operationId"],
    indices = [Index(value = ["accountId", "createdAtEpochMillis"])],
)
data class ReminderPendingOperationEntity(
    val accountId: String,
    val operationId: String,
    val kind: String,
    val idempotencyKey: String?,
    val encryptedPayload: String,
    val createdAtEpochMillis: Long,
)
