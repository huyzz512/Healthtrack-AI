package com.healthtrackai.app.feature.activity

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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
import kotlinx.coroutines.async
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
)

class ActivityViewModel(private val api: PhaseApi, private val auth: AuthRepository, private val health: HealthDataRepository? = null) : ViewModel() {
    private val mutable = MutableStateFlow(ActivityUiState())
    val state = mutable.asStateFlow()
    private var refreshJob: Job? = null
    private var activeOwner: String? = null
    init { refresh() }
    init {
        if (health != null)viewModelScope.launch {
            health.context.restoreOrNull()
            health.context.state.collectLatest {selection ->
                refreshJob?.cancel()
                if (activeOwner != selection.accountId) {
                    activeOwner = selection.accountId
                    mutable.value = ActivityUiState(loading = selection.accountId != null)
                }
                if (selection.accountId == null)mutable.value = ActivityUiState(loading = false) else {
                    mutable.value = mutable.value.copy(progress = emptyMap(), defaultSource = selection.sources["ACTIVITY"], progressDate = selection.endDate)
                    refresh()
                }
            }
        }
    }
    private suspend fun <T> ownedRequest(block: suspend() -> Response<T>): Response<T> {
        val fence = health?.context?.fence()
        val response = auth.authorizedRequest(block)
        if (fence != null && !health.context.isCurrent(fence))throw CancellationException("Account changed")
        return response
    }

    fun refresh(): Job {
        refreshJob?.cancel()
        return viewModelScope.launch {
            mutable.value = mutable.value.copy(loading = true, error = null)
            try {
                val fence = health?.context?.fence()
                val workouts = async { page(ownedRequest { api.workouts() }) }
                val historyFrom = Instant.now().minus(365, java.time.temporal.ChronoUnit.DAYS).toString()
                val historyTo = Instant.now().toString()
                val history = async { page(ownedRequest { api.activityHistory(from = historyFrom, to = historyTo) }) }
                val goals = async { page(ownedRequest { api.goals() }) }
                val recommendations = async { page(ownedRequest { api.recommendations() }) }
                val sources = async { data(ownedRequest { api.activitySources() }) }
                val goalRows = goals.await().data
                val progress = goalRows.filter { it.str("status") == "ACTIVE" }.take(10).mapNotNull { goal ->
                    val id = goal.str("id") ?: return@mapNotNull null
                    id to try {
                        data(ownedRequest { api.goalProgress(id, health?.context?.state?.value?.endDate ?: LocalDate.now().toString()) })
                    } catch(e: CancellationException) { throw e } catch(e: Exception) { null }
                }.filter { it.second != null }.associate { it.first to it.second!! }
                if (fence != null && !health.context.isCurrent(fence))throw CancellationException("Account changed")
                mutable.value = mutable.value.copy(
                    loading = false,
                    workouts = workouts.await().data,
                    history = history.await().data,
                    goals = goalRows,
                    progress = progress,
                    recommendations = recommendations.await().data,
                    sources = sources.await(),
                    error = null,
                )
            } catch(failure: CancellationException) { throw failure } catch (failure: Throwable) {
                mutable.value = mutable.value.copy(loading = false, error = failure.message ?: "Không tải được dữ liệu hoạt động.")
            }
        }.also { refreshJob = it }
    }

    fun createWorkout(type: String, start: String, durationMinutes: Int, note: String) = mutate {
        val body = buildJsonObject {
            put("activityType", type)
            put("startedAt", start)
            put("durationSeconds", durationMinutes * 60)
            put("note", note.takeIf(String::isNotBlank)?.let(::JsonPrimitive) ?: JsonNull)
        }
        data(ownedRequest { api.createWorkout(UUID.randomUUID().toString(), body) })
        "Đã lưu buổi tập."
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
            put("type", type)
            put("targetValue", target)
            put("unit", unit)
            put("period", period)
            put("timezone", ZoneId.systemDefault().id)
            put("startDate", today.toString())
            put("endDate", JsonNull)
            put("source", source)
            put("allowOverlap", false)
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
        val id = recommendation.str("id") ?: error("Missing recommendation id")
        val version = recommendation.int("version") ?: error("Missing recommendation version")
        data(
            ownedRequest {
                api.updateRecommendation(
                    id,
                    buildJsonObject {
                        put("expectedVersion", version)
                        put("status", status)
                    }
                )
            }
        )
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
        "Đã tạo mẫu MOCK theo lựa chọn của bạn; đây không phải lời khuyên y tế."
    }

