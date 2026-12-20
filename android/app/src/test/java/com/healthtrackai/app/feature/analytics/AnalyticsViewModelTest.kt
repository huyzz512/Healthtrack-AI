package com.healthtrackai.app.feature.analytics

import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class AnalyticsViewModelTest {
    @Test fun selectedRangeReachesApiAndChangingSelectionRemovesOldResult() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val requests = mutableListOf<JsonObject>()
            val api = phaseTestApi { method, args ->
                check(method == "analyticsQuery")
                val request = args[0] as JsonObject
                requests += request
                Response.success(ApiDataEnvelope(request))
            }
            val vm = AnalyticsViewModel(api, phaseTestAuth())
            advanceUntilIdle()
            vm.change(vm.state.value.selection.copy(startDate = "2026-11-01", endDate = "2026-11-30"))
            assertNull(vm.state.value.result)
            vm.query(); advanceUntilIdle()
            assertEquals("2026-11-01", requests.last().text("startDate"))
            assertEquals("2026-11-30", vm.state.value.result?.text("endDate"))
            vm.change(vm.state.value.selection.toggle("BODY_METRICS")); vm.query(); advanceUntilIdle()
            assertNotNull(vm.state.value.error)
            assertEquals(2, requests.size) // Invalid explicit source selection never reaches HTTP.
        } finally { Dispatchers.resetMain() }
    }

    @Test fun sleepScreenDoesNotQueryBeforeTheUserSelectsAProvider() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            var calls = 0
            val vm = AnalyticsViewModel(phaseTestApi { _, _ -> calls++; error("Should not query") }, phaseTestAuth(), sleepOnly = true)
            advanceUntilIdle()
            assertEquals(setOf("SLEEP"), vm.state.value.selection.sections)
            assertEquals(0, calls)
            assertFalse(vm.state.value.loading)
        } finally { Dispatchers.resetMain() }
    }
}
