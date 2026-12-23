package com.healthtrackai.app.feature.activity

import com.healthtrackai.app.core.presentation.formatHealthNumber
import com.healthtrackai.app.core.presentation.formatHealthPercent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import com.healthtrackai.app.ui.components.HealthEmptyState
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.healthtrackai.app.core.di.healthTrackEntryPoint
import com.healthtrackai.app.core.network.contract.ApiFailure
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import com.healthtrackai.app.core.network.contract.PhaseApi
import com.healthtrackai.app.feature.auth.AuthRepository
import com.healthtrackai.app.feature.healthdata.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import com.healthtrackai.app.R
import com.healthtrackai.app.ui.components.EnumChipGroup
import com.healthtrackai.app.feature.analytics.analyticsLabel
import com.healthtrackai.app.feature.analytics.analyticsUnit
import com.healthtrackai.app.feature.analytics.analyticsFailure
import com.healthtrackai.app.feature.analytics.analyticsMessage
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import retrofit2.Response
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

data class ActivityUiState(
    val loading: Boolean = true,
    val saving: Boolean = false,
    val workouts: List<JsonObject> = emptyList(),
    val history: List<JsonObject> = emptyList(),
    val goals: List<JsonObject> = emptyList(),
    val progress: Map<String, JsonObject> = emptyMap(),
    val recommendations: List<JsonObject> = emptyList(),
    val sources: JsonObject? = null,
    val error: String? = null,
    val message: String? = null,
    val progressDate: String = LocalDate.now().toString(),
    val defaultSource: JsonObject? = null,
    val pages: Map<String, Int> = emptyMap(),
    val totals: Map<String, Int> = emptyMap(),
    val loadingMore: Boolean = false,
    val loadingProgress: Set<String> = emptySet(),
    val summary: JsonObject? = null,
    val goalRevisionsGoalTitle: String? = null,
    val goalRevisions: List<JsonObject> = emptyList(),
)

class ActivityViewModel(private val api: PhaseApi, private val auth: AuthRepository, private val health: HealthDataRepository? = null) : ViewModel() {
    private val mutable = MutableStateFlow(ActivityUiState())
    val state = mutable.asStateFlow()
    private var refreshJob: Job? = null
    private var activeOwner: String? = null
    private var historyRange = Instant.now().let { it.minus(365, java.time.temporal.ChronoUnit.DAYS).toString() to it.toString() }
    init { refresh() }
    init {
        if (health != null) viewModelScope.launch {
            health.context.restoreOrNull()
            health.context.state.collectLatest { selection ->
                refreshJob?.cancel()
                if (activeOwner != selection.accountId) {
                    activeOwner = selection.accountId
                    mutable.value = ActivityUiState(loading = selection.accountId != null)
                }
                if (selection.accountId == null) mutable.value = ActivityUiState(loading = false) else {
                    mutable.value = mutable.value.copy(progress = emptyMap(), defaultSource = selection.sources["ACTIVITY"], progressDate = selection.endDate)
                    refresh()
                }
            }
        }
    }
    private suspend fun <T> ownedRequest(block: suspend () -> Response<T>): Response<T> {
        val fence = health?.context?.fence()
        val response = auth.authorizedRequest(block)
        if (fence != null && !health.context.isCurrent(fence)) throw CancellationException("Account changed")
        return response
    }

