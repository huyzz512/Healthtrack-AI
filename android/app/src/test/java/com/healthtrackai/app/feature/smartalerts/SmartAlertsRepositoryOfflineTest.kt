package com.healthtrackai.app.feature.smartalerts

import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import com.healthtrackai.app.feature.auth.AuthFailure
import com.healthtrackai.app.feature.auth.FakeAuthRepository
import com.healthtrackai.app.feature.journals.JournalPendingStore
import com.healthtrackai.app.feature.journals.PendingJournalOperation
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import retrofit2.Response

class SmartAlertsRepositoryOfflineTest {
    @Test
    fun `network unavailable from AuthRepository queues rule creation offline and replays when back online`() = runTest {
        val store = InMemoryJournalPendingStore()
        val auth = OfflineToggleAuthRepository(accountId = "user-1", offline = true)
        val api = FakeSmartAlertsApi()
        val repository = DefaultSmartAlertsRepository(api, auth, store, Json { ignoreUnknownKeys = true })

        try {
            repository.createRule(
                SmartAlertRuleCreate(
                    metric = "heartRateBpm",
                    lower = 50.0,
                    upper = 110.0,
                    policyVersion = "v1",
                    notificationsEnabled = true,
                ),
            )
            fail("Expected OPERATION_PENDING when offline")
        } catch (failure: SmartAlertsFailure) {
            assertEquals("OPERATION_PENDING", failure.code)
        }

        val queued = store.pending("user-1", "smart-alert-mutation")
        assertEquals(1, queued.size)
        assertEquals(0, api.createCalls)

        // Still offline -> replay preserves queued mutation
        try {
            repository.rules()
            fail("Expected OPERATION_PENDING while still offline")
        } catch (failure: SmartAlertsFailure) {
            assertEquals("OPERATION_PENDING", failure.code)
        }
        assertEquals(1, store.pending("user-1", "smart-alert-mutation").size)

        // Back online -> replay executes and drains store
        auth.offline = false
        val rules = repository.rules()
        assertEquals(1, api.createCalls)
        assertEquals(1, rules.size)
        assertTrue(store.pending("user-1", "smart-alert-mutation").isEmpty())
    }
}

private class OfflineToggleAuthRepository(
    private val accountId: String,
    var offline: Boolean,
) : FakeAuthRepository() {
    override suspend fun currentAccountId(): String = accountId
    override suspend fun cachedAccountId(): String = accountId
    override suspend fun <T> authorizedRequest(request: suspend () -> Response<T>): Response<T> {
        if (offline) throw AuthFailure("NETWORK_UNAVAILABLE")
        return request()
    }
}

private class InMemoryJournalPendingStore : JournalPendingStore {
    private val items = mutableMapOf<String, MutableList<PendingJournalOperation>>()

    override suspend fun enqueue(accountId: String, operation: PendingJournalOperation) {
        items.getOrPut(accountId) { mutableListOf() }.add(operation)
    }

    override suspend fun pending(accountId: String, kind: String): List<PendingJournalOperation> =
        items[accountId].orEmpty().filter { it.kind == kind }

    override suspend fun remove(accountId: String, operationId: String) {
        items[accountId]?.removeAll { it.operationId == operationId }
    }

    override suspend fun pendingCount(accountId: String, kind: String): Int = pending(accountId, kind).size
}

private class FakeSmartAlertsApi : SmartAlertsApi {
    var createCalls = 0
    private val sampleRule = SmartAlertRuleDto(
        id = "rule-1",
        metric = "heartRateBpm",
        lower = 50.0,
        upper = 110.0,
        unit = "bpm",
        sourceType = "USER_INPUT",
        enabled = true,
        notificationsEnabled = true,
        policyVersion = "v1",
        version = 1,
        effectiveAt = "2026-12-20T00:00:00Z",
        createdAt = "2026-12-20T00:00:00Z",
        updatedAt = "2026-12-20T00:00:00Z",
    )

    override suspend fun options(): Response<ApiDataEnvelope<SmartAlertOptionsDto>> = unused()
    override suspend fun rules(): Response<ApiDataEnvelope<List<SmartAlertRuleDto>>> =
        Response.success(ApiDataEnvelope(listOf(sampleRule)))
    override suspend fun createRule(idempotencyKey: String, request: JsonObject): Response<ApiDataEnvelope<SmartAlertRuleDto>> {
        createCalls += 1
        return Response.success(ApiDataEnvelope(sampleRule))
    }
    override suspend fun updateRule(id: String, idempotencyKey: String, request: JsonObject): Response<ApiDataEnvelope<SmartAlertRuleDto>> = unused()
    override suspend fun deleteRule(id: String, idempotencyKey: String, request: JsonObject): Response<Unit> = unused()
    override suspend fun alerts(page: Int, pageSize: Int, status: String?, validity: String?): Response<ApiPageEnvelope<SmartAlertDto>> = unused()
    override suspend fun alert(id: String): Response<ApiDataEnvelope<SmartAlertDto>> = unused()
    override suspend fun updateAlert(id: String, idempotencyKey: String, request: JsonObject): Response<ApiDataEnvelope<SmartAlertDto>> = unused()

    private fun <T> unused(): Response<T> = Response.error(501, "unused".toResponseBody())
}
