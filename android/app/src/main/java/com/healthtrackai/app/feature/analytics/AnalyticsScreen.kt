package com.healthtrackai.app.feature.analytics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.MonitorWeight
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.healthtrackai.app.feature.healthdata.*
import com.healthtrackai.app.feature.bodymetrics.*
import kotlinx.serialization.json.*

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AnalyticsScreen(
    state: AnalyticsUiState,
    toggle: (String) -> Unit,
    toggleGoal: (String) -> Unit,
    query: () -> Unit,
    reload: () -> Unit,
    onBack: (() -> Unit)?,
    currentBody: BodyMetricDto?,
    bodyLoading: Boolean,
    bodyError: String?,
    onOpenBody: () -> Unit,
    onExplain: (String, String?) -> Unit
) {
    var editGroups by rememberSaveable { mutableStateOf(false) }
    var showBodyHistory by rememberSaveable { mutableStateOf(false) }
    val refresh = if (state.options == null) reload else query
    val order = listOf("ACTIVITY", "SLEEP", "BODY_METRICS", "VITAL_SIGNS", "NUTRITION", "MOOD", "GOALS")
    val sections = state.result?.array("sections")?.mapNotNull { it as? JsonObject }.orEmpty().sortedBy { order.indexOf(it.text("section")).takeIf { index -> index >= 0 } ?: Int.MAX_VALUE }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Phân tích sức khỏe") },
                windowInsets = WindowInsets(0, 0, 0, 0),
                navigationIcon = {
                    onBack?.let { IconButton(onClick = it) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Quay lại") } }
                },
                actions = {
                    IconButton(onClick = refresh, enabled = !state.loading) { Icon(Icons.Rounded.Refresh, "Làm mới phân tích") }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(18.dp, 8.dp, 18.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text(
                    "Xem tổng hợp và so sánh từng ngày trong khoảng bạn chọn.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            item { HealthSelectionPanel(HEALTH_SECTIONS) }
            if ("BODY_METRICS" in state.sections) item { ManualBodyMeasurementsCard(currentBody, bodyLoading, bodyError, onOpenBody) }
            item {
                OutlinedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Nội dung phân tích", fontWeight = FontWeight.SemiBold)
                                Text(
                                    if (state.sections.isEmpty()) "Chưa chọn nhóm dữ liệu" else "${state.sections.size} nhóm dữ liệu đã chọn",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(onClick = { editGroups = !editGroups }) {
                                Icon(Icons.Rounded.Tune, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (editGroups) "Thu gọn" else "Thay đổi")
                            }
                        }
                        if (editGroups) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                ALL_HEALTH_SECTIONS.forEach { section ->
                                    FilterChip(
                                        selected = section in state.sections,
                                        enabled = !state.loading,
                                        onClick = { toggle(section) },
                                        label = { Text(SECTION_LABELS[section] ?: "Nhóm khác") }
                                    )
                                }
                            }
                            if ("GOALS" in state.sections) {
                                Text("Chọn mục tiêu muốn xem", style = MaterialTheme.typography.labelLarge)
                                val goals = state.availableGoals.filter { it.text("status") == "ACTIVE" }
                                if (goals.isEmpty()) Text("Bạn chưa có mục tiêu đang theo dõi.", style = MaterialTheme.typography.bodySmall)
                                goals.forEach { goal ->
                                    goal.text("id")?.let { id ->
                                        val label = when (goal.text("type")) {
                                            "STEPS" -> "Số bước"
                                            "ACTIVE_MINUTES" -> "Thời gian vận động"
                                            "WORKOUT_SESSIONS" -> "Số buổi tập"
                                            else -> "Mục tiêu vận động"
                                        }
                                        FilterChip(
                                            selected = id in state.selectedGoalIds,
                                            enabled = !state.loading,
                                            onClick = { toggleGoal(id) },
                                            label = {
                                                Text("$label · ${analysisNumber(goal.text("targetValue").orEmpty())} ${analysisUnit(goal.text("unit"))}")
                                            }
                                        )
                                    }
                                }
                            }
                            Button(
                                onClick = {
                                    editGroups = false
                                    query()
                                },
                                enabled = !state.loading && state.sections.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Xem kết quả") }
                        }
                    }
                }
            }
            if (state.loading) item {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("Đang cập nhật phân tích…", style = MaterialTheme.typography.bodySmall)
            }
            state.error?.let { error ->
                item {
                    OutlinedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            Text("Chưa cập nhật được phân tích", fontWeight = FontWeight.SemiBold)
                            Text(error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                            TextButton(onClick = refresh, enabled = !state.loading) { Text("Thử lại") }
                        }
                    }
                }
            }
            if (state.result != null) item {
                Text(
                    "Tổng hợp ${analysisDate(state.result.text("startDate"), "dd/MM")} – ${analysisDate(state.result.text("endDate"))}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
            items(sections, key = { it.text("section").orEmpty() }) { section ->
                if (section.text("section") == "BODY_METRICS") Column {
                    TextButton(onClick = { showBodyHistory = !showBodyHistory }) {
                        Text(if (showBodyHistory) "Ẩn trung bình và lịch sử số đo" else "Xem trung bình và lịch sử số đo")
                    }
                    if (showBodyHistory) AnalysisSectionCard(state.result!!, section, onExplain)
                } else AnalysisSectionCard(state.result!!, section, onExplain)
            }
            if (!state.loading && state.error == null && sections.isEmpty()) item {
                Text("Chọn nội dung bên trên và nhấn ‘Xem kết quả’ để bắt đầu.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item {
                Text(
                    "Số liệu phản ánh các bản ghi từ nguồn đã chọn, không phải kết luận y tế. Chỉ số chưa có dữ liệu được để trống.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun AnalysisSectionCard(result: JsonObject, section: JsonObject, onExplain: (String, String?) -> Unit) {
    val key = section.text("section").orEmpty()
    val series = section.array("series").mapNotNull { it as? JsonObject }
    val available = series.filter { analysisMetric(result, key, it).value != null }
    val sharedUpdate = available.mapNotNull { analysisMetric(result, key, it).updatedAt }.distinct().singleOrNull()
    var showMissing by rememberSaveable(key) { mutableStateOf(false) }
    var showDays by rememberSaveable(key) { mutableStateOf(false) }
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(
                    when (key) {
                        "ACTIVITY" -> Icons.AutoMirrored.Rounded.DirectionsWalk
                        "SLEEP" -> Icons.Rounded.Bedtime
                        "BODY_METRICS" -> Icons.Rounded.MonitorWeight
                        "VITAL_SIGNS" -> Icons.Rounded.FavoriteBorder
                        "NUTRITION" -> Icons.Rounded.Restaurant
                        "MOOD" -> Icons.Rounded.Mood
                        else -> Icons.Rounded.Flag
                    },
                    null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    if (key == "BODY_METRICS") "Trung bình số đo trong kỳ" else SECTION_LABELS[key] ?: "Nhóm dữ liệu khác",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            TextButton(onClick = { onExplain(key, null) }) { Text("Giải thích nhóm này bằng AI") }
            val source = series.firstOrNull()?.get("source") as? JsonObject
            Text(
                listOfNotNull(
                    source?.let {
                        when (it.text("sourceType")) {
                            "HEALTH_CONNECT" -> "Health Connect"
                            "USER_INPUT" -> "Bạn tự ghi"
                            else -> "Nguồn đã chọn"
                        }
                    },
                    analysisStateLabel(section.text("state"))
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            sharedUpdate?.let {
                Text(
                    "Lần cập nhật gần nhất: ${analysisTime(it)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (available.isEmpty() && key != "GOALS") Text(
                analysisStateHelp(section.text("state")),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            (if (showMissing) series else available).forEach { row ->
                val metric = analysisMetric(result, key, row)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { onExplain(key, row.text("metric")) }, contentPadding = PaddingValues(0.dp)) { Text("Giải thích: ${metric.label}") }
                    Text(metric.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        metric.value ?: analysisStateLabel(metric.state),
                        style = if (metric.value != null) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        if (metric.value != null) metric.caption else analysisStateHelp(metric.state),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    metric.updatedAt?.takeUnless { it == sharedUpdate }?.let {
                        Text(
                            "Lần cập nhật gần nhất: ${analysisTime(it)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (row.text("metric") == "mood") {
                        val counts = healthMetricSnapshot(result, key, "mood")?.summary?.get("counts") as? JsonObject
                        counts?.entries?.filter { (it.value as? JsonPrimitive)?.intOrNull?.let { count -> count > 0 } == true }?.forEach { (mood, count) ->
                            Text("${analysisMood(mood)} · $count lần", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            if (series.size > available.size) TextButton(onClick = { showMissing = !showMissing }) {
                Text(if (showMissing) "Ẩn chỉ số chưa có dữ liệu" else "${series.size - available.size} chỉ số chưa có dữ liệu")
            }
            if (key == "GOALS") {
                val periods = section.array("goalPeriods").mapNotNull { it as? JsonObject }
                if (periods.isEmpty()) Text("Chưa có tiến độ cho mục tiêu đã chọn.")
                periods.forEach { period ->
                    Text(
                        "${analysisDate(period.text("date"))} · ${analysisStateLabel(period.text("state"))}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "${period.text("actualValue")?.let(::analysisNumber) ?: "—"} / ${analysisNumber(period.text("targetValue").orEmpty())} ${analysisUnit(period.text("unit"))}",
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            if (series.isNotEmpty()) {
                HorizontalDivider()
                TextButton(onClick = { showDays = !showDays }, contentPadding = PaddingValues(0.dp)) { Text(if (showDays) "Ẩn chi tiết từng ngày" else "Xem chi tiết từng ngày") }
                if (showDays) series.forEach { row -> AnalysisDailyRows(row) }
            }
        }
    }
}

@Composable
private fun AnalysisDailyRows(series: JsonObject) {
    val key = series.text("metric").orEmpty()
    val days = series.array("buckets").mapNotNull { it as? JsonObject }
    Text(analysisMetricLabels[key] ?: "Chỉ số khác", fontWeight = FontWeight.SemiBold)
    val max = days.filter { it.text("state") == "AVAILABLE" }.mapNotNull { it.text("value")?.toDoubleOrNull() }.maxOrNull() ?: 0.0
    days.forEach { day ->
        val raw = day.text("value")?.takeIf { day.text("state") == "AVAILABLE" }
        val value = if (key == "mood" && day.text("state") == "AVAILABLE") day.text("latestMood")?.let(::analysisMood)
        else raw?.let { "${analysisNumber(it)} ${analysisUnit(series.text("unit"))}".trim() }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(analysisDate(day.text("date"), "dd/MM"), style = MaterialTheme.typography.bodySmall)
                Text(
                    value ?: analysisStateLabel(day.text("state")),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            if (max > 0 && raw != null && key in setOf("steps", "elapsedMinutes", "caloriesKcal")) LinearProgressIndicator(
                progress = { ((raw.toDoubleOrNull() ?: 0.0) / max).toFloat().coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
            )
        }
    }
}
