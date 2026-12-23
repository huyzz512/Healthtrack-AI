package com.healthtrackai.app.feature.dashboard

import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.FabPosition
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.key
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navOptions
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.ui.tooling.preview.Preview
import com.healthtrackai.app.core.designsystem.HealthTrackTheme
import com.healthtrackai.app.core.designsystem.ThemeMode
import androidx.lifecycle.viewmodel.compose.viewModel
import com.healthtrackai.app.core.di.healthTrackEntryPoint
import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.FoundationHealthApi
import com.healthtrackai.app.core.network.contract.ApiFailure
import com.healthtrackai.app.core.presentation.FoundationFeature
import com.healthtrackai.app.core.navigation.DashboardTabDestination
import com.healthtrackai.app.core.navigation.FeatureNavigationTarget
import com.healthtrackai.app.core.navigation.RootNavigationDestination
import com.healthtrackai.app.core.navigation.navigationTarget
import com.healthtrackai.app.feature.auth.AuthFailure
import com.healthtrackai.app.feature.auth.AuthRepository
import com.healthtrackai.app.feature.auth.AuthSessionEvent
import com.healthtrackai.app.feature.auth.AuthSessionEventBus
import com.healthtrackai.app.feature.bodymetrics.BodyMetricDto
import com.healthtrackai.app.feature.bodymetrics.BodyMetricsFailure
import com.healthtrackai.app.feature.bodymetrics.BodyMetricsRepository
import com.healthtrackai.app.feature.bodymetrics.BodyMetricsRoute
import com.healthtrackai.app.feature.healthprofile.HealthProfileDto
import com.healthtrackai.app.feature.healthprofile.HealthProfileRepository
import com.healthtrackai.app.feature.healthprofile.HealthProfileRoute
import com.healthtrackai.app.feature.medicalrecords.MedicalRecordsRoute
import com.healthtrackai.app.feature.mood.MoodRepository
import com.healthtrackai.app.feature.mood.MoodRoute
import com.healthtrackai.app.feature.mood.MoodTrendDayDto
import com.healthtrackai.app.feature.mood.MoodTrendsQuery
import com.healthtrackai.app.feature.nutrition.FoodSummaryDto
import com.healthtrackai.app.feature.nutrition.NutritionRepository
import com.healthtrackai.app.feature.nutrition.NutritionRoute
import com.healthtrackai.app.feature.reminders.RemindersRoute
import com.healthtrackai.app.feature.reminders.RemindersUiEvent
import com.healthtrackai.app.feature.reminders.RemindersUiState
import com.healthtrackai.app.feature.reminders.TodayRoute
import com.healthtrackai.app.feature.reminders.remindersViewModel
import com.healthtrackai.app.feature.vitals.VitalSignDto
import com.healthtrackai.app.feature.vitals.VitalSignsQuery
import com.healthtrackai.app.feature.vitals.VitalSignsRepository
import com.healthtrackai.app.feature.vitals.VitalsRoute
import com.healthtrackai.app.ui.screens.insights.InsightsScreen
import com.healthtrackai.app.ui.screens.detail.HealthDetailScreen
import com.healthtrackai.app.feature.activity.ActivityRoute
import com.healthtrackai.app.feature.smartalerts.SmartAlertsRoute
import com.healthtrackai.app.feature.healthconnect.HealthConnectRoute
import com.healthtrackai.app.feature.analytics.AnalyticsRoute
import com.healthtrackai.app.feature.reports.ReportsRoute
import com.healthtrackai.app.feature.aiassistant.AiAssistantRoute
import com.healthtrackai.app.feature.aiassistant.AiAssistantBubble
import com.healthtrackai.app.feature.aiassistant.AiAssistantPresentation
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.healthtrackai.app.ui.screens.overview.OverviewScreen
import com.healthtrackai.app.ui.screens.profile.ProfileScreen
import com.healthtrackai.app.ui.screens.today.TodayScreen
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import com.healthtrackai.app.feature.healthdata.HealthDataContext
import com.healthtrackai.app.feature.bodymetrics.manualBodyRecord
import com.healthtrackai.app.feature.analytics.analyticsMessage
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle

enum class DashboardTab(val title: String) {
    HOME("Tổng quan"),
    TODAY("Hôm nay"),
    SOURCES("Phân tích"),
    PROFILE("Hồ sơ"),
}

private fun dashboardTabIcon(tab: DashboardTab, selected: Boolean): ImageVector = when (tab) {
    DashboardTab.HOME -> Icons.Rounded.Home
    DashboardTab.TODAY -> Icons.Rounded.CalendarToday
    DashboardTab.SOURCES -> Icons.Rounded.BarChart
    DashboardTab.PROFILE -> Icons.Rounded.Person
}

data class DashboardUiState(
    val isLoading: Boolean = false,
    val destinations: List<FoundationFeature> = FoundationFeature.dashboardDestinations,
    val errorMessage: String? = null,
    val backendStatus: BackendStatus = BackendStatus.CHECKING,
    val selectedTab: DashboardTab = DashboardTab.HOME,
    val selectedDayOffset: Int = 0,
    val isQuickAddOpen: Boolean = false,
    val accountName: String? = null,
    val accountId: String? = null,
    val isAuthenticated: Boolean? = null,
    val latestBodyMetric: BodyMetricDto? = null,
    val latestVitalSign: VitalSignDto? = null,
    val isLoadingBodyMetric: Boolean = false,
    val isSavingBodyMetric: Boolean = false,
    val bodyMetricError: String? = null,
    val healthProfile: HealthProfileDto? = null,
    val isLoadingHealthProfile: Boolean = false,
    val healthProfileError: String? = null,
    val foodSummary: FoodSummaryDto? = null,
    val isLoadingFoodSummary: Boolean = false,
    val foodSummaryError: String? = null,
    val todayMood: MoodTrendDayDto? = null,
    val isLoadingMood: Boolean = false,
    val moodError: String? = null,
    val activityOverview: ActivityOverview = ActivityOverview(),
    val activeGoalCount: Int? = null,
    val sleepOverview: SleepOverview = SleepOverview(),
    val sleepSources: List<OverviewSleepSource> = emptyList(),
    val selectedSleepSource: OverviewSleepSource? = null,
)