    fun refresh(): Job {
        if (mutable.value.loadingMore) return refreshJob ?: Job().apply { complete() }
        refreshJob?.cancel()
        return viewModelScope.launch {
            mutable.value = mutable.value.copy(loading = true, error = null)
            try {
                val fence = health?.context?.fence()
                coroutineScope {
                    val workouts = async { page(ownedRequest { api.workouts() }) }
                    historyRange = Instant.now().let { it.minus(365, java.time.temporal.ChronoUnit.DAYS).toString() to it.toString() }
                    val (historyFrom, historyTo) = historyRange
                    val history = async { page(ownedRequest { api.activityHistory(from = historyFrom, to = historyTo) }) }
                    val goals = async { page(ownedRequest { api.goals() }) }
                    val recommendations = async { page(ownedRequest { api.recommendations() }) }
                    val sources = async { data(ownedRequest { api.activitySources() }) }
                    val goalsPage = goals.await()
                    val goalRows = goalsPage.data
                    val progress = goalRows.filter { it.str("status") == "ACTIVE" }.take(10).mapNotNull { goal ->
                        val id = goal.str("id") ?: return@mapNotNull null
                        val date = health?.context?.state?.value?.endDate
                            ?: goal.str("timezone")?.let { tz -> runCatching { LocalDate.now(ZoneId.of(tz)).toString() }.getOrNull() }
                            ?: LocalDate.now().toString()
                        id to try {
                            data(ownedRequest { api.goalProgress(id, date) })
                        } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
                    }.filter { it.second != null }.associate { it.first to it.second!! }
                    if (fence != null && !health.context.isCurrent(fence)) throw CancellationException("Account changed")
                    val workoutPage = workouts.await()
                    val historyPage = history.await()
                    val recommendationPage = recommendations.await()
                    mutable.value = mutable.value.copy(
                        loading = false,
                        workouts = workoutPage.data,
                        history = historyPage.data,
                        goals = goalRows,
                        progress = progress,
                        recommendations = recommendationPage.data,
                        sources = sources.await(),
                        error = null,
                        pages = listOf("workouts", "history", "goals", "recommendations").associateWith { 1 },
                        totals = mapOf("workouts" to workoutPage.meta.total, "history" to historyPage.meta.total, "goals" to goalsPage.meta.total, "recommendations" to recommendationPage.meta.total),
                    )
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                mutable.value = mutable.value.copy(loading = false, error = failure.analyticsMessage("Không tải được dữ liệu hoạt động."))
            }
        }.also { refreshJob = it }
    }

    fun loadMore(kind: String) = viewModelScope.launch {
        val current = mutable.value
        if (current.loading || current.loadingMore || current.saving) return@launch
        val next = (current.pages[kind] ?: 1) + 1
        mutable.value = current.copy(loadingMore = true, error = null)
        try {
            val response = when (kind) {
                "workouts" -> auth.authorizedRequest { api.workouts(page = next) }
                "history" -> auth.authorizedRequest { api.activityHistory(page = next, from = historyRange.first, to = historyRange.second) }
                "goals" -> auth.authorizedRequest { api.goals(page = next) }
                "recommendations" -> auth.authorizedRequest { api.recommendations(page = next) }
                else -> error("Nhóm dữ liệu chưa được hỗ trợ.")
            }
            val result = page(response)
            fun merge(rows: List<JsonObject>) = (rows + result.data).distinctBy { it.str("id") }
            val latest = mutable.value
            mutable.value = latest.copy(loadingMore = false, pages = latest.pages + (kind to next), totals = latest.totals + (kind to result.meta.total),
                workouts = if (kind == "workouts") merge(latest.workouts) else latest.workouts,
                history = if (kind == "history") merge(latest.history) else latest.history,
                goals = if (kind == "goals") merge(latest.goals) else latest.goals,
                recommendations = if (kind == "recommendations") merge(latest.recommendations) else latest.recommendations)
        } catch (failure: Exception) { mutable.value = mutable.value.copy(loadingMore = false, error = failure.analyticsMessage("Không tải thêm được dữ liệu.")) }
    }

    fun createWorkout(
        type: String,
        start: String,
        durationMinutes: Int,
        note: String,
        steps: Int? = null,
        distanceMeters: Double? = null,
        caloriesBurnedKcal: Double? = null,
    ) = mutate {
        val body = buildJsonObject {
            put("activityType", type)
            put("startedAt", start)
            put("durationSeconds", durationMinutes * 60)
            put("note", note.takeIf(String::isNotBlank)?.let(::JsonPrimitive) ?: JsonNull)
            steps?.let { put("steps", it) }
            distanceMeters?.let { put("distanceMeters", it) }
            caloriesBurnedKcal?.let { put("caloriesBurnedKcal", it) }
        }
        data(ownedRequest { api.createWorkout(UUID.randomUUID().toString(), body) })
        "Đã lưu buổi tập."
    }

    fun updateWorkout(
        workout: JsonObject,
        type: String,
        durationMinutes: Int,
        note: String,
        steps: Int?,
        distanceMeters: Double?,
        caloriesBurnedKcal: Double?,
    ) = mutate {
        val id = workout.str("id") ?: error("Thiếu mã buổi tập.")
        val version = workout.int("version") ?: error("Thiếu phiên bản buổi tập.")
        val body = buildJsonObject {
            put("expectedVersion", version)
            put("activityType", type)
            put("durationSeconds", durationMinutes * 60)
            put("note", note.takeIf(String::isNotBlank)?.let(::JsonPrimitive) ?: JsonNull)
            put("steps", steps?.let(::JsonPrimitive) ?: JsonNull)
            put("distanceMeters", distanceMeters?.let(::JsonPrimitive) ?: JsonNull)
            put("caloriesBurnedKcal", caloriesBurnedKcal?.let(::JsonPrimitive) ?: JsonNull)
        }
        data(auth.authorizedRequest { api.updateWorkout(id, body) })
        "Đã cập nhật buổi tập."
    }

    fun deleteWorkout(workout: JsonObject) = mutate {
        val id = workout.str("id") ?: error("Thiếu mã buổi tập.")
        val version = workout.int("version") ?: error("Thiếu phiên bản buổi tập.")
        val response = auth.authorizedRequest {
            api.deleteWorkout(id, buildJsonObject { put("expectedVersion", version) })
        }
        if (!response.isSuccessful) throw response.analyticsFailure()
        "Đã xóa buổi tập."
    }

    fun loadSummary() = viewModelScope.launch {
        try {
            val now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS)
            val from = now.minus(7, java.time.temporal.ChronoUnit.DAYS).toString()
            val summary = data(auth.authorizedRequest { api.activitySummary(from = from, to = now.toString(), sourceType = "USER_INPUT") })
            mutable.value = mutable.value.copy(summary = summary)
        } catch (failure: Exception) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
        }
    }

    fun loadGoalRevisions(goal: JsonObject, title: String) = viewModelScope.launch {
        val id = goal.str("id") ?: return@launch
        try {
            val revisions = page(auth.authorizedRequest { api.goalRevisions(id) }).data
            mutable.value = mutable.value.copy(goalRevisionsGoalTitle = title, goalRevisions = revisions)
        } catch (failure: Exception) {
            mutable.value = mutable.value.copy(error = failure.analyticsMessage("Không tải được lịch sử điều chỉnh mục tiêu."))
        }
    }

    fun closeGoalRevisions() {
        mutable.value = mutable.value.copy(goalRevisionsGoalTitle = null, goalRevisions = emptyList())
    }

    fun loadProgress(goal: JsonObject) = viewModelScope.launch {
        val id = goal.str("id") ?: return@launch
        if (id in mutable.value.loadingProgress) return@launch
        mutable.value = mutable.value.copy(loadingProgress = mutable.value.loadingProgress + id, error = null)
        try {
            val timezone = requireNotNull(goal.str("timezone")) { "Mục tiêu cũ chưa có múi giờ hợp lệ." }
            val progress = data(auth.authorizedRequest { api.goalProgress(id, LocalDate.now(ZoneId.of(timezone)).toString()) })
            mutable.value = mutable.value.copy(progress = mutable.value.progress + (id to progress))
        } catch (failure: Exception) { mutable.value = mutable.value.copy(error = failure.analyticsMessage("Không tải được tiến độ mục tiêu.")) }
        finally { mutable.value = mutable.value.copy(loadingProgress = mutable.value.loadingProgress - id) }
    }

    fun createGoal(type: String, target: Double, period: String, source: JsonObject) = mutate {
        val unit = when (type) {
            "STEPS" -> "STEPS"
            "ACTIVE_MINUTES" -> "MINUTES"
            "WORKOUT_SESSIONS" -> "SESSIONS"
            "DISTANCE" -> "METERS"
            else -> "KCAL"
        }
        val today = LocalDate.now()
        val body = buildJsonObject {
            put("type", type); put("targetValue", target); put("unit", unit); put("period", period)
            put("timezone", ZoneId.systemDefault().id); put("startDate", today.toString()); put("endDate", JsonNull)
            put("source", activitySourceRequest(source)); put("allowOverlap", false)
        }
        data(ownedRequest { api.createGoal(UUID.randomUUID().toString(), body) })
        "Đã lưu mục tiêu."
    }

    fun updateGoalStatus(goal: JsonObject, status: String) = mutate {
        val id = goal.str("id") ?: error("Thiếu mã mục tiêu.")
        val version = goal.int("version") ?: error("Thiếu phiên bản mục tiêu.")
        data(
            ownedRequest {
                api.updateGoal(
                    id,
                    buildJsonObject {
                        put("expectedVersion", version)
                        put("status", status)
                    }
                )
            }
        )
        "Đã cập nhật mục tiêu."
    }

    fun setRecommendation(id: String, status: String) = mutate {
        data(ownedRequest { api.updateRecommendation(id, buildJsonObject { put("status", status) }) })
        "Đã cập nhật gợi ý."
    }

    fun setRecommendationVersioned(recommendation: JsonObject, status: String) = mutate {
        val id = recommendation.str("id") ?: error("Thiếu mã gợi ý.")
        val version = recommendation.int("version") ?: error("Thiếu phiên bản gợi ý.")
        data(ownedRequest { api.updateRecommendation(id, buildJsonObject { put("expectedVersion", version); put("status", status) }) })
        "Đã cập nhật trạng thái gợi ý."
    }

    fun createRecommendationChoice(activityType: String, durationMinutes: Int, intensity: String, needsGuidance: Boolean) = mutate {
        val request = buildJsonObject {
            put("preferredActivityType", activityType)
            put("requestedDurationMinutes", durationMinutes)
            put("intensity", intensity)
            put("needsProfessionalGuidance", needsGuidance)
        }
        data(ownedRequest { api.createRecommendation(UUID.randomUUID().toString(), request) })
        "Đã tạo gợi ý mẫu theo lựa chọn của bạn; đây không phải lời khuyên y tế."
    }

    private fun mutate(block: suspend () -> String): kotlinx.coroutines.Job? {
        if (mutable.value.saving) return null
        mutable.value = mutable.value.copy(saving = true, error = null, message = null)
        return viewModelScope.launch {
            try { val message = block(); mutable.value = mutable.value.copy(saving = false, message = message); refresh() }
            catch (failure: CancellationException) { throw failure }
            catch (failure: Exception) { mutable.value = mutable.value.copy(saving = false, error = failure.analyticsMessage("Không lưu được thay đổi.")) }
        }
    }

    private suspend fun <T> data(response: Response<com.healthtrackai.app.core.network.contract.ApiDataEnvelope<T>>): T {
        if (!response.isSuccessful) throw response.analyticsFailure()
        return response.body()?.data ?: error("Phản hồi máy chủ không hợp lệ.")
    }
    private suspend fun <T> page(response: Response<ApiPageEnvelope<T>>): ApiPageEnvelope<T> {
        if (!response.isSuccessful) throw response.analyticsFailure()
        return response.body() ?: error("Phản hồi máy chủ không hợp lệ.")
    }
}

