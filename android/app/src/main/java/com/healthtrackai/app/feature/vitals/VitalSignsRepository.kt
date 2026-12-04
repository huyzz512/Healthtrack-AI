package com.healthtrackai.app.feature.vitals

import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiFailure
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import com.healthtrackai.app.core.network.contract.ContractFormats
import com.healthtrackai.app.core.network.contract.parseApiFailure
import com.healthtrackai.app.feature.auth.AuthRepository
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import retrofit2.Response

data class VitalSignsQuery(
    val page: Int = 1,
    val pageSize: Int = 20,
    val metric: String? = null,
    val sourceType: String? = null,
    val from: String? = null,
    val to: String? = null,
)

data class VitalSignsCreateRequest(
    val measuredAt: String,
    val heartRateBpm: Int?,
    val systolicMmHg: Int?,
    val diastolicMmHg: Int?,
    val bodyTemperatureCelsius: Double?,
    val respiratoryRatePerMin: Double?,
    val oxygenSaturationPercent: Double?,
)

data class VitalSignsPatchRequest(
    val expectedVersion: Int,
    val measuredAt: String,
    val heartRateBpm: Int?,
    val systolicMmHg: Int?,
    val diastolicMmHg: Int?,
    val bodyTemperatureCelsius: Double?,
    val respiratoryRatePerMin: Double?,
    val oxygenSaturationPercent: Double?,
)

class VitalSignsFailure(
    code: String,
    httpStatus: Int? = null,
    cause: Throwable? = null,
    traceId: String? = null,
    details: kotlinx.serialization.json.JsonElement? = null,
    retryAfterSeconds: Long? = null,
) : ApiFailure(code, httpStatus, traceId, details, retryAfterSeconds, cause)

interface VitalSignsRepository {
    suspend fun list(query: VitalSignsQuery = VitalSignsQuery()): ApiPageEnvelope<VitalSignDto>
    suspend fun get(id: String): VitalSignDto
    suspend fun create(idempotencyKey: String, request: VitalSignsCreateRequest): VitalSignDto
    suspend fun update(id: String, request: VitalSignsPatchRequest): VitalSignDto
    suspend fun delete(id: String, expectedVersion: Int)
}