enum class BackendStatus { CHECKING, CONNECTED, UNAVAILABLE }

sealed interface DashboardUiEvent {
    data class SelectTab(val tab: DashboardTab) : DashboardUiEvent
    data class SelectDay(val offset: Int) : DashboardUiEvent
    data object OpenQuickAdd : DashboardUiEvent
    data object CloseQuickAdd : DashboardUiEvent
    data object Retry : DashboardUiEvent
    data class RecordBodyMetric(val heightCm: Double, val weightKg: Double) : DashboardUiEvent
    data object RefreshBodyMetric : DashboardUiEvent
    data object RefreshHealthProfile : DashboardUiEvent
    data object RefreshNutrition : DashboardUiEvent
    data object RefreshMood : DashboardUiEvent
    data object RefreshOverview : DashboardUiEvent
    data class SelectSleepSource(val source: OverviewSleepSource) : DashboardUiEvent
}

sealed interface DashboardUiEffect {
    data class ShowMessage(val message: String) : DashboardUiEffect
}

class DashboardViewModel(
    private val healthApi: FoundationHealthApi,
    private val bodyMetricsRepository: BodyMetricsRepository,
    private val healthProfileRepository: HealthProfileRepository,
    private val nutritionRepository: NutritionRepository,
    private val moodRepository: MoodRepository,
    private val authRepository: AuthRepository,
    private val authSessionEventBus: AuthSessionEventBus,
    private val serverTimeProvider: ServerTimeProvider,
    private val overviewRepository: DashboardOverviewRepository,
    private val healthContext: HealthDataContext? = null,
    private val vitalSignsRepository: VitalSignsRepository? = null,
) : ViewModel() {
    private val _uiState = MutableStateFlow(DashboardUiState())
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()
    private val effectChannel = Channel<DashboardUiEffect>(Channel.BUFFERED)
    val effects = effectChannel.receiveAsFlow()
    private var healthProfileRequestSequence = 0
    private var nutritionRequestSequence = 0
    private var moodRequestSequence = 0
    private var bodyRequestSequence = 0
    private var bodyMutationSequence = 0
    private var vitalRequestSequence = 0
    private var bodyAccountId: String? = null
    private var accountRequestSequence = 0
    private var overviewAccountId: String? = null
    private var dailySequence = 0
    private var sleepSourcesSequence = 0
    private var sleepSequence = 0
    private var dailyJob: Job? = null
    private var sleepSourcesJob: Job? = null
    private var sleepJob: Job? = null

    init { if(healthContext != null) viewModelScope.launch { healthContext.state.collect { selection ->
        if(selection.accountId == null) {
            bodyRequestSequence++; bodyMutationSequence++; bodyAccountId = null
            _uiState.value = _uiState.value.copy(latestBodyMetric = null, isLoadingBodyMetric = false, isSavingBodyMetric = false, bodyMetricError = null)
        } else refreshBodyMetric()
    } } }

    init {
        viewModelScope.launch {
            authSessionEventBus.events.collect { event ->
                when (event) {
                    AuthSessionEvent.NeedsSignIn, AuthSessionEvent.SignedOut -> {
                        bodyRequestSequence++; bodyMutationSequence++; vitalRequestSequence++; bodyAccountId = null
                        accountRequestSequence++
                        resetOverview(signedOut = true)
                        _uiState.value = _uiState.value.copy(
                            accountName = null,
                            accountId = null,
                            isAuthenticated = false,
                            latestBodyMetric = null,
                            latestVitalSign = null,
                            isLoadingBodyMetric = false,
                            isSavingBodyMetric = false,
                            bodyMetricError = null,
                            healthProfile = null,
                            isLoadingHealthProfile = false,
                            healthProfileError = null,
                            foodSummary = null,
                            isLoadingFoodSummary = false,
                            foodSummaryError = null,
                            todayMood = null,
                            isLoadingMood = false,
                            moodError = null,
                        )
                        healthProfileRequestSequence += 1
                        nutritionRequestSequence += 1
                        moodRequestSequence += 1
                    }
                    AuthSessionEvent.SignedIn -> {
                        refreshBackend()
                        resetOverview(signedOut = false)
                        _uiState.value = _uiState.value.copy(isAuthenticated = true, accountId = null)
                        refreshAccount()
                        refreshBodyMetric()
                        refreshLatestVital()
                        refreshHealthProfile()
                        refreshNutrition()
                        refreshMood()
                    }
                }
            }
        }
        refreshBackend()
        refreshAccount()
        refreshBodyMetric()
        refreshLatestVital()
        refreshHealthProfile()
        refreshNutrition()
        refreshMood()
    }

    fun onEvent(event: DashboardUiEvent) {
        when (event) {
            is DashboardUiEvent.SelectTab -> _uiState.value = _uiState.value.copy(selectedTab = event.tab)
            is DashboardUiEvent.SelectDay -> _uiState.value = _uiState.value.copy(selectedDayOffset = event.offset)
            DashboardUiEvent.OpenQuickAdd -> _uiState.value = _uiState.value.copy(isQuickAddOpen = true)
            DashboardUiEvent.CloseQuickAdd -> _uiState.value = _uiState.value.copy(isQuickAddOpen = false)
            DashboardUiEvent.Retry -> {
                _uiState.value = _uiState.value.copy(backendStatus = BackendStatus.CHECKING)
                effectChannel.trySend(DashboardUiEffect.ShowMessage("Đang kiểm tra lại kết nối mạng."))
                refreshBackend()
                refreshAccount()
                refreshBodyMetric()
                refreshLatestVital()
                refreshHealthProfile()
                refreshNutrition()
                refreshMood()
            }
            is DashboardUiEvent.RecordBodyMetric -> recordBodyMetric(event.heightCm, event.weightKg)
            DashboardUiEvent.RefreshBodyMetric -> {
                refreshBodyMetric()
                viewModelScope.launch { healthContext?.restoreOrNull()?.accountId?.let { healthContext.invalidate(it) } }
            }
            DashboardUiEvent.RefreshHealthProfile -> refreshHealthProfile()
            DashboardUiEvent.RefreshNutrition -> refreshNutrition()
            DashboardUiEvent.RefreshMood -> refreshMood()
            DashboardUiEvent.RefreshOverview -> {
                refreshBackend()
                refreshLatestVital()
                if (overviewAccountId == null && _uiState.value.activityOverview.status == OverviewSummaryStatus.UNAVAILABLE) refreshAccount()
                else refreshOverview()
            }
            is DashboardUiEvent.SelectSleepSource -> {
                val source = _uiState.value.sleepSources.firstOrNull { it.sameSource(event.source) }
                if (source != null && _uiState.value.isAuthenticated == true) {
                    _uiState.value = _uiState.value.copy(selectedSleepSource = source)
                    refreshSleep(source)
                }
            }
        }
    }

    private fun refreshAccount() {
        val sequence = ++accountRequestSequence
        viewModelScope.launch {
            try {
                val user = authRepository.currentUser()
                if (sequence != accountRequestSequence) return@launch
                if (user == null || user.id != overviewAccountId) resetOverview(signedOut = user == null)
                overviewAccountId = user?.id
                _uiState.value = _uiState.value.copy(
                    accountName = user?.fullName,
                    accountId = user?.id,
                    isAuthenticated = user != null,
                )
                if (user != null) refreshOverview()
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (sequence != accountRequestSequence) return@launch
                if (failure is ApiFailure && failure.code in AUTH_FAILURE_CODES) {
                    resetOverview(signedOut = true)
                    _uiState.value = _uiState.value.copy(
                        accountName = null,
                        accountId = null,
                        isAuthenticated = false,
                        latestBodyMetric = null,
                        bodyMetricError = null,
                    )
                } else {
                    resetOverview(signedOut = false)
                    val message = failure.analyticsMessage("Không tải được tài khoản. Hãy kiểm tra kết nối rồi thử lại.")
                    _uiState.value = _uiState.value.copy(
                        activityOverview = ActivityOverview(OverviewSummaryStatus.UNAVAILABLE, error = message),
                        sleepOverview = SleepOverview(OverviewSummaryStatus.UNAVAILABLE, error = message),
                    )
                }
            }
        }
    }

    private fun resetOverview(signedOut: Boolean) {
        dailySequence++; sleepSourcesSequence++; sleepSequence++
        dailyJob?.cancel(); sleepSourcesJob?.cancel(); sleepJob?.cancel()
        overviewAccountId = null
        val status = if (signedOut) OverviewSummaryStatus.SIGN_IN_REQUIRED else OverviewSummaryStatus.LOADING
        _uiState.value = _uiState.value.copy(activityOverview = ActivityOverview(status), activeGoalCount = null,
            sleepOverview = SleepOverview(status), sleepSources = emptyList(), selectedSleepSource = null)
    }

    private fun refreshOverview() {
        val account = overviewAccountId ?: return
        if (_uiState.value.isAuthenticated != true) return
        val zone = ZoneId.systemDefault()
        val today = serverTimeProvider.now().atZone(zone).toLocalDate()
        if (dailyJob?.isActive != true) {
            val sequence = ++dailySequence
            _uiState.value = _uiState.value.copy(activityOverview = ActivityOverview(), activeGoalCount = null)
            dailyJob = viewModelScope.launch {
                try {
                    val result = overviewRepository.daily(today, zone.id)
                    if (sequence == dailySequence && account == overviewAccountId) {
                        _uiState.value = _uiState.value.copy(activityOverview = result.activity, activeGoalCount = result.activeGoalCount)
                    }
                } catch (failure: Exception) {
                    if (failure is CancellationException) throw failure
                    if (sequence == dailySequence && account == overviewAccountId) {
                        if (failure is ApiFailure && failure.code in AUTH_FAILURE_CODES) {
                            resetOverview(signedOut = true)
                            _uiState.value = _uiState.value.copy(accountName = null, isAuthenticated = false)
                        } else _uiState.value = _uiState.value.copy(activityOverview = ActivityOverview(OverviewSummaryStatus.UNAVAILABLE,
                            error = failure.analyticsMessage("Không tải được tóm tắt hoạt động.")), activeGoalCount = null)
                    }
                }
            }
        }
        if (account != overviewAccountId || _uiState.value.isAuthenticated != true) return
        if (sleepSourcesJob?.isActive != true) {
            val sequence = ++sleepSourcesSequence
            sleepSequence++
            sleepJob?.cancel()
            _uiState.value = _uiState.value.copy(sleepOverview = SleepOverview())
            sleepSourcesJob = viewModelScope.launch {
                try {
                    val sources = overviewRepository.sleepSources()
                    if (sequence != sleepSourcesSequence || account != overviewAccountId) return@launch
                    val selected = sources.firstOrNull { it.sameSource(_uiState.value.selectedSleepSource) }
                    if (selected != null) {
                        _uiState.value = _uiState.value.copy(sleepSources = sources, selectedSleepSource = selected, sleepOverview = SleepOverview())
                        refreshSleep(selected)
                    } else if (sources.isEmpty()) {
                        val zone = ZoneId.systemDefault()
                        val manual = runCatching {
                            overviewRepository.manualSleep(serverTimeProvider.now().atZone(zone).toLocalDate(), zone.id)
                        }.getOrDefault(SleepOverview(OverviewSummaryStatus.NOT_SYNCED))
                        if (sequence == sleepSourcesSequence && account == overviewAccountId) {
                            _uiState.value = _uiState.value.copy(sleepSources = sources, selectedSleepSource = null, sleepOverview = manual)
                        }
                    } else {
                        _uiState.value = _uiState.value.copy(sleepSources = sources, selectedSleepSource = null, sleepOverview = SleepOverview(OverviewSummaryStatus.CHOOSE_SOURCE))
                    }
                } catch (failure: Exception) {
                    if (failure is CancellationException) throw failure
                    if (sequence == sleepSourcesSequence && account == overviewAccountId) {
                        if (failure is ApiFailure && failure.code in AUTH_FAILURE_CODES) {
                            resetOverview(signedOut = true)
                            _uiState.value = _uiState.value.copy(accountName = null, isAuthenticated = false)
                        } else _uiState.value = _uiState.value.copy(sleepOverview = SleepOverview(OverviewSummaryStatus.UNAVAILABLE,
                            error = failure.analyticsMessage("Không tải được nguồn giấc ngủ.")))
                    }
                }
            }
        }
    }

    private fun refreshSleep(source: OverviewSleepSource) {
        val account = overviewAccountId ?: return
        val sequence = ++sleepSequence
        sleepJob?.cancel()
        _uiState.value = _uiState.value.copy(sleepOverview = SleepOverview())
        viewModelScope.launch {
            val zone = ZoneId.systemDefault()
            try {
                val result = overviewRepository.sleep(serverTimeProvider.now().atZone(zone).toLocalDate(), zone.id, source)
                if (sequence == sleepSequence && account == overviewAccountId) _uiState.value = _uiState.value.copy(sleepOverview = result)
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (sequence == sleepSequence && account == overviewAccountId) {
                    if (failure is ApiFailure && failure.code in AUTH_FAILURE_CODES) {
                        resetOverview(signedOut = true)
                        _uiState.value = _uiState.value.copy(accountName = null, isAuthenticated = false)
                    } else _uiState.value = _uiState.value.copy(sleepOverview = SleepOverview(OverviewSummaryStatus.UNAVAILABLE,
                        error = failure.analyticsMessage("Không tải được thời lượng ngủ.")))
                }
            }
        }.also { sleepJob = it }
    }

    private fun refreshBodyMetric() {
        val sequence = ++bodyRequestSequence
        _uiState.value = _uiState.value.copy(isLoadingBodyMetric = true)
        viewModelScope.launch {
            try {
                val owner = authRepository.currentAccountId()
                if(sequence != bodyRequestSequence) return@launch
                if(owner != bodyAccountId) {
                    bodyAccountId = owner
                    _uiState.value = _uiState.value.copy(latestBodyMetric = null, bodyMetricError = null)
                }
                if(owner == null) { _uiState.value = _uiState.value.copy(latestBodyMetric = null, isLoadingBodyMetric = false); return@launch }
                val fence = healthContext?.fence()
                val latest = bodyMetricsRepository.latest()
                if(sequence != bodyRequestSequence) return@launch
                if(authRepository.currentAccountId() != owner || (fence != null && !healthContext.isCurrent(fence))) {
                    _uiState.value = _uiState.value.copy(latestBodyMetric = null, isLoadingBodyMetric = false)
                    return@launch
                }
                _uiState.value = _uiState.value.copy(
                    latestBodyMetric = latest.manualBodyRecord(),
                    isLoadingBodyMetric = false,
                    bodyMetricError = null,
                )
            } catch (failure: CancellationException) { throw failure
            } catch (failure: com.healthtrackai.app.core.network.contract.ApiFailure) {
                if(sequence != bodyRequestSequence) return@launch
                val authenticationFailure = failure.code in AUTH_FAILURE_CODES
                val ownerChanged = try { authRepository.currentAccountId() != bodyAccountId } catch(e: CancellationException) { throw e } catch(_: AuthFailure) { true }
                _uiState.value = _uiState.value.copy(
                    latestBodyMetric = if(authenticationFailure || ownerChanged) null else _uiState.value.latestBodyMetric,
                    isLoadingBodyMetric = false,
                    bodyMetricError = if (authenticationFailure) null else failure.message,
                    isAuthenticated = if (authenticationFailure) false else _uiState.value.isAuthenticated,
                )
            }

        }
    }

    private fun refreshLatestVital() {
        val repo = vitalSignsRepository ?: return
        val sequence = ++vitalRequestSequence
        viewModelScope.launch {
            try {
                val page = repo.list(VitalSignsQuery(page = 1, pageSize = 5))
                if (sequence == vitalRequestSequence) {
                    val latest = page.data.firstOrNull { it.heartRateBpm != null } ?: page.data.firstOrNull()
                    _uiState.value = _uiState.value.copy(latestVitalSign = latest)
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                // Keep previously confirmed vital if temporarily unavailable.
            }
        }
    }

    private fun refreshHealthProfile() {
        val requestSequence = ++healthProfileRequestSequence
        _uiState.value = _uiState.value.copy(isLoadingHealthProfile = true)
        viewModelScope.launch {
            try {
                val profile = healthProfileRepository.get()
                if (requestSequence == healthProfileRequestSequence) {
                    _uiState.value = _uiState.value.copy(
                        healthProfile = profile,
                        isLoadingHealthProfile = false,
                        healthProfileError = null,
                    )
                }
            } catch (failure: ApiFailure) {
                if (requestSequence == healthProfileRequestSequence) {
                    val authenticationFailure = failure.code in AUTH_FAILURE_CODES
                    _uiState.value = _uiState.value.copy(
                        isLoadingHealthProfile = false,
                        healthProfileError = if (authenticationFailure) null else failure.message,
                        isAuthenticated = if (authenticationFailure) false else _uiState.value.isAuthenticated,
                        healthProfile = if (authenticationFailure) null else _uiState.value.healthProfile,
                    )
                }
            }
        }
    }

    private fun refreshNutrition() {
        val sequence = ++nutritionRequestSequence
        _uiState.value = _uiState.value.copy(isLoadingFoodSummary = true)
        viewModelScope.launch {
            try {
                val zone = ZoneId.systemDefault()
                val today = serverTimeProvider.now().atZone(zone).toLocalDate()
                val summary = nutritionRepository.summary(today, zone.id)
                if (sequence == nutritionRequestSequence) {
                    _uiState.value = _uiState.value.copy(
                        foodSummary = summary,
                        isLoadingFoodSummary = false,
                        foodSummaryError = null,
                    )
                }
            } catch (failure: ApiFailure) {
                if (sequence == nutritionRequestSequence) {
                    val authFailure = failure.code in AUTH_FAILURE_CODES
                    _uiState.value = _uiState.value.copy(
                        isLoadingFoodSummary = false,
                        foodSummaryError = if (authFailure) null else failure.message,
                        isAuthenticated = if (authFailure) false else _uiState.value.isAuthenticated,
                        foodSummary = if (authFailure) null else _uiState.value.foodSummary,
                    )
                }
            }
        }
    }

    private fun refreshMood() {
        val sequence = ++moodRequestSequence
        _uiState.value = _uiState.value.copy(isLoadingMood = true)
        viewModelScope.launch {
            try {
                val zone = ZoneId.systemDefault()
                val today = serverTimeProvider.now().atZone(zone).toLocalDate()
                val trends = moodRepository.trends(MoodTrendsQuery(today, today, zone.id))
                if (sequence == moodRequestSequence) {
                    _uiState.value = _uiState.value.copy(
                        todayMood = trends.days.lastOrNull(),
                        isLoadingMood = false,
                        moodError = null,
                    )
                }
            } catch (failure: ApiFailure) {
                if (sequence == moodRequestSequence) {
                    val authFailure = failure.code in AUTH_FAILURE_CODES
                    _uiState.value = _uiState.value.copy(
                        isLoadingMood = false,
                        moodError = if (authFailure) null else failure.message,
                        isAuthenticated = if (authFailure) false else _uiState.value.isAuthenticated,
                        todayMood = if (authFailure) null else _uiState.value.todayMood,
                    )
                }
            }
        }
    }

    private fun recordBodyMetric(heightCm: Double, weightKg: Double) {
        if (_uiState.value.isSavingBodyMetric) return
        val sequence = ++bodyMutationSequence
        _uiState.value = _uiState.value.copy(isSavingBodyMetric = true, bodyMetricError = null)
        viewModelScope.launch {
            try {
                val owner = authRepository.currentAccountId() ?: throw AuthFailure("AUTH_REQUIRED")
                val fence = healthContext?.fence()
                val metric = bodyMetricsRepository.create(
                    idempotencyKey = UUID.randomUUID().toString(),
                    heightCm = heightCm,
                    weightKg = weightKg,
                )
                if(sequence != bodyMutationSequence) return@launch
                if(authRepository.currentAccountId() != owner || (fence != null && !healthContext.isCurrent(fence))) {
                    _uiState.value = _uiState.value.copy(isSavingBodyMetric = false)
                    return@launch
                }
                bodyRequestSequence++; bodyAccountId = owner
                _uiState.value = _uiState.value.copy(
                    latestBodyMetric = metric.manualBodyRecord(),
                    isSavingBodyMetric = false,
                    bodyMetricError = null,
                )
                healthContext?.invalidate(owner)
                effectChannel.send(DashboardUiEffect.ShowMessage("Số đo đã được lưu và đồng bộ với máy chủ."))
            } catch (failure: CancellationException) { throw failure
            } catch (failure: BodyMetricsFailure) {
                if(sequence != bodyMutationSequence) return@launch
                val authenticationFailure = failure.code in AUTH_FAILURE_CODES
                _uiState.value = _uiState.value.copy(
                    isSavingBodyMetric = false,
                    latestBodyMetric = if(authenticationFailure) null else _uiState.value.latestBodyMetric,
                    bodyMetricError = if (authenticationFailure) null else failure.message,
                    isAuthenticated = if (authenticationFailure) false else _uiState.value.isAuthenticated,
                )
                if (!authenticationFailure) {
                    effectChannel.send(DashboardUiEffect.ShowMessage(failure.message ?: "Không thể đồng bộ số đo cơ thể."))
                }
            } catch (failure: AuthFailure) {
                if(sequence != bodyMutationSequence) return@launch
                val authenticationFailure = failure.code in AUTH_FAILURE_CODES
                _uiState.value = _uiState.value.copy(
                    isSavingBodyMetric = false,
                    latestBodyMetric = if(authenticationFailure) null else _uiState.value.latestBodyMetric,
                    bodyMetricError = if (authenticationFailure) null else failure.message,
                    isAuthenticated = if (authenticationFailure) false else _uiState.value.isAuthenticated,
                )
                if (!authenticationFailure) {
                    effectChannel.send(DashboardUiEffect.ShowMessage(failure.message ?: "Không thể đồng bộ số đo cơ thể."))
                }
            }
        }
    }

    private fun refreshBackend() {
        viewModelScope.launch {
            val status = runCatching {
                val health = healthApi.health().data.toDomain()
                if (health.status == com.healthtrackai.app.core.network.contract.ServiceStatus.OK &&
                    health.database == com.healthtrackai.app.core.network.contract.DatabaseStatus.CONNECTED
                ) BackendStatus.CONNECTED else BackendStatus.UNAVAILABLE
            }.getOrDefault(BackendStatus.UNAVAILABLE)
            _uiState.value = _uiState.value.copy(backendStatus = status)
        }
    }

    private companion object {
        val AUTH_FAILURE_CODES = setOf(
            "AUTH_REQUIRED",
            "AUTH_REFRESH_INVALID",
            "AUTH_TOKEN_EXPIRED",
            "AUTH_TOKEN_INVALID",
            "SESSION_STORAGE_ERROR",
        )
    }
}

@Composable
private fun dashboardViewModel(): DashboardViewModel {
    val context = LocalContext.current.applicationContext
    val entryPoint = remember(context) { healthTrackEntryPoint(context) }
    val api = entryPoint.foundationHealthApi()
    val bodyMetricsRepository = entryPoint.bodyMetricsRepository()
    val healthProfileRepository = entryPoint.healthProfileRepository()
    val nutritionRepository = entryPoint.nutritionRepository()
    val moodRepository = entryPoint.moodRepository()
    val authRepository = entryPoint.authRepository()
    val authSessionEventBus = entryPoint.authSessionEventBus()
    val serverTimeProvider = entryPoint.serverTimeProvider()
    val overviewRepository = remember(entryPoint) { ApiDashboardOverviewRepository(entryPoint.phaseApi(), authRepository) }
    val healthContext = entryPoint.healthDataContext()
    val vitalSignsRepository = entryPoint.vitalSignsRepository()
    val factory = remember(
        api,
        bodyMetricsRepository,
        healthProfileRepository,
        nutritionRepository,
        moodRepository,
        authRepository,
        authSessionEventBus,
        serverTimeProvider,
        overviewRepository,
        healthContext,
        vitalSignsRepository,
    ) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                DashboardViewModel(
                    api,
                    bodyMetricsRepository,
                    healthProfileRepository,
                    nutritionRepository,
                    moodRepository,
                    authRepository,
                    authSessionEventBus,
                    serverTimeProvider,
                    overviewRepository,
                    healthContext,
                    vitalSignsRepository,
                ) as T
        }
    }
    return viewModel(factory = factory)
}

