package com.healthtrackai.app.feature.healthdata

import android.app.DatePickerDialog
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MonitorWeight
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.healthtrackai.app.core.di.healthTrackEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class HealthSelectionUiState(
    val loading: Boolean = true,
    val selection: HealthQuerySelection = HealthQuerySelection(),
    val options: List<JsonObject> = emptyList(),
    val allSources: Boolean = true,
    val rows: List<HealthObservation> = emptyList(),
    val page: Int = 0,
    val total: Int = 0,
    val detail: JsonObject? = null,
    val selected: HealthObservation? = null,
    val error: String? = null,
    val metric: String? = null
)
class HealthSelectionViewModel(private val repository: HealthDataRepository, private val category: String?, private val section: String?) : ViewModel() {
    private val mutable = MutableStateFlow(HealthSelectionUiState())
    val state = mutable.asStateFlow()
    private var request: kotlinx.coroutines.Job? = null
    private var detailRequest: kotlinx.coroutines.Job? = null
    init {
        viewModelScope.launch {
            repository.context.restoreOrNull()
            repository.context.state.collectLatest { selection ->
                request?.cancel()
                detailRequest?.cancel()
                mutable.value = HealthSelectionUiState(selection = selection, allSources = mutable.value.allSources, metric = mutable.value.metric)
                if (selection.accountId != null) refresh() else mutable.value = mutable.value.copy(loading = false, error = "Hãy đăng nhập để xem dữ liệu sức khỏe.")
            }
        }
    }
    fun refresh() {
        request?.cancel()
        request = viewModelScope.launch {
            val selection = mutable.value.selection
            if (selection.accountId == null) return@launch
            mutable.value = mutable.value.copy(loading = true, error = null)
            try {
                val options = repository.options().array("sources").mapNotNull { it as? JsonObject }
                val result = if (category != null && section != null) repository.history(category, section, selection, mutable.value.allSources, metric = mutable.value.metric) else null
                mutable.value = mutable.value.copy(
                    loading = false,
                    options = options,
                    rows = result?.data.orEmpty(),
                    page = result?.meta?.page ?: 0,
                    total = result?.meta?.total ?: 0
                )
            } catch (e: CancellationException) { throw e } catch(e: Exception) {
                mutable.value = mutable.value.copy(loading = false, rows = emptyList(), total = 0, error = e.message)
            }
        }
    }
    fun loadMore() {
        if (mutable.value.loading || mutable.value.rows.size >= mutable.value.total || category == null || section == null) return
        request?.cancel()
        request = viewModelScope.launch {
            val current = mutable.value
            mutable.value = current.copy(loading = true)
            try {
                val page = repository.history(category, section, current.selection, current.allSources, current.page + 1, metric = current.metric)
                mutable.value = mutable.value.copy(
                    loading = false,
                    rows = (current.rows + page.data).distinctBy { it.kind to it.id },
                    page = page.meta.page,
                    total = page.meta.total
                )
            }
            catch(e: CancellationException) { throw e } catch(e: Exception) { mutable.value = mutable.value.copy(loading = false, error = e.message) }
        }
    }
    fun select(section: String, source: JsonObject) = viewModelScope.launch {
        try { repository.context.select(section, source) } catch(e: CancellationException) { throw e } catch(e: Exception) { mutable.value = mutable.value.copy(error = e.message) }
    }
    fun dates(from: String, to: String) = viewModelScope.launch {
        try { repository.context.dates(from, to) } catch(e: CancellationException) { throw e } catch(e: Exception) { mutable.value = mutable.value.copy(error = e.message) }
    }
    fun recentDays() = viewModelScope.launch {
        try { repository.context.recentDays() } catch(e: CancellationException) { throw e } catch(e: Exception) { mutable.value = mutable.value.copy(error = e.message) }
    }
    fun allSources(value: Boolean) {
        mutable.value = mutable.value.copy(allSources = value)
        refresh()
    }
    fun metric(value: String?) {
        mutable.value = mutable.value.copy(metric = value)
        refresh()
    }
    fun detail(row: HealthObservation) {
        detailRequest?.cancel()
        mutable.value = mutable.value.copy(selected = row, detail = null)
        detailRequest = viewModelScope.launch {
            try {
                val detail = repository.detail(row)
                mutable.value = mutable.value.copy(detail = detail)
            } catch(e: CancellationException) { throw e } catch(e: Exception) { mutable.value = mutable.value.copy(error = e.message) }
        }
    }
    fun closeDetail() {
        detailRequest?.cancel()
        mutable.value = mutable.value.copy(selected = null, detail = null)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HealthSelectionPanel(
    sections: List<String>,
    category: String? = null,
    section: String? = null,
    onManualOpen: ((String) -> Unit)? = null,
    refreshKey: Any? = null
) {
    val context = LocalContext.current
    val entry = remember(context) { healthTrackEntryPoint(context.applicationContext) }
    val factory = remember(entry, category, section) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST") override fun <T: ViewModel> create(modelClass: Class<T>): T = HealthSelectionViewModel(entry.healthDataRepository(), category, section) as T
        }
    }
    val vm: HealthSelectionViewModel = viewModel(key = "health-selection-${category ?: sections.joinToString()}", factory = factory)
    val state by vm.state.collectAsStateWithLifecycle()
    var showSettings by remember { mutableStateOf(false) }
    var showSourceHistory by remember { mutableStateOf(false) }
    LaunchedEffect(refreshKey) { vm.refresh() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { showSettings = true }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.Tune, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                val today = LocalDate.now()
                val period = when {
                    state.selection.startDate == today.minusDays(6).toString() && state.selection.endDate == today.toString() -> "7 ngày gần nhất"
                    state.selection.startDate == today.toString() && state.selection.endDate == today.toString() -> "Hôm nay"
                    else -> {
                        val fmt = DateTimeFormatter.ofPattern("dd/MM/yyyy")
                        val s = runCatching { LocalDate.parse(state.selection.startDate).format(fmt) }.getOrDefault(state.selection.startDate)
                        val e = runCatching { LocalDate.parse(state.selection.endDate).format(fmt) }.getOrDefault(state.selection.endDate)
                        "$s – $e"
                    }
                }
                val required = sections.filter { it in HEALTH_SECTIONS }
                val selected = required.count { it in state.selection.sources }
                Text("$period · $selected/${required.size} nguồn")
            }
            IconButton(onClick = vm::refresh, enabled = !state.loading) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Tải lại dữ liệu")
            }
        }
        if (category != null) {
            OutlinedButton(
                onClick = { showSourceHistory = !showSourceHistory },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(
                    if (showSourceHistory) "Ẩn lịch sử theo nguồn (${state.total} bản ghi)"
                    else "Xem lịch sử theo nguồn (${state.total} bản ghi)",
                )
            }
            if (showSourceHistory) {
                val metrics = when (category) {
                    "body-metrics" -> listOf("WEIGHT", "HEIGHT", "BMI")
                    "vital-signs" -> listOf("HEART_RATE", "BLOOD_PRESSURE", "BODY_TEMPERATURE", "RESPIRATORY_RATE", "OXYGEN_SATURATION")
                    "activity" -> listOf("STEPS", "EXERCISE")
                    else -> emptyList()
                }
                val metricLabels = mapOf(
                    "WEIGHT" to "Cân nặng",
                    "HEIGHT" to "Chiều cao",
                    "HEART_RATE" to "Nhịp tim",
                    "BLOOD_PRESSURE" to "Huyết áp",
                    "BODY_TEMPERATURE" to "Nhiệt độ",
                    "RESPIRATORY_RATE" to "Nhịp thở",
                    "OXYGEN_SATURATION" to "SpO₂",
                    "STEPS" to "Số bước",
                    "EXERCISE" to "Bài tập"
                )
                if (metrics.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = state.metric == null, onClick = { vm.metric(null) }, label = { Text("Mọi chỉ số") })
                    metrics.forEach { metric ->
                        FilterChip(selected = state.metric == metric, onClick = { vm.metric(metric) }, label = { Text(metricLabels[metric] ?: metric) })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = state.allSources, onCheckedChange = vm::allSources)
                    Text("Bao gồm mọi nguồn dữ liệu", modifier = Modifier.padding(start = 12.dp))
                }
                state.rows.forEach { row ->
                    Card(
                        onClick = {
                            if (row.kind in setOf("BODY_METRIC", "VITAL_SIGN", "WORKOUT") && onManualOpen != null) onManualOpen(row.id) else vm.detail(row)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(observationTitle(row), fontWeight = FontWeight.Bold)
                            Text(observationTime(row.observedAt).substringBeforeLast(':'), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                if (row.source.sourceType == "HEALTH_CONNECT") {
                                    listOfNotNull("Health Connect", row.source.sourceApp?.takeIf(String::isNotBlank)).joinToString(" · ")
                                } else {
                                    "Bạn tự nhập"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            observationLines(row).forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                            if (row.dataState != "VALID") Text("Dữ liệu cũ chưa đầy đủ.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                if (state.rows.isEmpty() && !state.loading) Text("Chưa có dữ liệu trong khoảng ngày và nguồn đã chọn.")
                if (state.rows.size < state.total) OutlinedButton(onClick = vm::loadMore, enabled = !state.loading) { Text("Tải thêm") }
            }
        }
        if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
    var sourceInfoSection by remember { mutableStateOf<String?>(null) }
    if (showSettings) {
        val fontScale = LocalDensity.current.fontScale
        val narrow = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() < 360.dp }
        val stackDates = fontScale >= 1.3f || narrow
        val dateFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy")
        val displayStart = runCatching { LocalDate.parse(state.selection.startDate).format(dateFmt) }.getOrDefault(state.selection.startDate)
        val displayEnd = runCatching { LocalDate.parse(state.selection.endDate).format(dateFmt) }.getOrDefault(state.selection.endDate)
        val today = LocalDate.now()
        val isRecent7 = state.selection.startDate == today.minusDays(6).toString() && state.selection.endDate == today.toString()

        ModalBottomSheet(
            onDismissRequest = { showSettings = false },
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
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Nguồn và thời gian",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        if (!isRecent7) {
                            TextButton(onClick = vm::recentDays) { Text("Mặc định (7 ngày)") }
                        }
                    }
                    if (stackDates) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            DateRangeOutlinedField("Từ ngày", displayStart) {
                                chooseDate(context, state.selection.startDate) { vm.dates(it, state.selection.endDate) }
                            }
                            DateRangeOutlinedField("Đến ngày", displayEnd) {
                                chooseDate(context, state.selection.endDate) { vm.dates(state.selection.startDate, it) }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            DateRangeOutlinedField("Từ ngày", displayStart, Modifier.weight(1f)) {
                                chooseDate(context, state.selection.startDate) { vm.dates(it, state.selection.endDate) }
                            }
                            DateRangeOutlinedField("Đến ngày", displayEnd, Modifier.weight(1f)) {
                                chooseDate(context, state.selection.endDate) { vm.dates(state.selection.startDate, it) }
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    sections.filter { it in HEALTH_SECTIONS }.forEach { name ->
                        val choices = state.options.filter { option ->
                            option.array("supportedSections").any { it.jsonPrimitive.content == name } &&
                                (name != "BODY_METRICS" || option.text("sourceType") == "USER_INPUT")
                        }
                        val chosen = state.selection.sources[name]
                        val singleLineRow = choices.size <= 1 && !stackDates
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (singleLineRow) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = SECTION_LABELS[name].orEmpty(),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                    )
                                    IconButton(
                                        onClick = { sourceInfoSection = name },
                                        modifier = Modifier.size(48.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Info,
                                            contentDescription = "Thông tin nguồn dữ liệu",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                    Spacer(Modifier.weight(1f))
                                    choices.firstOrNull()?.let { source ->
                                        FilterChip(
                                            selected = sameSource(chosen, source),
                                            onClick = { vm.select(name, source) },
                                            label = { Text(source.sourceLabel(), maxLines = 1) },
                                            modifier = Modifier.heightIn(min = 44.dp),
                                        )
                                    } ?: Text(
                                        "Chưa có nguồn",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = SECTION_LABELS[name].orEmpty(),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    IconButton(
                                        onClick = { sourceInfoSection = name },
                                        modifier = Modifier.size(48.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Info,
                                            contentDescription = "Thông tin nguồn dữ liệu",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    choices.forEach { source ->
                                        FilterChip(
                                            selected = sameSource(chosen, source),
                                            onClick = { vm.select(name, source) },
                                            label = { Text(source.sourceLabel()) },
                                            modifier = Modifier.heightIn(min = 44.dp),
                                        )
                                    }
                                }
                            }
                            if (chosen == null && choices.isNotEmpty()) {
                                Text("Chưa chọn nguồn mặc định.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else if (chosen != null && !state.loading && choices.none { sameSource(it, chosen) }) {
                                Text("Nguồn đã chọn không còn khả dụng.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                    state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    Spacer(Modifier.height(4.dp))
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Box(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                ) {
                    Button(
                        onClick = { showSettings = false },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) { Text("Xong") }
                }
            }
        }
    }
    sourceInfoSection?.let { sec ->
        val note = when (sec) {
            "BODY_METRICS" -> "Chiều cao, cân nặng và BMI dùng nguồn bạn tự nhập. Dữ liệu đồng bộ cũ vẫn xem được trong lịch sử."
            else -> "Nguồn đã chọn được áp dụng thống nhất giữa các màn hình. Dữ liệu nhập tay luôn tách biệt với Health Connect."
        }
        AlertDialog(
            onDismissRequest = { sourceInfoSection = null },
            title = { Text(SECTION_LABELS[sec] ?: "Nguồn dữ liệu") },
            text = { Text(note, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = { TextButton(onClick = { sourceInfoSection = null }) { Text("Đã hiểu") } },
        )
    }
    state.selected?.let { row ->
        AlertDialog(
            onDismissRequest = vm::closeDetail,
            title = { Text(observationTitle(row)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("Bản ghi nguồn chỉ đọc · phiên bản ${row.version}")
                    observationLines(row).forEach { Text(it) }
                    Text("Ứng dụng nguồn: ${row.source.sourceApp.orEmpty()}")
                    Text("Thời điểm: ${row.observedAt.orEmpty()}")
                    val payload = state.detail?.get("payload") as? JsonObject
                    if (payload != null) Text(
                        "${(payload["samples"] as? JsonArray)?.size?.let {"$it mẫu nhịp tim"} ?: (payload["stages"] as? JsonArray)?.size?.let {"$it giai đoạn giấc ngủ"} ?: "Đã đối chiếu bản ghi nguồn."}"
                    )
                }
            },
            confirmButton = { TextButton(onClick = vm::closeDetail) { Text("Đóng") } }
        )
    }
}
@Composable
private fun DateRangeOutlinedField(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.CalendarMonth,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    value,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
    }
}

private fun chooseDate(context: android.content.Context, current: String, selected: (String) -> Unit) {
    val date = runCatching { LocalDate.parse(current) }.getOrDefault(LocalDate.now())
    DatePickerDialog(context, { _, y, m, d -> selected(LocalDate.of(y, m+1, d).toString()) }, date.year, date.monthValue-1, date.dayOfMonth).show()
}
@Composable
fun HealthSectionChoices(
    selected: Set<String>,
    toggle: (String) -> Unit,
    goals: List<JsonObject>,
    goalIds: Set<String>,
    toggleGoal: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Nhóm dữ liệu được sử dụng", fontWeight = FontWeight.Bold)
        ALL_HEALTH_SECTIONS.forEach {section ->
            FilterChip(selected = section in selected, onClick = { toggle(section) }, label = { Text(SECTION_LABELS[section].orEmpty()) })
        }
        if ("GOALS" in selected) {
            goals.filter { it.text("status") == "ACTIVE" }.forEach {goal ->
                goal.text("id")?.let {id ->
                    FilterChip(
                        selected = id in goalIds,
                        onClick = { toggleGoal(id) },
                        label = { Text("${goal.text("type")} · ${goal.text("targetValue")}") }
                    )
                }
            }
            if (goals.isEmpty())Text("Chưa có mục tiêu để chọn.")
        }
    }
}
@Composable
fun HealthFactsView(facts: JsonObject, showLastKnown: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("${facts.text("startDate")} – ${facts.text("endDate")} · ${facts.text("timezone")}")
        facts.array("sections").mapNotNull { it as? JsonObject }.forEach {section ->
            Text(
                "${SECTION_LABELS[section.text("section")] ?: section.text("section")} · ${section.text("state")}",
                fontWeight = FontWeight.Bold
            )
            section.array("series").mapNotNull { it as? JsonObject }.forEach {series ->
                val snapshot = if (showLastKnown)healthMetricSnapshot(facts, section.text("section").orEmpty(), series.text("metric").orEmpty())else null
                val summary = snapshot?.summary ?: series["summary"] as? JsonObject
                val value = summary?.text("value") ?: "Chưa có dữ liệu"
                Text("${series.text("metric")}: $value ${series.text("unit").orEmpty()} · ${series.text("state")}")
                snapshot?.updatedAt?.let {
                    Text("Lần cập nhật gần nhất: ${observationTime(it).substringBeforeLast(':')}", style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    "Nguồn: ${series.text("sourceType").orEmpty()} · ${summary?.text("observationCount") ?: "—"} quan sát",
                    style = MaterialTheme.typography.bodySmall
                )
                var expanded by remember(series) { mutableStateOf(false) }
                TextButton(onClick = { expanded = !expanded }) { Text(if (expanded)"Ẩn từng ngày" else "Xem từng ngày") }
                if (expanded)(series["days"] as? JsonArray ?: series["buckets"] as? JsonArray)?.forEach {element ->
                    val day = element as? JsonObject
                    if (day != null)Text("${day.text("date")}: ${day.text("value")?:"—"} · ${day.text("state")}", style = MaterialTheme.typography.bodySmall)
                }
            }
            section.array("goals").mapNotNull { it as? JsonObject }.forEach {goal ->
                Text(
                    "Mục tiêu ${goal.text("date")}: ${goal.text("actualValue")?:"—"}/${goal.text("targetValue")} ${goal.text("unit")} · ${goal.text("state")}"
                )
            }
        }
    }
}
data class HealthOverviewState(
    val result: JsonObject? = null,
    val latest: List<HealthObservation> = emptyList(),
    val error: String? = null,
    val loading: Boolean = true
)
class HealthOverviewViewModel(private val repository: HealthDataRepository, private val api: com.healthtrackai.app.core.network.contract.PhaseApi): ViewModel() {
    private val mutable = MutableStateFlow(HealthOverviewState())
    val state = mutable.asStateFlow()
    private var previousSelection: HealthQuerySelection? = null
    init {
        viewModelScope.launch {
            repository.context.restoreOrNull()
            repository.context.state.collectLatest {selection ->
                val previous = if (sameHealthOverviewQuery(previousSelection, selection))mutable.value else HealthOverviewState()
                previousSelection = selection
                mutable.value = previous.copy(loading = true, error = null)
                if (selection.accountId == null) {
                    mutable.value = HealthOverviewState(loading = false)
                    return@collectLatest
                }
                val selected = HEALTH_SECTIONS.filter { it in selection.sources }.toSet()
                try {
                    if (selected.isEmpty()) {
                        mutable.value = HealthOverviewState(loading = false)
                        return@collectLatest
                    }
                    repository.validate(selection, selected)
                    val result = repository.request { api.analyticsQuery(selection.analyticsBody(selected)) }.data
                    val latest = mutableListOf<HealthObservation>()
                    for ((section, category) in listOf("VITAL_SIGNS" to "vital-signs"))if (section in selected) {
                        // Fetch each scalar independently; a height record must not hide newer weight.
                        for (metric in if (section == "BODY_METRICS")listOf("HEIGHT", "WEIGHT") else listOf("HEART_RATE"))repository.history(category, section, selection, false, metric = metric).data.firstOrNull()?.let { latest+=it }
                    }
                    mutable.value = HealthOverviewState(result, latest.distinctBy { it.kind to it.id }, loading = false)
                }catch(e: CancellationException) { throw e }catch(e: Exception) {
                    val temporary = e is java.io.IOException || (e is com.healthtrackai.app.core.network.contract.ApiFailure && e.code in setOf("NETWORK_UNAVAILABLE", "SERVER_UNAVAILABLE", "DATABASE_UNAVAILABLE"))
                    mutable.value = if (temporary)previous.copy(error = e.message, loading = false)else HealthOverviewState(error = e.message, loading = false)
                }
            }
        }
    }
}
@Composable
fun HealthOverviewPanel(latestOnly: Boolean = false) {
    val state = healthOverviewState("health-overview-$latestOnly")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            if (latestOnly)"Số đo gần nhất" else "Sức khỏe theo nguồn đã chọn",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        if (!latestOnly) HealthSelectionPanel(HEALTH_SECTIONS)
        if (state.loading)LinearProgressIndicator(Modifier.fillMaxWidth())
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (latestOnly)LatestMeasurements(state.latest)
        else state.result?.let { HealthFactsView(it, showLastKnown = true) }
        if (!state.loading && state.result == null && state.error == null)Text("Chọn nguồn bên trên để xem số đo và hoạt động.")
    }
}
@Composable
private fun LatestMeasurements(rows: List<HealthObservation>) {
    val metrics = listOf(
        Triple("Cân nặng", "weightKg", "kg"),
        Triple("Chiều cao", "heightCm", "cm"),
        Triple("Nhịp tim", "heartRateBpm", "bpm"),
    )
    metrics.forEach { (label, key, unit) ->
        val row = rows.firstOrNull { it.summary.text(key) != null || key == "heartRateBpm" && it.summary.text("lastBpm") != null }
        val value = row?.summary?.text(key) ?: if (key == "heartRateBpm")row?.summary?.text("lastBpm")else null
        if (row != null && value != null)Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                    Icon(
                        when (key) {
                            "weightKg" -> Icons.Rounded.MonitorWeight
                            "heightCm" -> Icons.Rounded.Straighten
                            else -> Icons.Rounded.FavoriteBorder
                        },
                        contentDescription = null,
                        modifier = Modifier.padding(12.dp).size(24.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(value.replace('.', ','), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            unit,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 3.dp)
                        )
                    }
                    val origin = when (row.source.sourceType) {
                        "HEALTH_CONNECT" -> "Health Connect"
                        "USER_INPUT" -> "Tự nhập"
                        else -> "Nguồn khác"
                    }
                    Text(
                        "${observationTime(row.observedAt).substringBeforeLast(':')} · $origin",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
@Composable
fun healthOverviewState(key: String): HealthOverviewState {
    val context = LocalContext.current
    val entry = remember(context) { healthTrackEntryPoint(context.applicationContext) }
    val factory = remember(entry) {
        object: ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")override fun<T: ViewModel>create(modelClass: Class<T>): T = HealthOverviewViewModel(entry.healthDataRepository(), entry.phaseApi()) as T
        }
    }
    val vm: HealthOverviewViewModel = viewModel(key = key, factory = factory)
    val state by vm.state.collectAsStateWithLifecycle()
    return state
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepHistoryRoute(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Giấc ngủ") }, navigationIcon = { TextButton(onClick = onBack) { Text("Quay lại") } })
        }
    ) {padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp)) { HealthSelectionPanel(listOf("SLEEP"), "sleep", "SLEEP") }
    }
}
fun observationTime(value: String?): String = runCatching {
    Instant.parse(value).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss"))
}.getOrDefault("Chưa xác định")
fun observationTitle(row: HealthObservation) = when (row.kind) {
    "HC_WEIGHT", "BODY_METRIC" -> "Số đo cơ thể"
    "HC_HEIGHT" -> "Chiều cao"
    "HC_HEART_RATE", "VITAL_SIGN" -> "Dấu hiệu sinh tồn"
    "HC_STEPS" -> "Số bước"
    "HC_SLEEP" -> "Giấc ngủ"
    "HC_EXERCISE", "WORKOUT" -> "Buổi vận động"
    else -> "Bản ghi sức khỏe"
}
fun observationLines(row: HealthObservation): List<String> {
    val activityNames = mapOf(
        "WALKING" to "Đi bộ",
        "RUNNING" to "Chạy bộ",
        "CYCLING" to "Đạp xe",
        "SWIMMING" to "Bơi lội",
        "STRENGTH" to "Tập sức mạnh",
        "YOGA" to "Yoga",
        "HIKING" to "Leo núi",
        "OTHER" to "Khác",
    )
    val labels = mapOf(
        "weightKg" to "Cân nặng",
        "heightCm" to "Chiều cao",
        "bmi" to "BMI",
        "heartRateBpm" to "Nhịp tim",
        "lastBpm" to "Nhịp tim mới nhất",
        "count" to "Số bước",
        "selectedSampleCount" to "Số mẫu trong khoảng",
        "sampleCount" to "Tổng mẫu",
        "stageCount" to "Giai đoạn giấc ngủ",
        "systolicMmHg" to "Huyết áp tâm thu",
        "diastolicMmHg" to "Huyết áp tâm trương",
        "bodyTemperatureCelsius" to "Nhiệt độ",
        "oxygenSaturationPercent" to "SpO₂",
        "respiratoryRatePerMin" to "Nhịp thở",
        "exerciseTypeCode" to "Loại bài tập",
        "durationSeconds" to "Thời lượng",
        "steps" to "Số bước",
        "distanceMeters" to "Quãng đường",
        "caloriesBurnedKcal" to "Năng lượng tiêu hao",
        "activityType" to "Hoạt động"
    )
    val units = mapOf(
        "weightKg" to "kg",
        "heightCm" to "cm",
        "heartRateBpm" to "bpm",
        "lastBpm" to "bpm",
        "systolicMmHg" to "mmHg",
        "diastolicMmHg" to "mmHg",
        "bodyTemperatureCelsius" to "°C",
        "oxygenSaturationPercent" to "%",
        "respiratoryRatePerMin" to "lần/phút",
        "distanceMeters" to "m",
        "caloriesBurnedKcal" to "kcal",
    )
    return row.summary.mapNotNull { (key, value) ->
        if (key == "lastSampleTime" || value == JsonNull) return@mapNotNull null
        val raw = (value as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
        val formatted = when (key) {
            "activityType" -> activityNames[raw] ?: raw
            "durationSeconds" -> {
                val secs = raw.toLongOrNull()
                if (secs != null) {
                    val mins = (secs + 30) / 60
                    if (mins >= 1) "$mins phút" else "$secs giây"
                } else raw
            }
            else -> {
                val num = raw.toBigDecimalOrNull()?.let {
                    com.healthtrackai.app.core.presentation.formatHealthNumber(it)
                } ?: raw
                val unit = units[key]
                if (unit != null) "$num $unit" else num
            }
        }
        "${labels[key] ?: key}: $formatted"
    }
}
