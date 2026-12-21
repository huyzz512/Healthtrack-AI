package com.healthtrackai.app.feature.vitals

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VitalsScreen(
    state: VitalSignsUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onSelectMetric: (VitalMetricFilter) -> Unit,
    onSelectSource: (VitalSourceFilter) -> Unit,
    onSetFromDate: (LocalDate?) -> Unit,
    onSetToDate: (LocalDate?) -> Unit,
    onClearDateRange: () -> Unit,
    onOpenDetail: (VitalSignDto) -> Unit,
    onCloseDetail: () -> Unit,
    onStartCreate: () -> Unit,
    onStartEdit: () -> Unit,
    onUpdateDraft: (VitalSignsDraft) -> Unit,
    onCancelEditor: () -> Unit,
    onSave: () -> Unit,
    onRequestDelete: () -> Unit,
    onCancelDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    onOpenSmartAlerts: (() -> Unit)? = null,
    onDismissAlertBanner: () -> Unit = {},
    modifier: Modifier = Modifier,
    federatedHistory: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    val snackbarHost = remember { SnackbarHostState() }
    LaunchedEffect(state.statusMessage) { state.statusMessage?.let { snackbarHost.showSnackbar(it) } }
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHost) },
        topBar = {
            TopAppBar(
                title = { Text("Dấu hiệu sinh tồn") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
                    }
                },
                actions = {
                    IconButton(onClick = onRefresh, enabled = !state.isLoading) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Tải lại dữ liệu")
                    }
                    IconButton(onClick = onStartCreate) {
                        Icon(Icons.Rounded.Add, contentDescription = "Thêm dấu hiệu sinh tồn")
                    }
                },
            )
        },
    ) { padding ->
        if (federatedHistory != null) {
            Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp)) { federatedHistory() }
        } else
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Theo dõi dấu hiệu sinh tồn", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "Số đo và đơn vị theo API. Đây không phải chẩn đoán hay đánh giá y tế.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item {
                VitalFilters(
                    state = state,
                    onSelectMetric = onSelectMetric,
                    onSelectSource = onSelectSource,
                    onPickFrom = {
                        showDatePicker(context, state.fromDate) { onSetFromDate(it) }
                    },
                    onPickTo = {
                        showDatePicker(context, state.toDate) { onSetToDate(it) }
                    },
                    onClearDates = onClearDateRange,
                )
            }
            if (state.errorMessage != null) {
                item { VitalMessageCard(state.errorMessage, isError = true) }
            }
            if (state.statusMessage != null) {
                item { VitalMessageCard(state.statusMessage, isError = false) }
            }
            state.triggeredAlert?.let { alert ->
                item(key = "vital-triggered-alert") {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Cảnh báo ngưỡng cá nhân: ${alert.title}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Text(
                                text = alert.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TextButton(onClick = onDismissAlertBanner) { Text("Để sau") }
                                if (onOpenSmartAlerts != null) {
                                    FilledTonalButton(onClick = {
                                        onDismissAlertBanner()
                                        onOpenSmartAlerts()
                                    }) {
                                        Text("Xem cảnh báo")
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item {
                VitalTrendCard(
                    records = state.records,
                    selectedMetric = state.selectedMetric,
                    fromDate = state.fromDate,
                    toDate = state.toDate,
                    hasMoreRecords = state.hasMore,
                )
            }
            item {
                Text(
                    "Lịch sử · ${state.total} bản ghi",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (state.isLoading && state.records.isEmpty()) {
                item {
                    Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            } else if (state.records.isEmpty()) {
                item {
                    Card(shape = RoundedCornerShape(20.dp)) {
                        Column(
                            Modifier.fillMaxWidth().padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text("Chưa có dấu hiệu sinh tồn trong khoảng lọc này.")
                            Button(onClick = onStartCreate) {
                                Icon(Icons.Rounded.Add, contentDescription = null)
                                Text("Thêm số đo")
                            }
                        }
                    }
                }
            } else {
                items(state.records, key = VitalSignDto::id) { record ->
                    VitalHistoryCard(record = record, onClick = { onOpenDetail(record) })
                }
                if (state.hasMore) {
                    item {
                        OutlinedButton(
                            onClick = onLoadMore,
                            enabled = !state.isLoadingMore,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (state.isLoadingMore) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Text("Tải thêm")
                            }
                        }
                    }
                }
            }
        }
    }

    state.selectedRecord?.let { record ->
        ModalBottomSheet(
            onDismissRequest = onCloseDetail,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            VitalDetailSheet(
                record = record,
                isLoading = state.isDetailLoading,
                isSaving = state.isSaving,
                errorMessage = state.errorMessage,
                onEdit = onStartEdit,
                onDelete = onRequestDelete,
                modifier = Modifier.padding(bottom = 24.dp),
            )
        }
    }

    state.draft?.let { draft ->
        VitalEditorDialog(
            draft = draft,
            isEditing = state.isEditing,
            isSaving = state.isSaving,
            pendingCreate = state.pendingCreate != null,
            errorMessage = state.errorMessage,
            fieldErrors = state.fieldErrors,
            onDraftChange = onUpdateDraft,
            onCancel = onCancelEditor,
            onSave = onSave,
            onChooseMeasuredAt = {
                showMeasuredAtPicker(context, draft.measuredAt) { selected ->
                    onUpdateDraft(draft.copy(measuredAt = selected))
                }
            },
        )
    }

    if (state.isDeleteConfirmationOpen) {
        AlertDialog(
            onDismissRequest = onCancelDelete,
            title = { Text("Xóa dấu hiệu sinh tồn?") },
            text = { Text("Bản ghi sẽ được xóa mềm khỏi lịch sử tài khoản.") },
            confirmButton = {
                TextButton(onClick = onConfirmDelete, enabled = !state.isSaving) { Text("Xóa") }
            },
            dismissButton = { TextButton(onClick = onCancelDelete) { Text("Hủy") } },
        )
    }
}

@Composable
private fun VitalFilters(
    state: VitalSignsUiState,
    onSelectMetric: (VitalMetricFilter) -> Unit,
    onSelectSource: (VitalSourceFilter) -> Unit,
    onPickFrom: () -> Unit,
    onPickTo: () -> Unit,
    onClearDates: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Chỉ số", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(VitalMetricFilter.entries, key = { it.name }) { filter ->
                FilterChip(
                    selected = state.selectedMetric == filter,
                    onClick = { onSelectMetric(filter) },
                    label = { Text(filter.label) },
                )
            }
        }
        Text("Nguồn dữ liệu", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(VitalSourceFilter.entries, key = { it.name }) { filter ->
                FilterChip(
                    selected = state.selectedSource == filter,
                    onClick = { onSelectSource(filter) },
                    label = { Text(filter.label) },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = onPickFrom, contentPadding = PaddingValues(horizontal = 10.dp)) {
                Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(state.fromDate?.format(DATE_FORMATTER) ?: "Từ ngày", maxLines = 1)
            }
            OutlinedButton(onClick = onPickTo, contentPadding = PaddingValues(horizontal = 10.dp)) {
                Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(state.toDate?.format(DATE_FORMATTER) ?: "Đến ngày", maxLines = 1)
            }
            if (state.fromDate != null || state.toDate != null) {
                TextButton(onClick = onClearDates) { Text("Xóa") }
            }
        }
        Text(
            "Ngày kết thúc được tính trọn ngày theo múi giờ thiết bị.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun VitalTrendCard(
    records: List<VitalSignDto>,
    selectedMetric: VitalMetricFilter,
    fromDate: LocalDate?,
    toDate: LocalDate?,
    hasMoreRecords: Boolean,
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Xu hướng · 7 ngày", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (selectedMetric == VitalMetricFilter.ALL) {
                Text(
                    "Chọn một chỉ số cụ thể để xem xu hướng theo đúng đơn vị.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                val zone = ZoneId.systemDefault()
                val endDay = toDate ?: LocalDate.now(zone)
                val effectiveEnd = if (endDay.isAfter(LocalDate.now(zone))) LocalDate.now(zone) else endDay
                val startDay = fromDate?.let { if (it.isAfter(effectiveEnd.minusDays(6))) it else effectiveEnd.minusDays(6) }
                    ?: effectiveEnd.minusDays(6)
                val days = (0..6).map { startDay.plusDays(it.toLong()) }.filterNot { it.isAfter(effectiveEnd) }
                val points = buildVitalTrendPoints(records, days, zone)
                val values = points.flatMap { (_, record) -> record?.valuesFor(selectedMetric).orEmpty() }
                val maxValue = values.maxOrNull() ?: 0.0
                val unit = selectedMetric.unit
                Row(
                    modifier = Modifier.fillMaxWidth().semantics {
                        contentDescription = chartDescription(points, selectedMetric, hasMoreRecords)
                    },
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    points.forEach { (day, record) ->
                        val measures = record?.valuesFor(selectedMetric).orEmpty()
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (measures.isEmpty()) {
                                Spacer(Modifier.height(128.dp))
                            } else {
                                Text(
                                    measures.joinToString(" / ") { formatVitalNumber(it) },
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(
                                    modifier = Modifier.height(104.dp),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    verticalAlignment = Alignment.Bottom,
                                ) {
                                    measures.forEachIndexed { index, value ->
                                        val ratio = if (maxValue <= 0.0) 0.0 else (value / maxValue).coerceIn(0.08, 1.0)
                                        Box(
                                            Modifier
                                                .width(if (selectedMetric == VitalMetricFilter.BLOOD_PRESSURE) 8.dp else 16.dp)
                                                .height((ratio * 96).dp)
                                                .clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp))
                                                .background(
                                                    when (index) {
                                                        0 -> MaterialTheme.colorScheme.primary
                                                        else -> MaterialTheme.colorScheme.tertiary
                                                    },
                                                ),
                                        )
                                    }
                                }
                            }
                            Text(day.dayOfMonth.toString(), style = MaterialTheme.typography.labelSmall)
                            Text(day.format(WEEKDAY_FORMATTER), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                if (selectedMetric == VitalMetricFilter.BLOOD_PRESSURE) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ChartLegend(MaterialTheme.colorScheme.primary, "Tâm thu · mmHg")
                        ChartLegend(MaterialTheme.colorScheme.tertiary, "Tâm trương · mmHg")
                    }
                } else {
                    Text(
                        if (hasMoreRecords) {
                            "Đơn vị: $unit · Ngày không có dữ liệu được để trống; còn bản ghi chưa tải."
                        } else {
                            "Đơn vị: $unit · Ngày không có dữ liệu được để trống."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ChartLegend(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun VitalHistoryCard(record: VitalSignDto, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(formatMeasuredAt(record.measuredAt), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                SourcePill(record.sourceType)
            }
            VitalSummaryValues(record)
        }
    }
}

@Composable
private fun VitalSummaryValues(record: VitalSignDto) {
    val values = record.displayValues()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        values.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { (label, value) ->
                    Column(Modifier.weight(1f)) {
                        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun VitalDetailSheet(
    record: VitalSignDto,
    isLoading: Boolean,
    isSaving: Boolean,
    errorMessage: String?,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isUserInput = record.sourceType == "USER_INPUT"
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Chi tiết dấu hiệu sinh tồn", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        if (isLoading) CircularProgressIndicator()
        Text("Thời điểm đo: ${formatMeasuredAt(record.measuredAt)}", style = MaterialTheme.typography.bodyMedium)
        SourcePill(record.sourceType)
        VitalSummaryValues(record)
        Text("Phiên bản: ${record.version}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        record.sourceApp?.let { Text("Ứng dụng nguồn: $it", style = MaterialTheme.typography.bodySmall) }
        record.sourceDevice?.let { Text("Thiết bị nguồn: $it", style = MaterialTheme.typography.bodySmall) }
        if (errorMessage != null) Text(errorMessage, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        if (isUserInput) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalButton(onClick = onEdit, enabled = !isSaving) {
                    Icon(Icons.Rounded.Edit, contentDescription = null)
                    Text("Sửa")
                }
                OutlinedButton(onClick = onDelete, enabled = !isSaving) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null)
                    Text("Xóa")
                }
            }
        } else {
            Text(
                "Bản ghi này chỉ đọc vì được đồng bộ hoặc nhập từ nguồn khác.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VitalEditorDialog(
    draft: VitalSignsDraft,
    isEditing: Boolean,
    isSaving: Boolean,
    pendingCreate: Boolean,
    errorMessage: String?,
    fieldErrors: Map<String, String>,
    onDraftChange: (VitalSignsDraft) -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    onChooseMeasuredAt: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onCancel,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    if (isEditing) "Sửa dấu hiệu sinh tồn" else "Thêm dấu hiệu sinh tồn",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "Chỉ cần nhập những chỉ số bạn vừa đo. Ứng dụng hỗ trợ theo dõi, không thay thế chẩn đoán bác sĩ.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val voiceVitalsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                    if (result.resultCode == Activity.RESULT_OK) {
                        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
                        if (!spoken.isNullOrBlank()) {
                            val parsed = parseVoiceVitalsInput(spoken)
                            if (parsed.hasAnyValue) {
                                onDraftChange(
                                    draft.copy(
                                        systolicMmHg = parsed.systolic ?: draft.systolicMmHg,
                                        diastolicMmHg = parsed.diastolic ?: draft.diastolicMmHg,
                                        heartRateBpm = parsed.heartRate ?: draft.heartRateBpm,
                                        oxygenSaturationPercent = parsed.spo2 ?: draft.oxygenSaturationPercent,
                                    ),
                                )
                            }
                        }
                    }
                }
                OutlinedButton(
                    onClick = {
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "vi-VN")
                            putExtra(RecognizerIntent.EXTRA_PROMPT, "Đọc chỉ số (vd: Huyết áp 125 trên 80 nhịp tim 74)")
                        }
                        runCatching { voiceVitalsLauncher.launch(intent) }
                    },
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.Mic, contentDescription = null)
                    Text("Đọc chỉ số bằng giọng nói", modifier = Modifier.padding(start = 6.dp))
                }
                OutlinedButton(
                    onClick = onChooseMeasuredAt,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.CalendarMonth, contentDescription = null)
                    Text(formatMeasuredAt(draft.measuredAt), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp))
                }
                FieldError(fieldErrors["measuredAt"])
                VitalInput(
                    label = "Nhịp tim",
                    unit = "bpm",
                    value = draft.heartRateBpm,
                    error = fieldErrors["heartRateBpm"],
                    keyboardType = KeyboardType.Number,
                    onValueChange = { onDraftChange(draft.copy(heartRateBpm = it)) },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VitalInput(
                        label = "Tâm thu",
                        unit = "mmHg",
                        value = draft.systolicMmHg,
                        error = fieldErrors["systolicMmHg"],
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f),
                        onValueChange = { onDraftChange(draft.copy(systolicMmHg = it)) },
                    )
                    VitalInput(
                        label = "Tâm trương",
                        unit = "mmHg",
                        value = draft.diastolicMmHg,
                        error = fieldErrors["diastolicMmHg"],
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f),
                        onValueChange = { onDraftChange(draft.copy(diastolicMmHg = it)) },
                    )
                }
                VitalInput(
                    label = "Nhiệt độ cơ thể",
                    unit = "°C",
                    value = draft.bodyTemperatureCelsius,
                    error = fieldErrors["bodyTemperatureCelsius"],
                    keyboardType = KeyboardType.Decimal,
                    onValueChange = { onDraftChange(draft.copy(bodyTemperatureCelsius = it)) },
                )
                VitalInput(
                    label = "Nhịp thở",
                    unit = "lần/phút",
                    value = draft.respiratoryRatePerMin,
                    error = fieldErrors["respiratoryRatePerMin"],
                    keyboardType = KeyboardType.Decimal,
                    onValueChange = { onDraftChange(draft.copy(respiratoryRatePerMin = it)) },
                )
                VitalInput(
                    label = "SpO₂",
                    unit = "%",
                    value = draft.oxygenSaturationPercent,
                    error = fieldErrors["oxygenSaturationPercent"],
                    keyboardType = KeyboardType.Decimal,
                    onValueChange = { onDraftChange(draft.copy(oxygenSaturationPercent = it)) },
                )
                if (pendingCreate) {
                    Text(
                        "Lần thử tiếp theo sẽ gửi lại đúng thao tác đã tạo.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(4.dp))
            }
            androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (errorMessage != null) {
                    Text(errorMessage, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = onCancel,
                        enabled = !isSaving,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) { Text("Hủy") }
                    Button(
                        onClick = onSave,
                        enabled = !isSaving,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        if (isSaving) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Text(if (isEditing) "Lưu thay đổi" else "Lưu số đo")
                    }
                }
            }
        }
    }
}

