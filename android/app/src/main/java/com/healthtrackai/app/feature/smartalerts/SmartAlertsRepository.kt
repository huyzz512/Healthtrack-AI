package com.healthtrackai.app.feature.smartalerts

import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiFailure
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import com.healthtrackai.app.core.network.contract.parseApiFailure
import com.healthtrackai.app.feature.auth.AuthRepository
import com.healthtrackai.app.feature.journals.JournalPendingStore
import com.healthtrackai.app.feature.journals.PendingJournalOperation
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import retrofit2.Response

data class SmartAlertRuleCreate(
    val metric: String,
    val lower: Double?,
    val upper: Double?,
    val policyVersion: String,
    val notificationsEnabled: Boolean,
    val source: JsonObject? = null,
)

interface SmartAlertsRepository {
    suspend fun options(): SmartAlertOptionsDto
    suspend fun rules(): List<SmartAlertRuleDto>
    suspend fun alerts(): ApiPageEnvelope<SmartAlertDto>
    suspend fun alert(id: String): SmartAlertDto
    suspend fun createRule(request: SmartAlertRuleCreate): SmartAlertRuleDto
    suspend fun updateRule(
        rule: SmartAlertRuleDto,
        lower: Double? = rule.lower,
        upper: Double? = rule.upper,
        enabled: Boolean = rule.enabled,
        notificationsEnabled: Boolean = rule.notificationsEnabled,
        policyVersion: String? = null,
    ): SmartAlertRuleDto
    suspend fun deleteRule(rule: SmartAlertRuleDto)
    suspend fun updateAlert(alert: SmartAlertDto, status: String): SmartAlertDto
}

