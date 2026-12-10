package com.healthtrackai.app.feature.bodymetrics

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Height
import androidx.compose.material.icons.rounded.MonitorWeight
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BodyMetricsScreen(
    state: BodyMetricsUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenDetail: (BodyMetricDto) -> Unit,
    onCloseDetail: () -> Unit,
    onStartCreate: () -> Unit,
    onStartEdit: () -> Unit,
    onUpdateDraft: (BodyMetricDraft) -> Unit,
    onCancelEditor: () -> Unit,
    onSave: () -> Unit,
    onRequestDelete: () -> Unit,
    onCancelDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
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
                title = { Text("Chỉ số cơ thể") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
                    }
                },
                actions = {
                    IconButton(onClick = onRefresh, enabled = !state.isLoading) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Tải lại lịch sử")
                    }
                    IconButton(onClick = onStartCreate) {
                        Icon(Icons.Rounded.Add, contentDescription = "Thêm số đo")
                    }
                },
            )
        },
    ) { padding ->
        if (federatedHistory != null) {
            Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp)) { federatedHistory() }
        } else
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Lịch sử chỉ số cơ thể",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "Dữ liệu được lưu trên tài khoản của bạn. BMI do máy chủ cung cấp.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (state.errorMessage != null) {
                item { BodyMetricMessageCard(state.errorMessage, isError = true) }
            }
            if (state.statusMessage != null) {
                item { BodyMetricMessageCard(state.statusMessage, isError = false) }
            }
            if (state.isLoading && state.metrics.isEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
            } else if (state.metrics.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(20.dp),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text("Chưa có số đo nào được ghi nhận.", style = MaterialTheme.typography.bodyLarge)
                            Button(onClick = onStartCreate) {
                                Icon(Icons.Rounded.Add, contentDescription = null)
                                Text("Thêm số đo")
                            }
                        }
                    }
                }
            } else {
                item {
                    Text(
                        "${state.total} bản ghi",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(state.metrics, key = BodyMetricDto::id) { metric ->
                    BodyMetricHistoryCard(metric = metric, onClick = { onOpenDetail(metric) })
                }
                if (state.hasMore) {
                    item {
                        OutlinedButton(
                            onClick = onLoadMore,
                            enabled = !state.isLoadingMore,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (state.isLoadingMore) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Text("Tải thêm")
                            }
                        }
                    }
                }
            }
        }
    }

    state.selectedMetric?.let { metric ->
        ModalBottomSheet(
            onDismissRequest = onCloseDetail,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            BodyMetricDetailSheet(
                metric = metric,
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
        BodyMetricEditorDialog(
            draft = draft,
            isEditing = state.isEditing,
            isSaving = state.isSaving,
            pendingCreate = state.pendingCreate != null,
            errorMessage = state.errorMessage,
            onDraftChange = onUpdateDraft,
            onCancel = onCancelEditor,
            onSave = onSave,
            onChooseMeasuredAt = {
                showMeasuredAtPicker(context, draft.measuredAt) { selected -> onUpdateDraft(draft.copy(measuredAt = selected)) }
            },
        )
    }

    if (state.isDeleteConfirmationOpen) {
        AlertDialog(
            onDismissRequest = onCancelDelete,
            title = { Text("Xóa số đo?") },
            text = { Text("Bản ghi sẽ bị xóa khỏi tài khoản của bạn.") },
            confirmButton = {
                TextButton(onClick = onConfirmDelete, enabled = !state.isSaving) { Text("Xóa") }
            },
            dismissButton = {
                TextButton(onClick = onCancelDelete) { Text("Hủy") }
            },
        )
    }
}

@Composable
private fun BodyMetricHistoryCard(metric: BodyMetricDto, onClick: () -> Unit) {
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
                Text(
                    formatMeasuredAt(metric.measuredAt),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                SourcePill(metric.sourceType)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetricValue("Chiều cao", metric.heightCm, "cm", Modifier.weight(1f))
                MetricValue("Cân nặng", metric.weightKg, "kg", Modifier.weight(1f))
                MetricValue("BMI", metric.bmi, "", Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MetricValue(label: String, value: Double?, unit: String, modifier: Modifier = Modifier) {
    val displayValue = value?.let { formatNumber(it) + if (unit.isEmpty()) "" else " $unit" } ?: "Chưa ghi nhận"
    Column(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            displayValue,
            style = if (value == null) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun BodyMetricDetailSheet(
    metric: BodyMetricDto,
    isLoading: Boolean,
    isSaving: Boolean,
    errorMessage: String?,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isUserInput = metric.sourceType == "USER_INPUT"
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Chi tiết số đo", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        if (isLoading) CircularProgressIndicator()
        Text("Thời điểm đo: ${formatMeasuredAt(metric.measuredAt)}", style = MaterialTheme.typography.bodyMedium)
        SourcePill(metric.sourceType)
        MetricDetailLine(Icons.Rounded.Height, "Chiều cao", metric.heightCm, "cm")
        MetricDetailLine(Icons.Rounded.MonitorWeight, "Cân nặng", metric.weightKg, "kg")
        MetricDetailLine(Icons.Rounded.FitnessCenter, "BMI do máy chủ tính", metric.bmi, "")
        Text("Phiên bản dữ liệu: ${metric.version}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (metric.sourceApp != null) Text("Ứng dụng nguồn: ${metric.sourceApp}", style = MaterialTheme.typography.bodySmall)
        if (metric.sourceDevice != null) Text("Thiết bị nguồn: ${metric.sourceDevice}", style = MaterialTheme.typography.bodySmall)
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
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun MetricDetailLine(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    value: Double?,
    unit: String,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(
            value?.let { formatNumber(it) + if (unit.isBlank()) "" else " $unit" } ?: "Chưa ghi nhận",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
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
        modifier = Modifier
            .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        maxLines = 1,
    )
}

@Composable
private fun BodyMetricMessageCard(message: String, isError: Boolean) {
    val containerColor = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer
    val textColor = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer
    Card(
        colors = CardDefaults.cardColors(containerColor = containerColor),
        shape = RoundedCornerShape(14.dp),
    ) {
        Text(message, modifier = Modifier.fillMaxWidth().padding(14.dp), color = textColor, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun BodyMetricEditorDialog(
    draft: BodyMetricDraft,
    isEditing: Boolean,
    isSaving: Boolean,
    pendingCreate: Boolean,
    errorMessage: String?,
    onDraftChange: (BodyMetricDraft) -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    onChooseMeasuredAt: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!isSaving) onCancel() },
        title = { Text(if (isEditing) "Sửa số đo" else "Thêm số đo") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("BMI sẽ được máy chủ tính sau khi lưu.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = draft.heightCm,
                    onValueChange = { onDraftChange(draft.copy(heightCm = it)) },
                    label = { Text("Chiều cao (cm)") },
                    singleLine = true,
                    enabled = !isSaving,
                    isError = errorMessage != null,
                    supportingText = errorMessage?.let { message -> { Text(message) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = draft.weightKg,
                    onValueChange = { onDraftChange(draft.copy(weightKg = it)) },
                    label = { Text("Cân nặng (kg)") },
                    singleLine = true,
                    enabled = !isSaving,
                    isError = errorMessage != null,
                    supportingText = errorMessage?.let { message -> { Text(message) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(
                    onClick = onChooseMeasuredAt,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.CalendarMonth, contentDescription = null)
                    Text(formatMeasuredAt(draft.measuredAt))
                }
                if (errorMessage != null) {
                    Text(errorMessage, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                if (pendingCreate) {
                    Text(
                        "Lần thử tiếp theo sẽ dùng lại cùng mã yêu cầu để tránh tạo trùng bản ghi.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onSave, enabled = !isSaving) {
                if (isSaving) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                else Text("Lưu")
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel, enabled = !isSaving) { Text("Hủy") }
        },
    )
}

private fun showMeasuredAtPicker(
    context: android.content.Context,
    currentValue: String,
    onSelected: (String) -> Unit,
) {
    val zone = ZoneId.systemDefault()
    val current = runCatching { LocalDateTime.ofInstant(Instant.parse(currentValue), zone) }
        .getOrElse { LocalDateTime.now(zone) }
    DatePickerDialog(
        context,
        { _, year, month, day ->
            val selectedDate = LocalDate.of(year, month + 1, day)
            TimePickerDialog(
                context,
                { _, hour, minute ->
                    val instant = selectedDate.atTime(hour, minute)
                        .atZone(zone)
                        .toInstant()
                    onSelected(instant.toString())
                },
                current.hour,
                current.minute,
                DateFormat.is24HourFormat(context),
            ).show()
        },
        current.year,
        current.monthValue - 1,
        current.dayOfMonth,
    ).show()
}

private fun formatMeasuredAt(value: String): String {
    val formatter = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.forLanguageTag("vi-VN"))
    return runCatching {
        Instant.parse(value).atZone(ZoneId.systemDefault()).format(formatter)
    }.getOrDefault("Thời điểm chưa xác định")
}

private fun formatNumber(value: Double): String {
    val symbols = DecimalFormatSymbols(Locale.forLanguageTag("vi-VN"))
    return DecimalFormat("#,##0.##", symbols).format(value)
}
