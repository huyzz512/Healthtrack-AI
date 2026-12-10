package com.healthtrackai.app.feature.analytics

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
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
import com.healthtrackai.app.feature.healthdata.*
import com.healthtrackai.app.feature.bodymetrics.BodyMetricDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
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

class AnalyticsViewModel(private val api: PhaseApi, private val auth: AuthRepository, private val health: HealthDataRepository? = null) : ViewModel() {
    private val mutable = MutableStateFlow(AnalyticsUiState())
    val state = mutable.asStateFlow()
    private var queryJob: Job? = null
    private var activeOwner: String? = null
    init { loadOptions() }
    private suspend fun<T> ownedRequest(block: suspend() -> Response<T>): Response<T> {
        val fence = health?.context?.fence()
        val response = auth.authorizedRequest(block)
        if (fence != null && !health.context.isCurrent(fence))throw CancellationException("Account changed")
        return response
    }
    init {
        if (health != null) viewModelScope.launch {
            health.context.restoreOrNull()
            health.context.state.collectLatest { selection ->
                val ownerChanged = activeOwner != selection.accountId
                if (ownerChanged) {
                    activeOwner = selection.accountId
                    mutable.value = AnalyticsUiState(
                        loading = selection.accountId != null,
                        sections = setOf("NUTRITION", "MOOD")+selection.sources.keys.filter { it in HEALTH_SECTIONS }
                    )
                }
                queryJob?.cancel()
                mutable.value = mutable.value.copy(result = null, selectedSources = selection.sources)
                if (selection.accountId == null) mutable.value = AnalyticsUiState(loading = false) else if (ownerChanged)loadOptions() else query()
            }
        }
    }
    fun toggle(section: String) {
        val sections = mutable.value.sections.toMutableSet()
        if (!sections.add(section)) sections.remove(section)
        mutable.value = mutable.value.copy(sections = sections, result = null)
    }
    fun selectSource(section: String, source: JsonObject) {
        mutable.value = mutable.value.copy(selectedSources = mutable.value.selectedSources + (section to source), result = null)
        if (health != null)viewModelScope.launch { health.context.select(section, source) }
    }
    fun toggleGoal(id: String) {
        val selected = mutable.value.selectedGoalIds.toMutableSet()
        if (!selected.add(id)) selected.remove(id) else if (selected.size > 10) selected.remove(id)
        mutable.value = mutable.value.copy(selectedGoalIds = selected, result = null)
    }
    fun loadOptions() = viewModelScope.launch {
        mutable.value = mutable.value.copy(loading = true, error = null)
        try {
            val fence = health?.context?.fence()
            val response = ownedRequest { api.analyticsOptions() }
            val options = response.unwrap().data
            val goals = try {
                ownedRequest { api.goals() }.let { r -> if (r.isSuccessful) r.body()?.data.orEmpty() else emptyList() }
            }catch(e: CancellationException) { throw e }catch(_: Exception) { emptyList() }
            if (fence != null && !health.context.isCurrent(fence))throw CancellationException("Account changed")
            mutable.value = mutable.value.copy(options = options, availableGoals = goals, loading = false, error = null)
            query()
        } catch(failure: CancellationException) { throw failure } catch (failure: Throwable) {
            mutable.value = mutable.value.copy(loading = false, error = failure.message ?: "Không tải được lựa chọn phân tích.")
        }
    }
    fun query(): Job {
        queryJob?.cancel()
        return viewModelScope.launch {
            val current = mutable.value
            val selected = current.sections.ifEmpty { setOf("NUTRITION") }
            val now = LocalDate.now(ZoneId.systemDefault())
            val selection = health?.context?.load()
            val resolvedSources = linkedMapOf<String, JsonObject>()
            selected.forEach { section ->
                val key = when (section) {
                    "BODY_METRICS" -> "bodySource"
                    "VITAL_SIGNS" -> "vitalsSource"
                    "ACTIVITY" -> "activitySource"
                    "SLEEP" -> "sleepSource"
                    else -> null
                }
                if (key != null) {
                    val source = current.selectedSources[section]
                    if (source != null) resolvedSources[key] = buildJsonObject {
                        put("sourceType", source["sourceType"] ?: JsonPrimitive("USER_INPUT"))
                        source["connectionId"]?.let { put("connectionId", it) }
                        source["sourceApp"]?.let { put("sourceApp", it) }
                    }
                }
            }
            val missingSources = selected.filter {
                it in setOf("BODY_METRICS", "VITAL_SIGNS", "ACTIVITY", "SLEEP") && it !in current.selectedSources
            }
            if (missingSources.isNotEmpty()) {
                mutable.value = mutable.value.copy(
                    loading = false,
                    error = "Chọn nguồn trong ‘Nguồn và thời gian’ cho: ${missingSources.joinToString { SECTION_LABELS[it] ?: "nhóm dữ liệu" }}."
                )
                return@launch
            }
            val sections = selected
            val goalIds = current.selectedGoalIds.toList()
            if ("GOALS" in sections && goalIds.isEmpty()) {
                mutable.value = mutable.value.copy(loading = false, error = "Chọn ít nhất một mục tiêu đang theo dõi để xem tiến độ.")
                return@launch
            }
            val requestSections = sections
            if (requestSections.isEmpty()) {
                mutable.value = mutable.value.copy(loading = false, error = "Chưa có nguồn hoặc mục tiêu phù hợp trong lựa chọn hiện tại.")
                return@launch
            }
            val body = buildJsonObject {
                put("startDate", selection?.startDate ?: now.minusDays(6).toString())
                put("endDate", selection?.endDate ?: now.toString())
                put("timezone", selection?.timezone ?: ZoneId.systemDefault().id)
                put("sections", JsonArray(requestSections.map(::JsonPrimitive)))
                resolvedSources.forEach { (key, value) -> put(key, value) }
                if ("GOALS" in requestSections) put("goalIds", JsonArray(goalIds.map(::JsonPrimitive)))
            }
            mutable.value = mutable.value.copy(loading = true, error = null)
            try {
                if (health != null && selection != null)health.validate(selection, requestSections)
                val response = ownedRequest { api.analyticsQuery(body) }
                mutable.value = mutable.value.copy(loading = false, result = response.unwrap().data, error = null)
            } catch (failure: CancellationException) { throw failure } catch (failure: Throwable) {
                mutable.value = mutable.value.copy(loading = false, error = failure.message ?: "Không truy vấn được phân tích.")
            }
        }.also { queryJob = it }
    }
}

