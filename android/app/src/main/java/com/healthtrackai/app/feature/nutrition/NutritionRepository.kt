package com.healthtrackai.app.feature.nutrition

import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiFailure
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import com.healthtrackai.app.core.network.contract.ContractFormats
import com.healthtrackai.app.core.network.contract.MealType
import com.healthtrackai.app.core.network.contract.parseApiFailure
import com.healthtrackai.app.feature.auth.AuthFailure
import com.healthtrackai.app.feature.auth.AuthRepository
import com.healthtrackai.app.feature.journals.JournalContractSupport.MAX_DECIMAL
import com.healthtrackai.app.feature.journals.JournalContractSupport.MAX_EXPECTED_VERSION
import com.healthtrackai.app.feature.journals.JournalContractSupport.MAX_PAGE
import com.healthtrackai.app.feature.journals.JournalContractSupport.MAX_PAGE_SIZE
import com.healthtrackai.app.feature.journals.JournalContractSupport.RETRYABLE_CREATE_FAILURES
import com.healthtrackai.app.feature.journals.JournalContractSupport.containsUnsafeTextChars
import com.healthtrackai.app.feature.journals.JournalContractSupport.isCanonicalUuid
import com.healthtrackai.app.feature.journals.JournalContractSupport.isContractDecimal
import com.healthtrackai.app.feature.journals.JournalContractSupport.isValidZoneId
import com.healthtrackai.app.feature.journals.JournalContractSupport.parseUtcInstant
import com.healthtrackai.app.feature.journals.JournalFailure
import com.healthtrackai.app.feature.journals.JournalPendingStore
import com.healthtrackai.app.feature.journals.PendingJournalOperation
import java.io.IOException
import java.math.BigDecimal
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import retrofit2.Response

data class FoodEntriesQuery(
    val page: Int = 1,
    val pageSize: Int = 20,
    val from: String? = null,
    val to: String? = null,
    val date: String? = null,
    val timezone: String? = null,
    val mealType: String? = null,
)

class NutritionFailure(
    code: String,
    httpStatus: Int? = null,
    cause: Throwable? = null,
    traceId: String? = null,
    details: kotlinx.serialization.json.JsonElement? = null,
    retryAfterSeconds: Long? = null,
) : ApiFailure(code, httpStatus, traceId, details, retryAfterSeconds, cause)

interface NutritionRepository {
    suspend fun list(query: FoodEntriesQuery = FoodEntriesQuery()): ApiPageEnvelope<FoodEntryDto>
    suspend fun summary(date: LocalDate, timezone: String): FoodSummaryDto
    suspend fun get(id: String): FoodEntryDto
    suspend fun create(idempotencyKey: String, request: FoodEntryCreateRequest): FoodEntryDto
    suspend fun update(id: String, request: FoodEntryPatchRequest): FoodEntryDto
    suspend fun delete(id: String, expectedVersion: Int)
    suspend fun retryPendingCreates()
    suspend fun pendingCreateCount(): Int
}

