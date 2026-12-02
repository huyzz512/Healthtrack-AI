package com.healthtrackai.app.feature.journals

import android.database.sqlite.SQLiteException
import com.healthtrackai.app.core.database.JournalPendingOperationDao
import com.healthtrackai.app.core.database.JournalPendingOperationEntity
import com.healthtrackai.app.core.network.contract.ApiFailure
import com.healthtrackai.app.core.security.EncryptedHealthPayloadCodec
import com.healthtrackai.app.core.security.HealthPayloadEncryptionException
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

@Serializable
data class PendingJournalOperation(
    val operationId: String,
    val kind: String,
    val idempotencyKey: String,
    val payload: JsonObject,
)

interface JournalPendingStore {
    suspend fun enqueue(accountId: String, operation: PendingJournalOperation)
    suspend fun pending(accountId: String, kind: String): List<PendingJournalOperation>
    suspend fun pendingCount(accountId: String, kind: String): Int
    suspend fun remove(accountId: String, operationId: String)
}

class JournalFailure(
    code: String,
    httpStatus: Int? = null,
    cause: Throwable? = null,
    traceId: String? = null,
    details: kotlinx.serialization.json.JsonElement? = null,
    retryAfterSeconds: Long? = null,
) : ApiFailure(code, httpStatus, traceId, details, retryAfterSeconds, cause)

@Singleton
class RoomJournalPendingStore @Inject constructor(
    private val dao: JournalPendingOperationDao,
    private val codec: EncryptedHealthPayloadCodec,
    private val json: Json,
) : JournalPendingStore {
    override suspend fun enqueue(accountId: String, operation: PendingJournalOperation) {
        val payload = encode(operation)
        database {
            dao.upsert(
                JournalPendingOperationEntity(
                    accountId = accountId,
                    operationId = operation.operationId,
                    kind = operation.kind,
                    idempotencyKey = operation.idempotencyKey,
                    encryptedPayload = encrypt(payload),
                    createdAtEpochMillis = System.currentTimeMillis(),
                ),
            )
        }
    }

    override suspend fun pending(accountId: String, kind: String): List<PendingJournalOperation> =
        database { dao.pending(accountId, kind) }.map { entity ->
            decode {
                json.decodeFromString<PendingJournalOperation>(
                    codec.decrypt(entity.encryptedPayload),
                )
            }
        }

    override suspend fun pendingCount(accountId: String, kind: String): Int =
        database { dao.pendingCount(accountId, kind) }

    override suspend fun remove(accountId: String, operationId: String) {
        database { dao.delete(accountId, operationId) }
    }

    private fun encode(operation: PendingJournalOperation): String = try {
        json.encodeToString(operation)
    } catch (failure: SerializationException) {
        throw JournalFailure("LOCAL_DATA_UNAVAILABLE", cause = failure)
    }

    private fun encrypt(payload: String): String = try {
        codec.encrypt(payload)
    } catch (failure: HealthPayloadEncryptionException) {
        throw JournalFailure("LOCAL_DATA_UNAVAILABLE", cause = failure)
    }

    private suspend fun <T> database(action: suspend () -> T): T = try {
        action()
    } catch (failure: JournalFailure) {
        throw failure
    } catch (failure: SQLiteException) {
        throw JournalFailure("LOCAL_DATA_UNAVAILABLE", cause = failure)
    }

    private inline fun <T> decode(action: () -> T): T = try {
        action()
    } catch (failure: JournalFailure) {
        throw failure
    } catch (failure: SerializationException) {
        throw JournalFailure("LOCAL_DATA_UNAVAILABLE", cause = failure)
    } catch (failure: HealthPayloadEncryptionException) {
        throw JournalFailure("LOCAL_DATA_UNAVAILABLE", cause = failure)
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class JournalPendingStoreModule {
    @Binds
    abstract fun bindJournalPendingStore(implementation: RoomJournalPendingStore): JournalPendingStore
}
