package com.healthtrackai.app.feature.nutrition

import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageMeta
import com.healthtrackai.app.feature.auth.FakeAuthRepository
import com.healthtrackai.app.feature.journals.JournalPendingStore
import com.healthtrackai.app.feature.journals.PendingJournalOperation
import java.io.IOException
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class NutritionRepositoryTest {
    @Test
    fun summaryAcceptsCanonicalizedZoneAndExactMealOrder() = runTest {
        val api = FakeNutritionApi().apply {
            summaryDto = FoodSummaryDto(
                date = "2026-11-30",
                timezone = "Asia/Ho_Chi_Minh",
                totalCaloriesKcal = BigDecimal("210.25"),
                entryCount = 1,
                meals = listOf(
                    FoodMealTotalDto("BREAKFAST", BigDecimal.ZERO, 0),
                    FoodMealTotalDto("LUNCH", BigDecimal("210.25"), 1),
                    FoodMealTotalDto("DINNER", BigDecimal.ZERO, 0),
                    FoodMealTotalDto("SNACK", BigDecimal.ZERO, 0),
                ),
            )
        }
        val repository = repository(api)

        val summary = repository.summary(LocalDate.of(2026, 11, 30), "Asia/Saigon")

        assertEquals("Asia/Ho_Chi_Minh", summary.timezone)
        assertEquals(BigDecimal("210.25"), summary.totalCaloriesKcal)
        assertEquals("Asia/Saigon", api.lastSummaryTimezone)
    }

    @Test
    fun invalidFoodInputsMapToNutritionEntryInvalidBeforeCallingApi() = runTest {
        val api = FakeNutritionApi()
        val repository = repository(api)
        val validTime = Instant.now().minusSeconds(60).truncatedTo(ChronoUnit.MILLIS).toString()

        val invalidRequests = listOf(
            FoodEntryCreateRequest("   ", BigDecimal("1"), "G", BigDecimal("100"), "LUNCH", validTime),
            FoodEntryCreateRequest("Cơm", BigDecimal("0"), "G", BigDecimal("100"), "LUNCH", validTime),
            FoodEntryCreateRequest("Cơm", BigDecimal("1.234"), "G", BigDecimal("100"), "LUNCH", validTime),
            FoodEntryCreateRequest("Cơm", BigDecimal("1"), "CUP", BigDecimal("100"), "LUNCH", validTime),
            FoodEntryCreateRequest("Cơm", BigDecimal("1"), "G", BigDecimal("-1"), "LUNCH", validTime),
            FoodEntryCreateRequest("Cơm", BigDecimal("1"), "G", BigDecimal("100"), "BRUNCH", validTime),
            FoodEntryCreateRequest(
                "Cơm",
                BigDecimal("1"),
                "G",
                BigDecimal("100"),
                "LUNCH",
                Instant.now().plusSeconds(3600).truncatedTo(ChronoUnit.MILLIS).toString(),
            ),
        )

        invalidRequests.forEach { request ->
            val failure = try {
                repository.create(IDEMPOTENCY_KEY, request)
                error("Expected invalid food request to fail")
            } catch (failure: NutritionFailure) {
                failure
            }
            assertEquals("NUTRITION_ENTRY_INVALID", failure.code)
        }
        assertTrue(api.createCalls.isEmpty())
    }

    @Test
    fun serverNutritionEntryInvalidErrorMapsToNutritionFailure() = runTest {
        val api = FakeNutritionApi().apply {
            createResponse = Response.error(
                422,
                """
                {
                  "error": {
                    "code": "NUTRITION_ENTRY_INVALID",
                    "message": "Invalid",
                    "details": null,
                    "traceId": "trace-food-422"
                  }
                }
                """.trimIndent().toResponseBody(),
            )
        }
        val store = FakeJournalPendingStore()
        val repository = repository(api, store)
        val request = validFoodCreateRequest()

        val failure = try {
            repository.create(IDEMPOTENCY_KEY, request)
            error("Expected 422 NUTRITION_ENTRY_INVALID")
        } catch (failure: NutritionFailure) {
            failure
        }

        assertEquals("NUTRITION_ENTRY_INVALID", failure.code)
        assertEquals(422, failure.httpStatus)
        assertEquals(0, store.pendingCount(ACCOUNT_ID, "FOOD_CREATE"))
    }

    @Test
    fun offlineCreateQueuesWithIdempotencyKeyAndReplaysExactPayload() = runTest {
        val api = FakeNutritionApi().apply { throwIoOnCreateOnce = true }
        val store = FakeJournalPendingStore()
        val repository = repository(api, store)
        val capturedAt = Instant.now().minusSeconds(120).truncatedTo(ChronoUnit.MILLIS).toString()
        val request = validFoodCreateRequest(consumedAt = capturedAt)

        val pendingFailure = try {
            repository.create(IDEMPOTENCY_KEY, request)
            error("Expected OPERATION_PENDING")
        } catch (failure: NutritionFailure) {
            failure
        }

        assertEquals("OPERATION_PENDING", pendingFailure.code)
        assertEquals(1, repository.pendingCreateCount())

        repository.retryPendingCreates()

        assertEquals(0, repository.pendingCreateCount())
        assertEquals(2, api.createCalls.size)
        assertEquals(IDEMPOTENCY_KEY, api.createCalls[1].first)
        assertEquals(capturedAt, api.createCalls[1].second.consumedAt)
        assertEquals(BigDecimal("210.25"), api.createCalls[1].second.caloriesKcal)
    }

    @Test
    fun updateAndDeleteSendExpectedVersionAndPreserveLegacyReadUnits() = runTest {
        val api = FakeNutritionApi().apply {
            legacyReadEntry = foodEntry(portionUnit = "BOWL")
        }
        val repository = repository(api)

        val read = repository.get(ENTRY_ID)
        assertEquals("BOWL", read.portionUnit)

        val patch = FoodEntryPatchRequest(
            expectedVersion = 3,
            foodName = "Phở bò",
            portion = BigDecimal("1.5"),
            portionUnit = "SERVING",
            caloriesKcal = BigDecimal("420.00"),
            mealType = "BREAKFAST",
            consumedAt = Instant.now().minusSeconds(60).truncatedTo(ChronoUnit.MILLIS).toString(),
        )
        repository.update(ENTRY_ID, patch)
        repository.delete(ENTRY_ID, expectedVersion = 4)

        assertEquals(3, api.lastPatchRequest?.expectedVersion)
        assertEquals(4, api.lastDeleteRequest?.expectedVersion)
    }

    @Test
    fun listRejectsMixedDateAndUtcRangeFilters() = runTest {
        val api = FakeNutritionApi()
        val repository = repository(api)

        val failure = try {
            repository.list(
                FoodEntriesQuery(
                    date = "2026-11-30",
                    timezone = "Asia/Ho_Chi_Minh",
                    from = "2026-11-30T00:00:00Z",
                ),
            )
            error("Expected VALIDATION_FAILED")
        } catch (failure: NutritionFailure) {
            failure
        }

        assertEquals("VALIDATION_FAILED", failure.code)
        assertNull(api.lastListMealType)
    }

    private fun repository(
        api: FakeNutritionApi,
        store: FakeJournalPendingStore = FakeJournalPendingStore(),
    ) = DefaultNutritionRepository(
        api = api,
        authRepository = object : FakeAuthRepository() {
            override suspend fun currentAccountId(): String = ACCOUNT_ID
            override suspend fun <T> authorizedRequest(request: suspend () -> Response<T>): Response<T> = request()
        },
        journalPendingStore = store,
        json = Json { ignoreUnknownKeys = true },
        serverTimeProvider = ServerTimeProvider(),
    )

    private fun validFoodCreateRequest(
        consumedAt: String = Instant.now().minusSeconds(60).truncatedTo(ChronoUnit.MILLIS).toString(),
    ) = FoodEntryCreateRequest(
        foodName = "Synthetic rice",
        portion = BigDecimal("1.5"),
        portionUnit = "SERVING",
        caloriesKcal = BigDecimal("210.25"),
        mealType = "LUNCH",
        consumedAt = consumedAt,
    )

    private class FakeNutritionApi : NutritionApi {
        var throwIoOnCreateOnce = false
        var createResponse: Response<ApiDataEnvelope<FoodEntryDto>>? = null
        var summaryDto: FoodSummaryDto? = null
        var legacyReadEntry: FoodEntryDto? = null
        var lastSummaryTimezone: String? = null
        var lastListMealType: String? = null
        var lastPatchRequest: FoodEntryPatchRequest? = null
        var lastDeleteRequest: FoodEntryVersionRequest? = null
        val createCalls = mutableListOf<Pair<String, FoodEntryCreateRequest>>()

        override suspend fun list(
            page: Int,
            pageSize: Int,
            date: String?,
            timezone: String?,
            from: String?,
            to: String?,
            mealType: String?,
        ): Response<ApiPageEnvelope<FoodEntryDto>> {
            lastListMealType = mealType
            return Response.success(ApiPageEnvelope(emptyList(), ApiPageMeta(page, pageSize, 0)))
        }

        override suspend fun create(
            idempotencyKey: String,
            request: FoodEntryCreateRequest,
        ): Response<ApiDataEnvelope<FoodEntryDto>> {
            createCalls += idempotencyKey to request
            if (throwIoOnCreateOnce) {
                throwIoOnCreateOnce = false
                throw IOException("offline")
            }
            return createResponse ?: Response.success(
                201,
                ApiDataEnvelope(
                    foodEntry(
                        consumedAt = request.consumedAt,
                        portionUnit = request.portionUnit,
                        caloriesKcal = request.caloriesKcal,
                    ),
                ),
            )
        }

        override suspend fun summary(date: String, timezone: String): Response<ApiDataEnvelope<FoodSummaryDto>> {
            lastSummaryTimezone = timezone
            val dto = summaryDto ?: FoodSummaryDto(
                date = date,
                timezone = timezone,
                totalCaloriesKcal = BigDecimal.ZERO,
                entryCount = 0,
                meals = listOf("BREAKFAST", "LUNCH", "DINNER", "SNACK").map {
                    FoodMealTotalDto(it, BigDecimal.ZERO, 0)
                },
            )
            return Response.success(ApiDataEnvelope(dto))
        }

        override suspend fun get(id: String): Response<ApiDataEnvelope<FoodEntryDto>> =
            Response.success(ApiDataEnvelope(legacyReadEntry ?: foodEntry(id = id)))

        override suspend fun update(id: String, request: FoodEntryPatchRequest): Response<ApiDataEnvelope<FoodEntryDto>> {
            lastPatchRequest = request
            return Response.success(
                ApiDataEnvelope(
                    foodEntry(
                        id = id,
                        version = request.expectedVersion + 1,
                        portionUnit = request.portionUnit,
                        caloriesKcal = request.caloriesKcal,
                    ),
                ),
            )
        }

        override suspend fun delete(id: String, expectedVersion: FoodEntryVersionRequest): Response<Unit> {
            lastDeleteRequest = expectedVersion
            return Response.success(204, Unit)
        }
    }

    private companion object {
        const val ACCOUNT_ID = "account-1"
        const val IDEMPOTENCY_KEY = "73c08fb1-dc84-4c21-8ad5-6e970afd632b"
        const val ENTRY_ID = "50000000-0000-4000-8000-000000000001"
    }
}

