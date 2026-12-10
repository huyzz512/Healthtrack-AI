package com.healthtrackai.app.feature.bodymetrics

import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiFailure
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import com.healthtrackai.app.core.network.contract.ContractFormats
import com.healthtrackai.app.core.network.contract.parseApiFailure
import com.healthtrackai.app.feature.auth.AuthRepository
import java.math.BigDecimal
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import retrofit2.Response

data class BodyMetricQuery(
    val page: Int = 1,
    val pageSize: Int = 20,
    val from: String? = null,
    val to: String? = null,
    val sourceType: String? = null,
)

class BodyMetricsFailure(
    code: String,
    httpStatus: Int? = null,
    cause: Throwable? = null,
    traceId: String? = null,
    details: kotlinx.serialization.json.JsonElement? = null,
    retryAfterSeconds: Long? = null,
) : ApiFailure(code, httpStatus, traceId, details, retryAfterSeconds, cause)

interface BodyMetricsRepository {
    suspend fun latest(): BodyMetricDto?
    suspend fun list(query: BodyMetricQuery = BodyMetricQuery()): ApiPageEnvelope<BodyMetricDto>
    suspend fun get(id: String): BodyMetricDto
    suspend fun create(idempotencyKey: String, request: BodyMetricCreateRequest): BodyMetricDto
    suspend fun create(idempotencyKey: String, heightCm: Double, weightKg: Double): BodyMetricDto
    suspend fun update(id: String, request: BodyMetricPatchRequest): BodyMetricDto
    suspend fun delete(id: String, expectedVersion: Int)
}

