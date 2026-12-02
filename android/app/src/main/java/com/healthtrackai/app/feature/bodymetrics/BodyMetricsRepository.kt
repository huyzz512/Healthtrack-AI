package com.healthtrackai.app.feature.bodymetrics

import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiErrorEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.feature.auth.AuthRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import retrofit2.Response

class BodyMetricsFailure(
    val code: String,
    val httpStatus: Int? = null,
    cause: Throwable? = null,
) : Exception(bodyMetricsFailureMessage(code), cause)

interface BodyMetricsRepository {
    suspend fun latest(): BodyMetricDto?
    suspend fun create(idempotencyKey: String, heightCm: Double, weightKg: Double): BodyMetricDto
}

@Singleton
class DefaultBodyMetricsRepository @Inject constructor(
    private val api: BodyMetricsApi,
    private val authRepository: AuthRepository,
    private val json: Json,
    private val serverTimeProvider: ServerTimeProvider,
) : BodyMetricsRepository {
    override suspend fun latest(): BodyMetricDto? {
        val page = requestData { authorization -> api.list(authorization) }
        return page.data.maxByOrNull { it.measuredAt }
    }

    override suspend fun create(
        idempotencyKey: String,
        heightCm: Double,
        weightKg: Double,
    ): BodyMetricDto {
        val measuredAt = serverTimeProvider.now().toString()
        return requestData { authorization ->
            api.create(
                authorization,
                idempotencyKey,
                BodyMetricCreateRequest(measuredAt, heightCm, weightKg),
            )
        }.data
    }

    private suspend fun <T> requestData(
        request: suspend (String) -> Response<T>,
    ): T {
        val response = authRepository.authorizedRequest(request)
        if (!response.isSuccessful) {
            val errorBody = response.errorBody()?.string()
            val code = if (errorBody.isNullOrBlank()) {
                null
            } else {
                try {
                    json.decodeFromString<ApiErrorEnvelope>(errorBody).error.code
                } catch (_: SerializationException) {
                    null
                }
            }
            throw BodyMetricsFailure(
                code = code ?: when (response.code()) {
                    401 -> "AUTH_REQUIRED"
                    in 500..599 -> "SERVER_UNAVAILABLE"
                    else -> "REQUEST_REJECTED"
                },
                httpStatus = response.code(),
            )
        }
        return response.body() ?: throw BodyMetricsFailure(
            code = "SERVER_RESPONSE_INVALID",
            httpStatus = response.code(),
        )
    }
}

private fun bodyMetricsFailureMessage(code: String): String = when (code) {
    "AUTH_REQUIRED", "AUTH_TOKEN_EXPIRED", "AUTH_TOKEN_INVALID" ->
        "Đăng nhập để đồng bộ số đo cơ thể."
    "VALIDATION_FAILED", "BODY_METRIC_INVALID" ->
        "Chiều cao hoặc cân nặng chưa hợp lệ."
    "SERVER_UNAVAILABLE", "DATABASE_UNAVAILABLE" ->
        "Máy chủ tạm thời không khả dụng. Số đo chưa được lưu."
    "NETWORK_UNAVAILABLE" ->
        "Không thể kết nối máy chủ. Số đo chưa được lưu."
    "SERVER_RESPONSE_INVALID" ->
        "Máy chủ trả về số đo không hợp lệ."
    else -> "Không thể đồng bộ số đo cơ thể. Vui lòng thử lại."
}
