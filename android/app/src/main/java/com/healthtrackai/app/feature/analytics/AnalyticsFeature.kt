package com.healthtrackai.app.feature.analytics

import com.healthtrackai.app.core.presentation.formatHealthDate
import com.healthtrackai.app.core.presentation.formatHealthDecimal
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import com.healthtrackai.app.ui.components.DatePickerField
import com.healthtrackai.app.ui.components.HealthEmptyState
import com.healthtrackai.app.ui.components.HealthSkeletonCard
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.healthtrackai.app.R
import com.healthtrackai.app.core.di.healthTrackEntryPoint
import com.healthtrackai.app.core.network.contract.PhaseApi
import com.healthtrackai.app.feature.auth.AuthRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

enum class AnalyticsViewMode(val label: String) {
    CHART("Biểu đồ"),
    SUMMARY("Tóm tắt"),
}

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
        mutable.update { it.copy(selection = selection, result = null, error = null, loading = false) }
    }

    fun applySelection(selection: AnalyticsSelection) {
        change(selection)
        if (selection.sections.isNotEmpty()) {
            query()
        }
    }

    fun loadOptions() = viewModelScope.launch {
        mutable.update { it.copy(loading = true, error = null) }
        try {
            val options = repository.options()
            mutable.update { it.copy(options = options, loading = false) }
            try {
                val goals = repository.goals()
                mutable.update { it.copy(availableGoals = goals) }
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                mutable.update { it.copy(error = failure.analyticsMessage("Không tải được mục tiêu.")) }
            }
            if (mutable.value.selection.sections.none { it == "SLEEP" }) query()
        } catch (failure: CancellationException) {
            mutable.update { it.copy(loading = false) }
            throw failure
        } catch (failure: Exception) {
            mutable.update { it.copy(loading = false, error = failure.analyticsMessage("Không tải được lựa chọn phân tích.")) }
        }
    }

    fun query() {
        if (queryJob?.isActive == true) return
        val selection = mutable.value.selection
        queryJob = viewModelScope.launch {
            mutable.update { it.copy(loading = true, error = null, result = null) }
            try {
                val result = repository.query(selection)
                mutable.update { it.copy(loading = false, result = result) }
            } catch (failure: CancellationException) {
                mutable.update { it.copy(loading = false) }
                throw failure
            } catch (failure: Exception) {
                mutable.update { it.copy(loading = false, error = failure.analyticsMessage("Không tải được phân tích.")) }
            }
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
    val factory = remember(entry, sleepOnly) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                AnalyticsViewModel(entry.phaseApi(), entry.authRepository(), sleepOnly) as T
        }
    }
    val vm: AnalyticsViewModel = viewModel(key = if (sleepOnly) "sleep" else "analytics", factory = factory)
    val state by vm.state.collectAsStateWithLifecycle()
    AnalyticsScreen(
        state = state,
        applySelection = vm::applySelection,
        query = vm::query,
        reload = vm::loadOptions,
        onBack = onBack,
        sleepOnly = sleepOnly,
        onHealthConnect = onHealthConnect,
        onGuide = onGuide,
        onExplain = onExplain,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AnalyticsScreen(
    state: AnalyticsUiState,
    applySelection: (AnalyticsSelection) -> Unit,
    query: () -> Unit,
    reload: () -> Unit,
    onBack: (() -> Unit)?,
    sleepOnly: Boolean,
    onHealthConnect: (() -> Unit)?,
    onGuide: (() -> Unit)?,
    onExplain: ((String, String?) -> Unit)?,
) {
    var viewMode by rememberSaveable { mutableStateOf(AnalyticsViewMode.CHART) }
    var showTimeSheet by rememberSaveable { mutableStateOf(false) }
    var showGroupsSheet by rememberSaveable { mutableStateOf(false) }
    var viewMenuExpanded by remember { mutableStateOf(false) }

    val range7 = remember(state.selection.timezone) { state.selection.range(7) }
    val range30 = remember(state.selection.timezone) { state.selection.range(30) }
    val isRange7 = state.selection.startDate == range7.startDate && state.selection.endDate == range7.endDate
    val isRange30 = state.selection.startDate == range30.startDate && state.selection.endDate == range30.endDate
    val timePillLabel = when {
        isRange7 -> "7 ngày"
        isRange30 -> "30 ngày"
        else -> {
            val s = formatHealthDate(state.selection.startDate)?.take(5) ?: state.selection.startDate
            val e = formatHealthDate(state.selection.endDate)?.take(5) ?: state.selection.endDate
            "$s–$e"
        }
    }
    val defaultSections = if (sleepOnly) setOf("SLEEP") else setOf("NUTRITION", "MOOD")
    val isNonDefault = !isRange7 || state.selection.sections != defaultSections || viewMode != AnalyticsViewMode.CHART

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                expandedHeight = if (LocalDensity.current.fontScale >= 1.5f) 96.dp else 64.dp,
                title = {
                    Text(
                        text = if (sleepOnly) stringResource(R.string.analysis_sleep) else "Phân tích",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                        }
                    }
                },
                actions = {
                    if (onGuide != null) {
                        IconButton(onClick = onGuide) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                                contentDescription = stringResource(R.string.analysis_guide),
                            )
                        }
                    }
                    IconButton(onClick = { if (state.options != null) query() else reload() }, enabled = !state.loading) {
                        Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.refresh))
                    }
                },
            )
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.loading && state.result != null,
            onRefresh = { if (!state.loading) { if (state.options != null) query() else reload() } },
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "analytics-compact-filter-bar") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilterBarPill(
                            label = timePillLabel,
                            selected = !isRange7,
                            enabled = !state.loading,
                            onClick = { showTimeSheet = true },
                        )
                        if (!sleepOnly) {
                            FilterBarPill(
                                label = "Nhóm (${state.selection.sections.size})",
                                selected = state.selection.sections != defaultSections,
                                enabled = !state.loading && state.options != null,
                                onClick = { showGroupsSheet = true },
                            )
                        } else {
                            FilterBarPill(
                                label = state.selection.sources["SLEEP"]?.text("sourceApp") ?: "Chọn nguồn ngủ",
                                selected = state.selection.sources["SLEEP"] != null,
                                enabled = !state.loading && state.options != null,
                                onClick = { showGroupsSheet = true },
                            )
                        }
                        Box {
                            FilterBarPill(
                                label = viewMode.label,
                                selected = viewMode == AnalyticsViewMode.SUMMARY,
                                enabled = !state.loading,
                                onClick = { viewMenuExpanded = true },
                            )
                            DropdownMenu(
                                expanded = viewMenuExpanded,
                                onDismissRequest = { viewMenuExpanded = false },
                            ) {
                                AnalyticsViewMode.entries.forEach { mode ->
                                    DropdownMenuItem(
                                        text = { Text(mode.label) },
                                        trailingIcon = if (viewMode == mode) {
                                            { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                                        } else null,
                                        onClick = {
                                            viewMode = mode
                                            viewMenuExpanded = false
                                        },
                                    )
                                }
                            }
                        }
                        if (isNonDefault) {
                            IconButton(
                                onClick = {
                                    viewMode = AnalyticsViewMode.CHART
                                    val reset = AnalyticsSelection(
                                        timezone = state.selection.timezone,
                                        sections = defaultSections,
                                        sources = if (sleepOnly) state.selection.sources else emptyMap(),
                                    ).range(7)
                                    applySelection(reset)
                                },
                                enabled = !state.loading,
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.RestartAlt,
                                    contentDescription = "Đặt lại bộ lọc",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                if (sleepOnly && onHealthConnect != null) {
                    item {
                        OutlinedButton(
                            onClick = onHealthConnect,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.analysis_connect))
                        }
                    }
                }
                item(key = "analytics-results") {
                    AnimatedContent(
                        targetState = state,
                        contentKey = { Triple(it.selection.startDate, it.selection.endDate, it.selection.sections) },
                        transitionSpec = {
                            (fadeIn(tween(240)) togetherWith fadeOut(tween(180)))
                                .using(SizeTransform(clip = false) { _, _ -> tween(240) })
                        },
                        label = "analytics-range-result",
                    ) { resultState ->
                        AnalyticsResultPanel(
                            state = resultState,
                            summaryOnly = viewMode == AnalyticsViewMode.SUMMARY,
                            onRetry = query,
                            onExplain = onExplain,
                        )
                    }
                }
            }
        }
    }

    if (showTimeSheet) {
        TimeRangeFilterSheet(
            selection = state.selection,
            onDismiss = { showTimeSheet = false },
            onApply = { updated ->
                showTimeSheet = false
                applySelection(updated)
            },
        )
    }

    if (showGroupsSheet) {
        HealthGroupsFilterSheet(
            selection = state.selection,
            options = state.options,
            goals = state.availableGoals,
            sleepOnly = sleepOnly,
            onDismiss = { showGroupsSheet = false },
            onApply = { updated ->
                showGroupsSheet = false
                applySelection(updated)
            },
        )
    }
}

