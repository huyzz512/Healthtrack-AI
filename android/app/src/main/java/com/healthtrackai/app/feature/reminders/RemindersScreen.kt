package com.healthtrackai.app.feature.reminders

import android.Manifest
import android.app.AlarmManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.net.toUri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import com.healthtrackai.app.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemindersScreen(
    state: RemindersUiState,
    onEvent: (RemindersUiEvent) -> Unit,
    json: Json,
    onBack: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHost = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var deviceStatusRevision by remember { mutableIntStateOf(0) }
    var showEditor by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf(ReminderDraft()) }
    var editingReminder by remember { mutableStateOf<ReminderDto?>(null) }
    var deleteReminder by remember { mutableStateOf<ReminderDto?>(null) }
    var editWater by remember { mutableStateOf<WaterIntakeDto?>(null) }
    var editWaterAmount by remember { mutableStateOf("") }
    var deleteIntake by remember { mutableStateOf<WaterIntakeDto?>(null) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { deviceStatusRevision++ }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) deviceStatusRevision++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val hasNotificationPermission = deviceStatusRevision.let { Build.VERSION.SDK_INT < 33 ||
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    val alarmManager = context.getSystemService(AlarmManager::class.java)
    val exactAlarmRequired = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val exactAlarmGranted = deviceStatusRevision.let { !exactAlarmRequired || alarmManager.canScheduleExactAlarms() }
    val powerManager = context.getSystemService(PowerManager::class.java)
    val ignoresBatteryOptimizations = deviceStatusRevision.let { powerManager.isIgnoringBatteryOptimizations(context.packageName) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (onBack == null) "Nhật ký hôm nay" else "Nhắc lịch") },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại") }
                    }
                },
                actions = {
                    IconButton(onClick = { onEvent(RemindersUiEvent.Refresh()) }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Đồng bộ")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHost) },
    ) { innerPadding ->
        Column(
            Modifier.fillMaxSize().padding(innerPadding).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                "Các cấu hình được lưu trên máy chủ. Quyền thông báo trên thiết bị được quản lý riêng.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            ReminderDeviceStatusCard(
                hasNotificationPermission = hasNotificationPermission,
                exactAlarmRequired = exactAlarmRequired,
                exactAlarmGranted = exactAlarmGranted,
                ignoresBatteryOptimizations = ignoresBatteryOptimizations,
                showNotificationDetails = state.showNotificationDetails,
                onEnableNotifications = {
                    if (Build.VERSION.SDK_INT >= 33) permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                },
                onRequestExactAlarms = { openExactAlarmSettings(context) },
                onBatterySettings = {
                    context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                },
                onNotificationDetailsChange = { onEvent(RemindersUiEvent.SetNotificationDetails(it)) },
            )
            if (state.pendingOperations > 0) {
                ReminderNotice(
                    text = "${state.pendingOperations} thao tác đang chờ đồng bộ. Tổng lượng nước chỉ bao gồm dữ liệu đã xác nhận từ máy chủ.",
                    isError = false,
                )
            }
            state.errorMessage?.let { ReminderNotice(it, isError = true) }
            state.statusMessage?.let { ReminderNotice(it, isError = false) }
            if (state.isLoading) LinearProgressIndicator(Modifier.fillMaxWidth())

            WaterIntakeCard(
                state = state,
                onAdd = { onEvent(RemindersUiEvent.AddWater(250, state.selectedDate)) },
                onEdit = { intake ->
                    editWater = intake
                    editWaterAmount = intake.amountMl.toString()
                },
                onDelete = { deleteIntake = it },
            )

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text("Nhắc lịch", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("Lịch do bạn thiết lập", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Button(
                    enabled = !state.isSaving,
                    onClick = {
                        editingReminder = null
                        draft = ReminderDraft()
                        showEditor = true
                    },
                ) {
                    Icon(Icons.Rounded.Add, null)
                    Text(" Tạo")
                }
            }

            if (state.reminders.isEmpty() && !state.isLoading) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Text(
                        if (state.isOffline) "Chưa có bản ghi đã lưu trên thiết bị để hiển thị khi ngoại tuyến."
                        else "Chưa có lịch nhắc nào. Tạo lịch đầu tiên của bạn.",
                        Modifier.padding(18.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            state.reminders.forEach { reminder ->
                ReminderCard(
                    reminder = reminder,
                    dueAt = state.dueSlots[reminder.id],
                    reported = state.dueSlots[reminder.id]?.let { "${reminder.id}:${Instant.parse(it)}" in state.reportedSlots } == true,
                    isSaving = state.isSaving,
                    onEdit = {
                        try {
                            editingReminder = reminder
                            draft = reminder.toDraft(json)
                            showEditor = true
                        } catch (failure: ReminderScheduleException) {
                            scope.launch { snackbarHost.showSnackbar(failure.message ?: "Không thể mở cấu hình lịch này.") }
                        }
                    },
                    onStatus = { onEvent(RemindersUiEvent.SetStatus(reminder, if (reminder.status == "ACTIVE") "PAUSED" else "ACTIVE")) },
                    onDelete = { deleteReminder = reminder },
                    onReport = { result -> onEvent(RemindersUiEvent.Report(reminder, result)) },
                )
            }
            if (state.isOffline) {
                Text("Đang xem bản sao cục bộ đã mã hóa; thay đổi chưa xác nhận không được tính vào tổng máy chủ.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    if (showEditor) {
        ReminderEditorDialog(
            draft = draft,
            isSaving = state.isSaving,
            error = state.errorMessage,
            isEditing = editingReminder != null,
            onDraftChange = { draft = it },
            onDismiss = {
                showEditor = false
                onEvent(RemindersUiEvent.ClearMessage)
            },
            onSave = {
                val current = editingReminder
                if (current == null) onEvent(RemindersUiEvent.Create(draft))
                else onEvent(RemindersUiEvent.Update(current, draft))
            },
        )
    }
    if (deleteReminder != null) {
        AlertDialog(
            onDismissRequest = { deleteReminder = null },
            title = { Text("Xóa lịch nhắc?") },
            text = { Text("Lịch sẽ được xóa mềm trên máy chủ và thông báo cục bộ sẽ bị hủy.") },
            confirmButton = {
                TextButton(onClick = {
                    deleteReminder?.let { onEvent(RemindersUiEvent.Delete(it)) }
                    deleteReminder = null
                }) { Text("Xóa lịch") }
            },
            dismissButton = { TextButton(onClick = { deleteReminder = null }) { Text("Hủy") } },
        )
    }
    if (deleteIntake != null) {
        AlertDialog(
            onDismissRequest = { deleteIntake = null },
            title = { Text("Xóa bản ghi nước?") },
            text = { Text("Bản ghi sẽ bị xóa mềm và được loại khỏi tổng ngày.") },
            confirmButton = {
                TextButton(onClick = {
                    deleteIntake?.let { onEvent(RemindersUiEvent.DeleteWater(it)) }
                    deleteIntake = null
                }) { Text("Xóa bản ghi") }
            },
            dismissButton = { TextButton(onClick = { deleteIntake = null }) { Text("Hủy") } },
        )
    }
    if (editWater != null) {
        AlertDialog(
            onDismissRequest = { editWater = null },
            title = { Text("Sửa lượng nước") },
            text = {
                OutlinedTextField(
                    value = editWaterAmount,
                    onValueChange = { editWaterAmount = it.filter(Char::isDigit) },
                    label = { Text("Lượng nước (ml)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val amount = editWaterAmount.toIntOrNull()
                    if (amount != null && amount > 0) {
                        editWater?.let { onEvent(RemindersUiEvent.UpdateWater(it, amount)) }
                        editWater = null
                    } else {
                        scope.launch { snackbarHost.showSnackbar("Lượng nước cần là số nguyên lớn hơn 0.") }
                    }
                }) { Text("Lưu") }
            },
            dismissButton = { TextButton(onClick = { editWater = null }) { Text("Hủy") } },
        )
    }
}

@Composable
private fun ReminderDeviceStatusCard(
    hasNotificationPermission: Boolean,
    exactAlarmRequired: Boolean,
    exactAlarmGranted: Boolean,
    ignoresBatteryOptimizations: Boolean,
    showNotificationDetails: Boolean,
    onEnableNotifications: () -> Unit,
    onRequestExactAlarms: () -> Unit,
    onBatterySettings: () -> Unit,
    onNotificationDetailsChange: (Boolean) -> Unit,
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.reminder_device_status_title), fontWeight = FontWeight.Bold)
            Text(
                stringResource(if (hasNotificationPermission) R.string.reminder_notification_permission_granted else R.string.reminder_notification_permission_denied),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!hasNotificationPermission) {
                OutlinedButton(onClick = onEnableNotifications, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Rounded.NotificationsActive, contentDescription = null)
                    Text("  ${stringResource(R.string.reminder_enable_notifications)}")
                }
            }
            Text(
                stringResource(
                    when {
                        !exactAlarmRequired -> R.string.reminder_exact_alarm_not_required
                        exactAlarmGranted -> R.string.reminder_exact_alarm_available
                        else -> R.string.reminder_exact_alarm_unavailable
                    },
                ),
                color = if (exactAlarmRequired && !exactAlarmGranted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (exactAlarmRequired && !exactAlarmGranted) {
                OutlinedButton(onClick = onRequestExactAlarms, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Rounded.Alarm, contentDescription = null)
                    Text("  ${stringResource(R.string.reminder_request_exact_alarm)}")
                }
            }
            Text(
                stringResource(if (ignoresBatteryOptimizations) R.string.reminder_battery_unrestricted else R.string.reminder_battery_optimized),
                color = if (ignoresBatteryOptimizations) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            )
            if (!ignoresBatteryOptimizations) {
                TextButton(onClick = onBatterySettings, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.reminder_battery_settings))
                }
            }
            androidx.compose.material3.HorizontalDivider()
            Text(stringResource(R.string.reminder_notification_privacy_title), fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.reminder_notification_privacy_description), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.reminder_notification_show_details), Modifier.weight(1f))
                Switch(checked = showNotificationDetails, onCheckedChange = onNotificationDetailsChange)
            }
            if (showNotificationDetails) {
                Text(stringResource(R.string.reminder_notification_details_warning), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private fun openExactAlarmSettings(context: android.content.Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
        .setData("package:${context.packageName}".toUri())
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }.onFailure {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData("package:${context.packageName}".toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

@Composable
private fun WaterIntakeCard(
    state: RemindersUiState,
    onAdd: () -> Unit,
    onEdit: (WaterIntakeDto) -> Unit,
    onDelete: (WaterIntakeDto) -> Unit,
) {
    val summary = state.waterSummary
    val total = summary?.totalAmountMl
    val target = summary?.targetAmountMl
    Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Icon(Icons.Rounded.WaterDrop, null, tint = MaterialTheme.colorScheme.primary)
                Text("Nước uống · ${state.selectedDate}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            if (total != null) {
                val formattedTotal = NumberFormatVi.group(total)
                Text(
                    if (target == null) "$formattedTotal ml đã ghi nhận"
                    else "$formattedTotal / ${NumberFormatVi.group(target.toLong())} ml",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (target != null && target > 0) {
                    LinearProgressIndicator(
                        progress = { (total.toFloat() / target).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Text("Mục tiêu chưa được chọn; không có mục tiêu mặc định.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                Text("${summary.entryCount} bản ghi đã xác nhận từ máy chủ.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            } else {
                Text(
                    if (state.isOffline) "Chưa thể xác nhận tổng ngày khi ngoại tuyến."
                    else "Đăng nhập và đồng bộ để xem tổng ngày từ máy chủ.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedButton(onClick = onAdd, enabled = !state.isSaving && state.pendingOperations < 100) {
                Icon(Icons.Rounded.Add, null)
                Text("  Ghi nhận 250 ml")
            }
            state.waterIntakes.forEach { intake ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${NumberFormatVi.group(intake.amountMl.toLong())} ml", fontWeight = FontWeight.SemiBold)
                        Text(
                            Instant.parse(intake.consumedAt).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm")),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    IconButton(onClick = { onEdit(intake) }) { Icon(Icons.Rounded.Edit, contentDescription = "Sửa bản ghi nước") }
                    IconButton(onClick = { onDelete(intake) }) { Icon(Icons.Rounded.DeleteOutline, contentDescription = "Xóa bản ghi nước") }
                }
            }
        }
    }
}

@Composable
private fun ReminderCard(
    reminder: ReminderDto,
    dueAt: String?,
    reported: Boolean,
    isSaving: Boolean,
    onEdit: () -> Unit,
    onStatus: () -> Unit,
    onDelete: () -> Unit,
    onReport: (String) -> Unit,
) {
    Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Icon(Icons.Rounded.Alarm, null, tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f)) {
                    Text(reminder.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${reminderTypeLabel(reminder.type)} · ${reminderStatusLabel(reminder.status)} · v${reminder.version}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onClick = onEdit, enabled = !isSaving) { Icon(Icons.Rounded.Edit, contentDescription = "Sửa nhắc lịch") }
            }
            if (reminder.requiresReview) {
                ReminderNotice("Lịch cũ chưa được xác nhận. Rà soát và lưu lại toàn bộ cấu hình trước khi bật thông báo.", isError = false)
            } else {
                Text(reminderScheduleSummary(reminder), color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (dueAt != null && !reported && reminder.status == "ACTIVE") {
                    Text(
                        "Kỳ gần nhất: ${Instant.parse(dueAt).atZone(ZoneId.of(reminder.timezone)).format(DateTimeFormatter.ofPattern("dd/MM HH:mm"))}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { onReport("COMPLETED") }, enabled = !isSaving) { Text("Hoàn thành") }
                        TextButton(onClick = { onReport("SKIPPED") }, enabled = !isSaving) { Text("Bỏ qua") }
                        TextButton(onClick = { onReport("MISSED") }, enabled = !isSaving) { Text("Đã lỡ") }
                    }
                } else if (reported) {
                    Text("Kỳ gần nhất đã được ghi nhận.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (!reminder.requiresReview && reminder.status in setOf("ACTIVE", "PAUSED")) {
                    TextButton(onClick = onStatus, enabled = !isSaving) {
                        Text(if (reminder.status == "ACTIVE") "Tạm dừng" else "Bật lại")
                    }
                }
                TextButton(onClick = onDelete, enabled = !isSaving) { Text("Xóa") }
            }
        }
    }
}

@Composable
private fun ReminderNotice(text: String, isError: Boolean) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Text(
            text,
            Modifier.fillMaxWidth().padding(12.dp),
            color = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun ReminderEditorDialog(
    draft: ReminderDraft,
    isSaving: Boolean,
    error: String?,
    isEditing: Boolean,
    onDraftChange: (ReminderDraft) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isEditing) "Cấu hình nhắc lịch" else "Tạo nhắc lịch") },
        text = {
            Column(
                Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("WATER", "SLEEP", "MEDICATION", "APPOINTMENT").forEach { type ->
                        FilterChip(
                            selected = draft.type == type,
                            onClick = { onDraftChange(draft.copy(type = type)) },
                            label = { Text(reminderTypeLabel(type)) },
                        )
                    }
                }
                DraftField("Tên nhắc lịch", draft.title, { onDraftChange(draft.copy(title = it)) })
                DraftField("Múi giờ IANA", draft.timezone, { onDraftChange(draft.copy(timezone = it)) })
                DraftField("Ghi chú (không bắt buộc)", draft.notes, { onDraftChange(draft.copy(notes = it)) })
                if (draft.type != "APPOINTMENT") {
                    DraftField("Ngày bắt đầu (yyyy-MM-dd)", draft.startDate, { onDraftChange(draft.copy(startDate = it)) })
                    DraftField("Ngày kết thúc (để trống nếu không giới hạn)", draft.endDate, { onDraftChange(draft.copy(endDate = it)) })
                    DraftField("Ngày lặp · ISO 1-7, phân tách bằng dấu phẩy", draft.weekdays, { onDraftChange(draft.copy(weekdays = it)) })
                }
                when (draft.type) {
                    "WATER" -> {
                        DraftField("Mục tiêu do bạn chọn (ml)", draft.waterTargetMl, { onDraftChange(draft.copy(waterTargetMl = it)) }, KeyboardType.Number)
                        DraftField("Bắt đầu (HH:mm)", draft.waterStartTime, { onDraftChange(draft.copy(waterStartTime = it)) })
                        DraftField("Kết thúc (HH:mm)", draft.waterEndTime, { onDraftChange(draft.copy(waterEndTime = it)) })
                        DraftField("Khoảng cách (phút)", draft.waterIntervalMinutes, { onDraftChange(draft.copy(waterIntervalMinutes = it)) }, KeyboardType.Number)
                    }
                    "SLEEP" -> {
                        DraftField("Giờ đi ngủ (HH:mm)", draft.bedtime, { onDraftChange(draft.copy(bedtime = it)) })
                        DraftField("Giờ thức dậy (HH:mm)", draft.wakeTime, { onDraftChange(draft.copy(wakeTime = it)) })
                        DraftField("Nhắc trước (phút)", draft.sleepLeadMinutes, { onDraftChange(draft.copy(sleepLeadMinutes = it)) }, KeyboardType.Number)
                    }
                    "MEDICATION" -> {
                        DraftField("Tên thuốc", draft.medicationName, { onDraftChange(draft.copy(medicationName = it)) })
                        DraftField("Liều dùng (văn bản do bạn nhập)", draft.dosage, { onDraftChange(draft.copy(dosage = it)) })
                        DraftField("Hướng dẫn (không bắt buộc)", draft.instructions, { onDraftChange(draft.copy(instructions = it)) })
                        DraftField("Giờ uống · HH:mm, phân tách bằng dấu phẩy", draft.medicationTimes, { onDraftChange(draft.copy(medicationTimes = it)) })
                    }
                    "APPOINTMENT" -> {
                        DraftField("Thời gian hẹn (yyyy-MM-dd HH:mm)", draft.appointmentLocalDateTime, { onDraftChange(draft.copy(appointmentLocalDateTime = it)) })
                        DraftField("Cơ sở y tế (không bắt buộc)", draft.appointmentProvider, { onDraftChange(draft.copy(appointmentProvider = it)) })
                        DraftField("Địa điểm (không bắt buộc)", draft.appointmentLocation, { onDraftChange(draft.copy(appointmentLocation = it)) })
                        DraftField("Nhắc trước (phút, 0-1439)", draft.appointmentLeadMinutes, { onDraftChange(draft.copy(appointmentLeadMinutes = it)) }, KeyboardType.Number)
                    }
                }
                error?.let { ReminderNotice(it, isError = true) }
            }
        },
        confirmButton = {
            TextButton(onClick = onSave, enabled = !isSaving) {
                if (isSaving) CircularProgressIndicator(Modifier.padding(end = 8.dp), strokeWidth = 2.dp)
                Text(if (isEditing) "Lưu thay đổi" else "Tạo lịch")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !isSaving) { Text("Đóng") } },
    )
}

@Composable
private fun DraftField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
    )
}

private fun reminderTypeLabel(type: String): String = when (type) {
    "WATER" -> "Uống nước"
    "SLEEP" -> "Giấc ngủ"
    "MEDICATION" -> "Thuốc"
    "APPOINTMENT" -> "Cuộc hẹn"
    else -> "Loại khác"
}

private fun reminderStatusLabel(status: String): String = when (status) {
    "ACTIVE" -> "Đang bật"
    "PAUSED" -> "Tạm dừng"
    "ARCHIVED" -> "Đã lưu trữ"
    else -> "Trạng thái khác"
}

private fun reminderScheduleSummary(reminder: ReminderDto): String = when (reminder.type) {
    "WATER" -> "Mục tiêu ${reminder.targetAmountMl ?: "—"} ml · ${reminder.timezone}"
    "SLEEP" -> "Giờ đi ngủ theo múi giờ ${reminder.timezone}"
    "MEDICATION" -> "Lịch do bạn nhập · ${reminder.timezone}"
    "APPOINTMENT" -> reminder.appointment?.scheduledAt?.let {
        "Cuộc hẹn ${Instant.parse(it).atZone(ZoneId.of(reminder.timezone)).format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))}"
    } ?: "Chưa có chi tiết cuộc hẹn"
    else -> "Lịch chưa được hỗ trợ"
}

private object NumberFormatVi {
    fun group(value: Long): String = java.text.NumberFormat.getIntegerInstance(java.util.Locale.forLanguageTag("vi-VN")).format(value)
}