@Singleton
class DefaultNutritionRepository @Inject constructor(
    private val api: NutritionApi,
    private val authRepository: AuthRepository,
    private val journalPendingStore: JournalPendingStore,
    private val json: Json,
    private val serverTimeProvider: ServerTimeProvider,
) : NutritionRepository {
    override suspend fun list(query: FoodEntriesQuery): ApiPageEnvelope<FoodEntryDto> {
        validateQuery(query)
        val response = authorizedRequest {
            api.list(
                page = query.page,
                pageSize = query.pageSize,
                date = query.date,
                timezone = query.timezone,
                from = query.from,
                to = query.to,
                mealType = query.mealType,
            )
        }
        val page = page(response)
        page.data.forEach(::validateResponse)
        return page
    }

    override suspend fun summary(date: LocalDate, timezone: String): FoodSummaryDto {
        validateDateAndTimezone(date.toString(), timezone)
        val result = data { api.summary(date.toString(), timezone) }
        if (result.date != date.toString() ||
            !isValidZoneId(result.timezone) ||
            result.entryCount < 0 ||
            !result.totalCaloriesKcal.isContractDecimal(BigDecimal.ZERO, MAX_DECIMAL) ||
            result.meals.size != MEAL_TYPES.size ||
            result.meals.map { it.mealType }.toSet() != MEAL_TYPES ||
            result.meals.any {
                it.entryCount < 0 ||
                    !it.caloriesKcal.isContractDecimal(BigDecimal.ZERO, MAX_DECIMAL)
            }
        ) {
            throw NutritionFailure("SERVER_RESPONSE_INVALID")
        }
        return result
    }

    override suspend fun get(id: String): FoodEntryDto =
        data { api.get(requireId(id)) }.also(::validateResponse)

    override suspend fun create(
        idempotencyKey: String,
        request: FoodEntryCreateRequest,
    ): FoodEntryDto {
        validateIdempotencyKey(idempotencyKey)
        val normalized = request.copy(foodName = request.foodName.trim())
        validateCreate(normalized)
        val operation = PendingJournalOperation(
            operationId = idempotencyKey,
            kind = FOOD_CREATE_KIND,
            idempotencyKey = idempotencyKey,
            payload = try {
                json.encodeToJsonElement(FoodEntryCreateRequest.serializer(), normalized) as JsonObject
            } catch (failure: SerializationException) {
                throw NutritionFailure("SERVER_RESPONSE_INVALID", cause = failure)
            },
        )
        val accountId = accountId()
        return try {
            journalPendingStore.enqueue(accountId, operation)
            runPendingCreate(accountId, operation)
        } catch (failure: NutritionFailure) {
            if (failure.code in RETRYABLE_CREATE_FAILURES) {
                throw NutritionFailure("OPERATION_PENDING", cause = failure)
            }
            try {
                journalPendingStore.remove(accountId, operation.operationId)
            } catch (_: JournalFailure) {
                // Keep original server/domain failure primary.
            }
            throw failure
        } catch (failure: JournalFailure) {
            throw NutritionFailure(failure.code, cause = failure)
        }
    }

    override suspend fun update(id: String, request: FoodEntryPatchRequest): FoodEntryDto {
        validateId(id)
        val normalized = request.copy(foodName = request.foodName.trim())
        validatePatch(normalized)
        return data { api.update(id, normalized) }.also(::validateResponse)
    }

    override suspend fun delete(id: String, expectedVersion: Int) {
        validateId(id)
        if (expectedVersion !in 1..MAX_EXPECTED_VERSION) {
            throw NutritionFailure("NUTRITION_ENTRY_INVALID")
        }
        unit { api.delete(id, FoodEntryVersionRequest(expectedVersion)) }
    }

    override suspend fun retryPendingCreates() {
        val accountId = accountId()
        var terminalFailure: NutritionFailure? = null
        val pending = try {
            journalPendingStore.pending(accountId, FOOD_CREATE_KIND)
        } catch (failure: JournalFailure) {
            throw NutritionFailure(failure.code, cause = failure)
        }
        pending.forEach { operation ->
            try {
                runPendingCreate(accountId, operation)
            } catch (failure: NutritionFailure) {
                if (failure.code in RETRYABLE_CREATE_FAILURES) {
                    throw NutritionFailure("OPERATION_PENDING", cause = failure)
                }
                try {
                    journalPendingStore.remove(accountId, operation.operationId)
                } catch (storageFailure: JournalFailure) {
                    throw NutritionFailure(storageFailure.code, cause = storageFailure)
                }
                if (terminalFailure == null) terminalFailure = failure
            } catch (failure: JournalFailure) {
                throw NutritionFailure(failure.code, cause = failure)
            }
        }
        terminalFailure?.let { throw it }
    }

    override suspend fun pendingCreateCount(): Int = try {
        journalPendingStore.pendingCount(accountId(), FOOD_CREATE_KIND)
    } catch (failure: JournalFailure) {
        throw NutritionFailure(failure.code, cause = failure)
    }

    private suspend fun runPendingCreate(
        accountId: String,
        operation: PendingJournalOperation,
    ): FoodEntryDto {
        if (operation.kind != FOOD_CREATE_KIND ||
            operation.operationId != operation.idempotencyKey ||
            !isCanonicalUuid(operation.idempotencyKey)
        ) {
            throw NutritionFailure("LOCAL_DATA_UNAVAILABLE")
        }
        val request = try {
            json.decodeFromJsonElement<FoodEntryCreateRequest>(operation.payload)
        } catch (failure: SerializationException) {
            throw NutritionFailure("LOCAL_DATA_UNAVAILABLE", cause = failure)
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
        return response.body()?.data ?: throw NutritionFailure("SERVER_RESPONSE_INVALID", response.code())
    }

    private suspend fun page(
        response: Response<ApiPageEnvelope<FoodEntryDto>>,
    ): ApiPageEnvelope<FoodEntryDto> {
        if (!response.isSuccessful) {
            throw responseFailure(response.code(), response.errorBody()?.string(), response.headers()["Retry-After"])
        }
        val result = response.body() ?: throw NutritionFailure("SERVER_RESPONSE_INVALID", response.code())
        if (result.meta.page < 1 || result.meta.pageSize !in 1..MAX_PAGE_SIZE || result.meta.total < 0) {
            throw NutritionFailure("SERVER_RESPONSE_INVALID")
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
            throw NutritionFailure(
                code = failure.code,
                httpStatus = failure.httpStatus,
                cause = failure,
                traceId = failure.traceId,
                details = failure.details,
                retryAfterSeconds = failure.retryAfterSeconds,
            )
        } catch (failure: IOException) {
            throw NutritionFailure("NETWORK_UNAVAILABLE", cause = failure)
        } catch (failure: SerializationException) {
            throw NutritionFailure("SERVER_RESPONSE_INVALID", cause = failure)
        }

    private fun responseFailure(status: Int, body: String?, retryAfter: String?): NutritionFailure {
        val failure = parseApiFailure(status, body, json, retryAfter)
        return NutritionFailure(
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
            ?: throw NutritionFailure("AUTH_REQUIRED")
    } catch (failure: AuthFailure) {
        throw NutritionFailure(failure.code, cause = failure)
    }

    private fun validateQuery(query: FoodEntriesQuery) {
        if (query.page !in 1..MAX_PAGE || query.pageSize !in 1..MAX_PAGE_SIZE ||
            (query.mealType != null && query.mealType !in MEAL_TYPES)
        ) {
            throw NutritionFailure("VALIDATION_FAILED")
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
            throw NutritionFailure("VALIDATION_FAILED")
        }
        if (dateQuery) validateDateAndTimezone(query.date.orEmpty(), query.timezone.orEmpty())
    }

    private fun validateDateAndTimezone(date: String, timezone: String) {
        val parsedDate = ContractFormats.parseLocalDateOrNull(date)
        if (parsedDate == null) {
            throw NutritionFailure("VALIDATION_FAILED")
        }
        if (!isValidZoneId(timezone)) {
            throw NutritionFailure("NUTRITION_ENTRY_INVALID")
        }
    }

    private fun validateCreate(request: FoodEntryCreateRequest) {
        val consumedAt = parseUtcInstant(request.consumedAt)
        if (!isValidFoodName(request.foodName) ||
            !request.portion.isContractDecimal(MIN_PORTION, MAX_DECIMAL) ||
            request.portionUnit !in PORTION_UNITS ||
            !request.caloriesKcal.isContractDecimal(BigDecimal.ZERO, MAX_DECIMAL) ||
            request.mealType !in MEAL_TYPES ||
            consumedAt == null ||
            consumedAt.isAfter(serverTimeProvider.now())
        ) {
            throw NutritionFailure("NUTRITION_ENTRY_INVALID")
        }
    }

    private fun validatePatch(request: FoodEntryPatchRequest) {
        val consumedAt = parseUtcInstant(request.consumedAt)
        if (request.expectedVersion !in 1..MAX_EXPECTED_VERSION ||
            !isValidFoodName(request.foodName) ||
            !request.portion.isContractDecimal(MIN_PORTION, MAX_DECIMAL) ||
            request.portionUnit !in PORTION_UNITS ||
            !request.caloriesKcal.isContractDecimal(BigDecimal.ZERO, MAX_DECIMAL) ||
            request.mealType !in MEAL_TYPES ||
            consumedAt == null ||
            consumedAt.isAfter(serverTimeProvider.now())
        ) {
            throw NutritionFailure("NUTRITION_ENTRY_INVALID")
        }
    }

    private fun isValidFoodName(value: String): Boolean {
        val trimmed = value.trim()
        if (trimmed.isEmpty() || containsUnsafeTextChars(trimmed)) return false
        return trimmed.codePointCount(0, trimmed.length) in 1..150
    }

    private fun validateResponse(entry: FoodEntryDto) {
        if (!isCanonicalUuid(entry.id) ||
            entry.version < 1 ||
            parseUtcInstant(entry.createdAt) == null ||
            parseUtcInstant(entry.updatedAt) == null ||
            parseUtcInstant(entry.consumedAt) == null
        ) {
            throw NutritionFailure("SERVER_RESPONSE_INVALID")
        }
    }

    private fun requireId(id: String): String {
        validateId(id)
        return id
    }

    private fun validateId(id: String) {
        if (!isCanonicalUuid(id)) throw NutritionFailure("VALIDATION_FAILED")
    }

    private fun validateIdempotencyKey(key: String) {
        if (!isCanonicalUuid(key)) throw NutritionFailure("VALIDATION_FAILED")
    }

    private companion object {
        const val FOOD_CREATE_KIND = "FOOD_CREATE"
        val MIN_PORTION = BigDecimal("0.01")
        val PORTION_UNITS = setOf("G", "ML", "SERVING")
        val MEAL_TYPES = MealType.entries
            .filter { it != MealType.UNKNOWN }
            .map(MealType::wireValue)
            .toSet()
    }
}
