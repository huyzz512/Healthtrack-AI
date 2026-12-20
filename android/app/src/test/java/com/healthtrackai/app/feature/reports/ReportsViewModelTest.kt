package com.healthtrackai.app.feature.reports

import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.feature.analytics.*
import com.healthtrackai.app.feature.medicalrecords.MedicalRecordsCache
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import retrofit2.Response
import java.io.IOException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody

@OptIn(ExperimentalCoroutinesApi::class)
class ReportsViewModelTest {
    @Test fun nonPdfResponseIsRejectedBeforeItEntersThePrivateCache() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            var cacheCalls = 0
            val api = phaseTestApi { method, _ ->
                check(method == "reportContent")
                Response.success("unexpected image content".toResponseBody("image/jpeg".toMediaType()))
            }
            val vm = ReportsViewModel(api, phaseTestAuth(), phaseProxy<MedicalRecordsCache> { _, _ -> cacheCalls++; error("Invalid MIME must not enter cache") })
            advanceUntilIdle()
            val failure = runCatching { vm.download("11111111-1111-4111-8111-111111111111") }.exceptionOrNull()
            assertTrue(failure is IllegalArgumentException)
            assertEquals(0, cacheCalls)
            assertFalse(vm.state.value.downloading)
        } finally { Dispatchers.resetMain() }
    }
    @Test fun reportUsesCustomSelectionAndReusesKeyAfterAnUncertainNetworkFailure() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val bodies = mutableListOf<JsonObject>(); val keys = mutableListOf<String>()
            val api = phaseTestApi { method, args ->
                check(method == "createReport")
                keys += args[0] as String; bodies += args[1] as JsonObject
                if (keys.size == 1) throw IOException("Connection lost after server may have accepted request")
                Response.success(ApiDataEnvelope(buildJsonObject { put("id", "report-id"); put("status", "REQUESTED") }))
            }
            val vm = ReportsViewModel(api, phaseTestAuth(), phaseProxy<MedicalRecordsCache> { _, _ -> error("No download expected") })
            advanceUntilIdle()
            vm.change(vm.state.value.selection.copy(startDate = "2026-11-01", endDate = "2026-11-30", sections = setOf("NUTRITION")))
            vm.create(); vm.create(); advanceUntilIdle()
            assertEquals(1, keys.size)
            assertNotNull(vm.state.value.error)
            vm.create(); advanceUntilIdle()
            assertEquals(keys[0], keys[1])
            assertEquals(bodies[0], bodies[1])
            assertEquals("2026-11-01", bodies[0].text("startDate"))
            assertEquals(JsonPrimitive(false), bodies[0]["includeAiSummary"])
            assertEquals(JsonArray(listOf(JsonPrimitive("NUTRITION"))), bodies[0]["sections"])
            assertNull(vm.state.value.error)
            vm.create(); advanceUntilIdle()
            assertNotEquals(keys[1], keys[2]) // A new, acknowledged generation gets a new key.
        } finally { Dispatchers.resetMain() }
    }

    @Test fun invalidRangeDoesNotCreateAReportAndPreservesTheForm() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            var mutations = 0
            val vm = ReportsViewModel(phaseTestApi { _, _ -> mutations++; error("No mutation expected") }, phaseTestAuth(), phaseProxy<MedicalRecordsCache> { _, _ -> error("No download expected") })
            advanceUntilIdle()
            vm.change(vm.state.value.selection.copy(startDate = "2026-12-12", endDate = "2026-12-01"))
            vm.create(); advanceUntilIdle()
            assertNotNull(vm.state.value.error)
            assertEquals("2026-12-12", vm.state.value.selection.startDate)
            assertFalse(vm.state.value.saving)
            assertEquals(0, mutations)
            assertFalse(vm.poll())
        } finally { Dispatchers.resetMain() }
    }
}
