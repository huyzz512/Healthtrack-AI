package com.healthtrackai.app.feature.activity

import com.healthtrackai.app.core.network.contract.*
import com.healthtrackai.app.feature.analytics.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import retrofit2.Response
import okhttp3.ResponseBody.Companion.toResponseBody

@OptIn(ExperimentalCoroutinesApi::class)
class ActivityViewModelTest {
    @Test fun failedParallelRequestShowsAnErrorWithoutCrashingTheViewModelScope() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val api = phaseTestApi { method, _ ->
                when (method) {
                    "workouts" -> Response.error<ApiPageEnvelope<JsonObject>>(503,
                        """{"error":{"code":"DATABASE_UNAVAILABLE","message":"not displayed","details":null,"traceId":"parallel-failure-test"}}""".toResponseBody())
                    "activityHistory", "recommendations" -> Response.success(ApiPageEnvelope(emptyList<JsonObject>(), ApiPageMeta(1, 50, 0)))
                    "activitySources" -> Response.success(ApiDataEnvelope(buildJsonObject { put("sources", JsonArray(emptyList())) }))
                    else -> error("Unexpected $method")
                }
            }
            val vm = ActivityViewModel(api, phaseTestAuth())
            advanceUntilIdle()
            assertFalse(vm.state.value.loading)
            assertNotNull(vm.state.value.error)
            assertTrue(vm.state.value.workouts.isEmpty())
        } finally { Dispatchers.resetMain() }
    }
    @Test fun historyCanLoadAnotherPageWithoutReplacingTheFirstOne() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val requestedPages = mutableListOf<Int>()
            val api = phaseTestApi { method, args ->
                when (method) {
                    "workouts", "recommendations" -> Response.success(ApiPageEnvelope(emptyList<JsonObject>(), ApiPageMeta(1, 50, 0)))
                    "activitySources" -> Response.success(ApiDataEnvelope(buildJsonObject { put("sources", JsonArray(emptyList())) }))
                    "activityHistory" -> {
                        val page = args[0] as Int; requestedPages += page
                        Response.success(ApiPageEnvelope(listOf(buildJsonObject { put("id", "activity-$page") }), ApiPageMeta(page, 1, 2)))
                    }
                    else -> error("Unexpected $method")
                }
            }
            val vm = ActivityViewModel(api, phaseTestAuth()); advanceUntilIdle()
            assertEquals(1, vm.state.value.history.size)
            assertEquals(2, vm.state.value.totals["history"])
            vm.loadMore("history"); advanceUntilIdle()
            assertEquals(listOf(1, 2), requestedPages)
            assertEquals(listOf("activity-1", "activity-2"), vm.state.value.history.map { it.text("id") })
            assertFalse(vm.state.value.loadingMore)
        } finally { Dispatchers.resetMain() }
    }
}