@Composable
private fun VitalInput(
    label: String,
    unit: String,
    value: String,
    error: String?,
    keyboardType: KeyboardType,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            suffix = { Text(unit) },
            isError = error != null,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        FieldError(error)
    }
}

@Composable
private fun FieldError(message: String?) {
    if (message != null) {
        Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun SourcePill(sourceType: String) {
    val label = when (sourceType) {
        "USER_INPUT" -> "Tự nhập"
        "HEALTH_CONNECT" -> "Health Connect"
        "IMPORTED" -> "Đã nhập"
        "SYSTEM_GENERATED" -> "Hệ thống"
        else -> "Nguồn khác"
    }
    Text(
        label,
        modifier = Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 10.dp, vertical = 5.dp),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
    )
}

@Composable
private fun VitalMessageCard(message: String, isError: Boolean) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        ),
        shape = RoundedCornerShape(16.dp),
    ) {
        Text(
            message,
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            color = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

private fun VitalSignDto.displayValues(): List<Pair<String, String>> = buildList {
    heartRateBpm?.let { add("Nhịp tim" to "${formatVitalNumber(it)} bpm") }
    if (systolicMmHg != null || diastolicMmHg != null) {
        val pressure = if (systolicMmHg != null && diastolicMmHg != null) {
            "${formatVitalNumber(systolicMmHg)}/${formatVitalNumber(diastolicMmHg)} mmHg"
        } else {
            "Chưa ghi nhận đủ cặp"
        }
        add("Huyết áp" to pressure)
    }
    bodyTemperatureCelsius?.let { add("Nhiệt độ" to "${formatVitalNumber(it)} °C") }
    respiratoryRatePerMin?.let { add("Nhịp thở" to "${formatVitalNumber(it)} lần/phút") }
    oxygenSaturationPercent?.let { add("SpO₂" to "${formatVitalNumber(it)} %") }
}.ifEmpty { listOf("Số đo" to "Chưa ghi nhận") }

private fun VitalSignDto.valuesFor(metric: VitalMetricFilter): List<Double> = when (metric) {
    VitalMetricFilter.ALL -> emptyList()
    VitalMetricFilter.HEART_RATE -> listOfNotNull(heartRateBpm)
    VitalMetricFilter.BLOOD_PRESSURE -> listOfNotNull(systolicMmHg, diastolicMmHg)
    VitalMetricFilter.BODY_TEMPERATURE -> listOfNotNull(bodyTemperatureCelsius)
    VitalMetricFilter.RESPIRATORY_RATE -> listOfNotNull(respiratoryRatePerMin)
    VitalMetricFilter.OXYGEN_SATURATION -> listOfNotNull(oxygenSaturationPercent)
}

private val VitalMetricFilter.unit: String
    get() = when (this) {
        VitalMetricFilter.HEART_RATE -> "bpm"
        VitalMetricFilter.BLOOD_PRESSURE -> "mmHg"
        VitalMetricFilter.BODY_TEMPERATURE -> "°C"
        VitalMetricFilter.RESPIRATORY_RATE -> "lần/phút"
        VitalMetricFilter.OXYGEN_SATURATION -> "%"
        VitalMetricFilter.ALL -> ""
    }

private fun chartDescription(
    points: List<Pair<LocalDate, VitalSignDto?>>,
    metric: VitalMetricFilter,
    hasMoreRecords: Boolean,
): String = buildString {
    append("Biểu đồ 7 ngày của ${metric.label}. ")
    points.forEach { (day, record) ->
        val values = record?.valuesFor(metric).orEmpty()
        append(day.format(DATE_FORMATTER))
        append(": ")
        append(if (values.isEmpty()) "không có dữ liệu" else values.joinToString(" và ") { formatVitalNumber(it) })
        append(". ")
    }
    if (hasMoreRecords) append("Còn bản ghi chưa tải; biểu đồ chỉ tóm tắt dữ liệu hiện có.")
}

internal fun buildVitalTrendPoints(
    records: List<VitalSignDto>,
    days: List<LocalDate>,
    zone: ZoneId,
): List<Pair<LocalDate, VitalSignDto?>> {
    val recordsByDay = records
        .mapNotNull { record ->
            val date = runCatching { Instant.parse(record.measuredAt).atZone(zone).toLocalDate() }.getOrNull()
            date?.let { it to record }
        }
        .groupBy({ it.first }, { it.second })
    return days.map { day ->
        day to recordsByDay[day]
            ?.maxWithOrNull(compareBy<VitalSignDto> { Instant.parse(it.measuredAt) }.thenBy { it.id })
    }
}

private fun formatVitalNumber(value: Double): String =
    java.text.NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN")).apply {
        minimumFractionDigits = 0
        maximumFractionDigits = 1
        isGroupingUsed = false
    }.format(value)

private fun formatMeasuredAt(value: String): String =
    runCatching {
        Instant.parse(value)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("HH:mm · dd/MM/yyyy", Locale.forLanguageTag("vi-VN")))
    }.getOrDefault(value)

