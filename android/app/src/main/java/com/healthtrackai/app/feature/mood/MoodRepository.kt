package com.healthtrackai.app.feature.mood

import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiFailure
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import com.healthtrackai.app.core.network.contract.ContractFormats
import com.healthtrackai.app.core.network.contract.MoodType
import com.healthtrackai.app.core.network.contract.parseApiFailure
import com.healthtrackai.app.feature.auth.AuthFailure
import com.healthtrackai.app.feature.auth.AuthRepository
import com.healthtrackai.app.feature.journals.JournalContractSupport.MAX_EXPECTED_VERSION
import com.healthtrackai.app.feature.journals.JournalContractSupport.MAX_PAGE
import com.healthtrackai.app.feature.journals.JournalContractSupport.MAX_PAGE_SIZE
import com.healthtrackai.app.feature.journals.JournalContractSupport.RETRYABLE_CREATE_FAILURES
import com.healthtrackai.app.feature.journals.JournalContractSupport.containsUnsafeTextChars
import com.healthtrackai.app.feature.journals.JournalContractSupport.isCanonicalUuid
import com.healthtrackai.app.feature.journals.JournalContractSupport.isValidZoneId
import com.healthtrackai.app.feature.journals.JournalContractSupport.parseUtcInstant
import com.healthtrackai.app.feature.journals.JournalFailure
import com.healthtrackai.app.feature.journals.JournalPendingStore
import com.healthtrackai.app.feature.journals.PendingJournalOperation
import java.io.IOException
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import retrofit2.Response

data class MoodEntriesQuery(
    val page: Int = 1,
    val pageSize: Int = 20,
    val from: String? = null,
    val to: String? = null,
    val date: String? = null,
    val timezone: String? = null,
    val mood: String? = null,
)

data class MoodTrendsQuery(
    val startDate: LocalDate,
    val endDate: LocalDate,
    val timezone: String,
)

class MoodFailure(
    code: String,
    httpStatus: Int? = null,
    cause: Throwable? = null,
    traceId: String? = null,
    details: kotlinx.serialization.json.JsonElement? = null,
    retryAfterSeconds: Long? = null,
) : ApiFailure(code, httpStatus, traceId, details, retryAfterSeconds, cause)

interface MoodRepository {
    suspend fun list(query: MoodEntriesQuery = MoodEntriesQuery()): ApiPageEnvelope<MoodEntryDto>
    suspend fun get(id: String): MoodEntryDto
    suspend fun create(idempotencyKey: String, request: MoodEntryCreateRequest): MoodEntryDto
    suspend fun update(id: String, request: MoodEntryPatchRequest): MoodEntryDto
    suspend fun delete(id: String, expectedVersion: Int)
    suspend fun trends(query: MoodTrendsQuery): MoodTrendsDto
    suspend fun retryPendingCreates()
    suspend fun pendingCreateCount(): Int
}

