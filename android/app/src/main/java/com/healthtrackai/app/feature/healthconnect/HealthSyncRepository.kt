package com.healthtrackai.app.feature.healthconnect

import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.*
import com.healthtrackai.app.core.healthconnect.data.HealthSyncDevice
import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiFailure
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import com.healthtrackai.app.core.network.contract.PhaseApi
import com.healthtrackai.app.core.network.contract.parseApiFailure
import com.healthtrackai.app.feature.auth.AuthRepository
import com.healthtrackai.app.feature.journals.JournalPendingStore
import com.healthtrackai.app.feature.journals.PendingJournalOperation
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.json.*
import retrofit2.Response

data class HealthSyncState(
    val available: Boolean = false,
    val providerMessage: String = "",
    val connections: List<JsonObject> = emptyList(),
    val permissions: Set<String> = emptySet(),
    val records: List<JsonObject> = emptyList(),
    val selectedType: String = "WEIGHT",
    val installationId: String = "",
    val recordPage: Int = 1,
    val recordTotal: Int = 0,
    val recordsLoading: Boolean = false,
    val loading: Boolean = true,
    val syncing: Boolean = false,
    val error: String? = null,
    val message: String? = null,
)

data class HealthSyncResult(
    val applied: Int = 0,
    val unchanged: Int = 0,
    val rejected: Int = 0,
    val stale: Int = 0,
    val deferred: Int = 0,
    val incomplete: Boolean = false,
) {
    val partial: Boolean get() = incomplete || rejected > 0 || stale > 0 || deferred > 0
    operator fun plus(other: HealthSyncResult) = HealthSyncResult(
        applied + other.applied, unchanged + other.unchanged, rejected + other.rejected,
        stale + other.stale, deferred + other.deferred, incomplete || other.incomplete,
    )
}