@Singleton
class DefaultBodyMetricsRepository @Inject constructor(
    private val api: BodyMetricsApi,
    private val authRepository: AuthRepository,
    private val json: Json,
    private val serverTimeProvider: ServerTimeProvider,
) : BodyMetricsRepository {
    override suspend fun latest(): BodyMetricDto? {
        val firstPage = list(BodyMetricQuery(page = 1, pageSize = MAX_PAGE_SIZE, sourceType = "USER_INPUT"))
        return firstPage.data.filter { it.sourceType == "USER_INPUT" }.maxWithOrNull(
            compareBy<BodyMetricDto> { parseMeasuredAt(it.measuredAt) }.thenBy { it.id },
        )
    }

    override suspend fun list(query: BodyMetricQuery): ApiPageEnvelope<BodyMetricDto> {
        validateQuery(query)
        return page {
            api.list(
                page = query.page,
                pageSize = query.pageSize,
                from = query.from,
                to = query.to,
                sourceType = query.sourceType,
            )
        }
    }

    override suspend fun get(id: String): BodyMetricDto =
        data { api.get(requireId(id)) }.also(::validateResponseMetric)

    override suspend fun create(
        idempotencyKey: String,
        request: BodyMetricCreateRequest,
    ): BodyMetricDto {
        validateIdempotencyKey(idempotencyKey)
        validateCreate(request)
        return data {
            api.create(idempotencyKey, request)
        }.also(::validateResponseMetric)
    }

    override suspend fun create(
        idempotencyKey: String,
        heightCm: Double,
        weightKg: Double,
    ): BodyMetricDto = create(
        idempotencyKey = idempotencyKey,
        request = BodyMetricCreateRequest(
            measuredAt = serverTimeProvider.now().truncatedTo(ChronoUnit.MILLIS).toString(),
            heightCm = heightCm,
            weightKg = weightKg,
        ),
    )

    override suspend fun update(id: String, request: BodyMetricPatchRequest): BodyMetricDto {
        validateId(id)
        validatePatch(request)
        return data { api.update(id, request) }.also(::validateResponseMetric)
    }

    override suspend fun delete(id: String, expectedVersion: Int) {
        validateId(id)
        if (expectedVersion !in 1..MAX_EXPECTED_VERSION) {
            throw BodyMetricsFailure("VALIDATION_FAILED")
        }
        unit { api.delete(id, BodyMetricDeleteRequest(expectedVersion)) }
    }

    private suspend fun <T> data(request: suspend () -> Response<ApiDataEnvelope<T>>): T {
        val response = authorizedRequest(request)
        if (!response.isSuccessful) throw responseFailure(response.code(), response.errorBody()?.string(), response.headers()["Retry-After"])
        return response.body()?.data ?: throw BodyMetricsFailure("SERVER_RESPONSE_INVALID", response.code())
    }

    private suspend fun page(
        request: suspend () -> Response<ApiPageEnvelope<BodyMetricDto>>,
    ): ApiPageEnvelope<BodyMetricDto> {
        val response = authorizedRequest(request)
        if (!response.isSuccessful) throw responseFailure(response.code(), response.errorBody()?.string(), response.headers()["Retry-After"])
        val page = response.body() ?: throw BodyMetricsFailure("SERVER_RESPONSE_INVALID", response.code())
        page.data.forEach(::validateResponseMetric)
        return page
    }

    private suspend fun unit(request: suspend () -> Response<Unit>) {
        val response = authorizedRequest(request)
        if (!response.isSuccessful) throw responseFailure(response.code(), response.errorBody()?.string(), response.headers()["Retry-After"])
    }

    private suspend fun <T> authorizedRequest(request: suspend () -> Response<T>): Response<T> =
        try {
            authRepository.authorizedRequest(request)
        } catch (failure: SerializationException) {
            throw BodyMetricsFailure("SERVER_RESPONSE_INVALID", cause = failure)
        }

    private fun responseFailure(status: Int, body: String?, retryAfter: String?): BodyMetricsFailure {
        val failure = parseApiFailure(status, body, json, retryAfter)
        return BodyMetricsFailure(
            code = failure.code,
            httpStatus = failure.httpStatus,
            cause = failure,
            traceId = failure.traceId,
            details = failure.details,
            retryAfterSeconds = failure.retryAfterSeconds,
        )
    }

    private fun validateQuery(query: BodyMetricQuery) {
        if (query.page !in 1..MAX_PAGE || query.pageSize !in 1..MAX_PAGE_SIZE) {
            throw BodyMetricsFailure("VALIDATION_FAILED")
        }
        if (query.sourceType != null && query.sourceType !in SOURCE_TYPES) {
            throw BodyMetricsFailure("VALIDATION_FAILED")
        }
        val from = query.from?.let { parseUtcInstant(it) }
        val to = query.to?.let { parseUtcInstant(it) }
        if ((query.from != null && from == null) || (query.to != null && to == null)) {
            throw BodyMetricsFailure("VALIDATION_FAILED")
        }
        if (from != null && to != null && !from.isBefore(to)) {
            throw BodyMetricsFailure("VALIDATION_FAILED")
        }
    }

    private fun validateCreate(request: BodyMetricCreateRequest) {
        val measuredAt = parseUtcInstant(request.measuredAt)
        if (measuredAt == null ||
            measuredAt.isAfter(serverTimeProvider.now()) ||
            !isValidMeasurement(request.heightCm, MIN_HEIGHT_CM, MAX_HEIGHT_CM) ||
            !isValidMeasurement(request.weightKg, MIN_WEIGHT_KG, MAX_WEIGHT_KG)
        ) {
            throw BodyMetricsFailure("HEALTH_METRIC_INVALID")
        }
    }

    private fun validatePatch(request: BodyMetricPatchRequest) {
        if (request.expectedVersion !in 1..MAX_EXPECTED_VERSION ||
            (request.measuredAt == null && request.heightCm == null && request.weightKg == null)
        ) {
            throw BodyMetricsFailure("VALIDATION_FAILED")
        }
        val measuredAt = request.measuredAt?.let(::parseUtcInstant)
        if ((request.measuredAt != null &&
                (measuredAt == null || measuredAt.isAfter(serverTimeProvider.now()))) ||
            (request.heightCm != null && !isValidMeasurement(request.heightCm, MIN_HEIGHT_CM, MAX_HEIGHT_CM)) ||
            (request.weightKg != null && !isValidMeasurement(request.weightKg, MIN_WEIGHT_KG, MAX_WEIGHT_KG))
        ) {
            throw BodyMetricsFailure("HEALTH_METRIC_INVALID")
        }
    }

    private fun validateIdempotencyKey(value: String) {
        if (!isCanonicalUuid(value)) {
            throw BodyMetricsFailure("VALIDATION_FAILED")
        }
    }

    private fun validateId(value: String) {
        if (!isCanonicalUuid(value)) {
            throw BodyMetricsFailure("VALIDATION_FAILED")
        }
    }

    private fun requireId(value: String): String {
        validateId(value)
        return value
    }

    private fun isCanonicalUuid(value: String): Boolean {
        val parsed = runCatching { UUID.fromString(value) }.getOrNull()
        return parsed != null && parsed.toString() == value.lowercase()
    }

    private fun parseMeasuredAt(value: String): Instant =
        parseUtcInstant(value) ?: throw BodyMetricsFailure("SERVER_RESPONSE_INVALID")

    private fun validateResponseMetric(metric: BodyMetricDto) {
        if (!isCanonicalUuid(metric.id) || parseUtcInstant(metric.measuredAt) == null || metric.version < 1) {
            throw BodyMetricsFailure("SERVER_RESPONSE_INVALID")
        }
    }

    private fun parseUtcInstant(value: String): Instant? {
        if (!UTC_INSTANT_PATTERN.matches(value)) return null
        return ContractFormats.parseUtcInstantOrNull(value)
    }

    private fun isValidMeasurement(value: Double, minimum: Double, maximum: Double): Boolean {
        if (!value.isFinite() || value !in minimum..maximum) return false
        return BigDecimal.valueOf(value).stripTrailingZeros().scale() <= 2
    }

    private companion object {
        const val MAX_PAGE = 1_000_000
        const val MAX_PAGE_SIZE = 100
        const val MAX_EXPECTED_VERSION = Int.MAX_VALUE - 1
        const val MIN_HEIGHT_CM = 80.0
        const val MAX_HEIGHT_CM = 250.0
        const val MIN_WEIGHT_KG = 5.0
        const val MAX_WEIGHT_KG = 300.0
        val SOURCE_TYPES = setOf("USER_INPUT", "HEALTH_CONNECT", "IMPORTED", "SYSTEM_GENERATED")
        val UTC_INSTANT_PATTERN = Regex(
            "^(?!0000)\\d{4}-\\d{2}-\\d{2}T(?:[01]\\d|2[0-3]):[0-5]\\d:[0-5]\\d(?:\\.\\d{1,3})?Z$",
        )
    }
}