@Singleton
class DefaultMoodRepository @Inject constructor(
    private val api: MoodApi,
    private val authRepository: AuthRepository,
    private val journalPendingStore: JournalPendingStore,
    private val json: Json,
    private val serverTimeProvider: ServerTimeProvider,
) : MoodRepository {
    override suspend fun list(query: MoodEntriesQuery): ApiPageEnvelope<MoodEntryDto> {
        validateQuery(query)
        val response = authorizedRequest {
            api.list(
                page = query.page,
                pageSize = query.pageSize,
                date = query.date,
                timezone = query.timezone,
                from = query.from,
                to = query.to,
                mood = query.mood,
            )
        }
        val result = page(response)
        result.data.forEach(::validateResponse)
        return result
    }

    override suspend fun get(id: String): MoodEntryDto =
        data { api.get(requireId(id)) }.also(::validateResponse)

    override suspend fun create(
        idempotencyKey: String,
        request: MoodEntryCreateRequest,
    ): MoodEntryDto {
        validateIdempotencyKey(idempotencyKey)
        val normalized = request.copy(note = request.note?.trim()?.takeIf(String::isNotEmpty))
        validateCreate(normalized)
        val operation = PendingJournalOperation(
            operationId = idempotencyKey,
            kind = MOOD_CREATE_KIND,
            idempotencyKey = idempotencyKey,
            payload = try {
                json.encodeToJsonElement(MoodEntryCreateRequest.serializer(), normalized) as JsonObject
            } catch (failure: SerializationException) {
                throw MoodFailure("SERVER_RESPONSE_INVALID", cause = failure)
            },
        )
        val accountId = accountId()
        try {
            journalPendingStore.enqueue(accountId, operation)
            return runPendingCreate(accountId, operation)
        } catch (failure: MoodFailure) {
            if (failure.code in RETRYABLE_CREATE_FAILURES) {
                throw MoodFailure("OPERATION_PENDING", cause = failure)
            }
            journalPendingStore.remove(accountId, operation.operationId)
            throw failure
        } catch (failure: JournalFailure) {
            throw MoodFailure(failure.code, cause = failure)
        }
    }

    override suspend fun update(id: String, request: MoodEntryPatchRequest): MoodEntryDto {
        validateId(id)
        val normalized = request.copy(note = request.note?.trim()?.takeIf(String::isNotEmpty))
        validatePatch(normalized)
        val body = buildJsonObject {
            put("expectedVersion", normalized.expectedVersion)
            put("mood", normalized.mood)
            put("note", normalized.note?.let(::JsonPrimitive) ?: JsonNull)
        }
        return data { api.update(id, body) }.also(::validateResponse)
    }

    override suspend fun delete(id: String, expectedVersion: Int) {
        validateId(id)
        if (expectedVersion !in 1..MAX_EXPECTED_VERSION) {
            throw MoodFailure("MOOD_ENTRY_INVALID")
        }
        unit { api.delete(id, MoodEntryVersionRequest(expectedVersion)) }
    }

    override suspend fun trends(query: MoodTrendsQuery): MoodTrendsDto {
        validateTrendsQuery(query)
        val result = data {
            api.trends(query.startDate.toString(), query.endDate.toString(), query.timezone)
        }
        if (result.startDate != query.startDate.toString() ||
            result.endDate != query.endDate.toString() ||
            !isValidZoneId(result.timezone) ||
            result.entryCount < 0 ||
            result.days.size != ChronoUnit.DAYS.between(query.startDate, query.endDate).toInt() + 1 ||
            result.days.any { day ->
                ContractFormats.parseLocalDateOrNull(day.date) == null ||
                    day.entryCount < 0 ||
                    day.counts.asList().any { it < 0 } ||
                    (day.latestRecordedAt != null && parseUtcInstant(day.latestRecordedAt) == null)
            }
        ) {
            throw MoodFailure("SERVER_RESPONSE_INVALID")
        }
        return result
    }

    override suspend fun retryPendingCreates() {
        val accountId = accountId()
        var terminalFailure: MoodFailure? = null
        val pending = try {
            journalPendingStore.pending(accountId, MOOD_CREATE_KIND)
        } catch (failure: JournalFailure) {
            throw MoodFailure(failure.code, cause = failure)
        }
        pending.forEach { operation ->
            try {
                runPendingCreate(accountId, operation)
            } catch (failure: MoodFailure) {
                if (failure.code in RETRYABLE_CREATE_FAILURES) {
                    throw MoodFailure("OPERATION_PENDING", cause = failure)
                }
                try {
                    journalPendingStore.remove(accountId, operation.operationId)
                } catch (storageFailure: JournalFailure) {
                    throw MoodFailure(storageFailure.code, cause = storageFailure)
                }
                if (terminalFailure == null) terminalFailure = failure
            } catch (failure: JournalFailure) {
                throw MoodFailure(failure.code, cause = failure)
            }
        }
        terminalFailure?.let { throw it }
    }

    override suspend fun pendingCreateCount(): Int = try {
        journalPendingStore.pendingCount(accountId(), MOOD_CREATE_KIND)
    } catch (failure: JournalFailure) {
        throw MoodFailure(failure.code, cause = failure)
    }

    private suspend fun runPendingCreate(
        accountId: String,
        operation: PendingJournalOperation,
    ): MoodEntryDto {
        if (operation.kind != MOOD_CREATE_KIND ||
            operation.operationId != operation.idempotencyKey ||
            !isCanonicalUuid(operation.idempotencyKey)
        ) {
            throw MoodFailure("LOCAL_DATA_UNAVAILABLE")
        }
        val request = try {
            json.decodeFromJsonElement<MoodEntryCreateRequest>(operation.payload)
        } catch (failure: SerializationException) {
            throw MoodFailure("LOCAL_DATA_UNAVAILABLE", cause = failure)
        }
        val result = data { api.create(operation.idempotencyKey, request) }
        validateResponse(result)
        journalPendingStore.remove(accountId, operation.operationId)
        return result
    }

    private suspend fun <T> data(request: suspend () -> Response<ApiDataEnvelope<T>>): T {
        val response = authorizedRequest(request)
        if (!response.isSuccessful) {
            throw responseFailure(response.code(), response.errorBody()?.string(), response.headers()["Retry-After"])
        }
        return response.body()?.data ?: throw MoodFailure("SERVER_RESPONSE_INVALID", response.code())
    }

    private suspend fun page(
        response: Response<ApiPageEnvelope<MoodEntryDto>>,
    ): ApiPageEnvelope<MoodEntryDto> {
        if (!response.isSuccessful) {
            throw responseFailure(response.code(), response.errorBody()?.string(), response.headers()["Retry-After"])
        }
        val result = response.body() ?: throw MoodFailure("SERVER_RESPONSE_INVALID", response.code())
        if (result.meta.page < 1 || result.meta.pageSize !in 1..MAX_PAGE_SIZE || result.meta.total < 0) {
            throw MoodFailure("SERVER_RESPONSE_INVALID")
        }
        return result
    }

    private suspend fun unit(request: suspend () -> Response<Unit>) {
        val response = authorizedRequest(request)
        if (!response.isSuccessful) {
            throw responseFailure(response.code(), response.errorBody()?.string(), response.headers()["Retry-After"])
        }
    }

    private suspend fun <T> authorizedRequest(request: suspend () -> Response<T>): Response<T> =
        try {
            authRepository.authorizedRequest(request)
        } catch (failure: AuthFailure) {
            throw MoodFailure(
                code = failure.code,
                httpStatus = failure.httpStatus,
                cause = failure,
                traceId = failure.traceId,
                details = failure.details,
                retryAfterSeconds = failure.retryAfterSeconds,
            )
        } catch (failure: IOException) {
            throw MoodFailure("NETWORK_UNAVAILABLE", cause = failure)
        } catch (failure: SerializationException) {
            throw MoodFailure("SERVER_RESPONSE_INVALID", cause = failure)
        }

    private fun responseFailure(status: Int, body: String?, retryAfter: String?): MoodFailure {
        val failure = parseApiFailure(status, body, json, retryAfter)
        return MoodFailure(
            code = failure.code,
            httpStatus = failure.httpStatus,
            cause = failure,
            traceId = failure.traceId,
            details = failure.details,
            retryAfterSeconds = failure.retryAfterSeconds,
        )
    }

    private suspend fun accountId(): String = try {
        authRepository.currentAccountId()?.takeIf(String::isNotBlank)
            ?: throw MoodFailure("AUTH_REQUIRED")
    } catch (failure: AuthFailure) {
        throw MoodFailure(failure.code, cause = failure)
    }

    private fun validateQuery(query: MoodEntriesQuery) {
        if (query.page !in 1..MAX_PAGE || query.pageSize !in 1..MAX_PAGE_SIZE ||
            (query.mood != null && query.mood !in MOOD_TYPES)
        ) {
            throw MoodFailure("VALIDATION_FAILED")
        }
        val from = query.from?.let(::parseUtcInstant)
        val to = query.to?.let(::parseUtcInstant)
        val dateQuery = query.date != null || query.timezone != null
        if ((query.from != null && from == null) ||
            (query.to != null && to == null) ||
            (from != null && to != null && !from.isBefore(to)) ||
            (dateQuery && (query.from != null || query.to != null)) ||
            (dateQuery && (query.date == null || query.timezone == null))
        ) {
            throw MoodFailure("VALIDATION_FAILED")
        }
        if (dateQuery) {
            val date = ContractFormats.parseLocalDateOrNull(query.date.orEmpty())
            if (date == null) throw MoodFailure("VALIDATION_FAILED")
            if (!isValidZoneId(query.timezone.orEmpty())) throw MoodFailure("MOOD_ENTRY_INVALID")
        }
    }

    private fun validateTrendsQuery(query: MoodTrendsQuery) {
        val days = ChronoUnit.DAYS.between(query.startDate, query.endDate) + 1
        if (days !in 1..31 || !isValidZoneId(query.timezone)) {
            throw MoodFailure("MOOD_ENTRY_INVALID")
        }
    }

    private fun validateCreate(request: MoodEntryCreateRequest) {
        val recordedAt = parseUtcInstant(request.recordedAt)
        if (request.mood !in MOOD_TYPES ||
            !isValidOptionalNote(request.note) ||
            recordedAt == null ||
            recordedAt.isAfter(serverTimeProvider.now())
        ) {
            throw MoodFailure("MOOD_ENTRY_INVALID")
        }
    }

    private fun validatePatch(request: MoodEntryPatchRequest) {
        if (request.expectedVersion !in 1..MAX_EXPECTED_VERSION ||
            request.mood !in MOOD_TYPES ||
            !isValidOptionalNote(request.note)
        ) {
            throw MoodFailure("MOOD_ENTRY_INVALID")
        }
    }

    private fun isValidOptionalNote(note: String?): Boolean {
        if (note == null) return true
        if (containsUnsafeTextChars(note)) return false
        return note.codePointCount(0, note.length) <= MAX_NOTE_LENGTH
    }

    private fun validateResponse(entry: MoodEntryDto) {
        if (!isCanonicalUuid(entry.id) ||
            entry.version < 1 ||
            parseUtcInstant(entry.createdAt) == null ||
            parseUtcInstant(entry.updatedAt) == null ||
            parseUtcInstant(entry.recordedAt) == null
        ) {
            throw MoodFailure("SERVER_RESPONSE_INVALID")
        }
    }

    private fun MoodTrendCountsDto.asList(): List<Int> =
        listOf(HAPPY, NORMAL, SAD, STRESSED, ANXIOUS)

    private fun requireId(id: String): String {
        validateId(id)
        return id
    }

    private fun validateId(id: String) {
        if (!isCanonicalUuid(id)) throw MoodFailure("VALIDATION_FAILED")
    }

    private fun validateIdempotencyKey(key: String) {
        if (!isCanonicalUuid(key)) throw MoodFailure("VALIDATION_FAILED")
    }

    private companion object {
        const val MOOD_CREATE_KIND = "MOOD_CREATE"
        const val MAX_NOTE_LENGTH = 1_000
        val MOOD_TYPES = MoodType.entries
            .filter { it != MoodType.UNKNOWN }
            .map(MoodType::wireValue)
            .toSet()
    }
}