private fun showDatePicker(
    context: android.content.Context,
    initialDate: LocalDate?,
    onSelected: (LocalDate) -> Unit,
) {
    val date = initialDate ?: LocalDate.now()
    DatePickerDialog(
        context,
        { _, year, month, day -> onSelected(LocalDate.of(year, month + 1, day)) },
        date.year,
        date.monthValue - 1,
        date.dayOfMonth,
    ).show()
}

private fun showMeasuredAtPicker(
    context: android.content.Context,
    value: String,
    onSelected: (String) -> Unit,
) {
    val zone = ZoneId.systemDefault()
    val initial = runCatching { Instant.parse(value).atZone(zone).toLocalDateTime() }
        .getOrElse { LocalDateTime.now(zone) }
    DatePickerDialog(
        context,
        { _, year, month, day ->
            TimePickerDialog(
                context,
                { _, hour, minute ->
                    val localDateTime = LocalDateTime.of(year, month + 1, day, hour, minute)
                    onSelected(localDateTime.atZone(zone).toInstant().truncatedTo(java.time.temporal.ChronoUnit.MILLIS).toString())
                },
                initial.hour,
                initial.minute,
                DateFormat.is24HourFormat(context),
            ).show()
        },
        initial.year,
        initial.monthValue - 1,
        initial.dayOfMonth,
    ).show()
}

private val DATE_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.forLanguageTag("vi-VN"))
private val WEEKDAY_FORMATTER = DateTimeFormatter.ofPattern("EE", Locale.forLanguageTag("vi-VN"))
