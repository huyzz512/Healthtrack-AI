package com.healthtrackai.app.feature.dashboard

import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiFailure
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageMeta
import com.healthtrackai.app.core.network.contract.FoundationHealthApi
import com.healthtrackai.app.core.network.contract.HealthStatusDto
import com.healthtrackai.app.feature.auth.AuthSessionEvent
import com.healthtrackai.app.feature.auth.AuthSessionEventBus
import com.healthtrackai.app.feature.auth.FakeAuthRepository
import com.healthtrackai.app.feature.bodymetrics.*
import com.healthtrackai.app.feature.healthprofile.HealthProfileDto
import com.healthtrackai.app.feature.healthprofile.HealthProfilePatchRequest
import com.healthtrackai.app.feature.healthprofile.HealthProfileRepository
import com.healthtrackai.app.feature.mood.*
import com.healthtrackai.app.feature.nutrition.*
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModelTest {
    @After
    fun resetMainDispatcher() {
        Dispatchers.resetMain()
    }

    @Test
    fun bodyMetricSaveUpdatesDashboardAndClearsSavingState() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val savedMetric = bodyMetric().copy(weightKg = 70.5)
        val viewModel = createViewModel(TestBodyMetricsRepository(savedMetric))
        advanceUntilIdle()

        viewModel.onEvent(DashboardUiEvent.RecordBodyMetric(heightCm = 172.0, weightKg = 70.5))
        advanceUntilIdle()

        assertEquals(savedMetric, viewModel.uiState.value.latestBodyMetric)
        assertFalse(viewModel.uiState.value.isSavingBodyMetric)
        assertEquals(null, viewModel.uiState.value.bodyMetricError)
    }

    @Test
    fun signedOutEventClearsPrivateDashboardData() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val eventBus = AuthSessionEventBus()
        val viewModel = createViewModel(eventBus = eventBus)
        advanceUntilIdle()

        eventBus.publish(AuthSessionEvent.SignedOut)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isAuthenticated ?: true)
        assertEquals(null, viewModel.uiState.value.latestBodyMetric)
        assertEquals(null, viewModel.uiState.value.accountName)
    }

    private fun createViewModel(
        bodyMetrics: BodyMetricsRepository = TestBodyMetricsRepository(),
        eventBus: AuthSessionEventBus = AuthSessionEventBus(),
    ) = DashboardViewModel(
        healthApi = object : FoundationHealthApi {
            override suspend fun health(): ApiDataEnvelope<HealthStatusDto> = throw IllegalStateException("offline")
        },
        bodyMetricsRepository = bodyMetrics,
        healthProfileRepository = object : HealthProfileRepository {
            override suspend fun get(): HealthProfileDto = throw ApiFailure("TEST_UNAVAILABLE")
            override suspend fun update(request: HealthProfilePatchRequest): HealthProfileDto = throw ApiFailure("TEST_UNAVAILABLE")
        },
        nutritionRepository = object : NutritionRepository {
            override suspend fun list(query: FoodEntriesQuery): ApiPageEnvelope<FoodEntryDto> = throw ApiFailure("TEST_UNAVAILABLE")
            override suspend fun summary(date: LocalDate, timezone: String): FoodSummaryDto = throw ApiFailure("TEST_UNAVAILABLE")
            override suspend fun get(id: String): FoodEntryDto = throw ApiFailure("TEST_UNAVAILABLE")
            override suspend fun create(idempotencyKey: String, request: FoodEntryCreateRequest): FoodEntryDto = throw ApiFailure("TEST_UNAVAILABLE")
            override suspend fun update(id: String, request: FoodEntryPatchRequest): FoodEntryDto = throw ApiFailure("TEST_UNAVAILABLE")
            override suspend fun delete(id: String, expectedVersion: Int) = throw ApiFailure("TEST_UNAVAILABLE")
            override suspend fun retryPendingCreates() = Unit
            override suspend fun pendingCreateCount() = 0
        },
        moodRepository = object : MoodRepository {
            override suspend fun list(query: MoodEntriesQuery): ApiPageEnvelope<MoodEntryDto> = throw ApiFailure("TEST_UNAVAILABLE")
            override suspend fun get(id: String): MoodEntryDto = throw ApiFailure("TEST_UNAVAILABLE")
            override suspend fun create(idempotencyKey: String, request: MoodEntryCreateRequest): MoodEntryDto = throw ApiFailure("TEST_UNAVAILABLE")
            override suspend fun update(id: String, request: MoodEntryPatchRequest): MoodEntryDto = throw ApiFailure("TEST_UNAVAILABLE")
            override suspend fun delete(id: String, expectedVersion: Int) = throw ApiFailure("TEST_UNAVAILABLE")
            override suspend fun trends(query: MoodTrendsQuery): MoodTrendsDto = throw ApiFailure("TEST_UNAVAILABLE")
            override suspend fun retryPendingCreates() = Unit
            override suspend fun pendingCreateCount() = 0
        },
        authRepository = object : FakeAuthRepository() {},
        authSessionEventBus = eventBus,
        serverTimeProvider = ServerTimeProvider(),
    )
}

private class TestBodyMetricsRepository(
    private val createResult: BodyMetricDto = bodyMetric(),
) : BodyMetricsRepository {
    override suspend fun latest(): BodyMetricDto = createResult
    override suspend fun list(query: BodyMetricQuery) = ApiPageEnvelope(emptyList<BodyMetricDto>(), ApiPageMeta(1, 20, 0))
    override suspend fun get(id: String): BodyMetricDto = createResult
    override suspend fun create(idempotencyKey: String, request: BodyMetricCreateRequest): BodyMetricDto = createResult
    override suspend fun create(idempotencyKey: String, heightCm: Double, weightKg: Double): BodyMetricDto = createResult
    override suspend fun update(id: String, request: BodyMetricPatchRequest): BodyMetricDto = createResult
    override suspend fun delete(id: String, expectedVersion: Int) = Unit
}
