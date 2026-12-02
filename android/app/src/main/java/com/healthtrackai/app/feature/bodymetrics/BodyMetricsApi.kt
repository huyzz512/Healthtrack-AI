package com.healthtrackai.app.feature.bodymetrics

import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query

@Serializable
data class BodyMetricDto(
    val id: String,
    val measuredAt: String,
    val sourceType: String,
    val sourceApp: String? = null,
    val sourceDevice: String? = null,
    val sourceRecordId: String? = null,
    val version: Int,
    val createdAt: String,
    val updatedAt: String,
    val heightCm: Double?,
    val weightKg: Double?,
    val bmi: Double?,
)

@Serializable
data class BodyMetricCreateRequest(
    val measuredAt: String,
    val heightCm: Double,
    val weightKg: Double,
)

interface BodyMetricsApi {
    @GET("body-metrics")
    suspend fun list(
        @Header("Authorization") authorization: String,
        @Query("page") page: Int = 1,
        @Query("pageSize") pageSize: Int = 100,
    ): Response<ApiPageEnvelope<BodyMetricDto>>

    @POST("body-metrics")
    suspend fun create(
        @Header("Authorization") authorization: String,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: BodyMetricCreateRequest,
    ): Response<ApiDataEnvelope<BodyMetricDto>>
}
