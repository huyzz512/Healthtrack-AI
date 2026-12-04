package com.healthtrackai.app.feature.reminders

import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageMeta
import com.healthtrackai.app.feature.auth.FakeAuthRepository
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import retrofit2.Response

class RemindersRepositoryTest {
    @Test
    fun offlineWaterCreateRemainsQueuedAndRetriesWithOriginalKey() = runTest {
        val api = FakeRemindersApi().apply { failCreateWater = true }
        val store = FakeReminderStore()
        val repository = repository(api, store)
        val key = "a18b9030-9538-4a2d-a984-6dca5c42e961"
        val request = WaterIntakeCreateRequest(250, "2026-12-04T08:00:00Z")

        expectFailure("OPERATION_PENDING") { repository.createWaterIntake(key, request) }
        assertEquals(1, repository.pendingOperationCount())
        api.failCreateWater = false
        repository.retryPendingOperations()

        assertEquals(key, api.lastWaterKey)
        assertEquals(request, api.lastWaterRequest)
        assertEquals(0, repository.pendingOperationCount())
    }

    @Test
    fun versionConflictIsSurfacedAndRemovedFromRetryQueue() = runTest {
        val api = FakeRemindersApi().apply {
            updateWaterResponse = Response.error(409, "".toResponseBody())
        }
        val store = FakeReminderStore()
        val repository = repository(api, store)

        expectFailure("VERSION_CONFLICT") {
            repository.updateWaterIntake("intake-1", WaterIntakePatchRequest(expectedVersion = 2, amountMl = 300))
        }

        assertEquals(0, repository.pendingOperationCount())
    }

    private fun repository(api: FakeRemindersApi, store: FakeReminderStore) = DefaultRemindersRepository(
        api = api,
        authRepository = object : FakeAuthRepository() {
            override suspend fun currentAccountId(): String = "account-1"
            override suspend fun <T> authorizedRequest(request: suspend () -> Response<T>): Response<T> = request()
        },
        localStore = store,
        json = Json { ignoreUnknownKeys = true },
        serverTimeProvider = ServerTimeProvider(),
    )

    private suspend fun expectFailure(expectedCode: String, action: suspend () -> Unit) {
        try {
            action()
            fail("Expected $expectedCode")
        } catch (failure: RemindersFailure) {
            assertEquals(expectedCode, failure.code)
        }
    }
}

private class FakeReminderStore : ReminderLocalStore {
    private val queued = linkedMapOf<Pair<String, String>, PendingReminderCall>()
    private val reminders = mutableMapOf<Pair<String, String>, ReminderDto>()

    override suspend fun cacheReminder(accountId: String, reminder: ReminderDto) {
        reminders[accountId to reminder.id] = reminder
    }

    override suspend fun cachedReminders(accountId: String): List<ReminderDto> =
        reminders.filterKeys { it.first == accountId }.values.toList()

    override suspend fun cachedAccountIds(): List<String> = reminders.keys.map { it.first }.distinct()
    override suspend fun cachedReminder(accountId: String, reminderId: String) = reminders[accountId to reminderId]
    override suspend fun replaceCachedReminders(accountId: String, reminders: List<ReminderDto>) {
        this.reminders.keys.removeAll { it.first == accountId }
        reminders.forEach { cacheReminder(accountId, it) }
    }
    override suspend fun removeReminder(accountId: String, reminderId: String) {
        reminders.remove(accountId to reminderId)
    }
    override suspend fun enqueue(accountId: String, call: PendingReminderCall) {
        queued[accountId to call.operationId] = call
    }
    override suspend fun pending(accountId: String): List<PendingReminderCall> =
        queued.filterKeys { it.first == accountId }.values.toList()
    override suspend fun pendingOperationCount(accountId: String): Int = pending(accountId).size
    override suspend fun removePending(accountId: String, operationId: String) {
        queued.remove(accountId to operationId)
    }
}

private class FakeRemindersApi : RemindersApi {
    var failCreateWater = false
    var lastWaterKey: String? = null
    var lastWaterRequest: WaterIntakeCreateRequest? = null
    var updateWaterResponse: Response<ApiDataEnvelope<WaterIntakeDto>> =
        Response.success(ApiDataEnvelope(waterIntake()))

    override suspend fun listReminders(type: String?, status: String?, page: Int, pageSize: Int) =
        Response.success(ApiPageEnvelope(emptyList<ReminderDto>(), ApiPageMeta(page, pageSize, 0)))
    override suspend fun createReminder(idempotencyKey: String, request: ReminderCreateRequest) =
        Response.success(ApiDataEnvelope(reminder()))
    override suspend fun getReminder(id: String) = Response.success(ApiDataEnvelope(reminder(id)))
    override suspend fun updateReminder(id: String, request: kotlinx.serialization.json.JsonObject) =
        Response.success(ApiDataEnvelope(reminder(id)))
    override suspend fun deleteReminder(id: String, request: ExpectedVersionRequest) = Response.success(Unit)
    override suspend fun reportOccurrence(id: String, request: OccurrenceReportRequest) =
        Response.success(ApiDataEnvelope(occurrence(id, request)))
    override suspend fun listOccurrences(
        reminderId: String?, type: String?, status: String?, from: String?, to: String?, page: Int, pageSize: Int,
    ) = Response.success(ApiPageEnvelope(emptyList<ReminderOccurrenceDto>(), ApiPageMeta(page, pageSize, 0)))
    override suspend fun listWaterIntakes(from: String?, to: String?, page: Int, pageSize: Int) =
        Response.success(ApiPageEnvelope(emptyList<WaterIntakeDto>(), ApiPageMeta(page, pageSize, 0)))
    override suspend fun createWaterIntake(idempotencyKey: String, request: WaterIntakeCreateRequest): Response<ApiDataEnvelope<WaterIntakeDto>> {
        lastWaterKey = idempotencyKey
        lastWaterRequest = request
        return if (failCreateWater) Response.error(503, "".toResponseBody())
        else Response.success(ApiDataEnvelope(waterIntake()))
    }
    override suspend fun getWaterIntake(id: String) = Response.success(ApiDataEnvelope(waterIntake(id)))
    override suspend fun updateWaterIntake(id: String, request: WaterIntakePatchRequest) = updateWaterResponse
    override suspend fun deleteWaterIntake(id: String, request: ExpectedVersionRequest) = Response.success(Unit)
    override suspend fun waterSummary(date: String, timezone: String, reminderId: String?) =
        Response.success(ApiDataEnvelope(WaterSummaryDto(date, timezone, 0, 0)))
}

private fun reminder(id: String = "reminder-1") = ReminderDto(
    id = id, type = "WATER", title = "Water", timezone = "UTC", status = "ACTIVE", version = 1,
    requiresReview = false, createdAt = "2026-12-04T00:00:00Z", updatedAt = "2026-12-04T00:00:00Z",
)

private fun waterIntake(id: String = "intake-1") = WaterIntakeDto(
    id = id, amountMl = 250, consumedAt = "2026-12-04T08:00:00Z", version = 1,
    createdAt = "2026-12-04T08:00:00Z", updatedAt = "2026-12-04T08:00:00Z",
)

private fun occurrence(id: String, request: OccurrenceReportRequest) = ReminderOccurrenceDto(
    id = "occurrence-1", reminderId = id, reminderVersion = request.reminderVersion,
    scheduledAt = request.scheduledAt, status = request.status, actedAt = request.actedAt,
    createdAt = request.actedAt,
)
