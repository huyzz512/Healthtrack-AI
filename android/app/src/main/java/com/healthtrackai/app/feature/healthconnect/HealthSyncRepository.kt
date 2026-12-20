package com.healthtrackai.app.feature.healthconnect

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.core.content.edit
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.*
import com.healthtrackai.app.core.healthconnect.data.AndroidHealthConnectSnapshotReader
import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiFailure
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import com.healthtrackai.app.core.network.contract.PhaseApi
import com.healthtrackai.app.core.network.contract.parseApiFailure
import com.healthtrackai.app.feature.auth.AuthRepository
import com.healthtrackai.app.feature.journals.JournalPendingStore
import com.healthtrackai.app.feature.journals.PendingJournalOperation
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.*
import retrofit2.Response

data class HealthSyncState(
    val available: Boolean = false,
    val providerMessage: String = "",
    val connections: List<JsonObject> = emptyList(),
    val permissions: Set<String> = emptySet(),
    val records: List<JsonObject> = emptyList(),
    val selectedType: String = "WEIGHT",
    val loading: Boolean = true,
    val syncing: Boolean = false,
    val error: String? = null,
    val message: String? = null,
)

@Singleton
class HealthSyncRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: PhaseApi,
    private val auth: AuthRepository,
    private val reader: AndroidHealthConnectSnapshotReader,
    private val pending: JournalPendingStore,
    private val json: Json,
) {
    suspend fun permissions(): Set<String> = client().permissionController.getGrantedPermissions()
    fun sdkStatus(): Int = HealthConnectClient.getSdkStatus(context)
    suspend fun connections(): List<JsonObject> = page(auth.authorizedRequest { api.syncConnections() }).data
    suspend fun createConnection(granted: Set<String>, selectedTypes: Set<String>): JsonObject {
        val types = TYPES_BY_PERMISSION.filter { (type, permission) -> type in selectedTypes && permission in granted }.keys
        require(types.isNotEmpty()) { "Cấp quyền ít nhất một loại dữ liệu trước khi kết nối máy chủ." }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val installId = prefs.getString(INSTALL_ID, null) ?: UUID.randomUUID().toString().also { id -> prefs.edit { putString(INSTALL_ID, id) } }
        val body = buildJsonObject {
            put("installationId", installId); put("allowedDataTypes", JsonArray(types.map(::JsonPrimitive)))
            put("consentPolicyVersion", CONSENT_POLICY)
        }
        return data(auth.authorizedRequest { api.createSyncConnection(UUID.randomUUID().toString(), body) })
    }

    suspend fun disconnect(connection: JsonObject): JsonObject {
        val id = connection.str("id") ?: error("Thiếu mã kết nối.")
        val version = connection.int("version") ?: error("Thiếu phiên bản kết nối.")
        return data(auth.authorizedRequest { api.updateSyncConnection(id, UUID.randomUUID().toString(), buildJsonObject { put("expectedVersion", version); put("status", "DISCONNECTED") }) })
    }

    suspend fun reconnect(connection: JsonObject, granted: Set<String>, selectedTypes: Set<String>): JsonObject {
        val id = connection.str("id") ?: error("Thiếu mã kết nối.")
        val version = connection.int("version") ?: error("Thiếu phiên bản kết nối.")
        val types = TYPES_BY_PERMISSION.filter { (type, permission) -> type in selectedTypes && permission in granted }.keys.toSet()
        require(types.isNotEmpty()) { "Cấp quyền ít nhất một loại dữ liệu trước khi kết nối lại." }
        return data(auth.authorizedRequest { api.updateSyncConnection(id, UUID.randomUUID().toString(), buildJsonObject {
            put("expectedVersion", version); put("status", "ACTIVE"); put("allowedDataTypes", JsonArray(types.map(::JsonPrimitive)))
        }) })
    }

    suspend fun imported(connectionId: String, recordType: String): List<JsonObject> =
        page(auth.authorizedRequest { api.importedRecords(connectionId, recordType, pageSize = 50) }).data

    suspend fun sync(connection: JsonObject, granted: Set<String>): Int {
        val accountId = auth.currentAccountId() ?: error("Đăng nhập để đồng bộ Health Connect.")
        val id = connection.str("id") ?: error("Thiếu mã kết nối.")
        val allowed = connection["allowedDataTypes"]?.jsonArray.orEmpty().mapNotNull { it.jsonPrimitive.contentOrNull }.toSet()
        val permitted = allowed.filter { type -> TYPES_BY_PERMISSION[type]?.let(granted::contains) == true }
        require(permitted.isNotEmpty()) { "Quyền thiết bị đã bị thu hồi. Cấp lại quyền rồi thử đồng bộ." }
        var importedCount = 0
        permitted.forEach { recordType ->
            retryQueuedBatches(accountId, id, recordType)
            val status = data(auth.authorizedRequest { api.syncStatus(id) })
            val stream = status["streams"]?.jsonArray?.firstOrNull { it.jsonObject.str("recordType") == recordType }?.jsonObject
                ?: error("Máy chủ chưa trả trạng thái stream $recordType.")
            val version = status["connection"]?.jsonObject?.int("version") ?: connection.int("version") ?: error("Thiếu phiên bản kết nối.")
            val open = stream["openSnapshot"]?.let { runCatching { it.jsonObject }.getOrNull() }
            val from = open?.str("from")?.let { Instant.parse(it) } ?: Instant.now().minus(30, ChronoUnit.DAYS)
            val to = open?.str("to")?.let { Instant.parse(it) } ?: Instant.now()
            val snapshotId = open?.str("snapshotId") ?: data(auth.authorizedRequest {
                api.startSyncSnapshot(id, UUID.randomUUID().toString(), buildJsonObject {
                    put("recordType", recordType); put("connectionVersion", version); put("from", from.toWireNanos()); put("to", to.toWireNanos())
                })
            }).str("snapshotId") ?: error("Máy chủ không trả mã snapshot.")
            val records = try { reader.read(recordType, from, to) } catch (failure: Throwable) {
                runCatching {
                    val current = data(auth.authorizedRequest { api.syncStatus(id) })
                    val next = current["streams"]?.jsonArray?.firstOrNull { it.jsonObject.str("recordType") == recordType }?.jsonObject?.long("nextSequence") ?: 1L
                    api.finishSyncSnapshot(id, snapshotId, UUID.randomUUID().toString(), buildJsonObject { put("connectionVersion", version); put("expectedNextSequence", next); put("action", "ABORT"); put("observedRecordCount", 0) })
                }
                throw failure
            }
            val changes = records.map { record ->
                val recordId = record.str("sourceRecordId") ?: error("Health Connect không cung cấp ID nguồn.")
                val compact = record.toString().toByteArray(Charsets.UTF_8).size > MAX_RECORD_BYTES
                if (compact) buildJsonObject { put("changeId", UUID.randomUUID().toString()); put("sourceRecordId", recordId); put("operation", "SKIP"); put("reason", "RECORD_TOO_LARGE") }
                else buildJsonObject {
                    put("changeId", UUID.randomUUID().toString()); put("sourceRecordId", recordId); put("operation", "UPSERT")
                    put("sourceApp", record["sourceApp"] ?: JsonNull); put("sourceDeviceType", record["sourceDeviceType"] ?: JsonNull)
                    put("sourceModifiedAt", record["sourceModifiedAt"] ?: JsonNull); put("payload", record["payload"] ?: JsonNull)
                }
            }
            val afterPending = data(auth.authorizedRequest { api.syncStatus(id) })
            val refreshedStream = afterPending["streams"]?.jsonArray?.firstOrNull { it.jsonObject.str("recordType") == recordType }?.jsonObject
                ?: error("Thiếu trạng thái $recordType.")
            var sequence = refreshedStream.long("nextSequence") ?: 1L
            var rejected = false
            val batches = chunkChanges(changes)
            (if (batches.isEmpty()) listOf(emptyList()) else batches).forEach { batchChanges ->
                val body = buildJsonObject {
                    put("recordType", recordType); put("connectionVersion", version); put("sequence", sequence)
                    put("snapshotId", snapshotId); put("changes", JsonArray(batchChanges))
                }
                val operation = PendingJournalOperation(
                    operationId = UUID.randomUUID().toString(), kind = pendingKind(id, recordType),
                    idempotencyKey = UUID.randomUUID().toString(), payload = buildJsonObject { put("connectionId", id); put("recordType", recordType); put("body", body) },
                )
                pending.enqueue(accountId, operation)
                val receipt = data(auth.authorizedRequest { api.uploadSyncBatch(id, operation.idempotencyKey, body) })
                pending.remove(accountId, operation.operationId)
                sequence = receipt.long("nextSequence") ?: (sequence + 1)
                rejected = rejected || receipt["counts"]?.jsonObject?.int("rejected")?.let { it > 0 } == true
                importedCount += receipt["counts"]?.jsonObject?.int("applied") ?: 0
            }
            val finish = buildJsonObject {
                put("connectionVersion", version); put("expectedNextSequence", sequence)
                put("action", if (rejected) "ABORT" else "COMPLETE"); put("observedRecordCount", records.size)
            }
            data(auth.authorizedRequest { api.finishSyncSnapshot(id, snapshotId, UUID.randomUUID().toString(), finish) })
        }
        return importedCount
    }

    private suspend fun retryQueuedBatches(accountId: String, connectionId: String, type: String) {
        val kind = pendingKind(connectionId, type)
        pending.pending(accountId, kind).forEach { operation ->
            val target = operation.payload.str("connectionId") ?: return@forEach
            if (target != connectionId) return@forEach
            val body = operation.payload["body"]?.jsonObject ?: return@forEach
            data(auth.authorizedRequest { api.uploadSyncBatch(connectionId, operation.idempotencyKey, body) })
            pending.remove(accountId, operation.operationId)
        }
    }

    private fun client() = HealthConnectClient.getOrCreate(context)
    private fun pendingKind(id: String, type: String) = "health-sync:$id:$type"
    private fun chunkChanges(changes: List<JsonObject>): List<List<JsonObject>> {
        val result = mutableListOf<List<JsonObject>>(); var current = mutableListOf<JsonObject>(); var bytes = 2
        changes.forEach { change ->
            val size = change.toString().toByteArray(Charsets.UTF_8).size + 1
            if (current.isNotEmpty() && (current.size >= 100 || bytes + size > MAX_BATCH_BYTES)) { result += current; current = mutableListOf(); bytes = 2 }
            current += change; bytes += size
        }
        if (current.isNotEmpty()) result += current
        return result
    }

    private suspend fun <T> data(response: Response<ApiDataEnvelope<T>>): T = checked(response).data
    private suspend fun <T> page(response: Response<ApiPageEnvelope<T>>): ApiPageEnvelope<T> = checked(response)
    private fun <T> checked(response: Response<T>): T {
        if (!response.isSuccessful) {
            throw parseApiFailure(
                response.code(),
                response.errorBody()?.string(),
                json,
                response.headers()["Retry-After"],
            )
        }
        return response.body() ?: throw ApiFailure("SERVER_RESPONSE_INVALID", response.code())
    }

    companion object {
        const val CONSENT_POLICY = "health-connect-upload-v1"
        const val MAX_RECORD_BYTES = 524_288
        const val MAX_BATCH_BYTES = 900_000
        const val PREFS = "health_sync_installation"
        const val INSTALL_ID = "installation_id"
        val TYPES_BY_PERMISSION: Map<String, String> = mapOf(
            "STEPS" to HealthPermission.getReadPermission(StepsRecord::class),
            "HEART_RATE" to HealthPermission.getReadPermission(HeartRateRecord::class),
            "SLEEP" to HealthPermission.getReadPermission(SleepSessionRecord::class),
            "EXERCISE" to HealthPermission.getReadPermission(ExerciseSessionRecord::class),
            "WEIGHT" to HealthPermission.getReadPermission(WeightRecord::class),
            "HEIGHT" to HealthPermission.getReadPermission(HeightRecord::class),
        )
    }
}

private fun Instant.toWireNanos(): String {
    val utc = atZone(java.time.ZoneOffset.UTC)
    return "%04d-%02d-%02dT%02d:%02d:%02d.%09dZ".format(java.util.Locale.ROOT, utc.year, utc.monthValue, utc.dayOfMonth, utc.hour, utc.minute, utc.second, nano)
}
private fun JsonObject.str(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
private fun JsonObject.int(key: String): Int? = this[key]?.jsonPrimitive?.intOrNull
private fun JsonObject.long(key: String): Long? = this[key]?.jsonPrimitive?.longOrNull
