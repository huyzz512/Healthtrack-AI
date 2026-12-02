package com.healthtrackai.app.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface JournalPendingOperationDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(operation: JournalPendingOperationEntity)

    @Query(
        "SELECT * FROM journal_pending_operations " +
            "WHERE accountId = :accountId AND kind = :kind ORDER BY createdAtEpochMillis",
    )
    suspend fun pending(accountId: String, kind: String): List<JournalPendingOperationEntity>

    @Query(
        "SELECT COUNT(*) FROM journal_pending_operations " +
            "WHERE accountId = :accountId AND kind = :kind",
    )
    suspend fun pendingCount(accountId: String, kind: String): Int

    @Query(
        "DELETE FROM journal_pending_operations " +
            "WHERE accountId = :accountId AND operationId = :operationId",
    )
    suspend fun delete(accountId: String, operationId: String)
}
