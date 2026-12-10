package com.healthtrackai.app.feature.smartalerts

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

interface SmartAlertsV2Api {
    @GET("health-data/smart-alerts/options")
    @RequiresAuthentication
    suspend fun options(): Response<ApiDataEnvelope<SmartAlertOptionsDto>>

    @GET("health-data/smart-alert-rules")
    @RequiresAuthentication
    suspend fun rules(): Response<ApiDataEnvelope<List<SmartAlertRuleDto>>>

    @POST("health-data/smart-alert-rules")
    @RequiresAuthentication
    suspend fun createRule(
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: JsonObject,
    ): Response<ApiDataEnvelope<SmartAlertRuleDto>>

    @PATCH("health-data/smart-alert-rules/{id}")
    @RequiresAuthentication
    suspend fun updateRule(
        @Path("id") id: String,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: JsonObject,
    ): Response<ApiDataEnvelope<SmartAlertRuleDto>>

    @HTTP(method = "DELETE", path = "health-data/smart-alert-rules/{id}", hasBody = true)
    @RequiresAuthentication
    suspend fun deleteRule(
        @Path("id") id: String,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: JsonObject,
    ): Response<Unit>

    @GET("health-data/smart-alerts")
    @RequiresAuthentication
    suspend fun alerts(
        @Query("page") page: Int = 1,
        @Query("pageSize") pageSize: Int = 50,
        @Query("status") status: String? = null,
        @Query("validity") validity: String? = null,
    ): Response<ApiPageEnvelope<SmartAlertDto>>

    @GET("health-data/smart-alerts/{id}")
    @RequiresAuthentication
    suspend fun alert(@Path("id") id: String): Response<ApiDataEnvelope<SmartAlertDto>>

    @PATCH("health-data/smart-alerts/{id}")
    @RequiresAuthentication
    suspend fun updateAlert(
        @Path("id") id: String,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: JsonObject,
    ): Response<ApiDataEnvelope<SmartAlertDto>>
}
