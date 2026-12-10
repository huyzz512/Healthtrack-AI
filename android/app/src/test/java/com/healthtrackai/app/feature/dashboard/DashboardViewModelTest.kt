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
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModelTest {
    private class Auth: FakeAuthRepository() { var owner:String?="account-a"; override suspend fun currentAccountId()=owner }

    @Test fun newManualRecordAndDeletionRefreshTheSameCurrentState()=runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repository=TestBodyMetricsRepository();val vm=createViewModel(repository);advanceUntilIdle()
        val updated=bodyMetric(version=2).copy(heightCm=171.25,weightKg=65.25)
        repository.latestResult=updated;vm.onEvent(DashboardUiEvent.RefreshBodyMetric);advanceUntilIdle()
        assertEquals(updated,vm.uiState.value.latestBodyMetric)
        repository.latestResult=null;vm.onEvent(DashboardUiEvent.RefreshBodyMetric);advanceUntilIdle()
        assertEquals(null,vm.uiState.value.latestBodyMetric)
    }

    @Test fun delayedOldAccountResultCannotOverwriteNewAccountBody()=runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val pending=CompletableDeferred<BodyMetricDto?>();val auth=Auth();val bus=AuthSessionEventBus()
        val other=bodyMetric().copy(weightKg=77.25)
        var calls=0
        val repository=TestBodyMetricsRepository().apply {read={if(calls++==0)pending.await() else other}}
        val vm=createViewModel(repository,bus,auth);runCurrent()
        auth.owner="account-b";bus.publish(AuthSessionEvent.SignedIn);runCurrent()
        pending.complete(bodyMetric().copy(weightKg=55.0));advanceUntilIdle()
        assertEquals(other,vm.uiState.value.latestBodyMetric)
    }

    @Test fun delayedResponseAfterSignOutIsDiscardedAndImportedCurrentValueIsRejected()=runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val pending=CompletableDeferred<BodyMetricDto?>();val auth=Auth();val bus=AuthSessionEventBus()
        val repository=TestBodyMetricsRepository().apply {read={pending.await()}}
        val vm=createViewModel(repository,bus,auth);runCurrent()
        auth.owner=null;bus.publish(AuthSessionEvent.SignedOut);runCurrent()
        pending.complete(bodyMetric());advanceUntilIdle()
        assertEquals(null,vm.uiState.value.latestBodyMetric)
        assertFalse(vm.uiState.value.isLoadingBodyMetric)
        val imported=createViewModel(TestBodyMetricsRepository(bodyMetric(sourceType="HEALTH_CONNECT")));advanceUntilIdle()
        assertEquals(null,imported.uiState.value.latestBodyMetric)
    }

    @Test fun refreshRetainsOnlySameAccountConfirmedBodyOnTemporaryFailure()=runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repository=TestBodyMetricsRepository();val vm=createViewModel(repository);advanceUntilIdle()
        val previous=vm.uiState.value.latestBodyMetric
        repository.read={throw BodyMetricsFailure("NETWORK_UNAVAILABLE")}
        vm.onEvent(DashboardUiEvent.RefreshBodyMetric);advanceUntilIdle()
        assertEquals(previous,vm.uiState.value.latestBodyMetric)
        repository.read={throw BodyMetricsFailure("AUTH_REQUIRED")}
        vm.onEvent(DashboardUiEvent.RefreshBodyMetric);advanceUntilIdle()
        assertEquals(null,vm.uiState.value.latestBodyMetric)
    }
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
        auth: FakeAuthRepository = Auth(),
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
        authRepository = auth,
        authSessionEventBus = eventBus,
        serverTimeProvider = ServerTimeProvider(),
    )
}

private class TestBodyMetricsRepository(
    private val createResult: BodyMetricDto = bodyMetric(),
) : BodyMetricsRepository {
    var latestResult:BodyMetricDto?=createResult
    var read:(suspend()->BodyMetricDto?)?=null
    override suspend fun latest(): BodyMetricDto? = read?.invoke() ?: latestResult
    override suspend fun list(query: BodyMetricQuery) = ApiPageEnvelope(emptyList<BodyMetricDto>(), ApiPageMeta(1, 20, 0))
    override suspend fun get(id: String): BodyMetricDto = createResult
    override suspend fun create(idempotencyKey: String, request: BodyMetricCreateRequest): BodyMetricDto = createResult
    override suspend fun create(idempotencyKey: String, heightCm: Double, weightKg: Double): BodyMetricDto = createResult
    override suspend fun update(id: String, request: BodyMetricPatchRequest): BodyMetricDto = createResult
    override suspend fun delete(id: String, expectedVersion: Int) = Unit
}