    private fun mutate(block: suspend () -> String) = viewModelScope.launch {
        mutable.value = mutable.value.copy(saving = true, error = null, message = null)
        try {
            val message = block()
            mutable.value = mutable.value.copy(saving = false, message = message)
            refresh()
        }
        catch (failure: Throwable) {
            mutable.value = mutable.value.copy(saving = false, error = failure.message ?: "Không lưu được thay đổi.")
        }
    }

    private suspend fun <T> data(response: Response<com.healthtrackai.app.core.network.contract.ApiDataEnvelope<T>>): T {
        if (!response.isSuccessful) throw ApiFailure("HTTP_${response.code()}", response.code())
        return response.body()?.data ?: error("Phản hồi máy chủ không hợp lệ.")
    }
    private suspend fun <T> page(response: Response<ApiPageEnvelope<T>>): ApiPageEnvelope<T> {
        if (!response.isSuccessful) throw ApiFailure("HTTP_${response.code()}", response.code())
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
    ActivityScreen(
        state,
        onBack,
        vm::refresh,
        vm::createWorkout,
        vm::createGoal,
        vm::updateGoalStatus,
        vm::setRecommendationVersioned,
        vm::createRecommendationChoice
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActivityScreen(
    state: ActivityUiState,
    onBack: () -> Unit,
    refresh: () -> Unit,
    createWorkout: (String, String, Int, String) -> Unit,
    createGoal: (String, Double, String, JsonObject) -> Unit,
    updateGoal: (JsonObject, String) -> Unit,
    updateRecommendation: (JsonObject, String) -> Unit,
    createRecommendation: (String, Int, String, Boolean) -> Unit,
) {
    var workoutDialog by remember { mutableStateOf(false) }
    var goalDialog by remember { mutableStateOf(false) }
    var recommendationDialog by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.message) { state.message?.let { snackbar.showSnackbar(it) } }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("Hoạt động & mục tiêu") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Quay lại") } },
                actions = { IconButton(onClick = refresh) { Icon(Icons.Rounded.Refresh, "Tải lại") } }
            )
        },
        floatingActionButton = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.End) {
                SmallFloatingActionButton(onClick = { recommendationDialog = true }) { Text("Gợi ý +") }
                SmallFloatingActionButton(onClick = { goalDialog = true }) { Text("Mục tiêu +") }
                FloatingActionButton(onClick = { workoutDialog = true }) { Icon(Icons.Rounded.Add, "Ghi buổi tập") }
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp, 14.dp, 16.dp, 100.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { HealthSelectionPanel(listOf("ACTIVITY"), "activity", "ACTIVITY", refreshKey = state.message) }
            item {
                Text("Tiến độ mục tiêu tại ${state.progressDate}; mỗi mục tiêu giữ nguyên nguồn đã xác nhận.")
            }
            item {
                Text(
                    "Dữ liệu lấy trực tiếp từ hồ sơ hoạt động của máy chủ. Tiến độ luôn theo một nguồn đã chọn.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (state.loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            state.error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
            item { Text("Mục tiêu", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
            if (state.goals.isEmpty() && !state.loading) item { Text("Chưa có mục tiêu đã lưu.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(state.goals, key = { it.str("id") ?: it.hashCode().toString() }) { goal ->
                val title = listOfNotNull(goal.str("type"), goal.str("period"), goal.number("targetValue")?.let { "$it ${goal.str("unit").orEmpty()}" }).joinToString(" · ")
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(title.ifBlank { "Mục tiêu hoạt động" }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${goal.str("status").orEmpty()} · nguồn ${goal.obj("source")?.str("sourceType") ?: goal.str("sourceType").orEmpty()}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        state.progress[goal.str("id")].let { progress ->
                            if (progress != null) {
                                val progressState = progress.str("state").orEmpty()
                                val actual = progress.number("actualValue")
                                val target = progress.number("targetValue") ?: goal.number("targetValue")
                                Text(
                                    "Tiến độ: ${actual?.let { "%.2f".format(it) } ?: "Chưa có số liệu"} / ${target ?: "—"} ${progress.str("unit") ?: goal.str("unit").orEmpty()} · $progressState"
                                )
                                if (actual != null && target != null && target > 0) LinearProgressIndicator(progress = { (actual / target).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                            }
                        }
                        val id = goal.str("id")
                        val status = goal.str("status")
                        if (id != null && status in setOf("ACTIVE", "PAUSED")) TextButton(enabled = !state.saving, onClick = { updateGoal(goal, if (status == "ACTIVE") "PAUSED" else "ACTIVE") }) { Text(if (status == "ACTIVE") "Tạm dừng" else "Tiếp tục") }
                    }
                }
            }
            item {
                Text("Buổi tập nhập tay", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            if (state.workouts.isEmpty() && !state.loading) item { Text("Chưa có buổi tập nhập tay.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(state.workouts, key = { it.str("id") ?: it.hashCode().toString() }) { workout ->
                ActivityRow(workout, subtitle = "USER_INPUT")
            }
            item {
                Text("Gợi ý vận động · MOCK", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            if (state.recommendations.isEmpty() && !state.loading) item { Text("Máy chủ hiện không có gợi ý phù hợp.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(state.recommendations, key = { it.str("id") ?: it.hashCode().toString() }) { recommendation ->
                Card(shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text(recommendation.str("title") ?: recommendation.str("activityType") ?: "Gợi ý vận động", fontWeight = FontWeight.Bold)
                        Text(recommendation.str("label") ?: "Gợi ý tham khảo · không phải lời khuyên y tế")
                        Row {
                            val id = recommendation.str("id")
                            if (id != null) {
                                TextButton(onClick = { updateRecommendation(recommendation, "ACCEPTED") }) { Text("Lưu quan tâm") }
                                TextButton(onClick = { updateRecommendation(recommendation, "DISMISSED") }) { Text("Bỏ qua") }
                            }
                        }
                    }
                }
            }
        }
    }
    if (workoutDialog) WorkoutCreateDialog(state.saving, { workoutDialog = false }, createWorkout)
    if (goalDialog) GoalCreateDialog(state.saving, state.sources, { goalDialog = false }, createGoal, state.defaultSource)
    if (recommendationDialog) RecommendationDialog(state.saving, { recommendationDialog = false }, createRecommendation)
}

@Composable private fun ActivityRow(value: JsonObject, subtitle: String) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                value.str("activityType") ?: value.str("recordType") ?: value.str("type") ?: "Hoạt động",
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "${value.str("startedAt") ?: value.str("startTime") ?: value.str("time").orEmpty()} · ${value.int("durationSeconds")?.let { "${it / 60} phút" } ?: "Nguồn $subtitle"}",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                listOfNotNull(
                    value.int("steps")?.let { "$it bước" },
                    value.number("distanceMeters")?.let { "$it m" },
                    value.number("caloriesBurnedKcal")?.let { "$it kcal vận động" }
                ).joinToString(" · ").ifBlank { subtitle },
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable private fun WorkoutCreateDialog(saving: Boolean, dismiss: () -> Unit, create: (String, String, Int, String) -> Unit) {
    var type by remember { mutableStateOf("WALKING") }
    var duration by remember { mutableStateOf("30") }
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Ghi buổi tập") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Buổi tập được ghi là USER_INPUT; giờ kết thúc phải ở hiện tại hoặc quá khứ.")
                OutlinedTextField(type, { type = it.uppercase() }, label = { Text("Loại: WALKING, RUNNING…") }, singleLine = true)
                OutlinedTextField(duration, { duration = it }, label = { Text("Thời lượng (phút)") }, singleLine = true)
                OutlinedTextField(note, { note = it.take(1000) }, label = { Text("Ghi chú (tùy chọn)") })
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving && type in setOf("WALKING", "RUNNING", "CYCLING", "SWIMMING", "STRENGTH_TRAINING", "YOGA", "OTHER") && duration.toIntOrNull() in 1..10080,
                onClick = {
                    val start = Instant.now().minusSeconds((duration.toLongOrNull() ?: 30) * 60).toString().replace(Regex("\\.\\d+Z$"), "Z")
                    create(type, start, duration.toInt(), note)
                    dismiss()
                }
            ) { Text("Lưu") }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("Hủy") } }
    )
}

@Composable private fun RecommendationDialog(saving: Boolean, dismiss: () -> Unit, create: (String, Int, String, Boolean) -> Unit) {
    var type by remember { mutableStateOf("WALKING") }
    var duration by remember { mutableStateOf("20") }
    var intensity by remember { mutableStateOf("LOW") }
    var guidance by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Gợi ý vận động · MOCK") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Đây là gợi ý mẫu theo lựa chọn, không phải lời khuyên y tế.")
                OutlinedTextField(type, { type = it.uppercase() }, label = { Text("WALKING / CYCLING / YOGA") }, singleLine = true)
                OutlinedTextField(duration, { duration = it }, label = { Text("Thời lượng (phút)") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("LOW", "MODERATE", "HIGH").forEach { FilterChip(selected = intensity == it, onClick = { intensity = it }, label = { Text(it) }) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(guidance, { guidance = it })
                    Text("Tôi cần hướng dẫn chuyên môn")
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving && type in setOf("WALKING", "CYCLING", "YOGA") && duration.toIntOrNull() in 1..1440,
                onClick = {
                    create(type, duration.toInt(), intensity, guidance)
                    dismiss()
                }
            ) { Text("Tạo gợi ý mẫu") }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("Hủy") } }
    )
}

@Composable private fun GoalCreateDialog(
    saving: Boolean,
    sourceResponse: JsonObject?,
    dismiss: () -> Unit,
    create: (String, Double, String, JsonObject) -> Unit,
    defaultSource: JsonObject?
) {
    var type by remember { mutableStateOf("STEPS") }
    var target by remember { mutableStateOf("8000") }
    var period by remember { mutableStateOf("DAILY") }
    val sources = sourceResponse?.get("sources")?.let {
        runCatching { it.jsonArray.mapNotNull { item -> runCatching { item.jsonObject }.getOrNull() } }.getOrNull()
    }.orEmpty()
    var selectedSource by remember(sources) { mutableStateOf(sources.firstOrNull { sameSource(it, defaultSource) }) }
    val supported = sources.filter {source ->
        (source.str("sourceType") == "USER_INPUT" || source.str("connectionStatus") == "ACTIVE") && (source.str("sourceType") == "USER_INPUT" || source.array("supportedGoalTypes").any { it.jsonPrimitive.content == type })
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Tạo mục tiêu") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    type,
                    { type = it.uppercase() },
                    label = { Text("STEPS / ACTIVE_MINUTES / WORKOUT_SESSIONS / DISTANCE / CALORIES_BURNED") }
                )
                OutlinedTextField(target, { target = it }, label = { Text("Mục tiêu") }, singleLine = true)
                Row {
                    listOf("DAILY", "WEEKLY").forEach {
                        FilterChip(period == it, { period = it }, label = { Text(it) }, modifier = Modifier.padding(end = 6.dp))
                    }
                }
                Text("Nguồn dữ liệu")
                Row(
                    Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    supported.forEach { source ->
                        val label = if (source.str("sourceType") == "USER_INPUT") "Nhập tay" else "Health Connect · ${source.str("sourceApp").orEmpty()}"
                        FilterChip(selected = selectedSource == source, onClick = { selectedSource = source }, label = { Text(label) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving && selectedSource != null && selectedSource in supported && type in setOf("STEPS", "ACTIVE_MINUTES", "WORKOUT_SESSIONS", "DISTANCE", "CALORIES_BURNED") && (target.toDoubleOrNull() ?: 0.0) > 0,
                onClick = {
                    selectedSource?.let { create(type, target.toDouble(), period, it.sourcePolicy()) }
                    dismiss()
                }
            ) { Text("Lưu") }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("Hủy") } },
    )
}

private fun JsonObject.str(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
private fun JsonObject.int(key: String): Int? = this[key]?.jsonPrimitive?.intOrNull
private fun JsonObject.number(key: String): Double? = this[key]?.jsonPrimitive?.doubleOrNull
private fun JsonObject.obj(key: String): JsonObject? = this[key]?.jsonObjectOrNull
private val JsonElement.jsonObjectOrNull get() = runCatching { jsonObject }.getOrNull()
