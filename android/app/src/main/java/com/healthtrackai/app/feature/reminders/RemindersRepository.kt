package com.healthtrackai.app.feature.reminders

import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiFailure
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import com.healthtrackai.app.core.network.contract.parseApiFailure
import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.feature.auth.AuthFailure
import com.healthtrackai.app.feature.auth.AuthRepository
import java.io.IOException
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import retrofit2.Response

class RemindersFailure(
    code: String,
    httpStatus: Int? = null,
    cause: Throwable? = null,
    traceId: String? = null,
    details: kotlinx.serialization.json.JsonElement? = null,
    retryAfterSeconds: Long? = null,
) : ApiFailure(code, httpStatus, traceId, details, retryAfterSeconds, cause)

private sealed interface PendingResult {
    data class Reminder(val value: ReminderDto) : PendingResult
    data class WaterIntake(val value: WaterIntakeDto) : PendingResult
    data class Occurrence(val value: ReminderOccurrenceDto) : PendingResult
    data object Completed : PendingResult
}

interface RemindersRepository {
    suspend fun serverNow(): Instant
    suspend fun currentAccountId(): String?
    suspend fun listReminders(type: String? = null, status: String? = null, page: Int = 1): ApiPageEnvelope<ReminderDto>
    suspend fun listAllReminders(): List<ReminderDto>
    suspend fun createReminder(key: String, request: ReminderCreateRequest): ReminderDto
    suspend fun getReminder(id: String): ReminderDto
    suspend fun updateReminder(id: String, request: JsonObject): ReminderDto
    suspend fun deleteReminder(id: String, expectedVersion: Int)
    suspend fun reportOccurrence(id: String, request: OccurrenceReportRequest): ReminderOccurrenceDto
    suspend fun listOccurrences(reminderId: String? = null, page: Int = 1): ApiPageEnvelope<ReminderOccurrenceDto>
    suspend fun listWaterIntakes(from: String? = null, to: String? = null, page: Int = 1): ApiPageEnvelope<WaterIntakeDto>
    suspend fun createWaterIntake(key: String, request: WaterIntakeCreateRequest): WaterIntakeDto
    suspend fun getWaterIntake(id: String): WaterIntakeDto
    suspend fun updateWaterIntake(id: String, request: WaterIntakePatchRequest): WaterIntakeDto
    suspend fun deleteWaterIntake(id: String, expectedVersion: Int)
    suspend fun waterSummary(date: String, timezone: String, reminderId: String? = null): WaterSummaryDto
    suspend fun cachedReminders(): List<ReminderDto>
    suspend fun retryPendingOperations()
    suspend fun pendingOperationCount(): Int
}

