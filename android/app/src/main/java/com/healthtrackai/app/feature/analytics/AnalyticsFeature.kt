package com.healthtrackai.app.feature.analytics

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiFailure
import com.healthtrackai.app.core.network.contract.PhaseApi
import com.healthtrackai.app.feature.auth.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import retrofit2.Response
import java.time.LocalDate
import java.time.ZoneId

data class AnalyticsUiState(
    val loading: Boolean = true,
    val saving: Boolean = false,
    val options: JsonObject? = null,
    val availableGoals: List<JsonObject> = emptyList(),
    val selectedGoalIds: Set<String> = emptySet(),
    val result: JsonObject? = null,
    val sections: Set<String> = setOf("NUTRITION", "MOOD"),
    val selectedSources: Map<String, JsonObject> = emptyMap(),
    val error: String? = null,
    val message: String? = null,
)

class AnalyticsViewModel(private val api: PhaseApi, private val auth: AuthRepository) : ViewModel() {
    private val mutable = MutableStateFlow(AnalyticsUiState())
    val state = mutable.asStateFlow()
    init { loadOptions() }
    fun toggle(section: String) {
        val sections = mutable.value.sections.toMutableSet()
        if (!sections.add(section)) sections.remove(section)
        mutable.value = mutable.value.copy(sections = sections, result = null)
    }
    fun selectSource(section: String, source: JsonObject) {
        mutable.value = mutable.value.copy(selectedSources = mutable.value.selectedSources + (section to source), result = null)
    }
    fun toggleGoal(id: String) {
        val selected = mutable.value.selectedGoalIds.toMutableSet()
        if (!selected.add(id)) selected.remove(id) else if (selected.size > 10) selected.remove(id)
        mutable.value = mutable.value.copy(selectedGoalIds = selected, result = null)
    }
    fun loadOptions() = viewModelScope.launch {
        mutable.value = mutable.value.copy(loading = true, error = null)
        try {
            val response = auth.authorizedRequest { api.analyticsOptions() }
            val options = response.unwrap().data
            val goals = runCatching { auth.authorizedRequest { api.goals() }.let { r -> if (r.isSuccessful) r.body()?.data.orEmpty() else emptyList() } }.getOrDefault(emptyList())
            mutable.value = mutable.value.copy(options = options, availableGoals = goals, loading = false, error = null)
            query()
        } catch (failure: Throwable) { mutable.value = mutable.value.copy(loading = false, error = failure.message ?: "Không tải được lựa chọn phân tích.") }
    }
    fun query() = viewModelScope.launch {
        val current = mutable.value
        val selected = current.sections.ifEmpty { setOf("NUTRITION") }
        val now = LocalDate.now(ZoneId.systemDefault())
        val resolvedSources = linkedMapOf<String, JsonObject>()
        selected.forEach { section ->
            val key = when (section) { "BODY_METRICS" -> "bodySource"; "VITAL_SIGNS" -> "vitalsSource"; "ACTIVITY" -> "activitySource"; "SLEEP" -> "sleepSource"; else -> null }
            if (key != null) {
                val source = current.selectedSources[section]
                if (source != null) resolvedSources[key] = buildJsonObject {
                    put("sourceType", source["sourceType"] ?: JsonPrimitive("USER_INPUT"))
                    source["connectionId"]?.let { put("connectionId", it) }
                    source["sourceApp"]?.let { put("sourceApp", it) }
                }
            }
        }
        val missingSources = selected.filter { it in setOf("BODY_METRICS", "VITAL_SIGNS", "ACTIVITY", "SLEEP") && it !in current.selectedSources }
        if (missingSources.isNotEmpty()) {
            mutable.value = mutable.value.copy(loading = false, error = "Select an explicit source for: ${missingSources.joinToString()}.")
            return@launch
        }
        val sections = selected
        val goalIds = current.selectedGoalIds.toList()
        if ("GOALS" in sections && goalIds.isEmpty()) {
            mutable.value = mutable.value.copy(loading = false, error = "Select at least one active goal for this analysis.")
            return@launch
        }
        val requestSections = sections
        if (requestSections.isEmpty()) {
            mutable.value = mutable.value.copy(loading = false, error = "Chưa có nguồn hoặc mục tiêu phù hợp trong lựa chọn hiện tại.")
            return@launch
        }
        val body = buildJsonObject {
            put("startDate", now.minusDays(6).toString()); put("endDate", now.toString()); put("timezone", ZoneId.systemDefault().id)
            put("sections", JsonArray(requestSections.map(::JsonPrimitive)))
            resolvedSources.forEach { (key, value) -> put(key, value) }
            if ("GOALS" in requestSections) put("goalIds", JsonArray(goalIds.map(::JsonPrimitive)))
        }
        mutable.value = mutable.value.copy(loading = true, error = null)
        try {
            val response = auth.authorizedRequest { api.analyticsQuery(body) }
            mutable.value = mutable.value.copy(loading = false, result = response.unwrap().data, error = null)
        } catch (failure: Throwable) { mutable.value = mutable.value.copy(loading = false, error = failure.message ?: "Không truy vấn được phân tích.") }
    }
}

