package com.healthtrackai.app.feature.healthprofile

import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.feature.auth.FakeAuthRepository
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class HealthProfileRepositoryTest {
    @Test
    fun getPreservesUnknownSexWireValueWithoutCrashing() = runTest {
        val unknownProfile = emptyProfile().copy(sex = "FUTURE_ENUM_VALUE")
        val repository = repository(FakeHealthProfileApi(unknownProfile))

        val result = repository.get()

        assertEquals("FUTURE_ENUM_VALUE", result.sex)
        assertEquals(HealthSex.UNKNOWN, HealthSex.fromWire(result.sex))
    }

    @Test
    fun patchEncodesExplicitNullsAndOmitsUnchangedUnknownEnum() = runTest {
        val api = FakeHealthProfileApi(emptyProfile())
        val repository = repository(api)
        val request = HealthProfilePatchRequest(
            expectedVersion = 0,
            birthDate = null,
            sex = null,
            bloodType = null,
            allergies = emptyList(),
            medicalHistory = emptyList(),
            currentMedications = emptyList(),
            notes = null,
        )

        repository.update(request)

        val body = requireNotNull(api.lastUpdateBody)
        assertEquals(JsonNull, body["birthDate"])
        assertEquals(JsonNull, body["bloodType"])
        assertEquals(JsonNull, body["notes"])
        assertNull(body["sex"])
        assertEquals(JsonPrimitive(0), body["expectedVersion"])
        assertEquals("[]", body["allergies"].toString())
        assertEquals("[]", body["medicalHistory"].toString())
        assertEquals("[]", body["currentMedications"].toString())
    }

    @Test
    fun patchRejectsInvalidDatesAndEntryNamesBeforeNetworkCall() = runTest {
        val api = FakeHealthProfileApi(emptyProfile())
        val repository = repository(api)
        val invalidRequest = HealthProfilePatchRequest(
            expectedVersion = 0,
            birthDate = "2024-02-30",
            sex = "FEMALE",
            bloodType = null,
            allergies = listOf(HealthProfileNamedEntryInput(name = "  ")),
            medicalHistory = emptyList(),
            currentMedications = listOf(
                HealthProfileMedicationInput(
                    name = "Medicine",
                    startDate = "2026-03-10",
                    endDate = "2026-03-01",
                ),
            ),
            notes = null,
        )

        val failure = try {
            repository.update(invalidRequest)
            error("Expected invalid profile input to fail")
        } catch (failure: HealthProfileFailure) {
            failure
        }

        assertEquals("VALIDATION_FAILED", failure.code)
        assertNull(api.lastUpdateBody)
    }

    @Test
    fun versionConflictMapsToSharedFailureCode() = runTest {
        val api = FakeHealthProfileApi(emptyProfile()).apply {
            updateResponse = Response.error(409, "".toResponseBody())
        }
        val repository = repository(api)

        val failure = try {
            repository.update(validPatch())
            error("Expected a stale profile version to fail")
        } catch (failure: HealthProfileFailure) {
            failure
        }

        assertEquals("VERSION_CONFLICT", failure.code)
        assertTrue(api.lastUpdateBody != null)
    }

    private fun repository(api: FakeHealthProfileApi) = DefaultHealthProfileRepository(
        api = api,
        authRepository = object : FakeAuthRepository() {
            override suspend fun <T> authorizedRequest(request: suspend () -> Response<T>): Response<T> = request()
        },
        json = Json { ignoreUnknownKeys = true },
        serverTimeProvider = ServerTimeProvider(),
    )

    private class FakeHealthProfileApi(profile: HealthProfileDto) : HealthProfileApi {
        var profile = profile
        var lastUpdateBody: JsonObject? = null
        var updateResponse: Response<ApiDataEnvelope<HealthProfileDto>>? = null

        override suspend fun get(): Response<ApiDataEnvelope<HealthProfileDto>> =
            Response.success(ApiDataEnvelope(profile))

        override suspend fun update(request: JsonObject): Response<ApiDataEnvelope<HealthProfileDto>> {
            lastUpdateBody = request
            return updateResponse ?: Response.success(ApiDataEnvelope(profile.copy(version = request["expectedVersion"]!!.toString().toInt() + 1)))
        }
    }

    private companion object {
        fun validPatch() = HealthProfilePatchRequest(
            expectedVersion = 1,
            birthDate = null,
            sex = "UNSPECIFIED",
            bloodType = null,
            allergies = emptyList(),
            medicalHistory = emptyList(),
            currentMedications = emptyList(),
            notes = null,
        )
    }
}

private fun emptyProfile() = HealthProfileDto(
    birthDate = null,
    sex = "UNSPECIFIED",
    bloodType = null,
    allergies = emptyList(),
    medicalHistory = emptyList(),
    currentMedications = emptyList(),
    notes = null,
    version = 0,
    createdAt = null,
    updatedAt = null,
)
