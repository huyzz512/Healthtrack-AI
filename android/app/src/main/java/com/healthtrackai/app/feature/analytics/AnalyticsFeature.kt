package com.healthtrackai.app.feature.analytics

import com.healthtrackai.app.core.presentation.formatHealthDate

import com.healthtrackai.app.core.presentation.formatHealthDecimal

import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material.icons.rounded.BarChart
import com.healthtrackai.app.ui.components.HealthEmptyState
import com.healthtrackai.app.ui.components.HealthSkeletonCard

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.healthtrackai.app.R
import com.healthtrackai.app.core.di.healthTrackEntryPoint
import com.healthtrackai.app.core.network.contract.PhaseApi
import com.healthtrackai.app.feature.auth.AuthRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

data class AnalyticsUiState(
    val loading: Boolean = true,
    val options: JsonObject? = null,
    val availableGoals: List<JsonObject> = emptyList(),
    val result: JsonObject? = null,
    val selection: AnalyticsSelection = AnalyticsSelection(),
    val error: String? = null,
)

class AnalyticsViewModel(api: PhaseApi, auth: AuthRepository, sleepOnly: Boolean = false) : ViewModel() {
    private val repository = AnalyticsRepository(api, auth)
    private val mutable = MutableStateFlow(AnalyticsUiState(selection = AnalyticsSelection(sections = if (sleepOnly) setOf("SLEEP") else setOf("NUTRITION", "MOOD"))))
    val state = mutable.asStateFlow()
    private var queryJob: Job? = null
    init { loadOptions() }
    fun change(selection: AnalyticsSelection) {
        queryJob?.cancel()
        mutable.value = mutable.value.copy(selection = selection, result = null, error = null, loading = false)
    }
    fun loadOptions() = viewModelScope.launch {
        mutable.value = mutable.value.copy(loading = true, error = null)
        try {
            val options = repository.options()
            mutable.value = mutable.value.copy(options = options, loading = false)
            try { mutable.value = mutable.value.copy(availableGoals = repository.goals()) }
            catch (failure: Exception) { mutable.value = mutable.value.copy(error = failure.analyticsMessage("Không tải được mục tiêu.")) }
            if (mutable.value.selection.sections.none { it == "SLEEP" }) query()
        } catch (failure: Exception) { mutable.value = mutable.value.copy(loading = false, error = failure.analyticsMessage("Không tải được lựa chọn phân tích.")) }
    }
    fun query() {
        if (queryJob?.isActive == true) return
        val selection = mutable.value.selection
        queryJob = viewModelScope.launch {
            mutable.value = mutable.value.copy(loading = true, error = null, result = null)
            try {
                val result = repository.query(selection)
                mutable.value = mutable.value.copy(loading = false, result = result)
            } catch (failure: Exception) { mutable.value = mutable.value.copy(loading = false, error = failure.analyticsMessage("Không tải được phân tích.")) }
        }
    }
}