@Singleton
class DefaultSmartAlertsRepository @Inject constructor(
    private val api: SmartAlertsApi,
    private val authRepository: AuthRepository,
    private val pendingStore: JournalPendingStore,
    private val json: Json,
    private val v2: SmartAlertsV2Api? = null,
    private val healthContext: com.healthtrackai.app.feature.healthdata.HealthDataContext? = null,
) : SmartAlertsRepository {
    override suspend fun options(): SmartAlertOptionsDto = data(authorizedRequest { v2?.options() ?: api.options() })

    override suspend fun rules(): List<SmartAlertRuleDto> {
        replayPending()
        return data(authorizedRequest { v2?.rules() ?: api.rules() }).also { rules ->
            if (rules.size > if (v2 != null)12 else MAX_RULES) throw SmartAlertsFailure("SERVER_RESPONSE_INVALID")
            rules.forEach(::validateRule)
        }
    }

    override suspend fun alerts(): ApiPageEnvelope<SmartAlertDto> =
    authorizedRequest { v2?.alerts() ?: api.alerts() }.let { response ->
        if (!response.isSuccessful) throw responseFailure(response.code(), response.errorBody()?.string(), response.headers()["Retry-After"])
        (response.body() ?: throw SmartAlertsFailure("SERVER_RESPONSE_INVALID", response.code())).also { page ->
            page.data.forEach(::validateAlert)
        }
    }

    override suspend fun alert(id: String): SmartAlertDto =
    data(authorizedRequest { v2?.alert(id) ?: api.alert(id) }).also(::validateAlert)

    override suspend fun createRule(request: SmartAlertRuleCreate): SmartAlertRuleDto {
        validateThresholds(request.lower, request.upper)
        if (request.metric !in METRICS || request.policyVersion.isBlank()) {
            throw SmartAlertsFailure("VALIDATION_FAILED")
        }
        val body = buildJsonObject {
            put("metric", request.metric)
            put("lower", request.lower?.let(::JsonPrimitive) ?: JsonNull)
            put("upper", request.upper?.let(::JsonPrimitive) ?: JsonNull)
            put("policyVersion", request.policyVersion)
            put("notificationsEnabled", request.notificationsEnabled)
            if (v2 != null)put("source", request.source ?: kotlinx.serialization.json.buildJsonObject { put("sourceType", "USER_INPUT") })
        }
        val key = UUID.randomUUID().toString()
        return queueOnNetworkLoss(key, CREATE, null, body) {
            data(authorizedRequest { v2?.createRule(key, body) ?: api.createRule(key, body) })
        }
    }

    override suspend fun updateRule(
        rule: SmartAlertRuleDto,
        lower: Double?,
        upper: Double?,
        enabled: Boolean,
        notificationsEnabled: Boolean,
        policyVersion: String?,
    ): SmartAlertRuleDto {
        validateRule(rule)
        val boundsChanged = lower != rule.lower || upper != rule.upper
        if (boundsChanged) validateThresholds(lower, upper)
        val body = buildJsonObject {
            put("expectedVersion", rule.version)
            if (boundsChanged) {
                put("lower", lower?.let(::JsonPrimitive) ?: JsonNull)
                put("upper", upper?.let(::JsonPrimitive) ?: JsonNull)
            }
            if (enabled != rule.enabled) put("enabled", enabled)
            if (notificationsEnabled != rule.notificationsEnabled) put("notificationsEnabled", notificationsEnabled)
            if (boundsChanged || (enabled && !rule.enabled)) {
                put("policyVersion", policyVersion ?: rule.policyVersion)
            }
        }
        if (body.size <= 1) return rule
        val key = UUID.randomUUID().toString()
        return queueOnNetworkLoss(key, UPDATE_RULE, rule.id, body) {
            data(authorizedRequest { v2?.updateRule(rule.id, key, body) ?: api.updateRule(rule.id, key, body) })
        }
        .also(::validateRule)
    }

    override suspend fun deleteRule(rule: SmartAlertRuleDto) {
        validateRule(rule)
        val body = buildJsonObject { put("expectedVersion", rule.version) }
        val key = UUID.randomUUID().toString()
        queueOnNetworkLoss(key, DELETE_RULE, rule.id, body) {
            val response = authorizedRequest { v2?.deleteRule(rule.id, key, body) ?: api.deleteRule(rule.id, key, body) }
            if (!response.isSuccessful) throw responseFailure(response.code(), response.errorBody()?.string(), response.headers()["Retry-After"])
        }
    }

    override suspend fun updateAlert(alert: SmartAlertDto, status: String): SmartAlertDto {
        validateAlert(alert)
        if (status !in setOf("ACKNOWLEDGED", "DISMISSED")) throw SmartAlertsFailure("VALIDATION_FAILED")
        val body = buildJsonObject {
            put("expectedVersion", alert.version)
            put("status", status)
        }
        val key = UUID.randomUUID().toString()
        return queueOnNetworkLoss(key, UPDATE_ALERT, alert.id, body) {
            data(authorizedRequest { v2?.updateAlert(alert.id, key, body) ?: api.updateAlert(alert.id, key, body) })
        }
        .also(::validateAlert)
    }

    private suspend fun <T> queueOnNetworkLoss(
        idempotencyKey: String,
        type: String,
        targetId: String?,
        body: JsonObject,
        request: suspend () -> T,
    ): T = try {
        request()
    } catch (failure: Throwable) {
        if (!isNetworkUnavailable(failure)) throw failure
        val accountId = authRepository.cachedAccountId()
            ?: authRepository.currentAccountId()
            ?: throw SmartAlertsFailure("AUTH_REQUIRED", cause = failure)
        val payload = buildJsonObject {
            put("type", type)
            targetId?.let { put("targetId", it) }
            put("body", body)
        }
        try {
            pendingStore.enqueue(
                accountId,
                PendingJournalOperation(
                    operationId = UUID.randomUUID().toString(),
                    kind = if (v2 != null)PENDING_V2 else PENDING_KIND,
                    idempotencyKey = idempotencyKey,
                    payload = payload,
                ),
            )
        } catch (storeFailure: Exception) {
            throw SmartAlertsFailure("LOCAL_DATA_UNAVAILABLE", cause = storeFailure)
        }
        throw SmartAlertsFailure("OPERATION_PENDING", cause = failure)
    }

    private suspend fun replayPending() {
        replayPendingKind(PENDING_KIND, false)
        if (v2 != null) replayPendingKind(PENDING_V2, true)
    }

    private suspend fun replayPendingKind(kind: String, useV2: Boolean) {
        val accountId = authRepository.cachedAccountId() ?: authRepository.currentAccountId() ?: return
        val operations = try {
            pendingStore.pending(accountId, kind)
        } catch (failure: Exception) {
            throw SmartAlertsFailure("LOCAL_DATA_UNAVAILABLE", cause = failure)
        }
        for (operation in operations) {
            val type = operation.payload["type"]?.jsonPrimitive?.contentOrNull
            ?: throw SmartAlertsFailure("LOCAL_DATA_UNAVAILABLE")
            val body = operation.payload["body"]?.jsonObject
            ?: throw SmartAlertsFailure("LOCAL_DATA_UNAVAILABLE")
            val targetId = operation.payload["targetId"]?.jsonPrimitive?.contentOrNull
            try {
                when (type) {
                    CREATE -> data(
                        authorizedRequest {
                            if (useV2)v2!!.createRule(operation.idempotencyKey, body) else api.createRule(operation.idempotencyKey, body)
                        }
                    )
                    UPDATE_RULE -> data(
                        authorizedRequest {
                            if (useV2)v2!!.updateRule(requireNotNull(targetId), operation.idempotencyKey, body) else api.updateRule(requireNotNull(targetId), operation.idempotencyKey, body)
                        }
                    )
                    DELETE_RULE -> {
                        val response = authorizedRequest {
                            if (useV2)v2!!.deleteRule(requireNotNull(targetId), operation.idempotencyKey, body) else api.deleteRule(requireNotNull(targetId), operation.idempotencyKey, body)
                        }
                        if (!response.isSuccessful) throw responseFailure(response.code(), response.errorBody()?.string(), response.headers()["Retry-After"])
                    }
                    UPDATE_ALERT -> data(
                        authorizedRequest {
                            if (useV2)v2!!.updateAlert(requireNotNull(targetId), operation.idempotencyKey, body) else api.updateAlert(requireNotNull(targetId), operation.idempotencyKey, body)
                        }
                    )
                    else -> throw SmartAlertsFailure("LOCAL_DATA_UNAVAILABLE")
                }
                pendingStore.remove(accountId, operation.operationId)
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                if (isNetworkUnavailable(failure)) {
                    throw SmartAlertsFailure("OPERATION_PENDING", cause = failure)
                }
                if (failure is ApiFailure) {
                    if (failure.httpStatus != null && failure.httpStatus >= 500) {
                        throw SmartAlertsFailure("OPERATION_PENDING", cause = failure)
                    }
                    pendingStore.remove(accountId, operation.operationId)
                }
                throw failure
            }
        }
    }

    private fun isNetworkUnavailable(failure: Throwable): Boolean =
        failure is IOException || (failure is ApiFailure && failure.code == "NETWORK_UNAVAILABLE")

    private suspend fun <T> authorizedRequest(request: suspend () -> Response<T>): Response<T> =
    try {
        val fence = healthContext?.fence()
        val response = authRepository.authorizedRequest(request)
        if (fence != null && !healthContext.isCurrent(fence))throw kotlinx.coroutines.CancellationException("Account changed")
        response
    } catch (failure: SerializationException) {
        throw SmartAlertsFailure("SERVER_RESPONSE_INVALID", cause = failure)
    }

    private suspend fun <T> data(response: Response<ApiDataEnvelope<T>>): T {
        if (!response.isSuccessful) throw responseFailure(response.code(), response.errorBody()?.string(), response.headers()["Retry-After"])
        return response.body()?.data ?: throw SmartAlertsFailure("SERVER_RESPONSE_INVALID", response.code())
    }

    private fun responseFailure(status: Int, body: String?, retryAfter: String?): SmartAlertsFailure {
        val failure = parseApiFailure(status, body, json, retryAfter)
        return SmartAlertsFailure(
            failure.code,
            failure.httpStatus,
            failure.cause,
            failure.traceId,
            failure.details,
            failure.retryAfterSeconds,
        )
    }

    private fun validateThresholds(lower: Double?, upper: Double?) {
        if ((lower == null && upper == null) ||
            lower?.isFinite() == false || upper?.isFinite() == false ||
            (lower != null && upper != null && lower >= upper)
        ) throw SmartAlertsFailure("VALIDATION_FAILED")
    }

    private fun validateRule(rule: SmartAlertRuleDto) {
        val supported = rule.sourceType == "USER_INPUT" || v2 != null && rule.sourceType == "HEALTH_CONNECT" && rule.metric == "heartRateBpm" && rule.source?.get("connectionId")?.jsonPrimitive?.contentOrNull != null && rule.source["sourceApp"]?.jsonPrimitive?.contentOrNull != null
        if (rule.id.isBlank() || rule.metric !in METRICS || !supported ||
            rule.version < 1 || rule.policyVersion.isBlank() ||
            rule.lower?.isFinite() == false || rule.upper?.isFinite() == false ||
            (rule.lower == null && rule.upper == null) ||
            (rule.lower != null && rule.upper != null && rule.lower >= rule.upper)
        ) throw SmartAlertsFailure("SERVER_RESPONSE_INVALID")
    }

    private fun validateAlert(alert: SmartAlertDto) {
        if (alert.id.isBlank() || alert.version < 1 || alert.severity != "INFO" ||
            alert.status !in ALERT_STATUSES || alert.validity !in ALERT_VALIDITIES ||
            !alert.referenceOnly || alert.evidence?.let { evidence ->
                evidence.sourceType != "USER_INPUT" && !(v2 != null && evidence.sourceType == "HEALTH_CONNECT" && evidence.metric == "heartRateBpm" && !evidence.connectionId.isNullOrBlank() && !evidence.sourceApp.isNullOrBlank() && evidence.sampleKey?.matches(Regex("[a-f0-9]{64}")) == true)
            } == true
        ) throw SmartAlertsFailure("SERVER_RESPONSE_INVALID")
    }

    companion object {
        private const val PENDING_KIND = "smart-alert-mutation"
        private const val PENDING_V2 = "smart-alert-mutation-v2"
        private const val CREATE = "CREATE"
        private const val UPDATE_RULE = "UPDATE_RULE"
        private const val DELETE_RULE = "DELETE_RULE"
        private const val UPDATE_ALERT = "UPDATE_ALERT"
        private const val MAX_RULES = 6
        private val METRICS = setOf(
            "heartRateBpm",
            "systolicMmHg",
            "diastolicMmHg",
            "bodyTemperatureCelsius",
            "respiratoryRatePerMin",
            "oxygenSaturationPercent",
        )
        private val ALERT_STATUSES = setOf("ACTIVE", "ACKNOWLEDGED", "DISMISSED")
        private val ALERT_VALIDITIES = setOf("VALID", "INVALIDATED")
    }
}

class SmartAlertsFailure(
    code: String,
    httpStatus: Int? = null,
    cause: Throwable? = null,
    traceId: String? = null,
    details: kotlinx.serialization.json.JsonElement? = null,
    retryAfterSeconds: Long? = null,
) : ApiFailure(code, httpStatus, traceId, details, retryAfterSeconds, cause)