@Composable
fun ActivityRoute(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val entry = remember(context) { healthTrackEntryPoint(context) }
    val factory = remember(entry) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST") override fun <T : ViewModel> create(modelClass: Class<T>): T = ActivityViewModel(entry.phaseApi(), entry.authRepository(), entry.healthDataRepository()) as T
        }
    }
    val vm: ActivityViewModel = viewModel(key = "activity", factory = factory)
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(vm) { vm.loadSummary() }
    ActivityScreen(
        state = state,
        onBack = onBack,
        refresh = { vm.refresh(); vm.loadSummary() },
        createWorkout = vm::createWorkout,
        updateWorkout = vm::updateWorkout,
        deleteWorkout = vm::deleteWorkout,
        createGoal = vm::createGoal,
        updateGoal = vm::updateGoalStatus,
        loadGoalRevisions = vm::loadGoalRevisions,
        closeGoalRevisions = vm::closeGoalRevisions,
        updateRecommendation = vm::setRecommendationVersioned,
        createRecommendation = vm::createRecommendationChoice,
        loadMore = vm::loadMore,
        loadProgress = vm::loadProgress,
    )
}

private enum class ActivityTabFilter(val label: String) {
    ALL("Tất cả"),
    GOALS("Mục tiêu"),
    WORKOUTS("Buổi tập"),
    SUGGESTIONS("Gợi ý"),
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ActivityScreen(
    state: ActivityUiState, onBack: () -> Unit, refresh: () -> Unit,
    createWorkout: (String, String, Int, String, Int?, Double?, Double?) -> Unit,
    updateWorkout: (JsonObject, String, Int, String, Int?, Double?, Double?) -> Unit,
    deleteWorkout: (JsonObject) -> Unit,
    createGoal: (String, Double, String, JsonObject) -> Unit,
    updateGoal: (JsonObject, String) -> Unit,
    loadGoalRevisions: (JsonObject, String) -> Unit,
    closeGoalRevisions: () -> Unit,
    updateRecommendation: (JsonObject, String) -> Unit,
    createRecommendation: (String, Int, String, Boolean) -> Unit,
    loadMore: (String) -> Unit, loadProgress: (JsonObject) -> Unit,
) {
    var workoutDialog by remember { mutableStateOf(false) }
    var editingWorkout by remember { mutableStateOf<JsonObject?>(null) }
    var deletingWorkout by remember { mutableStateOf<JsonObject?>(null) }
    var endingGoal by remember { mutableStateOf<JsonObject?>(null) }
    var goalDialog by remember { mutableStateOf(false) }
    var recommendationDialog by remember { mutableStateOf(false) }
    var activeFilter by rememberSaveable { mutableStateOf(ActivityTabFilter.ALL) }
    var showSourcePanel by rememberSaveable { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.message) { state.message?.let { workoutDialog = false; editingWorkout = null; deletingWorkout = null; endingGoal = null; goalDialog = false; recommendationDialog = false; snackbar.showSnackbar(it) } }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                expandedHeight = if (LocalDensity.current.fontScale >= 1.5f) 96.dp else 64.dp,
                title = {
                    Text(
                        text = "Hoạt động",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
                actions = {
                    IconButton(onClick = { showInfoDialog = true }) {
                        Icon(
                            Icons.Outlined.Info,
                            contentDescription = "Thông tin hoạt động",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(onClick = refresh) { Icon(Icons.Rounded.Refresh, stringResource(R.string.refresh)) }
                },
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = { goalDialog = true },
                        enabled = !state.saving,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Mục tiêu", maxLines = 1)
                    }
                    Button(
                        onClick = { workoutDialog = true },
                        enabled = !state.saving,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Buổi tập", maxLines = 1)
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "activity-filter-bar") {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ActivityTabFilter.entries.forEach { tab ->
                        val countSuffix = when (tab) {
                            ActivityTabFilter.GOALS -> if (state.goals.isNotEmpty()) " (${state.goals.size})" else ""
                            ActivityTabFilter.WORKOUTS -> if (state.workouts.isNotEmpty()) " (${state.workouts.size})" else ""
                            else -> ""
                        }
                        FilterChip(
                            selected = activeFilter == tab,
                            onClick = { activeFilter = tab },
                            label = { Text("${tab.label}$countSuffix", maxLines = 1) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                    FilterChip(
                        selected = showSourcePanel,
                        onClick = { showSourcePanel = !showSourcePanel },
                        leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Nguồn", maxLines = 1) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
            if (showSourcePanel) {
                item(key = "activity-source-panel") {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Box(Modifier.padding(12.dp)) {
                            HealthSelectionPanel(listOf("ACTIVITY"), "activity", "ACTIVITY", refreshKey = state.message)
                        }
                    }
                }
            }
            if (activeFilter == ActivityTabFilter.ALL) {
                state.summary?.let { summary ->
                    item(key = "activity-7d-summary") {
                        ActivitySummaryCard(summary = summary)
                    }
                }
                item(key = "guided-workout-launcher") {
                    GuidedWorkoutLauncherCard(
                        saving = state.saving,
                        onCompletedWorkout = { type, startedAt, durationMinutes, note, kcal ->
                            createWorkout(type, startedAt, durationMinutes, note, null, null, kcal)
                        },
                    )
                }
            }
            if (state.loading && state.goals.isEmpty() && state.workouts.isEmpty()) item { com.healthtrackai.app.ui.components.HealthSkeletonCard() }
            state.error?.let { item { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) } }

            if (activeFilter == ActivityTabFilter.ALL || activeFilter == ActivityTabFilter.GOALS) {
                item { ActivitySectionAction("Mục tiêu", "Tạo mới", !state.saving) { goalDialog = true } }
                if (state.goals.isEmpty() && !state.loading) {
                    item { HealthEmptyState(Icons.AutoMirrored.Rounded.DirectionsWalk, stringResource(R.string.polish_goals_empty), stringResource(R.string.polish_goals_hint)) }
                }
                items(state.goals, key = { "goal-${it.str("id") ?: it.hashCode()}" }) { goal ->
                    val unit = analyticsUnit(goal.str("unit").orEmpty())
                    val targetNum = goal.number("targetValue")
                    val title = listOfNotNull(
                        analyticsLabel(goal.str("type").orEmpty()),
                        activityLabel(goal.str("period").orEmpty()),
                    ).joinToString(" · ")
                    val id = goal.str("id")
                    val status = goal.str("status")
                    val progress = id?.let { state.progress[it] }
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text(
                                        "${activityLabel(status.orEmpty())} · ${analyticsLabel(goal.obj("source")?.str("sourceType") ?: goal.str("sourceType").orEmpty())}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                targetNum?.let { tgt ->
                                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(
                                            formatHealthPercent(tgt),
                                            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                        Text(
                                            unit,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(bottom = 2.dp),
                                        )
                                    }
                                }
                            }
                            progress?.let { prog ->
                                val actual = prog.number("actualValue")
                                val target = prog.number("targetValue") ?: targetNum
                                val progUnit = analyticsUnit(prog.str("unit") ?: goal.str("unit").orEmpty())
                                val percent = prog.number("completionPercent")?.takeIf { actual != null && target != null && target > 0 }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "${actual?.let(::formatHealthPercent) ?: "—"} / ${target?.let(::formatHealthPercent) ?: "—"} $progUnit",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    percent?.let { pct ->
                                        Text(
                                            text = "${formatHealthPercent(pct)}%",
                                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                                percent?.let { pct ->
                                    LinearProgressIndicator(
                                        progress = { (pct / 100).toFloat().coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                                        color = MaterialTheme.colorScheme.primary,
                                        trackColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                        drawStopIndicator = {},
                                    )
                                }
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (id != null && status == "ACTIVE" && progress == null) {
                                    FilledTonalButton(
                                        onClick = { loadProgress(goal) },
                                        enabled = id !in state.loadingProgress,
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier.heightIn(min = 44.dp),
                                    ) { Text("Tiến độ") }
                                }
                                if (id != null && status in setOf("ACTIVE", "PAUSED")) {
                                    TextButton(
                                        enabled = !state.saving,
                                        onClick = { updateGoal(goal, if (status == "ACTIVE") "PAUSED" else "ACTIVE") },
                                        modifier = Modifier.heightIn(min = 44.dp),
                                    ) { Text(stringResource(if (status == "ACTIVE") R.string.polish_pause else R.string.polish_resume)) }
                                    TextButton(
                                        enabled = !state.saving,
                                        onClick = { endingGoal = goal },
                                        modifier = Modifier.heightIn(min = 44.dp),
                                    ) { Text("Kết thúc") }
                                }
                                if (id != null) {
                                    TextButton(
                                        onClick = { loadGoalRevisions(goal, title) },
                                        modifier = Modifier.heightIn(min = 44.dp),
                                    ) {
                                        Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Lịch sử")
                                    }
                                }
                            }
                        }
                    }
                }
                if (state.goals.size < (state.totals["goals"] ?: 0)) item { TextButton(onClick = { loadMore("goals") }, enabled = !state.loadingMore) { Text(stringResource(R.string.polish_more_goals)) } }
            }

            if (activeFilter == ActivityTabFilter.ALL || activeFilter == ActivityTabFilter.WORKOUTS) {
                item { ActivitySectionAction("Buổi tập", "Ghi tập", !state.saving) { workoutDialog = true } }
                if (state.workouts.isEmpty() && !state.loading) {
                    item { HealthEmptyState(Icons.AutoMirrored.Rounded.DirectionsWalk, stringResource(R.string.polish_workouts_empty), stringResource(R.string.polish_workouts_hint)) }
                }
                items(state.workouts, key = { "workout-${it.str("id") ?: it.hashCode()}" }) { workout ->
                    ActivityRow(
                        value = workout,
                        subtitle = workout.str("sourceType") ?: "USER_INPUT",
                        onEdit = if ((workout.str("sourceType") ?: "USER_INPUT") == "USER_INPUT") ({ editingWorkout = workout }) else null,
                        onDelete = if ((workout.str("sourceType") ?: "USER_INPUT") == "USER_INPUT") ({ deletingWorkout = workout }) else null,
                        actionsEnabled = !state.saving,
                    )
                }
                if (state.workouts.size < (state.totals["workouts"] ?: 0)) item { TextButton(onClick = { loadMore("workouts") }, enabled = !state.loadingMore) { Text(stringResource(R.string.polish_more_workouts)) } }
            }

            if (activeFilter == ActivityTabFilter.SUGGESTIONS) {
                item { ActivitySectionAction("Gợi ý bài tập", "Tạo mới", !state.saving) { recommendationDialog = true } }
                if (state.recommendations.isEmpty() && !state.loading) {
                    item { HealthEmptyState(Icons.AutoMirrored.Rounded.DirectionsWalk, stringResource(R.string.polish_recommendations_empty), stringResource(R.string.polish_recommendations_hint)) }
                }
                items(state.recommendations, key = { "rec-${it.str("id") ?: it.hashCode()}" }) { recommendation ->
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(recommendation.str("title") ?: activityLabel(recommendation.str("activityType").orEmpty()), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(recommendation.str("label") ?: stringResource(R.string.polish_recommendation_disclaimer), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (recommendation.str("id") != null) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilledTonalButton(onClick = { updateRecommendation(recommendation, "ACCEPTED") }, enabled = !state.saving, modifier = Modifier.weight(1f).heightIn(min = 44.dp)) { Text("Áp dụng") }
                                    OutlinedButton(onClick = { updateRecommendation(recommendation, "DISMISSED") }, enabled = !state.saving, modifier = Modifier.weight(1f).heightIn(min = 44.dp)) { Text("Bỏ qua") }
                                }
                            }
                        }
                    }
                }
                if (state.recommendations.size < (state.totals["recommendations"] ?: 0)) item { TextButton(onClick = { loadMore("recommendations") }, enabled = !state.loadingMore) { Text(stringResource(R.string.polish_more_recommendations)) } }
            }
            if (state.loadingMore) item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        }
    }
    if (showInfoDialog) {
        AlertDialog(
            onDismissRequest = { showInfoDialog = false },
            title = { Text("Hoạt động & Mục tiêu") },
            text = {
                Text(
                    "Buổi tập tự nhập và dữ liệu đồng bộ từ Health Connect luôn được tách biệt rõ nguồn. Bạn có thể tạo mục tiêu ngày/tuần và xem tiến độ theo từng buổi tập.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = { TextButton(onClick = { showInfoDialog = false }) { Text("Đã hiểu") } },
        )
    }
    if (workoutDialog) WorkoutEditorDialog(
        existing = null,
        saving = state.saving,
        error = state.error,
        dismiss = { workoutDialog = false },
        onSaveCreate = createWorkout,
        onSaveEdit = updateWorkout,
    )
    editingWorkout?.let { workout ->
        WorkoutEditorDialog(
            existing = workout,
            saving = state.saving,
            error = state.error,
            dismiss = { editingWorkout = null },
            onSaveCreate = createWorkout,
            onSaveEdit = updateWorkout,
        )
    }
    deletingWorkout?.let { workout ->
        AlertDialog(
            onDismissRequest = { if (!state.saving) deletingWorkout = null },
            title = { Text("Xóa buổi tập?") },
            text = { Text("Buổi tập tự nhập này sẽ bị xóa khỏi nhật ký vận động của bạn.") },
            confirmButton = { TextButton(enabled = !state.saving, onClick = { deleteWorkout(workout) }) { Text("Xóa", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(enabled = !state.saving, onClick = { deletingWorkout = null }) { Text("Hủy") } },
        )
    }
    endingGoal?.let { goal ->
        AlertDialog(
            onDismissRequest = { if (!state.saving) endingGoal = null },
            title = { Text("Kết thúc mục tiêu?") },
            text = { Text("Mục tiêu đã kết thúc vẫn được giữ lại trong lịch sử để đối chiếu tiến độ trước đó.") },
            confirmButton = { TextButton(enabled = !state.saving, onClick = { updateGoal(goal, "ENDED") }) { Text("Kết thúc") } },
            dismissButton = { TextButton(enabled = !state.saving, onClick = { endingGoal = null }) { Text("Hủy") } },
        )
    }
    state.goalRevisionsGoalTitle?.let { goalTitle ->
        AlertDialog(
            onDismissRequest = closeGoalRevisions,
            title = { Text("Lịch sử điều chỉnh") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(goalTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    if (state.goalRevisions.isEmpty()) {
                        Text("Chưa có phiên bản điều chỉnh nào.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        state.goalRevisions.forEach { rev ->
                            val target = rev.number("targetValue")?.let(::formatHealthNumber) ?: "—"
                            val unit = analyticsUnit(rev.str("unit").orEmpty())
                            val status = activityLabel(rev.str("status").orEmpty())
                            val at = rev.str("effectiveFrom") ?: rev.str("createdAt") ?: ""
                            Text("· v${rev.int("version") ?: "?"} · $target $unit · $status\n  $at", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = closeGoalRevisions) { Text("Đóng") } },
        )
    }
    if (goalDialog) GoalCreateDialog(state.saving, state.error, state.sources, { goalDialog = false }, createGoal, state.defaultSource)
    if (recommendationDialog) RecommendationDialog(state.saving, state.error, { recommendationDialog = false }, createRecommendation)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActivitySummaryCard(summary: JsonObject) {
    val sessions = summary.int("sessionCount") ?: summary.int("workoutSessions")
    val minutes = summary.number("totalDurationMinutes") ?: summary.int("totalDurationSeconds")?.let { it / 60.0 }
    val steps = summary.number("totalSteps")
    val kcal = summary.number("totalCaloriesBurnedKcal")
    val metrics = listOfNotNull(
        sessions?.let { formatHealthPercent(it) to "buổi" },
        minutes?.let { formatHealthPercent(it) to "phút" },
        steps?.let { formatHealthPercent(it) to "bước" },
        kcal?.let { formatHealthPercent(it) to "kcal" },
    )
    if (metrics.isEmpty()) return
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("7 ngày gần nhất", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text("Nhập tay", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                metrics.forEach { (value, unit) ->
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = value,
                            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = unit,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivitySectionAction(title: String, action: String, enabled: Boolean, onAction: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        TextButton(onClick = onAction, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text(action)
        }
    }
}

@Composable private fun ActivityRow(
    value: JsonObject,
    subtitle: String,
    onEdit: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    actionsEnabled: Boolean = true,
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    activityLabel(value.str("activityType") ?: value.str("recordType") ?: value.str("type").orEmpty()),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                if (onEdit != null || onDelete != null) {
                    Row {
                        if (onEdit != null) {
                            IconButton(onClick = onEdit, enabled = actionsEnabled) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Chỉnh sửa buổi tập")
                            }
                        }
                        if (onDelete != null) {
                            IconButton(onClick = onDelete, enabled = actionsEnabled) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Xóa buổi tập", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
            val recordedAt = value.str("startedAt") ?: value.str("startTime") ?: value.str("time")
            val displayTime = runCatching { Instant.parse(recordedAt).atZone(ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm · dd/MM/yyyy")) }.getOrDefault("Chưa ghi nhận")
            val minsText = value.int("durationSeconds")?.let { "${it / 60} phút" }
            val metaLine = listOfNotNull(displayTime, minsText, listOfNotNull(analyticsLabel(subtitle), value.str("sourceApp")).joinToString(" · ")).joinToString(" · ")
            Text(metaLine, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
            val details = listOfNotNull(
                value.int("steps")?.let { "${formatHealthPercent(it)} bước" },
                value.number("distanceMeters")?.let { "${formatHealthPercent(it)} m" },
                value.number("caloriesBurnedKcal")?.let { "${formatHealthPercent(it)} kcal" },
            ).joinToString(" · ")
            if (details.isNotBlank()) Text(details, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Medium)
            value.str("note")?.takeIf { it.isNotBlank() }?.let { note ->
                Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable private fun WorkoutEditorDialog(
    existing: JsonObject?,
    saving: Boolean,
    error: String?,
    dismiss: () -> Unit,
    onSaveCreate: (String, String, Int, String, Int?, Double?, Double?) -> Unit,
    onSaveEdit: (JsonObject, String, Int, String, Int?, Double?, Double?) -> Unit,
) {
    var type by remember(existing) { mutableStateOf(existing?.str("activityType")?.takeIf { it in workoutTypes } ?: "WALKING") }
    var duration by remember(existing) { mutableStateOf(existing?.int("durationSeconds")?.let { (it / 60).coerceAtLeast(1).toString() } ?: "30") }
    var stepsInput by remember(existing) { mutableStateOf(existing?.int("steps")?.toString().orEmpty()) }
    var distanceInput by remember(existing) { mutableStateOf(existing?.number("distanceMeters")?.toString().orEmpty()) }
    var kcalInput by remember(existing) { mutableStateOf(existing?.number("caloriesBurnedKcal")?.toString().orEmpty()) }
    var note by remember(existing) { mutableStateOf(existing?.str("note").orEmpty()) }
    val stepsValid = stepsInput.isBlank() || stepsInput.toIntOrNull()?.let { it >= 0 } == true
    val distanceValid = distanceInput.isBlank() || validNonNegativeDecimal(distanceInput)
    val kcalValid = kcalInput.isBlank() || validNonNegativeDecimal(kcalInput)
    AlertDialog(
        onDismissRequest = { if (!saving) dismiss() },
        title = { Text(if (existing == null) "Ghi buổi tập" else "Chỉnh sửa buổi tập") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (existing == null) "Ghi lại buổi tập vừa kết thúc bằng thông tin bạn tự nhập." else "Cập nhật thông tin buổi tập tự nhập.")
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                EnumChipGroup(workoutTypes.map { it to activityLabel(it) }, type, { type = it }, enabled = !saving)
                OutlinedTextField(duration, { duration = it }, label = { Text("Thời lượng (phút)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(stepsInput, { stepsInput = it }, label = { Text("Số bước (tùy chọn)") }, singleLine = true, isError = !stepsValid, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(distanceInput, { distanceInput = it }, label = { Text("Quãng đường (mét, tùy chọn)") }, singleLine = true, isError = !distanceValid, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(kcalInput, { kcalInput = it }, label = { Text("Calo tiêu thụ (kcal, tùy chọn)") }, singleLine = true, isError = !kcalValid, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(note, { note = it.take(1000) }, label = { Text("Ghi chú (tùy chọn)") })
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving && type in workoutTypes && duration.toIntOrNull() in 1..10080 && stepsValid && distanceValid && kcalValid,
                onClick = {
                    val mins = duration.toInt()
                    val steps = stepsInput.toIntOrNull()
                    val distance = distanceInput.toDoubleOrNull()
                    val kcal = kcalInput.toDoubleOrNull()
                    if (existing == null) {
                        val start = Instant.now().minusSeconds(mins.toLong() * 60).truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toString()
                        onSaveCreate(type, start, mins, note, steps, distance, kcal)
                    } else {
                        onSaveEdit(existing, type, mins, note, steps, distance, kcal)
                    }
                },
            ) { Text("Lưu") }
        },
        dismissButton = { TextButton(onClick = dismiss, enabled = !saving) { Text("Hủy") } },
    )
}

private fun validNonNegativeDecimal(value: String): Boolean =
    value.toBigDecimalOrNull()?.let { it >= java.math.BigDecimal.ZERO && it <= java.math.BigDecimal("9999999999.99") && it.stripTrailingZeros().scale() <= 2 } == true

@Composable private fun RecommendationDialog(saving: Boolean, error: String?, dismiss: () -> Unit, create: (String, Int, String, Boolean) -> Unit) {
    var type by remember { mutableStateOf("WALKING") }
    var duration by remember { mutableStateOf("20") }
    var intensity by remember { mutableStateOf("LOW") }
    var guidance by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = { if (!saving) dismiss() }, title = { Text("Gợi ý bài tập phù hợp") }, text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Đây là gợi ý mẫu theo lựa chọn, không phải lời khuyên y tế.")
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        EnumChipGroup(listOf("WALKING", "CYCLING", "YOGA").map { it to activityLabel(it) }, type, { type = it }, enabled = !saving)
        OutlinedTextField(duration, { duration = it }, label = { Text("Thời lượng (phút)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        EnumChipGroup(listOf("LOW", "MODERATE").map { it to activityLabel(it) }, intensity, { intensity = it }, enabled = !saving)
        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(guidance, { guidance = it }); Text("Tôi cần hướng dẫn chuyên môn") }
    } }, confirmButton = { TextButton(enabled = !saving && type in setOf("WALKING", "CYCLING", "YOGA") && duration.toIntOrNull() in 1..1440, onClick = { create(type, duration.toInt(), intensity, guidance) }) { Text("Tạo gợi ý mẫu") } }, dismissButton = { TextButton(onClick = dismiss, enabled = !saving) { Text("Hủy") } })
}

@Composable private fun GoalCreateDialog(saving: Boolean, error: String?, sourceResponse: JsonObject?, dismiss: () -> Unit, create: (String, Double, String, JsonObject) -> Unit, defaultSource: JsonObject? = null) {
    var type by remember { mutableStateOf("STEPS") }
    var target by remember { mutableStateOf("8000") }
    var period by remember { mutableStateOf("DAILY") }
    val sources = sourceResponse?.get("sources")?.let { runCatching { it.jsonArray.mapNotNull { item -> runCatching { item.jsonObject }.getOrNull() } }.getOrNull() }.orEmpty()
    val compatible = sources.filter { source -> source.str("sourceType") == "USER_INPUT" || (source.str("connectionStatus") == "ACTIVE" && source["supportedGoalTypes"]?.let { supported -> runCatching { supported.jsonArray.any { it.jsonPrimitive.contentOrNull == type } }.getOrDefault(false) } == true) }
    var selectedSource by remember(type, sources, defaultSource) { mutableStateOf(compatible.firstOrNull { sameSource(it, defaultSource) }) }
    AlertDialog(
        onDismissRequest = { if (!saving) dismiss() },
        title = { Text("Tạo mục tiêu") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            EnumChipGroup(goalTypes.map { it to analyticsLabel(it) }, type, { type = it }, enabled = !saving)
            OutlinedTextField(target, { target = it }, label = { Text("Mục tiêu") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            EnumChipGroup(listOf("DAILY", "WEEKLY").map { it to activityLabel(it) }, period, { period = it }, enabled = !saving)
            Text("Nguồn dữ liệu")
            if (compatible.isEmpty()) Text("Chưa có nguồn phù hợp. Hãy tải lại dữ liệu hoặc kết nối Health Connect.")
            Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                compatible.forEach { source ->
                    val label = if (source.str("sourceType") == "USER_INPUT") "Nhập tay" else "Health Connect · ${source.str("sourceApp").orEmpty()}"
                    FilterChip(selected = selectedSource == source, onClick = { selectedSource = source }, enabled = !saving, label = { Text(label) })
                }
            }
        } },
        confirmButton = { TextButton(enabled = !saving && type in goalTypes && selectedSource in compatible && selectedSource != null && validGoalTarget(target), onClick = { selectedSource?.let { create(type, target.toDouble(), period, it) } }) { Text("Lưu") } },
        dismissButton = { TextButton(onClick = dismiss, enabled = !saving) { Text("Hủy") } },
    )
}

private fun JsonObject.str(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
private fun JsonObject.int(key: String): Int? = this[key]?.jsonPrimitive?.intOrNull
private fun JsonObject.number(key: String): Double? = this[key]?.jsonPrimitive?.doubleOrNull
private fun JsonObject.obj(key: String): JsonObject? = this[key]?.jsonObjectOrNull
private val JsonElement.jsonObjectOrNull get() = runCatching { jsonObject }.getOrNull()

private val workoutTypes = listOf("WALKING", "RUNNING", "CYCLING", "SWIMMING", "STRENGTH_TRAINING", "YOGA", "OTHER")
private val goalTypes = listOf("STEPS", "ACTIVE_MINUTES", "WORKOUT_SESSIONS", "DISTANCE", "CALORIES_BURNED")
fun validGoalTarget(value: String): Boolean = value.toBigDecimalOrNull()?.let { it > java.math.BigDecimal.ZERO && it <= java.math.BigDecimal("9999999999.99") && it.stripTrailingZeros().scale() <= 2 } == true
fun activitySourceRequest(source: JsonObject): JsonObject = buildJsonObject {
    val type = source.str("sourceType")
    require(type in setOf("USER_INPUT", "HEALTH_CONNECT")) { "Hãy chọn nguồn được hỗ trợ." }
    put("sourceType", type)
    if (type == "HEALTH_CONNECT") {
        require(!source.str("connectionId").isNullOrBlank() && !source.str("sourceApp").isNullOrBlank()) { "Thiếu thông tin kết nối Health Connect." }
        put("connectionId", source.getValue("connectionId")); put("sourceApp", source.getValue("sourceApp"))
    }
}

@Composable
private fun activityLabel(value: String): String = stringResource(when (value) {
    "WALKING" -> R.string.activity_walking; "RUNNING" -> R.string.activity_running; "CYCLING" -> R.string.activity_cycling
    "SWIMMING" -> R.string.activity_swimming; "STRENGTH_TRAINING" -> R.string.activity_strength; "YOGA" -> R.string.activity_yoga
    "OTHER" -> R.string.activity_other; "DAILY" -> R.string.activity_daily; "WEEKLY" -> R.string.activity_weekly
    "LOW" -> R.string.activity_low; "MODERATE" -> R.string.activity_moderate; "HIGH" -> R.string.activity_high
    "ACTIVE" -> R.string.activity_active; "PAUSED" -> R.string.activity_paused; "ENDED", "COMPLETED" -> R.string.activity_completed
    "CANCELLED" -> R.string.activity_cancelled; else -> R.string.analysis_unknown
})
