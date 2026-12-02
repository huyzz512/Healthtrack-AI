package com.healthtrackai.app.feature.reminders

import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiErrorEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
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
    val code: String,
    val httpStatus: Int? = null,
    cause: Throwable? = null,
) : Exception(remindersFailureMessage(code), cause)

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
        page { token -> api.listReminders(token, type, status, page) }.also { result ->
            val accountId = accountId()
            result.data.forEach { localStore.cacheReminder(accountId, it) }
        }

    override suspend fun listAllReminders(): List<ReminderDto> {
        val reminders = execute {
            val result = linkedMapOf<String, ReminderDto>()
            var currentPage = 1
            var total = Int.MAX_VALUE
            while (result.size < total) {
                val response = page { token ->
                    api.listReminders(token, page = currentPage, pageSize = REMINDER_PAGE_SIZE)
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
        data { token -> api.getReminder(token, id) }.also { localStore.cacheReminder(accountId(), it) }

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
        page { token -> api.listOccurrences(token, reminderId = reminderId, page = page) }

    override suspend fun listWaterIntakes(from: String?, to: String?, page: Int) =
        page { token -> api.listWaterIntakes(token, from, to, page) }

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
        data { token -> api.getWaterIntake(token, id) }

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
        data { token -> api.waterSummary(token, date, timezone, reminderId) }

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
            CREATE_REMINDER -> PendingResult.Reminder(data { token ->
                api.createReminder(
                    token,
                    call.idempotencyKey ?: throw RemindersFailure("LOCAL_DATA_UNAVAILABLE"),
                    json.decodeFromString<ReminderCreateRequest>(call.request.toString()),
                )
            })
            CREATE_WATER_INTAKE -> PendingResult.WaterIntake(data { token ->
                api.createWaterIntake(
                    token,
                    call.idempotencyKey ?: throw RemindersFailure("LOCAL_DATA_UNAVAILABLE"),
                    json.decodeFromString<WaterIntakeCreateRequest>(call.request.toString()),
                )
            })
            UPDATE_REMINDER -> PendingResult.Reminder(data { token ->
                api.updateReminder(
                    token,
                    call.reminderId ?: throw RemindersFailure("LOCAL_DATA_UNAVAILABLE"),
                    json.decodeFromString<JsonObject>(call.request.toString()),
                )
            })
            DELETE_REMINDER -> {
                unit { token ->
                    api.deleteReminder(
                        token,
                        call.reminderId ?: throw RemindersFailure("LOCAL_DATA_UNAVAILABLE"),
                        json.decodeFromString<ExpectedVersionRequest>(call.request.toString()),
                    )
                }
                PendingResult.Completed
            }
            UPDATE_WATER_INTAKE -> PendingResult.WaterIntake(data { token ->
                api.updateWaterIntake(
                    token,
                    call.reminderId ?: throw RemindersFailure("LOCAL_DATA_UNAVAILABLE"),
                    json.decodeFromString<WaterIntakePatchRequest>(call.request.toString()),
                )
            })
            DELETE_WATER_INTAKE -> {
                unit { token ->
                    api.deleteWaterIntake(
                        token,
                        call.reminderId ?: throw RemindersFailure("LOCAL_DATA_UNAVAILABLE"),
                        json.decodeFromString<ExpectedVersionRequest>(call.request.toString()),
                    )
                }
                PendingResult.Completed
            }
            REPORT_OCCURRENCE -> PendingResult.Occurrence(data { token ->
                api.reportOccurrence(
                    token,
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
        request: suspend (String) -> Response<ApiDataEnvelope<T>>,
    ): T = execute {
        val response = authRepository.authorizedRequest(request)
        if (!response.isSuccessful) throw failure(response.code(), response.errorBody()?.string())
        response.body()?.data ?: throw RemindersFailure("SERVER_RESPONSE_INVALID", response.code())
    }

    private suspend fun <T> page(
        request: suspend (String) -> Response<ApiPageEnvelope<T>>,
    ): ApiPageEnvelope<T> = execute {
        val response = authRepository.authorizedRequest(request)
        if (!response.isSuccessful) throw failure(response.code(), response.errorBody()?.string())
        response.body() ?: throw RemindersFailure("SERVER_RESPONSE_INVALID", response.code())
    }

    private suspend fun unit(request: suspend (String) -> Response<Unit>) = execute {
        val response = authRepository.authorizedRequest(request)
        if (!response.isSuccessful) throw failure(response.code(), response.errorBody()?.string())
    }

    private suspend fun <T> execute(action: suspend () -> T): T = try {
        action()
    } catch (failure: RemindersFailure) {
        throw failure
    } catch (failure: AuthFailure) {
        throw RemindersFailure(failure.code, failure.httpStatus, failure)
    } catch (failure: IOException) {
        throw RemindersFailure("NETWORK_UNAVAILABLE", cause = failure)
    } catch (failure: SerializationException) {
        throw RemindersFailure("SERVER_RESPONSE_INVALID", cause = failure)
    }

    private fun failure(status: Int, body: String?): RemindersFailure {
        val code = if (body.isNullOrBlank()) {
            null
        } else {
            runCatching { json.decodeFromString<ApiErrorEnvelope>(body).error.code }.getOrNull()
        }
        return RemindersFailure(
            code = code ?: when (status) {
                401 -> "AUTH_TOKEN_INVALID"
                403 -> "FORBIDDEN_RESOURCE"
                404 -> "RESOURCE_NOT_FOUND"
                409 -> "VERSION_CONFLICT"
                410 -> "RESOURCE_DELETED"
                413 -> "REQUEST_TOO_LARGE"
                in 500..599 -> "SERVER_UNAVAILABLE"
                else -> "REQUEST_REJECTED"
            },
            httpStatus = status,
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

private fun remindersFailureMessage(code: String): String = when (code) {
    "AUTH_REQUIRED", "AUTH_TOKEN_INVALID", "AUTH_TOKEN_EXPIRED", "AUTH_REFRESH_INVALID" ->
        "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
    "NETWORK_UNAVAILABLE" -> "Không thể kết nối máy chủ. Dữ liệu chưa được đồng bộ."
    "OPERATION_PENDING" -> "Đã lưu yêu cầu được mã hóa trên thiết bị; sẽ gửi lại khi bạn đồng bộ."
    "LOCAL_DATA_UNAVAILABLE" -> "Không thể đọc dữ liệu nhắc lịch đã mã hóa. Dữ liệu vẫn được giữ nguyên."
    "SERVER_UNAVAILABLE", "DATABASE_UNAVAILABLE" -> "Máy chủ tạm thời không khả dụng. Vui lòng thử lại."
    "SERVER_RESPONSE_INVALID" -> "Máy chủ trả về dữ liệu không hợp lệ."
    "VERSION_CONFLICT" -> "Dữ liệu đã thay đổi ở nơi khác. Hãy tải lại trước khi sửa."
    "IDEMPOTENCY_CONFLICT" -> "Yêu cầu trước đó có dữ liệu khác. Hãy tải lại và thử lại."
    "RESOURCE_DELETED" -> "Bản ghi này đã được xóa trên máy chủ."
    "RESOURCE_NOT_FOUND" -> "Không tìm thấy bản ghi hoặc bạn không có quyền truy cập."
    "FORBIDDEN_RESOURCE" -> "Bản ghi cần được xem xét trước khi có thể thực hiện thao tác này."
    "REMINDER_INVALID_SCHEDULE" -> "Lịch nhắc không hợp lệ hoặc thời điểm không còn phù hợp."
    "WATER_INTAKE_INVALID" -> "Lượng nước hoặc ngày được chọn không hợp lệ."
    "VALIDATION_FAILED" -> "Thông tin chưa hợp lệ. Hãy kiểm tra lại các trường."
    "REQUEST_TOO_LARGE" -> "Dữ liệu gửi lên vượt quá giới hạn cho phép."
    else -> "Không thể hoàn tất thao tác. Vui lòng thử lại."
}