@Singleton
class DefaultVitalSignsRepository @Inject constructor(
    private val api: VitalSignsApi,
    private val authRepository: AuthRepository,
    private val json: Json,
    private val serverTimeProvider: ServerTimeProvider,
) : VitalSignsRepository {
    override suspend fun list(query: VitalSignsQuery): ApiPageEnvelope<VitalSignDto> {
        validateQuery(query)
        val response = authorizedRequest {
            api.list(
                page = query.page,
                pageSize = query.pageSize,
                metric = query.metric,
                sourceType = query.sourceType,
                from = query.from,
                to = query.to,
            )
        }
        if (!response.isSuccessful) throw responseFailure(response.code(), response.errorBody()?.string(), response.headers()["Retry-After"])
        val page = response.body() ?: throw VitalSignsFailure("SERVER_RESPONSE_INVALID", response.code())
        page.data.forEach(::validateResponse)
        return page
    }

    override suspend fun get(id: String): VitalSignDto {
        val response = authorizedRequest { api.get(requireId(id)) }
        return data(response)
    }

    override suspend fun create(
        idempotencyKey: String,
        request: VitalSignsCreateRequest,
    ): VitalSignDto {
        validateUuid(idempotencyKey)
        validateCreate(request)
        val response = authorizedRequest { api.create(idempotencyKey, request.toCreateJson()) }
        return data(response)
    }

    override suspend fun update(id: String, request: VitalSignsPatchRequest): VitalSignDto {
        validateUuid(id)
        validatePatch(request)
        val response = authorizedRequest { api.update(id, request.toPatchJson()) }
        return data(response)
    }

    override suspend fun delete(id: String, expectedVersion: Int) {
        validateUuid(id)
        if (expectedVersion !in 1..MAX_EXPECTED_VERSION) {
            throw VitalSignsFailure("VALIDATION_FAILED")
        }
        val response = authorizedRequest {
            api.delete(
                id,
                buildJsonObject { put("expectedVersion", expectedVersion) },
            )
        }
        if (!response.isSuccessful) throw responseFailure(response.code(), response.errorBody()?.string(), response.headers()["Retry-After"])
    }

    private fun VitalSignsCreateRequest.toCreateJson(): JsonObject = buildJsonObject {
        put("measuredAt", measuredAt)
        heartRateBpm?.let { put("heartRateBpm", it) }
        systolicMmHg?.let { put("systolicMmHg", it) }
        diastolicMmHg?.let { put("diastolicMmHg", it) }
        bodyTemperatureCelsius?.let { put("bodyTemperatureCelsius", it) }
        respiratoryRatePerMin?.let { put("respiratoryRatePerMin", it) }
        oxygenSaturationPercent?.let { put("oxygenSaturationPercent", it) }
    }

    private fun VitalSignsPatchRequest.toPatchJson(): JsonObject = buildJsonObject {
        put("expectedVersion", expectedVersion)
        put("measuredAt", measuredAt)
        put("heartRateBpm", heartRateBpm?.let(::JsonPrimitive) ?: JsonNull)
        put("systolicMmHg", systolicMmHg?.let(::JsonPrimitive) ?: JsonNull)
        put("diastolicMmHg", diastolicMmHg?.let(::JsonPrimitive) ?: JsonNull)
        put("bodyTemperatureCelsius", bodyTemperatureCelsius?.let(::JsonPrimitive) ?: JsonNull)
        put("respiratoryRatePerMin", respiratoryRatePerMin?.let(::JsonPrimitive) ?: JsonNull)
        put("oxygenSaturationPercent", oxygenSaturationPercent?.let(::JsonPrimitive) ?: JsonNull)
    }

    private suspend fun data(response: Response<ApiDataEnvelope<VitalSignDto>>): VitalSignDto {
        if (!response.isSuccessful) throw responseFailure(response.code(), response.errorBody()?.string(), response.headers()["Retry-After"])
        val vital = response.body()?.data ?: throw VitalSignsFailure("SERVER_RESPONSE_INVALID", response.code())
        validateResponse(vital)
        return vital
    }

    private suspend fun <T> authorizedRequest(request: suspend () -> Response<T>): Response<T> =
        try {
            authRepository.authorizedRequest(request)
        } catch (failure: SerializationException) {
            throw VitalSignsFailure("SERVER_RESPONSE_INVALID", cause = failure)
        }

    private fun responseFailure(status: Int, body: String?, retryAfter: String?): VitalSignsFailure {
        val failure = parseApiFailure(status, body, json, retryAfter)
        return VitalSignsFailure(
            code = failure.code,
            httpStatus = failure.httpStatus,
            cause = failure,
            traceId = failure.traceId,
            details = failure.details,
            retryAfterSeconds = failure.retryAfterSeconds,
        )
    }

    private fun validateQuery(query: VitalSignsQuery) {
        if (query.page !in 1..MAX_PAGE || query.pageSize !in 1..MAX_PAGE_SIZE) {
            throw VitalSignsFailure("VALIDATION_FAILED")
        }
        if (query.metric != null && query.metric !in METRIC_TYPES) {
            throw VitalSignsFailure("VALIDATION_FAILED")
        }
        if (query.sourceType != null && query.sourceType !in SOURCE_TYPES) {
            throw VitalSignsFailure("VALIDATION_FAILED")
        }
        val from = query.from?.let(::parseUtcInstant)
        val to = query.to?.let(::parseUtcInstant)
        if ((query.from != null && from == null) ||
            (query.to != null && to == null) ||
            (from != null && to != null && !from.isBefore(to))
        ) {
            throw VitalSignsFailure("VALIDATION_FAILED")
        }
    }

    private fun validateCreate(request: VitalSignsCreateRequest) {
        if (!isValidInstant(request.measuredAt) ||
            isFuture(request.measuredAt) ||
            !hasMeasurement(request.toValues()) ||
            !validValues(request.toValues())
        ) {
            throw VitalSignsFailure("HEALTH_METRIC_INVALID")
        }
    }

    private fun validatePatch(request: VitalSignsPatchRequest) {
        if (request.expectedVersion !in 1..MAX_EXPECTED_VERSION) {
            throw VitalSignsFailure("VALIDATION_FAILED")
        }
        val values = request.toValues()
        if (!isValidInstant(request.measuredAt) ||
            isFuture(request.measuredAt) ||
            !hasMeasurement(values) ||
            !validValues(values)
        ) {
            throw VitalSignsFailure("HEALTH_METRIC_INVALID")
        }
    }

    private fun VitalSignsCreateRequest.toValues() = VitalValues(
        heartRateBpm = heartRateBpm?.toDouble(),
        systolicMmHg = systolicMmHg?.toDouble(),
        diastolicMmHg = diastolicMmHg?.toDouble(),
        bodyTemperatureCelsius = bodyTemperatureCelsius,
        respiratoryRatePerMin = respiratoryRatePerMin,
        oxygenSaturationPercent = oxygenSaturationPercent,
    )

    private fun VitalSignsPatchRequest.toValues() = VitalValues(
        heartRateBpm = heartRateBpm?.toDouble(),
        systolicMmHg = systolicMmHg?.toDouble(),
        diastolicMmHg = diastolicMmHg?.toDouble(),
        bodyTemperatureCelsius = bodyTemperatureCelsius,
        respiratoryRatePerMin = respiratoryRatePerMin,
        oxygenSaturationPercent = oxygenSaturationPercent,
    )

    private fun hasMeasurement(values: VitalValues): Boolean =
        listOf(
            values.heartRateBpm,
            values.systolicMmHg,
            values.diastolicMmHg,
            values.bodyTemperatureCelsius,
            values.respiratoryRatePerMin,
            values.oxygenSaturationPercent,
        ).any { it != null }

    private fun validValues(values: VitalValues): Boolean {
        val pressurePresent = values.systolicMmHg != null && values.diastolicMmHg != null
        val pressureAbsent = values.systolicMmHg == null && values.diastolicMmHg == null
        return (values.heartRateBpm == null || values.heartRateBpm.isValid(20.0, 250.0, integer = true)) &&
            (values.systolicMmHg == null || values.systolicMmHg.isValid(50.0, 260.0, integer = true)) &&
            (values.diastolicMmHg == null || values.diastolicMmHg.isValid(30.0, 180.0, integer = true)) &&
            (values.bodyTemperatureCelsius == null || values.bodyTemperatureCelsius.isValid(30.0, 45.0)) &&
            (values.respiratoryRatePerMin == null || values.respiratoryRatePerMin.isValid(4.0, 60.0)) &&
            (values.oxygenSaturationPercent == null || values.oxygenSaturationPercent.isValid(50.0, 100.0)) &&
            (pressurePresent || pressureAbsent) &&
            (values.systolicMmHg == null || values.diastolicMmHg == null ||
                values.systolicMmHg > values.diastolicMmHg)
    }

    private fun Double.isValid(minimum: Double, maximum: Double, integer: Boolean = false): Boolean {
        if (!isFinite() || this !in minimum..maximum) return false
        val decimal = BigDecimal.valueOf(this).stripTrailingZeros()
        return if (integer) decimal.scale() <= 0 else decimal.scale() <= 2
    }

    private fun validateResponse(vital: VitalSignDto) {
        if (!isCanonicalUuid(vital.id) ||
            !isValidInstant(vital.measuredAt) ||
            !isValidInstant(vital.createdAt) ||
            !isValidInstant(vital.updatedAt) ||
            vital.version < 1 ||
            !hasMeasurement(
                VitalValues(
                    vital.heartRateBpm,
                    vital.systolicMmHg,
                    vital.diastolicMmHg,
                    vital.bodyTemperatureCelsius,
                    vital.respiratoryRatePerMin,
                    vital.oxygenSaturationPercent,
                ),
            ) ||
            !validValues(
                VitalValues(
                    vital.heartRateBpm,
                    vital.systolicMmHg,
                    vital.diastolicMmHg,
                    vital.bodyTemperatureCelsius,
                    vital.respiratoryRatePerMin,
                    vital.oxygenSaturationPercent,
                ),
            )
        ) {
            throw VitalSignsFailure("SERVER_RESPONSE_INVALID")
        }
    }

    private fun requireId(value: String): String {
        validateUuid(value)
        return value
    }

    private fun validateUuid(value: String) {
        val parsed = runCatching { UUID.fromString(value) }.getOrNull()
        if (parsed == null || parsed.toString() != value.lowercase()) {
            throw VitalSignsFailure("VALIDATION_FAILED")
        }
    }

    private fun isCanonicalUuid(value: String): Boolean =
        runCatching { UUID.fromString(value).toString() == value.lowercase() }.getOrDefault(false)

    private fun isValidInstant(value: String): Boolean = parseUtcInstant(value) != null

    private fun isFuture(value: String): Boolean =
        parseUtcInstant(value)?.isAfter(serverTimeProvider.now()) ?: true

    private fun parseUtcInstant(value: String): Instant? {
        if (!UTC_INSTANT_PATTERN.matches(value)) return null
        return ContractFormats.parseUtcInstantOrNull(value)
    }

    private data class VitalValues(
        val heartRateBpm: Double?,
        val systolicMmHg: Double?,
        val diastolicMmHg: Double?,
        val bodyTemperatureCelsius: Double?,
        val respiratoryRatePerMin: Double?,
        val oxygenSaturationPercent: Double?,
    )

    private companion object {
        const val DEFAULT_PAGE_SIZE = 20
        const val MAX_PAGE = 1_000_000
        const val MAX_PAGE_SIZE = 100
        const val MAX_EXPECTED_VERSION = Int.MAX_VALUE - 1
        val METRIC_TYPES = setOf("HEART_RATE", "BLOOD_PRESSURE", "BODY_TEMPERATURE", "RESPIRATORY_RATE", "OXYGEN_SATURATION")
        val SOURCE_TYPES = setOf("USER_INPUT", "HEALTH_CONNECT", "IMPORTED", "SYSTEM_GENERATED")
        val UTC_INSTANT_PATTERN = Regex(
            "^(?!0000)\\d{4}-\\d{2}-\\d{2}T(?:[01]\\d|2[0-3]):[0-5]\\d:[0-5]\\d(?:\\.\\d{1,3})?Z$",
        )
    }
}
