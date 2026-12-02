package com.healthtrackai.app.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

@Dao
interface ReminderLocalDataDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReminder(reminder: ReminderCacheEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReminders(reminders: List<ReminderCacheEntity>)

    @Transaction
    suspend fun replaceReminderCache(accountId: String, reminders: List<ReminderCacheEntity>) {
        clearReminderCache(accountId)
        if (reminders.isNotEmpty()) upsertReminders(reminders)
    }

    @Query("SELECT * FROM reminder_cache WHERE accountId = :accountId")
    suspend fun reminders(accountId: String): List<ReminderCacheEntity>

    @Query("SELECT DISTINCT accountId FROM reminder_cache")
    suspend fun cachedAccountIds(): List<String>

    @Query("SELECT * FROM reminder_cache WHERE accountId = :accountId AND reminderId = :reminderId LIMIT 1")
    suspend fun reminder(accountId: String, reminderId: String): ReminderCacheEntity?

    @Query("DELETE FROM reminder_cache WHERE accountId = :accountId")
    suspend fun clearReminderCache(accountId: String)

    @Query("DELETE FROM reminder_cache WHERE accountId = :accountId AND reminderId = :reminderId")
    suspend fun deleteReminder(accountId: String, reminderId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPendingOperation(operation: ReminderPendingOperationEntity)

    @Query("SELECT * FROM reminder_pending_operations WHERE accountId = :accountId ORDER BY createdAtEpochMillis")
    suspend fun pendingOperations(accountId: String): List<ReminderPendingOperationEntity>

    @Query("SELECT COUNT(*) FROM reminder_pending_operations WHERE accountId = :accountId")
    suspend fun pendingOperationCount(accountId: String): Int

    @Query("DELETE FROM reminder_pending_operations WHERE accountId = :accountId AND operationId = :operationId")
    suspend fun deletePendingOperation(accountId: String, operationId: String)

    @Query("DELETE FROM reminder_pending_operations WHERE accountId = :accountId")
    suspend fun clearPendingOperations(accountId: String)
}