@Singleton
class HealthSyncRepository @Inject constructor(
    private val api: PhaseApi,
    private val auth: AuthRepository,
    private val device: HealthSyncDevice,
    private val pending: JournalPendingStore,
    private val serverTime: ServerTimeProvider,
    private val json: Json,
) {
    private val syncMutex = Mutex()
    suspend fun permissions(): Set<String> = device.permissions()
    fun sdkStatus(): Int = device.sdkStatus()
    fun installationId(): String = device.installationId()
    suspend fun connections(): List<JsonObject> {
        val accountId = account()
        val output = mutableListOf<JsonObject>()
        var number = 1
        do {
            val result = page(request(accountId) { api.syncConnections(page = number, pageSize = 100) })
            output += result.data
            if (output.size >= result.meta.total) return output
            check(result.data.isNotEmpty() && number < 1000) { "Không tải đủ danh sách kết nối. Hãy thử lại." }
            number++
        } while (true)
    }
    suspend fun createConnection(granted: Set<String>, selectedTypes: Set<String>): JsonObject {
        val accountId = account()
        val live = device.permissions()
        val types = TYPES_BY_PERMISSION.filter { (type, permission) -> type in selectedTypes && permission in granted && permission in live }.keys
        require(types.isNotEmpty()) { "Cấp quyền ít nhất một loại dữ liệu trước khi kết nối máy chủ." }
        val body = buildJsonObject {
            put("installationId", installationId()); put("allowedDataTypes", JsonArray(types.map(::JsonPrimitive)))
            put("consentPolicyVersion", CONSENT_POLICY)
        }
        val key = UUID.randomUUID().toString()
        return data(request(accountId) { api.createSyncConnection(key, body) })
    }

    suspend fun disconnect(connection: JsonObject): JsonObject {
        val accountId = account()
        val id = connection.str("id") ?: error("Thiếu mã kết nối.")
        val version = connection.int("version") ?: error("Thiếu phiên bản kết nối.")
        val key = UUID.randomUUID().toString()
        return data(request(accountId) { api.updateSyncConnection(id, key, buildJsonObject { put("expectedVersion", version); put("status", "DISCONNECTED") }) })
    }

    suspend fun reconnect(connection: JsonObject, granted: Set<String>, selectedTypes: Set<String>): JsonObject {
        val accountId = account()
        requireLocal(connection)
        val id = connection.str("id") ?: error("Thiếu mã kết nối.")
        val version = connection.int("version") ?: error("Thiếu phiên bản kết nối.")
        val live = device.permissions()
        val types = TYPES_BY_PERMISSION.filter { (type, permission) -> type in selectedTypes && permission in granted && permission in live }.keys.toSet()
        require(types.isNotEmpty()) { "Cấp quyền ít nhất một loại dữ liệu trước khi kết nối lại." }
        val key = UUID.randomUUID().toString()
        return data(request(accountId) { api.updateSyncConnection(id, key, buildJsonObject {
            put("expectedVersion", version); put("status", "ACTIVE"); put("allowedDataTypes", JsonArray(types.map(::JsonPrimitive)))
        }) })
    }

    suspend fun imported(connectionId: String, recordType: String, number: Int = 1): ApiPageEnvelope<JsonObject> =
        page(request(account()) { api.importedRecords(connectionId, recordType, page = number, pageSize = 50) })

    suspend fun sync(connection: JsonObject, granted: Set<String>): HealthSyncResult {
        check(syncMutex.tryLock()) { "Một lượt đồng bộ đang chạy. Vui lòng đợi." }
        try {
            return syncLocked(connection, granted)
        } finally {
            syncMutex.unlock()
        }
    }

    private suspend fun syncLocked(connection: JsonObject, granted: Set<String>): HealthSyncResult {
        val accountId = account()
        requireLocal(connection)
        require(connection.str("status") == "ACTIVE") { "Kết nối đã ngắt. Hãy kết nối lại trước khi đồng bộ." }
        val id = connection.str("id") ?: error("Thiếu mã kết nối.")
        val allowed = connection["allowedDataTypes"]?.jsonArray.orEmpty().mapNotNull { it.jsonPrimitive.contentOrNull }.toSet()
        val live = device.permissions()
        val permitted = allowed.filter { type -> TYPES_BY_PERMISSION[type]?.let { it in granted && it in live } == true }
        require(permitted.isNotEmpty()) { "Quyền thiết bị đã bị thu hồi. Cấp lại quyền rồi thử đồng bộ." }
        var result = HealthSyncResult(incomplete = permitted.size != allowed.size)
        permitted.forEach { recordType ->
            requirePermission(recordType)
            var status = data(request(accountId) { api.syncStatus(id) })
            val current = status["connection"]?.jsonObject ?: error("Thiếu trạng thái kết nối.")
            requireLocal(current)
            val version = current.int("version") ?: error("Thiếu phiên bản kết nối.")
            require(version == connection.int("version")) { "Phạm vi đồng ý đã thay đổi. Hãy tải lại trước khi đồng bộ." }
            val replay = retryQueuedBatches(accountId, id, recordType, version)
            result += replay
            status = data(request(accountId) { api.syncStatus(id) })
            val stream = stream(status, recordType)
            val open = stream["openSnapshot"]?.let { runCatching { it.jsonObject }.getOrNull() }
            // One clock reading is essential: two now() calls exceed the server's 30-day limit.
            val to = open?.str("to")?.let(Instant::parse) ?: serverTime.now()
            val from = open?.str("from")?.let(Instant::parse) ?: to.minus(30, ChronoUnit.DAYS)
            val startKey = UUID.randomUUID().toString()
            val snapshotId = open?.str("snapshotId") ?: data(request(accountId) {
                api.startSyncSnapshot(id, startKey, buildJsonObject {
                    put("recordType", recordType); put("connectionVersion", version); put("from", from.toWireNanos()); put("to", to.toWireNanos())
                })
            }).str("snapshotId") ?: error("Máy chủ không trả mã snapshot.")
            val records = try {
                requirePermission(recordType)
                device.read(recordType, from, to).also {
                    requireAccount(accountId)
                    requirePermission(recordType)
                    check(it.size <= 100_000) { "Quá nhiều bản ghi. Lượt đồng bộ chưa hoàn tất." }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                runCatching {
                    val currentStatus = data(request(accountId) { api.syncStatus(id) })
                    finish(accountId, id, snapshotId, version, stream(currentStatus, recordType).long("nextSequence") ?: 1L, "ABORT", 0)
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
            val afterPending = data(request(accountId) { api.syncStatus(id) })
            val refreshedStream = stream(afterPending, recordType)
            var sequence = refreshedStream.long("nextSequence") ?: 1L
            var partial = replay.rejected > 0 || replay.stale > 0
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
                requireAccount(accountId)
                requirePermission(recordType)
                pending.enqueue(accountId, operation)
                val receipt = data(request(accountId) { requirePermission(recordType); api.uploadSyncBatch(id, operation.idempotencyKey, body) })
                pending.remove(accountId, operation.operationId)
                sequence = receipt.long("nextSequence") ?: (sequence + 1)
                val outcomes = outcomes(receipt)
                result += outcomes
                partial = partial || outcomes.rejected > 0 || outcomes.stale > 0
            }
            requirePermission(recordType)
            try {
                finish(accountId, id, snapshotId, version, sequence, if (partial) "ABORT" else "COMPLETE", records.size)
            } catch (failure: ApiFailure) {
                // An earlier acknowledged page may have rejected items before process death.
                // The server remains authoritative; never force completion or absence deletion.
                if (partial || failure.code != "HEALTH_SYNC_REJECTED") throw failure
                finish(accountId, id, snapshotId, version, sequence, "ABORT", records.size)
                partial = true
            }
            result = result.copy(incomplete = result.incomplete || partial)
        }
        return result
    }

    private suspend fun retryQueuedBatches(accountId: String, connectionId: String, type: String, version: Int): HealthSyncResult {
        var result = HealthSyncResult()
        val kind = pendingKind(connectionId, type)
        pending.pending(accountId, kind).forEach { operation ->
            val target = operation.payload.str("connectionId") ?: return@forEach
            if (target != connectionId) return@forEach
            val body = operation.payload["body"]?.jsonObject ?: return@forEach
            // Consent changes fence old work. Retain it encrypted; never send it under new consent.
            if (body.int("connectionVersion") != version) {
                result += HealthSyncResult(deferred = 1)
                return@forEach
            }
            val receipt = data(request(accountId) { requirePermission(type); api.uploadSyncBatch(connectionId, operation.idempotencyKey, body) })
            result += outcomes(receipt)
            pending.remove(accountId, operation.operationId)
        }
        return result
    }

    private suspend fun account(): String = auth.currentAccountId() ?: error("Đăng nhập để đồng bộ Health Connect.")
    private suspend fun requireAccount(expected: String) {
        check(auth.currentAccountId() == expected) { "Tài khoản đã thay đổi. Hãy mở lại Health Connect." }
    }
    private fun requireLocal(connection: JsonObject) {
        require(connection.str("installationId") == installationId()) {
            "Kết nối thuộc lần cài đặt khác. Ngắt kết nối cũ và xác nhận kết nối mới trên điện thoại này."
        }
    }
    private suspend fun requirePermission(type: String) {
        require(TYPES_BY_PERMISSION[type] in device.permissions()) { "Quyền đọc đã bị thu hồi. Cấp lại quyền rồi đồng bộ lại." }
    }
    private suspend fun <T> request(accountId: String, action: suspend () -> Response<T>): Response<T> {
        requireAccount(accountId)
        val response = auth.authorizedRequest { requireAccount(accountId); action() }
        requireAccount(accountId)
        return response
    }
    private fun stream(status: JsonObject, type: String): JsonObject =
        status["streams"]?.jsonArray?.firstOrNull { it.jsonObject.str("recordType") == type }?.jsonObject
            ?: error("Thiếu trạng thái đồng bộ $type.")
    private fun outcomes(receipt: JsonObject): HealthSyncResult {
        val counts = receipt["counts"]?.jsonObject ?: error("Thiếu kết quả đồng bộ.")
        return HealthSyncResult(
            applied = counts.int("applied") ?: 0, unchanged = counts.int("unchanged") ?: 0,
            rejected = counts.int("rejected") ?: 0, stale = counts.int("stale") ?: 0,
        )
    }
    private suspend fun finish(accountId: String, id: String, snapshot: String, version: Int, sequence: Long, action: String, count: Int) {
        val key = UUID.randomUUID().toString()
        data(request(accountId) { api.finishSyncSnapshot(id, snapshot, key, buildJsonObject {
            put("connectionVersion", version); put("expectedNextSequence", sequence)
            put("action", action); put("observedRecordCount", count)
        }) })
    }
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
