package com.healthtrackai.app.feature.mood

import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageMeta
import com.healthtrackai.app.feature.auth.FakeAuthRepository
import com.healthtrackai.app.feature.nutrition.FakeJournalPendingStore
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class MoodRepositoryTest {
    @Test
    fun offlineCreatePreservesCapturedRecordedAtAndIdempotencyKeyAcrossRetries() = runTest {
        val api = FakeMoodApi().apply { throwIoOnCreateOnce = true }
        val store = FakeJournalPendingStore()
        val repository = repository(api, store)
        val capturedAt = Instant.now().minusSeconds(300).truncatedTo(ChronoUnit.MILLIS).toString()

        val failure = try {
            repository.create(
                IDEMPOTENCY_KEY,
                MoodEntryCreateRequest(mood = "STRESSED", note = "  Áp lực công việc  ", recordedAt = capturedAt),
            )
            error("Expected OPERATION_PENDING")
        } catch (failure: MoodFailure) {
            failure
        }

        assertEquals("OPERATION_PENDING", failure.code)
        assertEquals(1, repository.pendingCreateCount())

        repository.retryPendingCreates()

        assertEquals(0, repository.pendingCreateCount())
        assertEquals(2, api.createCalls.size)
        assertEquals(IDEMPOTENCY_KEY, api.createCalls[1].first)
        assertEquals(capturedAt, api.createCalls[1].second.recordedAt)
        assertEquals("Áp lực công việc", api.createCalls[1].second.note)
    }

    @Test
    fun invalidMoodOrFutureRecordedAtMapsToMoodEntryInvalidBeforeNetwork() = runTest {
        val api = FakeMoodApi()
        val repository = repository(api)
        val validTime = Instant.now().minusSeconds(30).truncatedTo(ChronoUnit.MILLIS).toString()
        val futureTime = Instant.now().plusSeconds(3600).truncatedTo(ChronoUnit.MILLIS).toString()

        val invalidRequests = listOf(
            MoodEntryCreateRequest(mood = "ECSTATIC", note = null, recordedAt = validTime),
            MoodEntryCreateRequest(mood = "HAPPY", note = "x".repeat(1001), recordedAt = validTime),
            MoodEntryCreateRequest(mood = "HAPPY", note = null, recordedAt = futureTime),
        )

        invalidRequests.forEach { request ->
            val failure = try {
                repository.create(IDEMPOTENCY_KEY, request)
                error("Expected MOOD_ENTRY_INVALID")
            } catch (failure: MoodFailure) {
                failure
            }
            assertEquals("MOOD_ENTRY_INVALID", failure.code)
        }
        assertTrue(api.createCalls.isEmpty())
    }

    @Test
    fun serverMoodEntryInvalidErrorMapsToMoodFailure() = runTest {
        val api = FakeMoodApi().apply {
            createResponse = Response.error(
                422,
                """
                {
                  "error": {
                    "code": "MOOD_ENTRY_INVALID",
                    "message": "Invalid",
                    "details": null,
                    "traceId": "trace-mood-422"
                  }
                }
                """.trimIndent().toResponseBody(),
            )
        }
        val store = FakeJournalPendingStore()
        val repository = repository(api, store)

        val failure = try {
            repository.create(
                IDEMPOTENCY_KEY,
                MoodEntryCreateRequest(
                    mood = "HAPPY",
                    note = null,
                    recordedAt = Instant.now().minusSeconds(10).truncatedTo(ChronoUnit.MILLIS).toString(),
                ),
            )
            error("Expected 422 MOOD_ENTRY_INVALID")
        } catch (failure: MoodFailure) {
            failure
        }

        assertEquals("MOOD_ENTRY_INVALID", failure.code)
        assertEquals(422, failure.httpStatus)
        assertEquals(0, store.pendingCount(ACCOUNT_ID, "MOOD_CREATE"))
    }

    @Test
    fun trendsRejectsRangeOver31DaysAndAcceptsCanonicalizedZoneAndEmptyDays() = runTest {
        val api = FakeMoodApi().apply {
            trendsDto = MoodTrendsDto(
                startDate = "2026-11-29",
                endDate = "2026-11-30",
                timezone = "Asia/Ho_Chi_Minh",
                entryCount = 1,
                days = listOf(
                    MoodTrendDayDto(
                        date = "2026-11-29",
                        entryCount = 0,
                        counts = MoodTrendCountsDto(0, 0, 0, 0, 0),
                        latestMood = null,
                        latestRecordedAt = null,
                    ),
                    MoodTrendDayDto(
                        date = "2026-11-30",
                        entryCount = 1,
                        counts = MoodTrendCountsDto(1, 0, 0, 0, 0),
                        latestMood = "HAPPY",
                        latestRecordedAt = "2026-11-30T05:00:00.000Z",
                    ),
                ),
            )
        }
        val repository = repository(api)

        val rangeFailure = try {
            repository.trends(
                MoodTrendsQuery(
                    startDate = LocalDate.of(2026, 11, 1),
                    endDate = LocalDate.of(2026, 12, 2),
                    timezone = "Asia/Ho_Chi_Minh",
                ),
            )
            error("Expected MOOD_ENTRY_INVALID for >31 days")
        } catch (failure: MoodFailure) {
            failure
        }
        assertEquals("MOOD_ENTRY_INVALID", rangeFailure.code)

        val trends = repository.trends(
            MoodTrendsQuery(
                startDate = LocalDate.of(2026, 11, 29),
                endDate = LocalDate.of(2026, 11, 30),
                timezone = "Asia/Saigon",
            ),
        )
        assertEquals("Asia/Ho_Chi_Minh", trends.timezone)
        assertNull(trends.days[0].latestMood)
        assertEquals(0, trends.days[0].counts.NORMAL)
    }

    @Test
    fun updateSendsExplicitJsonNullForClearedNoteAndExpectedVersion() = runTest {
        val api = FakeMoodApi()
        val repository = repository(api)

        repository.update(
            MOOD_ID,
            MoodEntryPatchRequest(expectedVersion = 2, mood = "NORMAL", note = "   "),
        )
        repository.delete(MOOD_ID, expectedVersion = 3)

        assertEquals("2", api.lastPatchBody?.get("expectedVersion").toString())
        assertEquals(JsonNull, api.lastPatchBody?.get("note"))
        assertEquals(3, api.lastDeleteRequest?.expectedVersion)
    }

    private fun repository(
        api: FakeMoodApi,
        store: FakeJournalPendingStore = FakeJournalPendingStore(),
    ) = DefaultMoodRepository(
        api = api,
        authRepository = object : FakeAuthRepository() {
            override suspend fun currentAccountId(): String = ACCOUNT_ID
            override suspend fun <T> authorizedRequest(request: suspend () -> Response<T>): Response<T> = request()
        },
        journalPendingStore = store,
        json = Json { ignoreUnknownKeys = true },
        serverTimeProvider = ServerTimeProvider(),
    )

    private class FakeMoodApi : MoodApi {
        var throwIoOnCreateOnce = false
        var createResponse: Response<ApiDataEnvelope<MoodEntryDto>>? = null
        var trendsDto: MoodTrendsDto? = null
        var lastPatchBody: JsonObject? = null
        var lastDeleteRequest: MoodEntryVersionRequest? = null
        val createCalls = mutableListOf<Pair<String, MoodEntryCreateRequest>>()

        override suspend fun list(
            page: Int,
            pageSize: Int,
            date: String?,
            timezone: String?,
            from: String?,
            to: String?,
            mood: String?,
        ): Response<ApiPageEnvelope<MoodEntryDto>> =
            Response.success(ApiPageEnvelope(emptyList(), ApiPageMeta(page, pageSize, 0)))

        override suspend fun create(
            idempotencyKey: String,
            request: MoodEntryCreateRequest,
        ): Response<ApiDataEnvelope<MoodEntryDto>> {
            createCalls += idempotencyKey to request
            if (throwIoOnCreateOnce) {
                throwIoOnCreateOnce = false
                throw IOException("offline")
            }
            return createResponse ?: Response.success(
                201,
                ApiDataEnvelope(
                    moodEntry(
                        mood = request.mood,
                        note = request.note,
                        recordedAt = request.recordedAt,
                    ),
                ),
            )
        }

        override suspend fun get(id: String): Response<ApiDataEnvelope<MoodEntryDto>> =
            Response.success(ApiDataEnvelope(moodEntry(id = id)))

        override suspend fun update(id: String, request: JsonObject): Response<ApiDataEnvelope<MoodEntryDto>> {
            lastPatchBody = request
            return Response.success(ApiDataEnvelope(moodEntry(id = id, version = 3)))
        }

        override suspend fun delete(id: String, expectedVersion: MoodEntryVersionRequest): Response<Unit> {
            lastDeleteRequest = expectedVersion
            return Response.success(204, Unit)
        }

        override suspend fun trends(
            startDate: String,
            endDate: String,
            timezone: String,
        ): Response<ApiDataEnvelope<MoodTrendsDto>> =
            Response.success(ApiDataEnvelope(requireNotNull(trendsDto)))
    }

    private companion object {
        const val ACCOUNT_ID = "account-1"
        const val IDEMPOTENCY_KEY = "83c08fb1-dc84-4c21-8ad5-6e970afd632c"
        const val MOOD_ID = "50000000-0000-4000-8000-000000000002"
    }
}

internal fun moodEntry(
    id: String = "50000000-0000-4000-8000-000000000002",
    version: Int = 1,
    mood: String = "HAPPY",
    note: String? = null,
    recordedAt: String = "2026-11-30T05:00:00.000Z",
) = MoodEntryDto(
    id = id,
    version = version,
    createdAt = "2026-11-30T06:00:00.000Z",
    updatedAt = "2026-11-30T06:00:00.000Z",
    mood = mood,
    note = note,
    recordedAt = recordedAt,
)
