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

@Serializable
data class SmartAlertMetricOptionDto(
    val metric: String,
    val unit: String,
    val sourceType: String,
)

@Serializable
data class SmartAlertOptionsDto(
    val policyVersion: String = "personal-threshold-info-v1",
    val metrics: List<SmartAlertMetricOptionDto>,
    val freshnessSeconds: Int,
    val cooldownSeconds: Int,
    val maxRules: Int = 12,
    val defaultEnabled: Boolean,
    val severity: String,
    val referenceOnly: Boolean,
    val disclosure: String,
    val policies:List<String> = emptyList(),
    val sources:List<JsonObject> = emptyList(),
    val maxManualRules:Int=6,
    val maxHealthConnectRules:Int=6,
)

@Serializable
data class SmartAlertRuleDto(
    val id: String,
    val metric: String,
    val lower: Double?,
    val upper: Double?,
    val unit: String,
    val sourceType: String,
    val enabled: Boolean,
    val notificationsEnabled: Boolean,
    val policyVersion: String,
    val version: Int,
    val effectiveAt: String,
    val createdAt: String,
    val updatedAt: String,
    val source:JsonObject?=null,
)

@Serializable
data class SmartAlertEvidenceDto(
    val metric: String,
    val value: Double,
    val unit: String,
    val lower: Double?,
    val upper: Double?,
    val measuredAt: String,
    val sourceType: String,
    val sourceId: String,
    val sourceVersion: Int,
    val connectionId:String?=null,val sourceApp:String?=null,val sampleKey:String?=null,
)

@Serializable
data class SmartAlertDto(
    val id: String,
    val ruleId: String,
    val ruleVersion: Int,
    val severity: String,
    val status: String,
    val validity: String,
    val invalidationReason: String?,
    val title: String,
    val message: String,
    val referenceOnly: Boolean,
    val evidence: SmartAlertEvidenceDto?,
    val triggeredAt: String,
    val evaluatedAt: String,
    val lastObservedAt: String,
    val notificationEligibleAt: String?,
    val version: Int,
)

interface SmartAlertsApi {
    @GET("smart-alerts/options")
    @RequiresAuthentication
    suspend fun options(): Response<ApiDataEnvelope<SmartAlertOptionsDto>>

    @GET("smart-alert-rules")
    @RequiresAuthentication
    suspend fun rules(): Response<ApiDataEnvelope<List<SmartAlertRuleDto>>>

    @POST("smart-alert-rules")
    @RequiresAuthentication
    suspend fun createRule(
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: JsonObject,
    ): Response<ApiDataEnvelope<SmartAlertRuleDto>>

    @PATCH("smart-alert-rules/{id}")
    @RequiresAuthentication
    suspend fun updateRule(
        @Path("id") id: String,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: JsonObject,
    ): Response<ApiDataEnvelope<SmartAlertRuleDto>>

    @HTTP(method = "DELETE", path = "smart-alert-rules/{id}", hasBody = true)
    @RequiresAuthentication
    suspend fun deleteRule(
        @Path("id") id: String,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: JsonObject,
    ): Response<Unit>

    @GET("smart-alerts")
    @RequiresAuthentication
    suspend fun alerts(
        @Query("page") page: Int = 1,
        @Query("pageSize") pageSize: Int = 50,
        @Query("status") status: String? = null,
        @Query("validity") validity: String? = null,
    ): Response<ApiPageEnvelope<SmartAlertDto>>

    @GET("smart-alerts/{id}")
    @RequiresAuthentication
    suspend fun alert(@Path("id") id: String): Response<ApiDataEnvelope<SmartAlertDto>>

    @PATCH("smart-alerts/{id}")
    @RequiresAuthentication
    suspend fun updateAlert(
        @Path("id") id: String,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: JsonObject,
    ): Response<ApiDataEnvelope<SmartAlertDto>>
}