@Composable
fun AnalyticsRoute(
    onBack: (() -> Unit)? = null,
    currentBody: BodyMetricDto? = null,
    bodyLoading: Boolean = false,
    bodyError: String? = null,
    onOpenBody: () -> Unit = { },
    onExplain: (String, String?) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current.applicationContext
    val entry = remember(context) { healthTrackEntryPoint(context) }
    val factory = remember(entry) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST") override fun <T : ViewModel> create(modelClass: Class<T>): T = AnalyticsViewModel(entry.phaseApi(), entry.authRepository(), entry.healthDataRepository()) as T
        }
    }
    val vm: AnalyticsViewModel = viewModel(key = "analytics", factory = factory)
    val state by vm.state.collectAsStateWithLifecycle()
    AnalyticsScreen(
        state,
        vm::toggle,
        vm::toggleGoal,
        vm::query,
        vm::loadOptions,
        onBack,
        currentBody,
        bodyLoading,
        bodyError,
        onOpenBody,
        onExplain
    )
}

private fun <T> Response<ApiDataEnvelope<T>>.unwrap(): ApiDataEnvelope<T> {
    if (!isSuccessful) throw ApiFailure("HTTP_${code()}", code())
    return body() ?: error("Phản hồi máy chủ không hợp lệ.")
}
private fun JsonObject.str(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
private val JsonElement.jsonObjectOrNull get() = runCatching { jsonObject }.getOrNull()
private val JsonElement.jsonArrayOrNull get() = runCatching { jsonArray }.getOrNull()
