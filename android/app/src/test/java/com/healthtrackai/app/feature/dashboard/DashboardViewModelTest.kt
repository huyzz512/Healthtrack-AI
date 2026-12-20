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
import com.healthtrackai.app.feature.auth.AuthRepository
import com.healthtrackai.app.feature.auth.AuthUserDto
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.io.IOException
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

    @Test
    fun signedOutDoesNotQueryPrivateOverviewApis() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repository = TestDashboardOverviewRepository()
        val vm = createViewModel(overview = repository)
        advanceUntilIdle()
        assertEquals(0, repository.dailyCalls)
        assertEquals(0, repository.sourceCalls)
        assertEquals(OverviewSummaryStatus.SIGN_IN_REQUIRED, vm.uiState.value.activityOverview.status)
        assertNull(vm.uiState.value.activeGoalCount)
    }

    @Test
    fun authenticatedDashboardUsesServerSummaryAndConfirmedGoalCount() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repository = TestDashboardOverviewRepository().apply {
            dailyResult = DailyOverview(ActivityOverview(OverviewSummaryStatus.AVAILABLE, BigDecimal("42.50"), BigDecimal("2")), 37)
        }
        val vm = createViewModel(overview = repository, auth = signedInAuth())
        advanceUntilIdle()
        assertEquals(BigDecimal("42.50"), vm.uiState.value.activityOverview.minutes)
        assertEquals(37, vm.uiState.value.activeGoalCount)
        assertEquals(OverviewSummaryStatus.NOT_SYNCED, vm.uiState.value.sleepOverview.status)
    }

    @Test
    fun sleepIsNeverQueriedUntilUserExplicitlyChoosesASource() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val source = OverviewSleepSource("connection-a", "example.sleep", "ACTIVE")
        val repository = TestDashboardOverviewRepository().apply { sources = listOf(source) }
        val vm = createViewModel(overview = repository, auth = signedInAuth())
        advanceUntilIdle()
        assertEquals(OverviewSummaryStatus.CHOOSE_SOURCE, vm.uiState.value.sleepOverview.status)
        assertEquals(0, repository.sleepCalls)
        vm.onEvent(DashboardUiEvent.SelectSleepSource(source)); advanceUntilIdle()
        assertEquals(source, vm.uiState.value.selectedSleepSource)
        assertEquals(1, repository.sleepCalls)
        assertEquals(BigDecimal("360"), vm.uiState.value.sleepOverview.minutes)
    }

    @Test
    fun summaryErrorDoesNotTurnIntoZeroAndSleepFailureIsIndependent() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repository = TestDashboardOverviewRepository().apply { dailyBlock = { throw IOException("offline") } }
        val vm = createViewModel(overview = repository, auth = signedInAuth())
        advanceUntilIdle()
        assertEquals(OverviewSummaryStatus.UNAVAILABLE, vm.uiState.value.activityOverview.status)
        assertNull(vm.uiState.value.activityOverview.minutes)
        assertNull(vm.uiState.value.activeGoalCount)
        assertEquals(OverviewSummaryStatus.NOT_SYNCED, vm.uiState.value.sleepOverview.status)
    }

    @Test
    fun logoutClearsSummaryAndLateResponseCannotRestoreIt() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val pending = CompletableDeferred<DailyOverview>()
        val repository = TestDashboardOverviewRepository().apply { dailyBlock = { withContext(NonCancellable) { pending.await() } } }
        val bus = AuthSessionEventBus()
        val vm = createViewModel(overview = repository, auth = signedInAuth(), eventBus = bus)
        advanceUntilIdle()
        bus.publish(AuthSessionEvent.SignedOut); advanceUntilIdle()
        pending.complete(DailyOverview(ActivityOverview(OverviewSummaryStatus.AVAILABLE, BigDecimal.TEN), 9))
        advanceUntilIdle()
        assertEquals(OverviewSummaryStatus.SIGN_IN_REQUIRED, vm.uiState.value.activityOverview.status)
        assertNull(vm.uiState.value.activityOverview.minutes)
        assertNull(vm.uiState.value.activeGoalCount)
        assertTrue(vm.uiState.value.sleepSources.isEmpty())
    }

    @Test
    fun changingSleepSourceRejectsLateResponseFromPreviousSource() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val first = OverviewSleepSource("connection-a", "example.first", "ACTIVE")
        val second = OverviewSleepSource("connection-b", "example.second", "ACTIVE")
        val pending = CompletableDeferred<SleepOverview>()
        val repository = TestDashboardOverviewRepository().apply {
            sources = listOf(first, second)
            sleepBlock = { source -> if (source == first) withContext(NonCancellable) { pending.await() }
                else SleepOverview(OverviewSummaryStatus.AVAILABLE, BigDecimal("420"), "2026-12-12") }
        }
        val vm = createViewModel(overview = repository, auth = signedInAuth()); advanceUntilIdle()
        vm.onEvent(DashboardUiEvent.SelectSleepSource(first)); advanceUntilIdle()
        vm.onEvent(DashboardUiEvent.SelectSleepSource(second)); advanceUntilIdle()
        pending.complete(SleepOverview(OverviewSummaryStatus.AVAILABLE, BigDecimal("60"), "2026-12-11")); advanceUntilIdle()
        assertEquals(second, vm.uiState.value.selectedSleepSource)
        assertEquals(BigDecimal("420"), vm.uiState.value.sleepOverview.minutes)
    }

    private fun signedInAuth(): AuthRepository = object : FakeAuthRepository() {
        override suspend fun currentUser() = AuthUserDto("account-a", "UI test", null, null, null, null, "2026-12-01T00:00:00Z", "2026-12-01T00:00:00Z")
    }

    @Test
    fun accountLookupOfflineShowsAnErrorInsteadOfLoadingForeverAndCanRetry() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        var offline = true
        val repository = TestDashboardOverviewRepository()
        val auth = object : FakeAuthRepository() {
            override suspend fun currentUser(): AuthUserDto? {
                if (offline) throw IOException("offline")
                return AuthUserDto("account-a", "UI test", null, null, null, null, "2026-12-01T00:00:00Z", "2026-12-01T00:00:00Z")
            }
        }
        val vm = createViewModel(overview = repository, auth = auth); advanceUntilIdle()
        assertEquals(OverviewSummaryStatus.UNAVAILABLE, vm.uiState.value.activityOverview.status)
        assertEquals(OverviewSummaryStatus.UNAVAILABLE, vm.uiState.value.sleepOverview.status)
        assertNull(vm.uiState.value.activeGoalCount)
        assertEquals(0, repository.dailyCalls)
        offline = false
        vm.onEvent(DashboardUiEvent.RefreshOverview); advanceUntilIdle()
        assertEquals(1, repository.dailyCalls)
        assertEquals(OverviewSummaryStatus.NO_DATA, vm.uiState.value.activityOverview.status)
    }

    @Test
    fun returningToDashboardRechecksBackendAfterNetworkRecovery() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        var available = false
        val health = object : FoundationHealthApi {
            override suspend fun health(): ApiDataEnvelope<HealthStatusDto> {
                if (!available) throw IOException("offline")
                return ApiDataEnvelope(HealthStatusDto("ok", "connected", "foundation-v0.1"))
            }
        }
        val vm = createViewModel(health = health)
        advanceUntilIdle()
        assertEquals(BackendStatus.UNAVAILABLE, vm.uiState.value.backendStatus)
        available = true
        vm.onEvent(DashboardUiEvent.RefreshOverview)
        advanceUntilIdle()
        assertEquals(BackendStatus.CONNECTED, vm.uiState.value.backendStatus)
    }

    @Test
    fun accountIdentityIsClearedBeforeAnotherAccountsNavigationCanBeRestored() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        var current = AuthUserDto("account-a", "Account A", null, null, null, null, "2026-12-01T00:00:00Z", "2026-12-01T00:00:00Z")
        val auth = object : FakeAuthRepository() {
            override suspend fun currentUser(): AuthUserDto = current
        }
        val bus = AuthSessionEventBus()
        val vm = createViewModel(auth = auth, eventBus = bus)
        advanceUntilIdle()
        assertEquals("account-a", vm.uiState.value.accountId)
        bus.publish(AuthSessionEvent.SignedOut)
        advanceUntilIdle()
        assertNull(vm.uiState.value.accountId)
        current = current.copy(id = "account-b", fullName = "Account B")
        bus.publish(AuthSessionEvent.SignedIn)
        advanceUntilIdle()
        assertEquals("account-b", vm.uiState.value.accountId)
        assertEquals("Account B", vm.uiState.value.accountName)
    }

    private fun createViewModel(
        bodyMetrics: BodyMetricsRepository = TestBodyMetricsRepository(),
        eventBus: AuthSessionEventBus = AuthSessionEventBus(),
        auth: AuthRepository = Auth(),
        overview: DashboardOverviewRepository = TestDashboardOverviewRepository(),
        health: FoundationHealthApi = object : FoundationHealthApi {
            override suspend fun health(): ApiDataEnvelope<HealthStatusDto> = throw IllegalStateException("offline")
        },
    ) = DashboardViewModel(
        healthApi = health,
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
        overviewRepository = overview,
    )
}

private class TestDashboardOverviewRepository : DashboardOverviewRepository {
    var dailyCalls = 0
    var sourceCalls = 0
    var sleepCalls = 0
    var dailyResult = DailyOverview(ActivityOverview(OverviewSummaryStatus.NO_DATA), null)
    var sources = emptyList<OverviewSleepSource>()
    var dailyBlock: (suspend () -> DailyOverview)? = null
    var sleepBlock: (suspend (OverviewSleepSource) -> SleepOverview)? = null
    override suspend fun daily(date: LocalDate, timezone: String): DailyOverview { dailyCalls++; return dailyBlock?.invoke() ?: dailyResult }
    override suspend fun sleepSources(): List<OverviewSleepSource> { sourceCalls++; return sources }
    override suspend fun sleep(date: LocalDate, timezone: String, source: OverviewSleepSource): SleepOverview {
        sleepCalls++
        return sleepBlock?.invoke(source) ?: SleepOverview(OverviewSummaryStatus.AVAILABLE, BigDecimal("360"), date.toString())
    }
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