@Singleton
class DefaultRemindersRepository @Inject constructor(
    private val api: RemindersApi,
    private val authRepository: AuthRepository,
    private val localStore: ReminderLocalStore,
    private val json: Json,
    private val serverTimeProvider: ServerTimeProvider,
) : RemindersRepository {
    override suspend fun serverNow(): Instant = serverTimeProvider.now()

    override suspend fun currentAccountId() = execute { authRepository.currentAccountId() }

    override suspend fun listReminders(type: String?, status: String?, page: Int) =
        page { api.listReminders(type, status, page) }.also { result ->
            val accountId = accountId()
            result.data.forEach { localStore.cacheReminder(accountId, it) }
        }

    override suspend fun listAllReminders(): List<ReminderDto> {
        val reminders = execute {
            val result = linkedMapOf<String, ReminderDto>()
            var currentPage = 1
            var total = Int.MAX_VALUE
            while (result.size < total) {
                val response = page {
                    api.listReminders(page = currentPage, pageSize = REMINDER_PAGE_SIZE)
                }
                if (response.data.isEmpty() && result.size < response.meta.total) {
                    throw RemindersFailure("SERVER_RESPONSE_INVALID")
                }
                response.data.forEach { result[it.id] = it }
                total = response.meta.total
                currentPage++
            }
            result.values.toList()
        }
        localStore.replaceCachedReminders(accountId(), reminders)
        return reminders
    }

    override suspend fun createReminder(key: String, request: ReminderCreateRequest): ReminderDto {
        val accountId = accountId()
        val call = PendingReminderCall(
            operationId = key,
            kind = CREATE_REMINDER,
            idempotencyKey = key,
            request = json.parseToJsonElement(json.encodeToString(request)),
        )
        localStore.enqueue(accountId, call)
        return runPending(accountId, call).requireReminder()
    }

    override suspend fun getReminder(id: String): ReminderDto =
        data { api.getReminder(id) }.also { localStore.cacheReminder(accountId(), it) }

    override suspend fun updateReminder(id: String, request: JsonObject): ReminderDto {
        val accountId = accountId()
        val call = PendingReminderCall(
            operationId = java.util.UUID.randomUUID().toString(),
            kind = UPDATE_REMINDER,
            reminderId = id,
            request = request,
        )
        localStore.enqueue(accountId, call)
        return runPending(accountId, call).requireReminder()
    }

    override suspend fun deleteReminder(id: String, expectedVersion: Int) {
        val accountId = accountId()
        val call = PendingReminderCall(
            operationId = java.util.UUID.randomUUID().toString(),
            kind = DELETE_REMINDER,
            reminderId = id,
            request = json.encodeToJsonElement(
                ExpectedVersionRequest.serializer(),
                ExpectedVersionRequest(expectedVersion),
            ),
        )
        localStore.enqueue(accountId, call)
        runPending(accountId, call)
    }

    override suspend fun reportOccurrence(id: String, request: OccurrenceReportRequest): ReminderOccurrenceDto {
        val accountId = accountId()
        val call = PendingReminderCall(
            operationId = java.util.UUID.randomUUID().toString(),
            kind = REPORT_OCCURRENCE,
            reminderId = id,
            request = json.parseToJsonElement(json.encodeToString(request)),
        )
        localStore.enqueue(accountId, call)
        return runPending(accountId, call).requireOccurrence()
    }

    override suspend fun listOccurrences(reminderId: String?, page: Int) =
        page { api.listOccurrences(reminderId = reminderId, page = page) }

    override suspend fun listWaterIntakes(from: String?, to: String?, page: Int) =
        page { api.listWaterIntakes(from, to, page) }

    override suspend fun createWaterIntake(key: String, request: WaterIntakeCreateRequest): WaterIntakeDto {
        val accountId = accountId()
        val call = PendingReminderCall(
            operationId = key,
            kind = CREATE_WATER_INTAKE,
            idempotencyKey = key,
            request = json.parseToJsonElement(json.encodeToString(request)),
        )
        localStore.enqueue(accountId, call)
        return runPending(accountId, call).requireWaterIntake()
    }

    override suspend fun getWaterIntake(id: String) =
        data { api.getWaterIntake(id) }

    override suspend fun updateWaterIntake(id: String, request: WaterIntakePatchRequest): WaterIntakeDto {
        val accountId = accountId()
        val call = PendingReminderCall(
            operationId = java.util.UUID.randomUUID().toString(),
            kind = UPDATE_WATER_INTAKE,
            reminderId = id,
            request = json.encodeToJsonElement(WaterIntakePatchRequest.serializer(), request),
        )
        localStore.enqueue(accountId, call)
        return runPending(accountId, call).requireWaterIntake()
    }

    override suspend fun deleteWaterIntake(id: String, expectedVersion: Int) {
        val accountId = accountId()
        val call = PendingReminderCall(
            operationId = java.util.UUID.randomUUID().toString(),
            kind = DELETE_WATER_INTAKE,
            reminderId = id,
            request = json.encodeToJsonElement(
                ExpectedVersionRequest.serializer(),
                ExpectedVersionRequest(expectedVersion),
            ),
        )
        localStore.enqueue(accountId, call)
        runPending(accountId, call)
    }

    override suspend fun waterSummary(date: String, timezone: String, reminderId: String?) =
        data { api.waterSummary(date, timezone, reminderId) }

    override suspend fun cachedReminders(): List<ReminderDto> =
        localStore.cachedReminders(accountId())

    override suspend fun retryPendingOperations() {
        val accountId = accountId()
        var terminalFailure: RemindersFailure? = null
        localStore.pending(accountId).forEach { call ->
            try {
                runPending(accountId, call)
            } catch (failure: RemindersFailure) {
                if (failure.code == "OPERATION_PENDING") throw failure
                if (terminalFailure == null) terminalFailure = failure
            }
        }
        terminalFailure?.let { throw it }
    }

    override suspend fun pendingOperationCount(): Int =
        localStore.pendingOperationCount(accountId())

    private suspend fun accountId(): String =
        authRepository.currentAccountId() ?: throw RemindersFailure("AUTH_REQUIRED")

    private suspend fun runPending(accountId: String, call: PendingReminderCall): PendingResult = try {
        val result = when (call.kind) {
            CREATE_REMINDER -> PendingResult.Reminder(data {
                api.createReminder(
                    call.idempotencyKey ?: throw RemindersFailure("LOCAL_DATA_UNAVAILABLE"),
                    json.decodeFromString<ReminderCreateRequest>(call.request.toString()),
                )
            })
            CREATE_WATER_INTAKE -> PendingResult.WaterIntake(data {
                api.createWaterIntake(
                    call.idempotencyKey ?: throw RemindersFailure("LOCAL_DATA_UNAVAILABLE"),
                    json.decodeFromString<WaterIntakeCreateRequest>(call.request.toString()),
                )
            })
            UPDATE_REMINDER -> PendingResult.Reminder(data {
                api.updateReminder(
                    call.reminderId ?: throw RemindersFailure("LOCAL_DATA_UNAVAILABLE"),
                    json.decodeFromString<JsonObject>(call.request.toString()),
                )
            })
            DELETE_REMINDER -> {
                unit {
                    api.deleteReminder(
                        call.reminderId ?: throw RemindersFailure("LOCAL_DATA_UNAVAILABLE"),
                        json.decodeFromString<ExpectedVersionRequest>(call.request.toString()),
                    )
                }
                PendingResult.Completed
            }
            UPDATE_WATER_INTAKE -> PendingResult.WaterIntake(data {
                api.updateWaterIntake(
                    call.reminderId ?: throw RemindersFailure("LOCAL_DATA_UNAVAILABLE"),
                    json.decodeFromString<WaterIntakePatchRequest>(call.request.toString()),
                )
            })
            DELETE_WATER_INTAKE -> {
                unit {
                    api.deleteWaterIntake(
                        call.reminderId ?: throw RemindersFailure("LOCAL_DATA_UNAVAILABLE"),
                        json.decodeFromString<ExpectedVersionRequest>(call.request.toString()),
                    )
                }
                PendingResult.Completed
            }
            REPORT_OCCURRENCE -> PendingResult.Occurrence(data {
                api.reportOccurrence(
                    call.reminderId ?: throw RemindersFailure("LOCAL_DATA_UNAVAILABLE"),
                    json.decodeFromString<OccurrenceReportRequest>(call.request.toString()),
                )
            })
            else -> throw RemindersFailure("LOCAL_DATA_UNAVAILABLE")
        }
        when (result) {
            is PendingResult.Reminder -> localStore.cacheReminder(accountId, result.value)
            PendingResult.Completed -> if (call.kind == DELETE_REMINDER) {
                call.reminderId?.let { localStore.removeReminder(accountId, it) }
            }
            is PendingResult.Occurrence,
            is PendingResult.WaterIntake -> Unit
        }
        localStore.removePending(accountId, call.operationId)
        result
    } catch (failure: RemindersFailure) {
        if (failure.code in PERSISTABLE_FAILURES) {
            throw RemindersFailure("OPERATION_PENDING", failure.httpStatus, failure)
        }
        localStore.removePending(accountId, call.operationId)
        throw failure
    }

    private suspend fun <T> data(
        request: suspend () -> Response<ApiDataEnvelope<T>>,
    ): T = execute {
        val response = authRepository.authorizedRequest(request)
        if (!response.isSuccessful) {
            throw failure(response.code(), response.errorBody()?.string(), response.headers()["Retry-After"])
        }
        response.body()?.data ?: throw RemindersFailure("SERVER_RESPONSE_INVALID", response.code())
    }

    private suspend fun <T> page(
        request: suspend () -> Response<ApiPageEnvelope<T>>,
    ): ApiPageEnvelope<T> = execute {
        val response = authRepository.authorizedRequest(request)
        if (!response.isSuccessful) {
            throw failure(response.code(), response.errorBody()?.string(), response.headers()["Retry-After"])
        }
        response.body() ?: throw RemindersFailure("SERVER_RESPONSE_INVALID", response.code())
    }

    private suspend fun unit(request: suspend () -> Response<Unit>) = execute {
        val response = authRepository.authorizedRequest(request)
        if (!response.isSuccessful) {
            throw failure(response.code(), response.errorBody()?.string(), response.headers()["Retry-After"])
        }
    }

    private suspend fun <T> execute(action: suspend () -> T): T = try {
        action()
    } catch (failure: RemindersFailure) {
        throw failure
    } catch (failure: AuthFailure) {
        throw RemindersFailure(
            failure.code,
            failure.httpStatus,
            failure,
            failure.traceId,
            failure.details,
            failure.retryAfterSeconds,
        )
    } catch (failure: IOException) {
        throw RemindersFailure("NETWORK_UNAVAILABLE", cause = failure)
    } catch (failure: SerializationException) {
        throw RemindersFailure("SERVER_RESPONSE_INVALID", cause = failure)
    }

    private fun failure(status: Int, body: String?, retryAfterHeader: String?): RemindersFailure {
        val failure = parseApiFailure(status, body, json, retryAfterHeader)
        return RemindersFailure(
            code = failure.code,
            httpStatus = failure.httpStatus,
            cause = failure,
            traceId = failure.traceId,
            details = failure.details,
            retryAfterSeconds = failure.retryAfterSeconds,
        )
    }

    private companion object {
        const val REMINDER_PAGE_SIZE = 100
        const val CREATE_REMINDER = "CREATE_REMINDER"
        const val UPDATE_REMINDER = "UPDATE_REMINDER"
        const val DELETE_REMINDER = "DELETE_REMINDER"
        const val UPDATE_WATER_INTAKE = "UPDATE_WATER_INTAKE"
        const val DELETE_WATER_INTAKE = "DELETE_WATER_INTAKE"
        const val CREATE_WATER_INTAKE = "CREATE_WATER_INTAKE"
        const val REPORT_OCCURRENCE = "REPORT_OCCURRENCE"
        val PERSISTABLE_FAILURES = setOf(
            "NETWORK_UNAVAILABLE",
            "SERVER_UNAVAILABLE",
            "DATABASE_UNAVAILABLE",
            "AUTH_REQUIRED",
            "AUTH_TOKEN_INVALID",
            "AUTH_TOKEN_EXPIRED",
            "AUTH_REFRESH_INVALID",
        )
    }
}

private fun PendingResult.requireReminder(): ReminderDto =
    (this as? PendingResult.Reminder)?.value ?: throw RemindersFailure("SERVER_RESPONSE_INVALID")

private fun PendingResult.requireWaterIntake(): WaterIntakeDto =
    (this as? PendingResult.WaterIntake)?.value ?: throw RemindersFailure("SERVER_RESPONSE_INVALID")

private fun PendingResult.requireOccurrence(): ReminderOccurrenceDto =
    (this as? PendingResult.Occurrence)?.value ?: throw RemindersFailure("SERVER_RESPONSE_INVALID")