@Composable
private fun FilterBarPill(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier.heightIn(min = 48.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
            )
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun TimeRangeFilterSheet(
    selection: AnalyticsSelection,
    onDismiss: () -> Unit,
    onApply: (AnalyticsSelection) -> Unit,
) {
    val range7 = remember(selection.timezone) { selection.range(7) }
    val range30 = remember(selection.timezone) { selection.range(30) }
    val initiallyCustom = selection.startDate != range7.startDate && selection.startDate != range30.startDate
    var customExpanded by remember { mutableStateOf(initiallyCustom) }
    var draftStart by remember(selection) { mutableStateOf(selection.startDate) }
    var draftEnd by remember(selection) { mutableStateOf(selection.endDate) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Khoảng thời gian",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = !customExpanded && selection.startDate == range7.startDate && selection.endDate == range7.endDate,
                    onClick = { onApply(range7) },
                    label = { Text("7 ngày gần nhất") },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
                FilterChip(
                    selected = !customExpanded && selection.startDate == range30.startDate && selection.endDate == range30.endDate,
                    onClick = { onApply(range30) },
                    label = { Text("30 ngày gần nhất") },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
                FilterChip(
                    selected = customExpanded,
                    onClick = { customExpanded = true },
                    label = { Text("Tùy chọn") },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
            if (customExpanded) {
                Text(
                    text = "Hỗ trợ khoảng thời gian tối đa 366 ngày.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                DatePickerField(
                    value = draftStart,
                    onValueChange = { draftStart = it },
                    label = "Từ ngày",
                    allowClear = false,
                )
                DatePickerField(
                    value = draftEnd,
                    onValueChange = { draftEnd = it },
                    label = "Đến ngày",
                    allowClear = false,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) { Text("Hủy") }
                    Button(
                        onClick = { onApply(selection.copy(startDate = draftStart, endDate = draftEnd)) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) { Text("Áp dụng") }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun HealthGroupsFilterSheet(
    selection: AnalyticsSelection,
    options: JsonObject?,
    goals: List<JsonObject>,
    sleepOnly: Boolean,
    onDismiss: () -> Unit,
    onApply: (AnalyticsSelection) -> Unit,
) {
    var draft by remember(selection) { mutableStateOf(selection) }
    val sourceSections = setOf("BODY_METRICS", "VITAL_SIGNS", "ACTIVITY", "SLEEP")

    fun toggleGroup(section: String) {
        val next = draft.toggle(section)
        val updatedSources = next.sources.toMutableMap()
        if (section in next.sections && section in sourceSections && section !in updatedSources && section != "SLEEP") {
            val available = supportedSources(options, section)
            val preferred = available.firstOrNull { it.text("sourceType") == "USER_INPUT" } ?: available.singleOrNull()
            if (preferred != null) updatedSources[section] = preferred
        }
        val updatedGoalIds = if ("GOALS" in next.sections && next.goalIds.isEmpty()) {
            goals.mapNotNull { it.text("id") }.take(3).toSet()
        } else {
            next.goalIds
        }
        draft = next.copy(sources = updatedSources, goalIds = updatedGoalIds)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = if (sleepOnly) "Nguồn dữ liệu giấc ngủ" else "Nhóm dữ liệu sức khỏe",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                if (!sleepOnly) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        analyticsSections.forEach { section ->
                            FilterChip(
                                selected = section in draft.sections,
                                onClick = { toggleGroup(section) },
                                label = { Text(analyticsLabel(section)) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                }
                val activeSourceSections = analyticsSections.filter { it in draft.sections && it in sourceSections }
                activeSourceSections.forEach { section ->
                    val sources = supportedSources(options, section)
                    if (sources.size > 1 || section == "SLEEP" || sources.isEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Nguồn · ${analyticsLabel(section)}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (sources.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.analysis_no_source),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    sources.forEach { source ->
                                        val label = listOfNotNull(
                                            analyticsLabel(source.text("sourceType").orEmpty()),
                                            source.text("sourceApp"),
                                        ).joinToString(" · ")
                                        FilterChip(
                                            selected = draft.sources[section] == source,
                                            onClick = { draft = draft.copy(sources = draft.sources + (section to source)) },
                                            label = { Text(label) },
                                            modifier = Modifier.heightIn(min = 44.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if ("GOALS" in draft.sections) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Mục tiêu theo dõi",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (goals.isEmpty()) {
                            Text(
                                text = stringResource(R.string.analysis_no_goals),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                goals.forEach { goal ->
                                    val id = goal.text("id") ?: return@forEach
                                    FilterChip(
                                        selected = id in draft.goalIds,
                                        enabled = draft.goalIds.size < 10 || id in draft.goalIds,
                                        onClick = {
                                            draft = draft.copy(
                                                goalIds = if (id in draft.goalIds) draft.goalIds - id else draft.goalIds + id,
                                            )
                                        },
                                        label = {
                                            Text("${analyticsLabel(goal.text("type").orEmpty())} · ${goal.text("targetValue").orEmpty()} ${analyticsUnit(goal.text("unit").orEmpty())}")
                                        },
                                        modifier = Modifier.heightIn(min = 44.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) { Text("Hủy") }
                Button(
                    onClick = { onApply(draft) },
                    enabled = draft.sections.isNotEmpty(),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) { Text("Áp dụng") }
            }
        }
    }
}

@Composable
private fun AnalyticsResultPanel(
    state: AnalyticsUiState,
    summaryOnly: Boolean = false,
    onRetry: () -> Unit,
    onExplain: ((String, String?) -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (state.loading && state.result == null) HealthSkeletonCard()
        state.error?.let { message ->
            Card(
                shape = RoundedCornerShape(16.dp),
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
            val startText = formatHealthDate(result.text("startDate")) ?: "—"
            val endText = formatHealthDate(result.text("endDate")) ?: "—"
            Text(
                text = "$startText – $endText",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val insights = remember(result) { computeAnalyticsInsights(result) }
            if (insights.isNotEmpty()) {
                CorrelationInsightsCard(insights = insights)
            }
            result.objects("sections").forEach { section ->
                val sectionKey = section.text("section").orEmpty()
                Card(
                    modifier = Modifier.fillMaxWidth(),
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
                            Text(
                                text = analyticsLabel(sectionKey),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (onExplain != null && sectionKey.isNotBlank()) {
                                Box(
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clickable { onExplain(sectionKey, section.objects("series").firstOrNull()?.text("metric")) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.AutoAwesome,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(14.dp),
                                            )
                                            Text(
                                                text = "AI giải thích",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (section.text("state") != "AVAILABLE") {
                            Text(
                                analyticsLabel(section.text("state").orEmpty()),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (section.text("state") == "NO_DATA" || (section.objects("series").isEmpty() && section.objects("goalPeriods").isEmpty())) {
                            HealthEmptyState(Icons.Rounded.BarChart, stringResource(R.string.health_empty_analysis), stringResource(R.string.health_empty_analysis_hint))
                        } else {
                            section.objects("series").forEachIndexed { index, series ->
                                if (index > 0) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                }
                                AnalyticsSeries(series = series, section = sectionKey, summaryOnly = summaryOnly)
                            }
                            section.objects("goalPeriods").forEach { goal ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        formatHealthDate(goal.text("date")) ?: "—",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        "${formatHealthDecimal(goal.text("actualValue")) ?: "—"} / ${formatHealthDecimal(goal.text("targetValue")) ?: "—"} ${analyticsUnit(goal.text("unit").orEmpty())}",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