@Composable
fun DashboardRoute(
    onNavigate: (RootNavigationDestination) -> Unit,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onThemeModeChange: (ThemeMode) -> Unit = {},
    smartAlertId: String? = null,
    viewModel: DashboardViewModel = dashboardViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(DashboardUiEvent.RefreshOverview) }
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is DashboardUiEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
            }
        }
    }
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        DashboardScreen(
            state = state,
            onEvent = viewModel::onEvent,
            onNavigateRoot = onNavigate,
            themeMode = themeMode,
            onThemeModeChange = onThemeModeChange,
            smartAlertId = smartAlertId,
            modifier = Modifier.padding(padding),
        )
    }
}

@Composable
fun DashboardScreen(
    state: DashboardUiState,
    onEvent: (DashboardUiEvent) -> Unit,
    modifier: Modifier = Modifier,
    onNavigateRoot: (RootNavigationDestination) -> Unit = {},
    reminderState: RemindersUiState? = null,
    onReminderEvent: ((RemindersUiEvent) -> Unit)? = null,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onThemeModeChange: (ThemeMode) -> Unit = {},
    smartAlertId: String? = null,
) {
    // Saved tab back stacks and their ViewModels must never cross account boundaries.
    key(state.accountId) {
        val scopedRemindersViewModel = if (reminderState == null && onReminderEvent == null) {
            remindersViewModel("dashboard-reminders-${state.accountId.orEmpty()}")
        } else {
            null
        }
        val effectiveReminderState = reminderState
            ?: scopedRemindersViewModel?.uiState?.collectAsStateWithLifecycle()?.value
        val effectiveOnReminderEvent = onReminderEvent
            ?: scopedRemindersViewModel?.let { vm -> { event: RemindersUiEvent -> vm.onEvent(event) } }
        DashboardAccountContent(
            state = state, onEvent = onEvent, onNavigateRoot = onNavigateRoot,
            reminderState = effectiveReminderState, onReminderEvent = effectiveOnReminderEvent,
            themeMode = themeMode, onThemeModeChange = onThemeModeChange,
            smartAlertId = smartAlertId, modifier = modifier,
        )
    }
}

