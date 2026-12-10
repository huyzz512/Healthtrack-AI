package com.healthtrackai.app.feature.healthconnect

import androidx.health.connect.client.HealthConnectClient
import com.healthtrackai.app.core.healthconnect.data.HealthSyncDevice
import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.*
import com.healthtrackai.app.feature.auth.FakeAuthRepository
import com.healthtrackai.app.feature.journals.JournalPendingStore
import com.healthtrackai.app.feature.journals.PendingJournalOperation
import java.io.IOException
import java.lang.reflect.Proxy
import java.time.Duration
import java.time.Instant
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class HealthSyncRepositoryTest {
    @Test fun emptyReadUsesOneThirtyDayWindowAndAcknowledgesBeforeCompletion() = runTest {
        val fixture = Fixture()
        val result = fixture.repository.sync(fixture.server.connection, fixture.device.granted)
        val window = fixture.server.started.single()
        assertEquals(Duration.ofDays(30), Duration.between(Instant.parse(window.text("from")), Instant.parse(window.text("to"))))
        assertFalse(Instant.parse(window.text("to")).isAfter(Instant.now()))
        assertTrue(fixture.server.uploads.single().second["changes"]!!.jsonArray.isEmpty())
        assertEquals(listOf("COMPLETE"), fixture.server.finished)
        assertFalse(result.partial)
        assertEquals(0, result.applied)
    }

    @Test fun rejectedAndStaleItemsAbortWithoutClaimingCompleteCoverage() = runTest {
        for (outcome in listOf("rejected", "stale")) {
            val fixture = Fixture()
            fixture.device.records = listOf(sourceRecord())
            fixture.server.outcome = outcome
            val result = fixture.repository.sync(fixture.server.connection, fixture.device.granted)
            assertTrue(result.partial)
            assertEquals(listOf("ABORT"), fixture.server.finished)
            assertEquals(1, result.rejected + result.stale)
        }
    }

    @Test fun lostAcknowledgementRetainsAndReplaysTheIdenticalQueuedRequest() = runTest {
        val fixture = Fixture()
        fixture.device.records = listOf(sourceRecord())
        fixture.server.loseNextResponse = true
        expectFailure<IOException> { fixture.repository.sync(fixture.server.connection, fixture.device.granted) }
        assertEquals(1, fixture.store.entries.size)
        fixture.repository.sync(fixture.server.connection, fixture.device.granted)
        assertEquals(fixture.server.uploads[0], fixture.server.uploads[1])
        assertTrue(fixture.store.entries.isEmpty())
        assertEquals(1, fixture.server.appliedIds.size)
        assertEquals(listOf("COMPLETE"), fixture.server.finished)
    }

    @Test fun revokedPermissionBlocksQueuedUploadsEvenWhenTheScreenHasOldGrants() = runTest {
        val fixture = Fixture()
        val oldGrants = fixture.device.granted
        fixture.store.enqueue("account-a", queued(version = 1))
        fixture.device.granted = emptySet()
        expectFailure<IllegalArgumentException> { fixture.repository.sync(fixture.server.connection, oldGrants) }
        assertTrue(fixture.server.uploads.isEmpty())
        assertEquals(1, fixture.store.entries.size)
    }

    @Test fun revocationDuringReadAbortsWithoutUploadingOrDeletingAbsentRecords() = runTest {
        val fixture = Fixture()
        fixture.device.beforeRead = { fixture.device.granted = emptySet() }
        expectFailure<IllegalArgumentException> { fixture.repository.sync(fixture.server.connection, fixture.device.granted) }
        assertTrue(fixture.server.uploads.isEmpty())
        assertEquals(listOf("ABORT"), fixture.server.finished)
    }

    @Test fun accountSwitchDuringReadCannotEnqueueOrSendHealthData() = runTest {
        val fixture = Fixture()
        fixture.device.beforeRead = { fixture.auth.accountId = "account-b" }
        expectFailure<IllegalStateException> { fixture.repository.sync(fixture.server.connection, fixture.device.granted) }
        assertTrue(fixture.server.uploads.isEmpty())
        assertTrue(fixture.store.entries.isEmpty())
        assertTrue(fixture.server.finished.isEmpty())
    }

    @Test fun anotherInstallationCannotReadOrFlushThisConnectionsData() = runTest {
        val fixture = Fixture()
        fixture.server.connection = JsonObject(fixture.server.connection + ("installationId" to JsonPrimitive("other-installation")))
        expectFailure<IllegalArgumentException> { fixture.repository.sync(fixture.server.connection, fixture.device.granted) }
        assertTrue(fixture.server.started.isEmpty())
        assertEquals(0, fixture.device.reads)
    }

    @Test fun accountSwitchWhileAListRequestIsInFlightDiscardsTheOldAccountsResponse() = runTest {
        val fixture = Fixture()
        fixture.auth.afterRequest = { fixture.auth.accountId = "account-b" }
        expectFailure<IllegalStateException> { fixture.repository.imported("connection", "WEIGHT") }
    }

    @Test fun cancelledReadLeavesSnapshotOpenAndDoesNotFinalizeAnEmptyRead() = runTest {
        val fixture = Fixture()
        fixture.device.beforeRead = { throw CancellationException("foreground stopped") }
        expectFailure<CancellationException> { fixture.repository.sync(fixture.server.connection, fixture.device.granted) }
        assertTrue(fixture.server.uploads.isEmpty())
        assertTrue(fixture.server.finished.isEmpty())
    }

    @Test fun staleConsentQueueIsRetainedAndNotReplayedUnderNewConsent() = runTest {
        val fixture = Fixture()
        fixture.store.enqueue("account-a", queued(version = 0))
        val result = fixture.repository.sync(fixture.server.connection, fixture.device.granted)
        assertTrue(result.partial)
        assertEquals(1, result.deferred)
        assertEquals(1, fixture.store.entries.size)
        assertTrue(fixture.server.uploads.all { it.second["connectionVersion"]?.jsonPrimitive?.int == 1 })
    }

    @Test fun concurrentSyncIsRejectedBeforeOpeningASecondSnapshot() = runTest {
        val fixture = Fixture()
        val release = CompletableDeferred<Unit>()
        fixture.device.beforeRead = { release.await() }
        val first = async { fixture.repository.sync(fixture.server.connection, fixture.device.granted) }
        runCurrent()
        expectFailure<IllegalStateException> { fixture.repository.sync(fixture.server.connection, fixture.device.granted) }
        release.complete(Unit)
        first.await()
        assertEquals(1, fixture.server.started.size)
    }

    @Test fun batchesRespectRecordLimitAndOnlyCompleteAfterAllReceipts() = runTest {
        val fixture = Fixture()
        fixture.device.records = (1..201).map { sourceRecord("source-$it") }
        val result = fixture.repository.sync(fixture.server.connection, fixture.device.granted)
        assertEquals(listOf(100, 100, 1), fixture.server.uploads.map { it.second["changes"]!!.jsonArray.size })
        assertEquals(201, result.applied)
        assertEquals(listOf("COMPLETE"), fixture.server.finished)
    }

    @Test fun serverRefusalOfDirtySnapshotIsAbortedAndShownAsPartial() = runTest {
        val fixture = Fixture()
        fixture.server.refuseCompletion = true
        val result = fixture.repository.sync(fixture.server.connection, fixture.device.granted)
        assertTrue(result.partial)
        assertEquals(listOf("COMPLETE", "ABORT"), fixture.server.finished)
    }

    @Test fun summaryValuesUseTheFlattenedContractForAllSixTypes() {
        val fixtures = listOf(
            """{"weightKg":68.125}""" to "68.125 kg",
            """{"heightCm":172.5}""" to "172.5 cm",
            """{"count":1234}""" to "1234 bước",
            """{"sampleCount":8}""" to "8 mẫu nhịp tim",
            """{"stageCount":0}""" to "0 giai đoạn giấc ngủ",
            """{"exerciseTypeCode":9999}""" to "Mã loại vận động: 9999",
        )
        fixtures.forEach { (wire, expected) -> assertEquals(expected, importedRecordValue(obj(wire))) }
    }

    @Test fun syncErrorRemainsVisibleAfterTheAutomaticStatusRefresh() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val fixture = Fixture()
            val model = HealthConnectViewModel(fixture.repository)
            advanceUntilIdle()
            fixture.server.uploadError = "HEALTH_SYNC_RATE_LIMITED"
            model.sync(fixture.server.connection)
            advanceUntilIdle()
            assertTrue(model.state.value.error!!.contains("giới hạn đồng bộ"))
            assertNull(model.state.value.message)
            assertFalse(model.state.value.syncing)
            assertEquals(1, fixture.store.entries.size)
        } finally { Dispatchers.resetMain() }
    }

    @Test fun leavingForegroundCancelsReadWithoutFurtherUploads() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val fixture = Fixture()
            val model = HealthConnectViewModel(fixture.repository)
            advanceUntilIdle()
            fixture.device.beforeRead = { awaitCancellation() }
            model.sync(fixture.server.connection)
            runCurrent()
            assertTrue(model.state.value.syncing)
            model.stop()
            advanceUntilIdle()
            assertFalse(model.state.value.syncing)
            assertTrue(fixture.server.uploads.isEmpty())
            assertTrue(fixture.server.finished.isEmpty())
        } finally { Dispatchers.resetMain() }
    }

    @Test fun importedListCanRequestTheSecondPageAndKeepsServerTotals() = runTest {
        val fixture = Fixture()
        val result = fixture.repository.imported("connection", "WEIGHT", 2)
        assertEquals(2, result.meta.page)
        assertEquals(80, result.meta.total)
        assertEquals(2, fixture.server.recordPages.single())
    }

    private class Fixture {
        val server = Server()
        val device = Device()
        val auth = SyncAuth()
        val store = Store()
        val repository = HealthSyncRepository(server.api, auth, device, store, ServerTimeProvider(), Json { ignoreUnknownKeys = true })
    }

    private class SyncAuth : FakeAuthRepository() {
        var accountId: String? = "account-a"
        var afterRequest: () -> Unit = {}
        override suspend fun currentAccountId() = accountId
        override suspend fun <T> authorizedRequest(request: suspend () -> Response<T>): Response<T> = request().also { afterRequest() }
    }

    private class Device : HealthSyncDevice {
        var granted = setOf(HealthSyncRepository.TYPES_BY_PERMISSION.getValue("WEIGHT"))
        var records = emptyList<JsonObject>()
        var beforeRead: suspend () -> Unit = {}
        var reads = 0
        override fun installationId() = "installation"
        override fun sdkStatus() = HealthConnectClient.SDK_AVAILABLE
        override suspend fun permissions() = granted
        override suspend fun read(recordType: String, from: Instant, to: Instant): List<JsonObject> {
            reads++
            beforeRead()
            return records
        }
    }

    private class Store : JournalPendingStore {
        val entries = linkedMapOf<Pair<String, String>, PendingJournalOperation>()
        override suspend fun enqueue(accountId: String, operation: PendingJournalOperation) { entries[accountId to operation.operationId] = operation }
        override suspend fun pending(accountId: String, kind: String) = entries.filter { it.key.first == accountId && it.value.kind == kind }.values.toList()
        override suspend fun pendingCount(accountId: String, kind: String) = pending(accountId, kind).size
        override suspend fun remove(accountId: String, operationId: String) { entries.remove(accountId to operationId) }
    }

    private class Server {
        var connection = obj("""{"id":"connection","installationId":"installation","version":1,"status":"ACTIVE","allowedDataTypes":["WEIGHT"]}""")
        var next = 1
        var snapshot: JsonObject? = null
        var outcome = "applied"
        var loseNextResponse = false
        var refuseCompletion = false
        var uploadError: String? = null
        val started = mutableListOf<JsonObject>()
        val finished = mutableListOf<String>()
        val uploads = mutableListOf<Pair<String, JsonObject>>()
        val recordPages = mutableListOf<Int>()
        val appliedIds = mutableSetOf<String>()
        val receipts = mutableMapOf<String, JsonObject>()
        val api = Proxy.newProxyInstance(PhaseApi::class.java.classLoader, arrayOf(PhaseApi::class.java)) { _, method, args ->
            when (method.name) {
                "syncConnections" -> Response.success(ApiPageEnvelope(listOf(connection), ApiPageMeta(1, 100, 1)))
                "syncStatus" -> success(buildJsonObject {
                    put("connection", connection)
                    put("streams", buildJsonArray { add(buildJsonObject {
                        put("recordType", "WEIGHT"); put("nextSequence", next); put("openSnapshot", snapshot ?: JsonNull)
                    }) })
                })
                "startSyncSnapshot" -> {
                    val body = args[2] as JsonObject
                    val from = Instant.parse(body.text("from")); val to = Instant.parse(body.text("to"))
                    check(from < to && Duration.between(from, to) <= Duration.ofDays(30)) { "Server rejected snapshot duration" }
                    started += body
                    snapshot = JsonObject(body + ("snapshotId" to JsonPrimitive("snapshot-${started.size}")))
                    success(snapshot!!)
                }
                "uploadSyncBatch" -> {
                    val key = args[1] as String; val body = args[2] as JsonObject
                    uploads += key to body
                    if (uploadError != null) failure(429, uploadError!!) else {
                        val receipt = receipts.getOrPut(key) {
                            check(body["sequence"]!!.jsonPrimitive.int == next)
                            val changes = body["changes"]!!.jsonArray
                            val fresh = changes.count { appliedIds.add(it.jsonObject.text("sourceRecordId")) }
                            buildJsonObject {
                                put("nextSequence", ++next)
                                put("counts", buildJsonObject {
                                    put("applied", if (outcome == "applied") fresh else 0)
                                    put("unchanged", if (outcome == "applied") changes.size - fresh else 0)
                                    put("rejected", if (outcome == "rejected") changes.size else 0)
                                    put("stale", if (outcome == "stale") changes.size else 0)
                                })
                            }
                        }
                        if (loseNextResponse) {
                            loseNextResponse = false
                            @Suppress("UNCHECKED_CAST")
                            (args.last() as Continuation<Any?>).resumeWithException(IOException("Synthetic lost acknowledgement"))
                            COROUTINE_SUSPENDED
                        } else success(receipt)
                    }
                }
                "finishSyncSnapshot" -> {
                    val body = args[3] as JsonObject; val action = body.text("action")
                    finished += action
                    if (action == "COMPLETE" && refuseCompletion) failure(422, "HEALTH_SYNC_REJECTED")
                    else { snapshot = null; success(buildJsonObject { put("state", if (action == "COMPLETE") "COMPLETED" else "ABORTED") }) }
                }
                "importedRecords" -> {
                    val number = args[2] as Int; recordPages += number
                    Response.success(ApiPageEnvelope(emptyList<JsonObject>(), ApiPageMeta(number, 50, 80)))
                }
                else -> error("Unexpected API operation ${method.name}")
            }
        } as PhaseApi
    }

    private companion object {
        fun obj(text: String) = Json.parseToJsonElement(text).jsonObject
        fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content
        fun success(value: JsonObject) = Response.success(ApiDataEnvelope(value))
        fun failure(status: Int, code: String) = Response.error<ApiDataEnvelope<JsonObject>>(
            status, """{"error":{"code":"$code","message":"synthetic","traceId":"test","details":null}}""".toResponseBody(),
        )
        fun sourceRecord(id: String = "source-record") = obj("""{"sourceRecordId":"$id","sourceApp":"test.source","sourceDeviceType":null,"sourceModifiedAt":"2026-12-08T00:00:00.000000000Z","payload":{"time":"2026-12-07T00:00:00.000000000Z","weightKg":68.125}}""")
        fun queued(version: Int) = PendingJournalOperation(
            "queued", "health-sync:connection:WEIGHT", "stable-key",
            obj("""{"connectionId":"connection","body":{"recordType":"WEIGHT","connectionVersion":$version,"sequence":1,"snapshotId":"snapshot-1","changes":[]}}"""),
        )
        suspend inline fun <reified T : Throwable> expectFailure(crossinline action: suspend () -> Unit) {
            try { action(); fail("Expected ${T::class.simpleName}") }
            catch (failure: Throwable) { assertTrue("Unexpected failure: $failure", failure is T) }
        }
    }
}