internal class FakeJournalPendingStore : JournalPendingStore {
    private val operations = linkedMapOf<Pair<String, String>, PendingJournalOperation>()

    override suspend fun enqueue(accountId: String, operation: PendingJournalOperation) {
        operations[accountId to operation.operationId] = operation
    }

    override suspend fun pending(accountId: String, kind: String): List<PendingJournalOperation> =
        operations.values.filter { it.kind == kind }

    override suspend fun pendingCount(accountId: String, kind: String): Int =
        operations.entries.count { (key, op) -> key.first == accountId && op.kind == kind }

    override suspend fun remove(accountId: String, operationId: String) {
        operations.remove(accountId to operationId)
    }
}

internal fun foodEntry(
    id: String = "50000000-0000-4000-8000-000000000001",
    version: Int = 1,
    foodName: String = "Synthetic rice",
    portion: BigDecimal = BigDecimal("1.5"),
    portionUnit: String = "SERVING",
    caloriesKcal: BigDecimal = BigDecimal("210.25"),
    mealType: String = "LUNCH",
    consumedAt: String = "2026-11-30T05:00:00.000Z",
) = FoodEntryDto(
    id = id,
    version = version,
    createdAt = "2026-11-30T06:00:00.000Z",
    updatedAt = "2026-11-30T06:00:00.000Z",
    foodName = foodName,
    portion = portion,
    portionUnit = portionUnit,
    caloriesKcal = caloriesKcal,
    mealType = mealType,
    consumedAt = consumedAt,
)
