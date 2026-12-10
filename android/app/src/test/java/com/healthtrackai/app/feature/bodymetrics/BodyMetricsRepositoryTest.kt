package com.healthtrackai.app.feature.bodymetrics

import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageMeta
import com.healthtrackai.app.feature.auth.FakeAuthRepository
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class BodyMetricsRepositoryTest {
    @Test fun latestExplicitlyRequestsManualSourceAndRejectsNewerImports() = runTest {
        val manual = bodyMetric(measuredAt = "2026-03-01T10:00:00Z")
        val imported = bodyMetric(id = "00000000-0000-0000-0000-000000000099", measuredAt = "2026-03-02T10:00:00Z", sourceType = "HEALTH_CONNECT").copy(weightKg = 99.0)
        val api = FakeBodyMetricsApi(listOf(imported, manual))
        assertEquals(manual, repository(api).latest())
        assertEquals("USER_INPUT", api.lastQuery?.sourceType)
    }

    @Test fun latestRemainsEmptyWhenOnlyImportedRecordsExist() = runTest {
        val api = FakeBodyMetricsApi(listOf(bodyMetric(sourceType = "HEALTH_CONNECT")))
        assertEquals(null, repository(api).latest())
    }

    @Test
    fun latestSelectsByParsedInstantWhenFractionalPrecisionDiffers() = runTest {
        val later = bodyMetric(
            id = "00000000-0000-0000-0000-000000000002",
            measuredAt = "2026-03-01T10:00:00.100Z",
        )
        val earlier = bodyMetric(
            id = "00000000-0000-0000-0000-000000000001",
            measuredAt = "2026-03-01T10:00:00Z",
        )
        val repository = repository(FakeBodyMetricsApi(listOf(earlier, later)))

        assertEquals(later.id, repository.latest()?.id)
    }

    @Test
    fun listPassesFiltersAndPaginationToApi() = runTest {
        val api = FakeBodyMetricsApi(emptyList())
        val repository = repository(api)
        val query = BodyMetricQuery(
            page = 3,
            pageSize = 50,
            from = "2026-02-01T00:00:00Z",
            to = "2026-03-01T00:00:00.123Z",
            sourceType = "USER_INPUT",
        )

        repository.list(query)

        assertEquals(query, api.lastQuery)
    }

    @Test
    fun createSendsTheSameValidatedRequestAndIdempotencyKey() = runTest {
        val api = FakeBodyMetricsApi(emptyList())
        val repository = repository(api)
        val request = BodyMetricCreateRequest(
            measuredAt = Instant.now().minusSeconds(60).truncatedTo(ChronoUnit.MILLIS).toString(),
            heightCm = 172.25,
            weightKg = 68.5,
        )
        val key = "a18b9030-9538-4a2d-a984-6dca5c42e961"

        repository.create(key, request)

        assertEquals(key, api.lastIdempotencyKey)
        assertEquals(request, api.lastCreateRequest)
    }

    @Test
    fun createCanBeRetriedWithTheSameIdempotencyKeyAndPayload() = runTest {
        val api = FakeBodyMetricsApi(emptyList())
        val repository = repository(api)
        val request = BodyMetricCreateRequest(
            measuredAt = Instant.now().minusSeconds(60).truncatedTo(ChronoUnit.MILLIS).toString(),
            heightCm = 172.25,
            weightKg = 68.5,
        )
        val key = "a18b9030-9538-4a2d-a984-6dca5c42e961"

        repository.create(key, request)
        val firstKey = api.lastIdempotencyKey
        val firstRequest = api.lastCreateRequest
        repository.create(key, request)

        assertEquals(firstKey, api.lastIdempotencyKey)
        assertEquals(firstRequest, api.lastCreateRequest)
        assertEquals(key, api.lastIdempotencyKey)
    }

    @Test
    fun invalidMetricInSuccessfulResponseIsReportedAsParseFailure() = runTest {
        val api = FakeBodyMetricsApi(emptyList()).apply {
            createMetric = bodyMetric(id = "not-a-uuid")
        }
        val repository = repository(api)

        val failure = try {
            repository.create(
                "a18b9030-9538-4a2d-a984-6dca5c42e961",
                BodyMetricCreateRequest(
                    measuredAt = Instant.now().minusSeconds(60).truncatedTo(ChronoUnit.MILLIS).toString(),
                    heightCm = 172.0,
                    weightKg = 68.0,
                ),
            )
            error("Expected invalid server metric to fail")
        } catch (failure: BodyMetricsFailure) {
            failure
        }

        assertEquals("SERVER_RESPONSE_INVALID", failure.code)
    }

    @Test
    fun createRejectsOutOfContractPrecisionBeforeCallingApi() = runTest {
        val api = FakeBodyMetricsApi(emptyList())
        val repository = repository(api)
        val request = BodyMetricCreateRequest(
            measuredAt = Instant.now().minusSeconds(60).truncatedTo(ChronoUnit.MILLIS).toString(),
            heightCm = 172.123,
            weightKg = 68.5,
        )

        val failure = try {
            repository.create("a18b9030-9538-4a2d-a984-6dca5c42e961", request)
            error("Expected invalid precision to fail")
        } catch (failure: BodyMetricsFailure) {
            failure
        }

        assertEquals("HEALTH_METRIC_INVALID", failure.code)
        assertTrue(api.lastCreateRequest == null)
    }

    @Test
    fun updateAndDeleteUseVersionedContractBodies() = runTest {
        val api = FakeBodyMetricsApi(emptyList())
        val repository = repository(api)
        val update = BodyMetricPatchRequest(
            expectedVersion = 4,
            measuredAt = "2026-03-01T10:00:00Z",
            heightCm = 172.0,
            weightKg = 68.5,
        )

        repository.update(METRIC_ID, update)
        repository.delete(METRIC_ID, expectedVersion = 5)

        assertEquals(update, api.lastPatchRequest)
        assertEquals(BodyMetricDeleteRequest(expectedVersion = 5), api.lastDeleteRequest)
    }

    @Test
    fun staleExpectedVersionIsRejectedAsConflictAndNotSent() = runTest {
        val api = FakeBodyMetricsApi(emptyList()).apply {
            deleteResponse = Response.error(409, "".toResponseBody())
        }
        val repository = repository(api)

        val failure = try {
            repository.delete(METRIC_ID, expectedVersion = 1)
            error("Expected stale version to fail")
        } catch (failure: BodyMetricsFailure) {
            failure
        }

        assertEquals("VERSION_CONFLICT", failure.code)
        assertEquals(BodyMetricDeleteRequest(1), api.lastDeleteRequest)
    }

    private fun repository(api: FakeBodyMetricsApi) = DefaultBodyMetricsRepository(
        api = api,
        authRepository = object : FakeAuthRepository() {
            override suspend fun <T> authorizedRequest(request: suspend () -> Response<T>): Response<T> = request()
        },
        json = Json { ignoreUnknownKeys = true },
        serverTimeProvider = ServerTimeProvider(),
    )

    private class FakeBodyMetricsApi(initialMetrics: List<BodyMetricDto>) : BodyMetricsApi {
        var metrics = initialMetrics
        var lastQuery: BodyMetricQuery? = null
        var lastIdempotencyKey: String? = null
        var lastCreateRequest: BodyMetricCreateRequest? = null
        var lastPatchRequest: BodyMetricPatchRequest? = null
        var lastDeleteRequest: BodyMetricDeleteRequest? = null
        var deleteResponse: Response<Unit> = Response.success(Unit)
        var createMetric: BodyMetricDto = bodyMetric()

        override suspend fun list(
            page: Int,
            pageSize: Int,
            from: String?,
            to: String?,
            sourceType: String?,
        ): Response<ApiPageEnvelope<BodyMetricDto>> {
            lastQuery = BodyMetricQuery(page, pageSize, from, to, sourceType)
            return Response.success(ApiPageEnvelope(metrics, ApiPageMeta(page, pageSize, metrics.size)))
        }

        override suspend fun create(
            idempotencyKey: String,
            request: BodyMetricCreateRequest,
        ): Response<ApiDataEnvelope<BodyMetricDto>> {
            lastIdempotencyKey = idempotencyKey
            lastCreateRequest = request
            return Response.success(ApiDataEnvelope(createMetric))
        }

        override suspend fun get(id: String): Response<ApiDataEnvelope<BodyMetricDto>> =
            Response.success(ApiDataEnvelope(metrics.firstOrNull { it.id == id } ?: bodyMetric(id = id)))

        override suspend fun update(
            id: String,
            request: BodyMetricPatchRequest,
        ): Response<ApiDataEnvelope<BodyMetricDto>> {
            lastPatchRequest = request
            return Response.success(ApiDataEnvelope(bodyMetric(id = id, version = request.expectedVersion + 1)))
        }

        override suspend fun delete(
            id: String,
            request: BodyMetricDeleteRequest,
        ): Response<Unit> {
            lastDeleteRequest = request
            return deleteResponse
        }
    }

    private companion object {
        const val METRIC_ID = "00000000-0000-0000-0000-000000000011"
    }
}

internal fun bodyMetric(
    id: String = "00000000-0000-0000-0000-000000000010",
    measuredAt: String = "2026-03-01T10:00:00Z",
    sourceType: String = "USER_INPUT",
    version: Int = 1,
) = BodyMetricDto(
    id = id,
    measuredAt = measuredAt,
    sourceType = sourceType,
    version = version,
    createdAt = measuredAt,
    updatedAt = measuredAt,
    heightCm = 172.0,
    weightKg = 68.0,
    bmi = null,
)