@Composable
fun AnalyticsRoute(onBack: (() -> Unit)? = null) {
    val context = LocalContext.current.applicationContext
    val entry = remember(context) { healthTrackEntryPoint(context) }
    val factory = remember(entry) { object : ViewModelProvider.Factory { @Suppress("UNCHECKED_CAST") override fun <T : ViewModel> create(modelClass: Class<T>): T = AnalyticsViewModel(entry.phaseApi(), entry.authRepository()) as T } }
    val vm: AnalyticsViewModel = viewModel(key = "analytics", factory = factory)
    val state by vm.state.collectAsStateWithLifecycle()
    AnalyticsScreen(state, vm::toggle, vm::selectSource, vm::toggleGoal, vm::query, onBack)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AnalyticsScreen(state: AnalyticsUiState, toggle: (String) -> Unit, selectSource: (String, JsonObject) -> Unit, toggleGoal: (String) -> Unit, query: () -> Unit, onBack: (() -> Unit)?) {
    val sectionNames = listOf("BODY_METRICS", "VITAL_SIGNS", "ACTIVITY", "NUTRITION", "MOOD", "GOALS", "SLEEP")
    Scaffold(topBar = { TopAppBar(title = { Text("Phân tích sức khỏe") }, navigationIcon = { if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Quay lại") } }, actions = { IconButton(onClick = query) { Icon(Icons.Rounded.Refresh, "Truy vấn lại") } }) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text("Chọn dữ liệu và khoảng bảy ngày. Nguồn và vùng ngày gửi rõ ràng lên máy chủ; dữ liệu thiếu không bị đổi thành 0.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            item { Text("Nhóm dữ liệu", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            items(sectionNames) { section ->
                FilterChip(selected = section in state.sections, onClick = { toggle(section) }, label = { Text(section.replace('_', ' ')) })
                if (section in state.sections && section in setOf("BODY_METRICS", "VITAL_SIGNS", "ACTIVITY", "SLEEP")) {
                    val choices = state.options?.get("sources")?.jsonArrayOrNull.orEmpty().mapNotNull { it.jsonObjectOrNull }.filter { option ->
                        option["supportedSections"]?.jsonArrayOrNull?.any { it.jsonPrimitive.contentOrNull == section } == true && (section != "SLEEP" || option.str("sourceType") == "HEALTH_CONNECT")
                    }
                    if (choices.isEmpty()) Text("No supported source", color = MaterialTheme.colorScheme.error)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        choices.forEach { source ->
                            val label = listOfNotNull(source.str("sourceType"), source.str("sourceApp"), source.str("connectionStatus")).joinToString(" · ")
                            FilterChip(selected = state.selectedSources[section] == source, onClick = { selectSource(section, source) }, label = { Text(label) })
                        }
                    }
                }
                if (section == "GOALS" && section in state.sections) {
                    val goals = state.availableGoals.filter { it.str("status") == "ACTIVE" }
                    if (goals.isEmpty()) Text("No active goals available", color = MaterialTheme.colorScheme.error)
                    goals.forEach { goal ->
                        val id = goal.str("id") ?: return@forEach
                        FilterChip(selected = id in state.selectedGoalIds, onClick = { toggleGoal(id) }, label = { Text("${goal.str("type").orEmpty()} · ${goal.str("targetValue").orEmpty()} ${goal.str("unit").orEmpty()}") })
                    }
                }
            }
            item { Button(onClick = query, enabled = !state.loading && state.sections.isNotEmpty(), modifier = Modifier.fillMaxWidth()) { Text("Tải phân tích") } }
            if (state.loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            state.error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
            state.result?.let { result ->
                val sections = result["sections"]?.jsonArrayOrNull.orEmpty()
                item { Text("${result.str("startDate").orEmpty()} – ${result.str("endDate").orEmpty()} · ${result.str("timezone").orEmpty()}", style = MaterialTheme.typography.labelLarge) }
                items(sections, key = { it.jsonObjectOrNull?.str("section") ?: it.hashCode().toString() }) { element ->
                    val section = element.jsonObjectOrNull ?: JsonObject(emptyMap())
                    Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("${section.str("section").orEmpty()} · ${section.str("state").orEmpty()}", fontWeight = FontWeight.Bold)
                            val series = section["series"]?.jsonArrayOrNull.orEmpty()
                            if (series.isEmpty()) Text("Chưa có số liệu cho nhóm này.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            series.forEach { s ->
                                val row = s.jsonObjectOrNull ?: return@forEach
                                val summary = row["summary"]?.jsonObjectOrNull
                                val stateLabel = row.str("state").orEmpty()
                                val value = summary?.get("value")?.jsonPrimitive?.contentOrNull?.takeUnless { it == "null" }
                                Text("${row.str("metric").orEmpty()}: ${value ?: "Chưa có dữ liệu"} ${row.str("unit").orEmpty()} · $stateLabel")
                                val buckets = row["buckets"]?.jsonArrayOrNull.orEmpty()
                                if (buckets.isNotEmpty()) Text(buckets.joinToString("   ") { it.jsonObjectOrNull?.let { b -> "${b.str("date")?.takeLast(5).orEmpty()}: ${b["value"]?.jsonPrimitive?.contentOrNull?.takeUnless { v -> v == "null" } ?: "—"}" } ?: "" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun <T> Response<ApiDataEnvelope<T>>.unwrap(): ApiDataEnvelope<T> {
    if (!isSuccessful) throw ApiFailure("HTTP_${code()}", code())
    return body() ?: error("Phản hồi máy chủ không hợp lệ.")
}
private fun JsonObject.str(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
private val JsonElement.jsonObjectOrNull get() = runCatching { jsonObject }.getOrNull()
private val JsonElement.jsonArrayOrNull get() = runCatching { jsonArray }.getOrNull()