@Composable
private fun DashboardAccountContent(
    state: DashboardUiState,
    onEvent: (DashboardUiEvent) -> Unit,
    modifier: Modifier = Modifier,
    onNavigateRoot: (RootNavigationDestination) -> Unit = {},
    reminderState: RemindersUiState? = null,
    onReminderEvent: ((RemindersUiEvent) -> Unit)? = null,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onThemeModeChange: (ThemeMode) -> Unit = {},
    smartAlertId: String? = null,
) {
    val tabsNavController = rememberNavController()
    val assistantVm = com.healthtrackai.app.feature.aiassistant.aiAssistantViewModel()
    val assistantState by assistantVm.state.collectAsStateWithLifecycle()
    var assistantPresentation by rememberSaveable { mutableStateOf(AiAssistantPresentation.BUBBLE) }
    var nutritionEntryDate by rememberSaveable { mutableStateOf<String?>(null) }
    val backStackEntry by tabsNavController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: "overview"
    LaunchedEffect(currentRoute) {
        if (currentRoute == DashboardTab.HOME.route || currentRoute == DashboardTab.PROFILE.route) onEvent(DashboardUiEvent.RefreshOverview)
    }
    val navigationDividerColor = MaterialTheme.colorScheme.outlineVariant
    val fontScale = LocalDensity.current.fontScale
    val haptics = LocalHapticFeedback.current
    fun navigateToTab(tab: DashboardTab) {
        tabsNavController.navigate(tab.route, navOptions {
            popUpTo(tabsNavController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        })
    }
    val navigateToFeature: (FoundationFeature) -> Unit = { feature ->
        if (feature == FoundationFeature.Nutrition) nutritionEntryDate = null
        if (feature == FoundationFeature.AiAssistant) assistantPresentation = AiAssistantPresentation.CHAT
        else when (val target = feature.navigationTarget()) {
            is FeatureNavigationTarget.Root -> onNavigateRoot(target.destination)
            is FeatureNavigationTarget.Tab -> navigateToTab(
                when (target.destination) {
                    DashboardTabDestination.HOME -> DashboardTab.HOME
                    DashboardTabDestination.INSIGHTS -> DashboardTab.SOURCES
                },
            )
            is FeatureNavigationTarget.Detail -> {
                tabsNavController.navigate("detail/${target.route}") {
                    launchSingleTop = true
                }
            }
        }
    }
    LaunchedEffect(smartAlertId) {
        if (!smartAlertId.isNullOrBlank()) {
            tabsNavController.navigate("detail/smart-alerts/$smartAlertId") { launchSingleTop = true }
        }
    }
    val isDetailRoute = currentRoute.startsWith("detail/") || currentRoute == "health-guide"
    val isAnalyticsTab = currentRoute == DashboardTab.SOURCES.route
    val showAiBubbleOverlay = (!isDetailRoute && !isAnalyticsTab && state.isAuthenticated != false) || assistantPresentation != AiAssistantPresentation.BUBBLE
    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            if (showAiBubbleOverlay) {
                AiAssistantBubble(assistantPresentation, vm = assistantVm) { assistantPresentation = it }
            }
        },
        floatingActionButtonPosition = FabPosition.End,
        bottomBar = {
            if (!isDetailRoute) NavigationBar(
                modifier = Modifier.drawBehind {
                    drawLine(
                        color = navigationDividerColor,
                        start = Offset(0f, 0f),
                        end = Offset(size.width, 0f),
                        strokeWidth = 0.5.dp.toPx(),
                    )
                },
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp,
            ) {
                DashboardTab.entries.forEach { tab ->
                    val selected = currentRoute == tab.route
                    NavigationBarItem(
                        modifier = Modifier.testTag("dashboard-tab-${tab.name.lowercase()}"),
                        selected = selected,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.KeyboardTap)
                            navigateToTab(tab)
                        },
                        icon = {
                            Box(
                                modifier = Modifier.size(width = 52.dp, height = 28.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    dashboardTabIcon(tab, selected),
                                    contentDescription = tab.title,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        },
                        label = {
                            Text(
                                text = tab.title,
                                fontSize = if (fontScale >= 1.5f) 8.5.sp else 11.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = Color.Transparent,
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    )
                }
            }
        },
    ) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding)) {
            if (state.isAuthenticated == false) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant,
                    ),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Đăng nhập để đồng bộ dữ liệu sức khỏe", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Xem lại lịch sử đo, nhắc nhở và báo cáo cá nhân trên mọi thiết bị.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Button(
                            onClick = { onNavigateRoot(RootNavigationDestination.AUTH) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Đăng nhập")
                        }
                    }
                }
            }
            NavHost(
                navController = tabsNavController,
                startDestination = DashboardTab.HOME.route,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                enterTransition = { fadeIn(animationSpec = tween(220)) },
                exitTransition = { fadeOut(animationSpec = tween(220)) },
                popEnterTransition = { fadeIn(animationSpec = tween(220)) },
                popExitTransition = { fadeOut(animationSpec = tween(220)) },
            ) {
            composable(DashboardTab.HOME.route) {
                OverviewScreen(
                    healthState=com.healthtrackai.app.feature.healthdata.healthOverviewState("home-health-overview"),
                    state = state,
                    onEvent = onEvent,
                    onNavigate = navigateToFeature,
                    reminderState = reminderState,
                    onReminderEvent = onReminderEvent,
                    briefingState = assistantState,
                    onBriefing = { days -> assistantVm.startInsight("BRIEFING", days = days); assistantPresentation = AiAssistantPresentation.CHAT },
                    onOpenBriefing = { assistantPresentation = AiAssistantPresentation.CHAT },
                )
            }
            composable(DashboardTab.TODAY.route) {
                TodayRoute(onOpenNutrition = { date -> navigateToFeature(FoundationFeature.Nutrition); nutritionEntryDate = date.toString() }, onOpenAnalytics = { navigateToTab(DashboardTab.SOURCES) })
            }
            composable(DashboardTab.SOURCES.route) {
                AnalyticsRoute(
                    onGuide = { tabsNavController.navigate("health-guide") },
                    onExplain = { section, metric ->
                        assistantVm.startInsight("EXPLAIN", section, metric)
                        assistantPresentation = AiAssistantPresentation.CHAT
                    },
                )
            }
            composable("health-guide") { InsightsScreen(onBack = { tabsNavController.popBackStack() }) }
            composable(DashboardTab.PROFILE.route) {
                ProfileScreen(
                    onNavigate = navigateToFeature,
                    themeMode = themeMode,
                    onThemeModeChange = onThemeModeChange,
                    waterTargetMl = reminderState?.waterSummary?.targetAmountMl,
                    accountName = state.accountName,
                    bodyMetric = state.latestBodyMetric,
                    isLoadingBodyMetric = state.isLoadingBodyMetric,
                    bodyMetricError = state.bodyMetricError,
                    healthProfile = state.healthProfile,
                    isLoadingHealthProfile = state.isLoadingHealthProfile,
                    healthProfileError = state.healthProfileError,
                    activeGoalCount = state.activeGoalCount,
                    activityStatus = state.activityOverview.status,
                )
            }
            composable(
                route = "detail/smart-alerts/{alertId}",
                enterTransition = { slideInHorizontally(tween(320)) { it / 5 } + fadeIn(tween(250)) },
                popExitTransition = { slideOutHorizontally(tween(320)) { it / 5 } + fadeOut(tween(250)) },
                arguments = listOf(navArgument("alertId") { type = NavType.StringType }),
            ) { entry ->
                SmartAlertsRoute(
                    onBack = { tabsNavController.popBackStack() },
                    initialAlertId = entry.arguments?.getString("alertId"),
                )
            }
            composable(
                route = "detail/{featureRoute}",
                enterTransition = { slideInHorizontally(tween(320)) { it / 5 } + fadeIn(tween(250)) },
                exitTransition = { fadeOut(tween(220)) },
                popEnterTransition = { fadeIn(tween(250)) },
                popExitTransition = { slideOutHorizontally(tween(320)) { it / 5 } + fadeOut(tween(250)) },
                arguments = listOf(navArgument("featureRoute") { type = NavType.StringType }),
            ) { entry ->
                val feature = FoundationFeature.fromRoute(entry.arguments?.getString("featureRoute").orEmpty())
                if (feature == FoundationFeature.BodyMetrics) {
                    BodyMetricsRoute(
                        onBack = { tabsNavController.popBackStack() },
                        onDataChanged = { onEvent(DashboardUiEvent.RefreshBodyMetric) },
                    )
                } else if (feature == FoundationFeature.HealthProfile) {
                    HealthProfileRoute(
                        onBack = { tabsNavController.popBackStack() },
                        onDataChanged = { onEvent(DashboardUiEvent.RefreshHealthProfile) },
                        currentBody = state.latestBodyMetric, bodyLoading = state.isLoadingBodyMetric, bodyError = state.bodyMetricError,
                        onOpenBody = { navigateToFeature(FoundationFeature.BodyMetrics) },
                    )
                } else if (feature == FoundationFeature.Reminders) {
                    RemindersRoute(onBack = { tabsNavController.popBackStack() })
                } else if (feature == FoundationFeature.Vitals) {
                    VitalsRoute(
                        onBack = { tabsNavController.popBackStack() },
                        onOpenSmartAlerts = { tabsNavController.navigate("detail/smart-alerts") { launchSingleTop = true } },
                    )
                } else if (feature == FoundationFeature.MedicalRecords) {
                    MedicalRecordsRoute(onBack = { tabsNavController.popBackStack() })
                } else if (feature == FoundationFeature.Nutrition) {
                    NutritionRoute(
                        onBack = { tabsNavController.popBackStack() },
                        onDataChanged = { onEvent(DashboardUiEvent.RefreshNutrition) },
                        initialDate = nutritionEntryDate?.let(java.time.LocalDate::parse),
                    )
                } else if (feature == FoundationFeature.Mood) {
                    MoodRoute(
                        onBack = { tabsNavController.popBackStack() },
                        onDataChanged = { onEvent(DashboardUiEvent.RefreshMood) },
                    )
                } else if (feature == FoundationFeature.Activity) {
                    ActivityRoute(onBack = { tabsNavController.popBackStack() })
                } else if (feature == FoundationFeature.Sleep) {
                    com.healthtrackai.app.feature.sleep.SleepRoute(
                        onBack = { tabsNavController.popBackStack() },
                        onOpenHealthConnect = { navigateToFeature(FoundationFeature.HealthConnect) },
                    )
                } else if (feature == FoundationFeature.HealthConnect) {
                    HealthConnectRoute(onBack = { tabsNavController.popBackStack() })
                } else if (feature == FoundationFeature.SmartAlerts) {
                    SmartAlertsRoute(onBack = { tabsNavController.popBackStack() })
                } else if (feature == FoundationFeature.Reports) {
                    ReportsRoute(onBack = { tabsNavController.popBackStack() })
                } else if (feature == FoundationFeature.AiAssistant) {
                    AiAssistantRoute(onBack = { tabsNavController.popBackStack() })
                } else {
                    HealthDetailScreen(
                        feature = feature,
                        onBack = { tabsNavController.popBackStack() },
                        bodyMetric = state.latestBodyMetric,
                        isLoadingBodyMetric = state.isLoadingBodyMetric,
                        bodyMetricError = state.bodyMetricError,
                    )
                    }
                }
            }
        }
    }
}

private val DashboardTab.route: String
    get() = when (this) {
        DashboardTab.HOME -> "overview"
        DashboardTab.TODAY -> "today"
        DashboardTab.SOURCES -> "insights"
        DashboardTab.PROFILE -> "profile"
    }

@Preview(showBackground = true, name = "Trang chủ · Tổng quan", widthDp = 393, heightDp = 852)
@Composable
private fun DashboardOverviewPreview() {
    HealthTrackTheme {
        DashboardScreen(
            state = DashboardUiState(backendStatus = BackendStatus.UNAVAILABLE),
            onEvent = {},
        )
    }
}
