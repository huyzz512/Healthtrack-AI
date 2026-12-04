package com.healthtrackai.app.feature.reminders

import android.database.sqlite.SQLiteException
import com.healthtrackai.app.core.database.ReminderCacheEntity
import com.healthtrackai.app.core.database.ReminderLocalDataDao
import com.healthtrackai.app.core.database.ReminderPendingOperationEntity
import com.healthtrackai.app.core.security.EncryptedHealthPayloadCodec
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

interface ReminderLocalStore {
    suspend fun cacheReminder(accountId: String, reminder: ReminderDto)
    suspend fun cachedReminders(accountId: String): List<ReminderDto>
    suspend fun cachedAccountIds(): List<String>
    suspend fun cachedReminder(accountId: String, reminderId: String): ReminderDto?
    suspend fun replaceCachedReminders(accountId: String, reminders: List<ReminderDto>)
    suspend fun removeReminder(accountId: String, reminderId: String)
    suspend fun enqueue(accountId: String, call: PendingReminderCall)
    suspend fun pending(accountId: String): List<PendingReminderCall>
    suspend fun pendingOperationCount(accountId: String): Int
    suspend fun removePending(accountId: String, operationId: String)
}

@Singleton
class EncryptedReminderLocalStore @Inject constructor(
    private val dao: ReminderLocalDataDao,
    private val codec: EncryptedHealthPayloadCodec,
    private val json: Json,
) : ReminderLocalStore {
    override suspend fun cacheReminder(accountId: String, reminder: ReminderDto) {
        val payload = encodeReminder(reminder)
        database {
            dao.upsertReminder(
                ReminderCacheEntity(
                    accountId = accountId,
                    reminderId = reminder.id,
                    encryptedPayload = encrypt(payload),
                    updatedAtEpochMillis = System.currentTimeMillis(),
                ),
            )
        }
    }

    override suspend fun cachedReminders(accountId: String): List<ReminderDto> =
        database { dao.reminders(accountId) }.map { entity ->
            decode { json.decodeFromString<ReminderDto>(codec.decrypt(entity.encryptedPayload)) }
        }

    override suspend fun cachedAccountIds(): List<String> = database { dao.cachedAccountIds() }

    override suspend fun cachedReminder(accountId: String, reminderId: String): ReminderDto? =
        database { dao.reminder(accountId, reminderId) }?.let { entity ->
            decode { json.decodeFromString<ReminderDto>(codec.decrypt(entity.encryptedPayload)) }
        }

    override suspend fun replaceCachedReminders(accountId: String, reminders: List<ReminderDto>) {
        val now = System.currentTimeMillis()
        val entities = reminders.map { reminder ->
            ReminderCacheEntity(
                accountId = accountId,
                reminderId = reminder.id,
                encryptedPayload = encrypt(encodeReminder(reminder)),
                updatedAtEpochMillis = now,
            )
        }
        database { dao.replaceReminderCache(accountId, entities) }
    }

    override suspend fun removeReminder(accountId: String, reminderId: String) {
        database { dao.deleteReminder(accountId, reminderId) }
    }

    override suspend fun enqueue(accountId: String, call: PendingReminderCall) {
        val encryptedPayload = encrypt(encodeCall(call))
        database {
            dao.upsertPendingOperation(
                ReminderPendingOperationEntity(
                    accountId = accountId,
                    operationId = call.operationId,
                    kind = call.kind,
                    idempotencyKey = call.idempotencyKey,
                    encryptedPayload = encryptedPayload,
                    createdAtEpochMillis = System.currentTimeMillis(),
                ),
            )
        }
    }

    override suspend fun pending(accountId: String): List<PendingReminderCall> =
        database { dao.pendingOperations(accountId) }.map { entity ->
            decode { json.decodeFromString<PendingReminderCall>(codec.decrypt(entity.encryptedPayload)) }
        }

    override suspend fun pendingOperationCount(accountId: String): Int =
        database { dao.pendingOperationCount(accountId) }

    override suspend fun removePending(accountId: String, operationId: String) {
        database { dao.deletePendingOperation(accountId, operationId) }
    }

    private fun encodeReminder(reminder: ReminderDto): String = try {
        json.encodeToString(ReminderDto.serializer(), reminder)
    } catch (failure: SerializationException) {
        throw RemindersFailure("LOCAL_DATA_UNAVAILABLE", cause = failure)
    }

    private fun encodeCall(call: PendingReminderCall): String = try {
        json.encodeToString(PendingReminderCall.serializer(), call)
    } catch (failure: SerializationException) {
        throw RemindersFailure("LOCAL_DATA_UNAVAILABLE", cause = failure)
    }

    private fun encrypt(payload: String): String = try {
        codec.encrypt(payload)
    } catch (failure: com.healthtrackai.app.core.security.HealthPayloadEncryptionException) {
        throw RemindersFailure("LOCAL_DATA_UNAVAILABLE", cause = failure)
    }

    private suspend fun <T> database(action: suspend () -> T): T = try {
        action()
    } catch (failure: RemindersFailure) {
        throw failure
    } catch (failure: SQLiteException) {
        throw RemindersFailure("LOCAL_DATA_UNAVAILABLE", cause = failure)
    }

    private inline fun <T> decode(action: () -> T): T = try {
        action()
    } catch (failure: RemindersFailure) {
        throw failure
    } catch (failure: Exception) {
        when (failure) {
            is SerializationException,
            is com.healthtrackai.app.core.security.HealthPayloadEncryptionException ->
                throw RemindersFailure("LOCAL_DATA_UNAVAILABLE", cause = failure)
            else -> throw failure
        }
    }
}