@Composable
fun AnalyticsRoute(
    onBack: (() -> Unit)? = null,
    sleepOnly: Boolean = false,
    onHealthConnect: (() -> Unit)? = null,
    onGuide: (() -> Unit)? = null,
    onExplain: ((String, String?) -> Unit)? = null,
) {
    val context = LocalContext.current.applicationContext
    val entry = remember(context) { healthTrackEntryPoint(context) }
    val factory = remember(entry, sleepOnly) { object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST") override fun <T : ViewModel> create(modelClass: Class<T>): T = AnalyticsViewModel(entry.phaseApi(), entry.authRepository(), sleepOnly) as T
    } }
    val vm: AnalyticsViewModel = viewModel(key = if (sleepOnly) "sleep" else "analytics", factory = factory)
    val state by vm.state.collectAsStateWithLifecycle()
    AnalyticsScreen(state, vm::change, vm::query, vm::loadOptions, onBack, sleepOnly, onHealthConnect, onGuide, onExplain)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AnalyticsScreen(
    state: AnalyticsUiState,
    change: (AnalyticsSelection) -> Unit,
    query: () -> Unit,
    reload: () -> Unit,
    onBack: (() -> Unit)?,
    sleepOnly: Boolean,
    onHealthConnect: (() -> Unit)?,
    onGuide: (() -> Unit)?,
    onExplain: ((String, String?) -> Unit)?,
) {
    Scaffold(topBar = { TopAppBar(expandedHeight = if (LocalDensity.current.fontScale >= 1.5f) 128.dp else 64.dp, title = { Text(stringResource(if (sleepOnly) R.string.analysis_sleep else R.string.analysis_title), style = MaterialTheme.typography.titleMedium) },
        navigationIcon = { if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
        actions = { IconButton(onClick = reload, enabled = !state.loading) { Icon(Icons.Rounded.Refresh, stringResource(R.string.refresh)) } }) }) { padding ->
        PullToRefreshBox(isRefreshing = state.loading, onRefresh = { if (!state.loading) { if (state.options != null) query() else reload() } }, modifier = Modifier.fillMaxSize().padding(padding)) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text(stringResource(if (sleepOnly) R.string.analysis_sleep_intro else R.string.analysis_intro), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (sleepOnly && onHealthConnect != null) item { OutlinedButton(onClick = onHealthConnect) { Text(stringResource(R.string.analysis_connect)) } }
            if (onGuide != null) item { TextButton(onClick = onGuide) { Text(stringResource(R.string.analysis_guide)) } }
            item { AnalyticsFilters(state.selection, state.options, state.availableGoals, !state.loading, change, sleepOnly) }
            item { Button(onClick = query, enabled = !state.loading && state.options != null && state.selection.sections.isNotEmpty(), modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.analysis_load)) } }
            item {
                AnimatedContent(
                    targetState = state,
                    contentKey = { it.selection.startDate to it.selection.endDate },
                    transitionSpec = {
                        (fadeIn(tween(300)) togetherWith fadeOut(tween(200)))
                            .using(SizeTransform(clip = false) { _, _ -> tween(300) })
                    },
                    label = "analytics-range-result",
                ) { resultState -> AnalyticsResultPanel(resultState, onRetry = query, onExplain = onExplain) }
            }
        }
        }
    }
}

@Composable
private fun AnalyticsResultPanel(
    state: AnalyticsUiState,
    onRetry: () -> Unit,
    onExplain: ((String, String?) -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (state.loading && state.result == null) HealthSkeletonCard()
        state.error?.let { message ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            ) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(message, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = onRetry) { Text(stringResource(R.string.report_retry)) }
                }
            }
        }
        if (!state.loading && state.error == null && state.result == null) {
            HealthEmptyState(Icons.Rounded.BarChart, stringResource(R.string.health_empty_analysis), stringResource(R.string.health_empty_analysis_hint))
        }
        state.result?.let { result ->
            Text("${formatHealthDate(result.text("startDate")) ?: "—"} – ${formatHealthDate(result.text("endDate")) ?: "—"} · ${result.text("timezone").orEmpty()}", style = MaterialTheme.typography.labelLarge)
            val insights = remember(result) { computeAnalyticsInsights(result) }
            if (insights.isNotEmpty()) {
                CorrelationInsightsCard(insights = insights)
            }
            result.objects("sections").forEach { section ->
                Card {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val sectionKey = section.text("section").orEmpty()
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(analyticsLabel(sectionKey), style = MaterialTheme.typography.titleMedium)
                            if (onExplain != null && sectionKey.isNotBlank()) {
                                TextButton(onClick = { onExplain(sectionKey, section.objects("series").firstOrNull()?.text("metric")) }) {
                                    Text("Giải thích bằng AI")
                                }
                            }
                        }
                        if (section.text("state") != "AVAILABLE") Text(analyticsLabel(section.text("state").orEmpty()), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (section.text("state") == "NO_DATA" || (section.objects("series").isEmpty() && section.objects("goalPeriods").isEmpty())) {
                            HealthEmptyState(Icons.Rounded.BarChart, stringResource(R.string.health_empty_analysis), stringResource(R.string.health_empty_analysis_hint))
                        } else {
                            section.objects("series").forEach { series -> AnalyticsSeries(series, section.text("section").orEmpty()) }
                            section.objects("goalPeriods").forEach { goal ->
                                Text("${formatHealthDate(goal.text("date")) ?: "—"}${if (goal.text("state") != "AVAILABLE") " · " + analyticsLabel(goal.text("state").orEmpty()) else ""}")
                                Text("${formatHealthDecimal(goal.text("actualValue")) ?: "—"} / ${formatHealthDecimal(goal.text("targetValue")) ?: "—"} ${analyticsUnit(goal.text("unit").orEmpty())}")
                            }
                        }
                    }
                }
            }
        }
    }
}
