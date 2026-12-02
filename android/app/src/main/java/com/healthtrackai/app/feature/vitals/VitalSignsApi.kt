package com.healthtrackai.app.feature.vitals

import com.healthtrackai.app.core.network.RequiresAuthentication
import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.HTTP
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

@Serializable
data class VitalSignDto(
    val id: String,
    val measuredAt: String,
    val sourceType: String,
    val sourceApp: String?,
    val sourceDevice: String?,
    val sourceRecordId: String?,
    val version: Int,
    val createdAt: String,
    val updatedAt: String,
    val heartRateBpm: Double?,
    val systolicMmHg: Double?,
    val diastolicMmHg: Double?,
    val bodyTemperatureCelsius: Double?,
    val respiratoryRatePerMin: Double?,
    val oxygenSaturationPercent: Double?,
)

interface VitalSignsApi {
    @GET("vital-signs")
    @RequiresAuthentication
    suspend fun list(
        @Query("page") page: Int = 1,
        @Query("pageSize") pageSize: Int = 20,
        @Query("metric") metric: String? = null,
        @Query("sourceType") sourceType: String? = null,
        @Query("from") from: String? = null,
        @Query("to") to: String? = null,
    ): Response<ApiPageEnvelope<VitalSignDto>>

    @POST("vital-signs")
    @RequiresAuthentication
    suspend fun create(
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: JsonObject,
    ): Response<ApiDataEnvelope<VitalSignDto>>

    @GET("vital-signs/{id}")
    @RequiresAuthentication
    suspend fun get(@Path("id") id: String): Response<ApiDataEnvelope<VitalSignDto>>

    @PATCH("vital-signs/{id}")
    @RequiresAuthentication
    suspend fun update(
        @Path("id") id: String,
        @Body request: JsonObject,
    ): Response<ApiDataEnvelope<VitalSignDto>>

    @HTTP(method = "DELETE", path = "vital-signs/{id}", hasBody = true)
    @RequiresAuthentication
    suspend fun delete(
        @Path("id") id: String,
        @Body request: JsonObject,
    ): Response<Unit>
}
