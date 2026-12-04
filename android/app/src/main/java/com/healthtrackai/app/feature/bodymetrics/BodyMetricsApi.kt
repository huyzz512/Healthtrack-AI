package com.healthtrackai.app.feature.bodymetrics

import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import com.healthtrackai.app.core.network.RequiresAuthentication
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.HTTP
import retrofit2.http.PATCH
import retrofit2.http.Path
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

@Serializable
data class BodyMetricPatchRequest(
    val expectedVersion: Int,
    val measuredAt: String? = null,
    val heightCm: Double? = null,
    val weightKg: Double? = null,
)

@Serializable
data class BodyMetricDeleteRequest(val expectedVersion: Int)

interface BodyMetricsApi {
    @GET("body-metrics")
    @RequiresAuthentication
    suspend fun list(
        @Query("page") page: Int = 1,
        @Query("pageSize") pageSize: Int = 20,
        @Query("from") from: String? = null,
        @Query("to") to: String? = null,
        @Query("sourceType") sourceType: String? = null,
    ): Response<ApiPageEnvelope<BodyMetricDto>>

    @POST("body-metrics")
    @RequiresAuthentication
    suspend fun create(
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: BodyMetricCreateRequest,
    ): Response<ApiDataEnvelope<BodyMetricDto>>

    @GET("body-metrics/{id}")
    @RequiresAuthentication
    suspend fun get(@Path("id") id: String): Response<ApiDataEnvelope<BodyMetricDto>>

    @PATCH("body-metrics/{id}")
    @RequiresAuthentication
    suspend fun update(
        @Path("id") id: String,
        @Body request: BodyMetricPatchRequest,
    ): Response<ApiDataEnvelope<BodyMetricDto>>

    @HTTP(method = "DELETE", path = "body-metrics/{id}", hasBody = true)
    @RequiresAuthentication
    suspend fun delete(
        @Path("id") id: String,
        @Body request: BodyMetricDeleteRequest,
    ): Response<Unit>
}
