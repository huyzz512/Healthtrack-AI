package com.healthtrackai.app.feature.vitals

import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageMeta
import com.healthtrackai.app.feature.auth.FakeAuthRepository
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class VitalSignsRepositoryTest {
    @Test
    fun listForwardsPaginationAndAllContractFilters() = runTest {
        val api = FakeVitalSignsApi()
        val repository = repository(api)
        val query = VitalSignsQuery(
            page = 2,
            pageSize = 50,
            metric = "BLOOD_PRESSURE",
            sourceType = "HEALTH_CONNECT",
            from = "2026-03-01T00:00:00Z",
            to = "2026-03-08T00:00:00Z",
        )

        repository.list(query)

        assertEquals(query, api.lastQuery)
    }

    @Test
    fun createUsesRetryKeyAndCanonicalVitalValues() = runTest {
        val api = FakeVitalSignsApi()
        val repository = repository(api)
        val key = "a18b9030-9538-4a2d-a984-6dca5c42e961"
        val request = VitalSignsCreateRequest(
            measuredAt = Instant.now().minusSeconds(30).truncatedTo(ChronoUnit.MILLIS).toString(),
            heartRateBpm = 72,
            systolicMmHg = null,
            diastolicMmHg = null,
            bodyTemperatureCelsius = 36.55,
            respiratoryRatePerMin = null,
            oxygenSaturationPercent = null,
        )

        repository.create(key, request)

        assertEquals(key, api.lastIdempotencyKey)
        assertEquals("72", api.lastCreateBody?.get("heartRateBpm").toString())
        assertEquals("36.55", api.lastCreateBody?.get("bodyTemperatureCelsius").toString())
        assertNull(api.lastCreateBody?.get("systolicMmHg"))
    }

    @Test
    fun patchIncludesExplicitNullsForClearedFieldsAndExpectedVersion() = runTest {
        val api = FakeVitalSignsApi()
        val repository = repository(api)
        val request = VitalSignsPatchRequest(
            expectedVersion = 4,
            measuredAt = "2026-03-01T10:00:00Z",
            heartRateBpm = 75,
            systolicMmHg = null,
            diastolicMmHg = null,
            bodyTemperatureCelsius = null,
            respiratoryRatePerMin = null,
            oxygenSaturationPercent = null,
        )

        repository.update(VITAL_ID, request)

        assertEquals("4", api.lastPatchBody?.get("expectedVersion").toString())
        assertEquals("75", api.lastPatchBody?.get("heartRateBpm").toString())
        assertEquals(JsonNull, api.lastPatchBody?.get("bodyTemperatureCelsius"))
    }

    @Test
    fun deleteSendsExpectedVersionInJsonBody() = runTest {
        val api = FakeVitalSignsApi()
        repository(api).delete(VITAL_ID, expectedVersion = 6)

        assertEquals("6", api.lastDeleteBody?.get("expectedVersion").toString())
    }

    @Test
    fun invalidBloodPressurePairIsRejectedBeforeNetworkCall() = runTest {
        val api = FakeVitalSignsApi()
        val request = VitalSignsCreateRequest(
            measuredAt = Instant.now().minusSeconds(30).truncatedTo(ChronoUnit.MILLIS).toString(),
            heartRateBpm = null,
            systolicMmHg = 80,
            diastolicMmHg = 80,
            bodyTemperatureCelsius = null,
            respiratoryRatePerMin = null,
            oxygenSaturationPercent = null,
        )

        val failure = try {
            repository(api).create("a18b9030-9538-4a2d-a984-6dca5c42e961", request)
            error("Expected invalid pressure pair to fail")
        } catch (failure: VitalSignsFailure) {
            failure
        }

        assertEquals("HEALTH_METRIC_INVALID", failure.code)
        assertTrue(api.lastCreateBody == null)
    }

    @Test
    fun versionConflictIsReturnedWithoutFallbackSuccess() = runTest {
        val api = FakeVitalSignsApi().apply {
            updateResponse = Response.error(409, "".toResponseBody())
        }
        val failure = try {
            repository(api).update(
                VITAL_ID,
                VitalSignsPatchRequest(
                    expectedVersion = 1,
                    measuredAt = "2026-03-01T10:00:00Z",
                    heartRateBpm = 70,
                    systolicMmHg = null,
                    diastolicMmHg = null,
                    bodyTemperatureCelsius = null,
                    respiratoryRatePerMin = null,
                    oxygenSaturationPercent = null,
                ),
            )
            error("Expected version conflict")
        } catch (failure: VitalSignsFailure) {
            failure
        }

        assertEquals("VERSION_CONFLICT", failure.code)
    }

    private fun repository(api: FakeVitalSignsApi) = DefaultVitalSignsRepository(
        api = api,
        authRepository = object : FakeAuthRepository() {
            override suspend fun <T> authorizedRequest(request: suspend () -> Response<T>): Response<T> = request()
        },
        json = Json { ignoreUnknownKeys = true },
        serverTimeProvider = ServerTimeProvider(),
    )

    private class FakeVitalSignsApi : VitalSignsApi {
        var lastQuery: VitalSignsQuery? = null
        var lastIdempotencyKey: String? = null
        var lastCreateBody: kotlinx.serialization.json.JsonObject? = null
        var lastPatchBody: kotlinx.serialization.json.JsonObject? = null
        var lastDeleteBody: kotlinx.serialization.json.JsonObject? = null
        var updateResponse: Response<ApiDataEnvelope<VitalSignDto>>? = null

        override suspend fun list(
            page: Int,
            pageSize: Int,
            metric: String?,
            sourceType: String?,
            from: String?,
            to: String?,
        ): Response<ApiPageEnvelope<VitalSignDto>> {
            lastQuery = VitalSignsQuery(page, pageSize, metric, sourceType, from, to)
            return Response.success(ApiPageEnvelope(emptyList(), ApiPageMeta(page, pageSize, 0)))
        }

        override suspend fun create(
            idempotencyKey: String,
            request: kotlinx.serialization.json.JsonObject,
        ): Response<ApiDataEnvelope<VitalSignDto>> {
            lastIdempotencyKey = idempotencyKey
            lastCreateBody = request
            return Response.success(ApiDataEnvelope(vitalSign()))
        }

        override suspend fun get(id: String): Response<ApiDataEnvelope<VitalSignDto>> =
            Response.success(ApiDataEnvelope(vitalSign(id)))

        override suspend fun update(
            id: String,
            request: kotlinx.serialization.json.JsonObject,
        ): Response<ApiDataEnvelope<VitalSignDto>> {
            lastPatchBody = request
            return updateResponse ?: Response.success(ApiDataEnvelope(vitalSign(id, version = 2)))
        }

        override suspend fun delete(
            id: String,
            request: kotlinx.serialization.json.JsonObject,
        ): Response<Unit> {
            lastDeleteBody = request
            return Response.success(Unit)
        }
    }

    private companion object {
        const val VITAL_ID = "00000000-0000-0000-0000-000000000041"
    }
}

internal fun vitalSign(
    id: String = "00000000-0000-0000-0000-000000000040",
    measuredAt: String = "2026-03-01T10:00:00Z",
    sourceType: String = "USER_INPUT",
    version: Int = 1,
) = VitalSignDto(
    id = id,
    measuredAt = measuredAt,
    sourceType = sourceType,
    sourceApp = null,
    sourceDevice = null,
    sourceRecordId = null,
    version = version,
    createdAt = measuredAt,
    updatedAt = measuredAt,
    heartRateBpm = 70.0,
    systolicMmHg = null,
    diastolicMmHg = null,
    bodyTemperatureCelsius = 36.5,
    respiratoryRatePerMin = null,
    oxygenSaturationPercent = null,
)
