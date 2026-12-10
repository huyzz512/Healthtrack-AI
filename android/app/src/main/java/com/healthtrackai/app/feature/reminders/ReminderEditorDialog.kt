package com.healthtrackai.app.feature.reminders

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Nightlight
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import com.healthtrackai.app.ui.theme.HealthPalette
import kotlinx.coroutines.launch

private enum class ReminderDateTarget { START, END, APPOINTMENT }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CreateEditReminderSheet(
    draft: ReminderDraft,
    isSaving: Boolean,
    error: String?,
    isEditing: Boolean,
    onDraftChange: (ReminderDraft) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
) {
    val haptic = LocalHapticFeedback.current
    var selectedMedicationTime by remember(draft.type) {
        mutableStateOf(draft.medicationTimes.split(',').firstOrNull()?.trim().orEmpty())
    }
    var selectedTimeSlot by remember(draft.type) { mutableStateOf("primary") }
    var dateTarget by remember { mutableStateOf<ReminderDateTarget?>(null) }

    fun selectedTime(): String = when {
        draft.type == "WATER" && selectedTimeSlot == "water-end" -> draft.waterEndTime
        draft.type == "SLEEP" && selectedTimeSlot == "sleep-wake" -> draft.wakeTime
        draft.type == "MEDICATION" -> selectedMedicationTime.ifBlank { draft.primaryReminderTime() }
        else -> draft.primaryReminderTime()
    }

    fun updateSelectedTime(value: String) {
        val updated = when {
            draft.type == "WATER" && selectedTimeSlot == "water-end" -> draft.copy(waterEndTime = value)
            draft.type == "SLEEP" && selectedTimeSlot == "sleep-wake" -> draft.copy(wakeTime = value)
            draft.type == "MEDICATION" -> draft.replaceMedicationTime(selectedMedicationTime, value)
            else -> draft.withPrimaryReminderTime(value)
        }
        if (draft.type == "MEDICATION") selectedMedicationTime = value
        onDraftChange(updated)
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
        dragHandle = { androidx.compose.material3.BottomSheetDefaults.DragHandle() },
    ) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 820.dp).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDismiss, enabled = !isSaving) {
                    Icon(Icons.Rounded.Close, contentDescription = "Đóng")
                }
                Text(
                    if (isEditing) "Sửa nhắc lịch" else "Tạo nhắc lịch",
                    Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                IconButton(onClick = onSave, enabled = !isSaving) {
                    if (isSaving) androidx.compose.material3.CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    else Text("✓", color = MaterialTheme.colorScheme.primary, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                }
            }

            ReminderCategorySelector(
                selected = draft.type,
                allowAppointment = true,
                onSelect = { type ->
                    val oldSuggestion = reminderSuggestedTitle(draft.type)
                    val title = if (draft.title.isBlank() || draft.title == oldSuggestion) reminderSuggestedTitle(type) else draft.title
                    val appointmentDateTime = if (type == "APPOINTMENT" && draft.appointmentLocalDateTime.isBlank()) {
                        java.time.LocalDateTime.now().plusHours(1).withSecond(0).withNano(0).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
                    } else draft.appointmentLocalDateTime
                    val updated = draft.copy(type = type, title = title, appointmentLocalDateTime = appointmentDateTime)
                    onDraftChange(updated)
                    selectedTimeSlot = "primary"
                    if (type == "MEDICATION") selectedMedicationTime = updated.medicationTimes.split(',').firstOrNull()?.trim().orEmpty()
                },
            )

            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        WheelNumberPicker(
                            label = "Giờ",
                            values = 0..23,
                            value = parseTime(selectedTime()).hour,
                            modifier = Modifier.weight(1f),
                            onValueChange = { hour -> updateSelectedTime("%02d:%02d".format(hour, parseTime(selectedTime()).minute)) },
                        )
                        WheelNumberPicker(
                            label = "Phút",
                            values = 0..59,
                            value = parseTime(selectedTime()).minute,
                            modifier = Modifier.weight(1f),
                            onValueChange = { minute -> updateSelectedTime("%02d:%02d".format(parseTime(selectedTime()).hour, minute)) },
                        )
                    }
                    Text(
                        when (draft.type) {
                            "WATER" -> if (selectedTimeSlot == "water-end") "Giờ kết thúc khoảng nhắc" else "Giờ bắt đầu nhắc uống nước"
                            "SLEEP" -> if (selectedTimeSlot == "sleep-wake") "Giờ thức dậy" else "Giờ đi ngủ"
                            "MEDICATION" -> "Giờ uống thuốc · ${selectedMedicationTime.ifBlank { "08:00" }}"
                            "APPOINTMENT" -> "Giờ hẹn theo múi giờ thiết bị"
                            else -> "Giờ nhắc"
                        },
                        Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            if (draft.type == "WATER") {
                SecondaryTimeButton("Kết thúc nhắc", draft.waterEndTime, selectedTimeSlot == "water-end") {
                    selectedTimeSlot = "water-end"
                }
            } else if (draft.type == "SLEEP") {
                SecondaryTimeButton("Thức dậy", draft.wakeTime, selectedTimeSlot == "sleep-wake") {
                    selectedTimeSlot = "sleep-wake"
                }
            } else if (draft.type == "MEDICATION") {
                MedicationTimesEditor(
                    times = draft.medicationTimes,
                    selected = selectedMedicationTime,
                    onSelect = {
                        selectedMedicationTime = it
                        selectedTimeSlot = "medication"
                    },
                    onAdd = {
                        val existing = draft.medicationTimes.split(',').toSet()
                        val next = listOf("08:00", "12:00", "18:00", "20:00", "22:00").firstOrNull { it !in existing } ?: "09:00"
                        val newDraft = draft.copy(medicationTimes = (existing + next).sorted().joinToString(","))
                        selectedMedicationTime = next
                        selectedTimeSlot = "medication"
                        onDraftChange(newDraft)
                    },
                    onRemove = { value ->
                        val next = draft.medicationTimes.split(',').filter { it != value }
                        if (next.isNotEmpty()) {
                            onDraftChange(draft.copy(medicationTimes = next.joinToString(",")))
                            selectedMedicationTime = next.first()
                        }
                    },
                )
            }

            ReminderTypeFields(draft = draft, onDraftChange = onDraftChange)

            if (draft.type != "APPOINTMENT") {
                RecurrenceSettings(draft = draft, onDraftChange = onDraftChange, onDateClick = { dateTarget = it })
            } else {
                DateSettingRow(
                    label = "Ngày hẹn",
                    value = appointmentDate(draft.appointmentLocalDateTime),
                    onClick = { dateTarget = ReminderDateTarget.APPOINTMENT },
                )
                Text(
                    "Múi giờ: ${draft.timezone}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Rung khi nhắc lịch", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Lưu riêng trên thiết bị này",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = draft.vibrationEnabled, onCheckedChange = { onDraftChange(draft.copy(vibrationEnabled = it)) })
                    }
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Âm báo mặc định của thiết bị", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Icon(Icons.Rounded.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            error?.let { ReminderNotice(it, isError = true) }
            Button(onClick = onSave, enabled = !isSaving, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
                Text(if (isEditing) "Lưu thay đổi" else "Tạo nhắc lịch", fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    dateTarget?.let { target ->
        val initial = when (target) {
            ReminderDateTarget.START -> parseDate(draft.startDate)
            ReminderDateTarget.END -> parseDate(draft.endDate).takeUnless { draft.endDate.isBlank() }
            ReminderDateTarget.APPOINTMENT -> parseDate(appointmentDate(draft.appointmentLocalDateTime))
        } ?: LocalDate.now()
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { dateTarget = null },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            val date = java.time.Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                            onDraftChange(
                                when (target) {
                                    ReminderDateTarget.START -> draft.copy(startDate = date.toString(), endDate = if (draft.endDate == draft.startDate) date.toString() else draft.endDate)
                                    ReminderDateTarget.END -> draft.copy(endDate = date.toString())
                                    ReminderDateTarget.APPOINTMENT -> draft.copy(appointmentLocalDateTime = "$date ${parseTime(selectedTime()).format(DateTimeFormatter.ofPattern("HH:mm"))}")
                                },
                            )
                        }
                        dateTarget = null
                    }
                ) { Text("Chọn") }
            },
            dismissButton = { TextButton(onClick = { dateTarget = null }) { Text("Hủy") } },
        ) {
            DatePicker(
                state = pickerState,
                title = { Text("Chọn ngày") },
                colors = DatePickerDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    }
}

@Composable
private fun ReminderCategorySelector(selected: String, allowAppointment: Boolean, onSelect: (String) -> Unit) {
    val types = buildList {
        add("WATER")
        add("SLEEP")
        add("MEDICATION")
        if (allowAppointment) add("APPOINTMENT")
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        types.forEach { type ->
            val (icon, tint, background) = categoryStyle(type)
            Card(
                modifier = Modifier.size(width = 108.dp, height = 82.dp).clickable { onSelect(type) },
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = if (selected == type) background else MaterialTheme.colorScheme.surface),
                border = if (selected == type) null else androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    Modifier.fillMaxWidth().heightIn(min = 82.dp).padding(vertical = 10.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(23.dp))
                    Text(reminderTypeLabel(type), maxLines = 1, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun SecondaryTimeButton(label: String, value: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        FilterChip(selected = selected, onClick = onClick, label = { Text(value) })
    }
}

@Composable
private fun MedicationTimesEditor(
    times: String,
    selected: String,
    onSelect: (String) -> Unit,
    onAdd: () -> Unit,
    onRemove: (String) -> Unit,
) {
    val values = times.split(',').map(String::trim).filter(String::isNotBlank).distinct().sorted()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Các giờ uống thuốc", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            values.forEach { value ->
                FilterChip(selected = value == selected, onClick = { onSelect(value) }, label = { Text(value) })
                if (values.size > 1) {
                    IconButton(onClick = { onRemove(value) }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.RemoveCircleOutline, contentDescription = "Xóa giờ $value", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
            TextButton(onClick = onAdd) { Text("+ Giờ") }
        }
    }
}

@Composable
private fun ReminderTypeFields(draft: ReminderDraft, onDraftChange: (ReminderDraft) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ReminderInput("Tên nhắc lịch", draft.title, { onDraftChange(draft.copy(title = it)) })
        when (draft.type) {
            "WATER" -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ReminderInput(
                    "Mục tiêu nước (ml)",
                    draft.waterTargetMl,
                    { onDraftChange(draft.copy(waterTargetMl = it.filter(Char::isDigit))) },
                    Modifier.weight(1f),
                    KeyboardType.Number
                )
                ReminderInput(
                    "Mỗi (phút)",
                    draft.waterIntervalMinutes,
                    { onDraftChange(draft.copy(waterIntervalMinutes = it.filter(Char::isDigit))) },
                    Modifier.weight(1f),
                    KeyboardType.Number
                )
            }
            "SLEEP" -> ReminderInput(
                "Nhắc trước giờ ngủ (phút)",
                draft.sleepLeadMinutes,
                { onDraftChange(draft.copy(sleepLeadMinutes = it.filter(Char::isDigit))) },
                keyboardType = KeyboardType.Number
            )
            "MEDICATION" -> {
                ReminderInput("Tên thuốc", draft.medicationName, { onDraftChange(draft.copy(medicationName = it)) })
                ReminderInput("Liều dùng (tùy chọn)", draft.dosage, { onDraftChange(draft.copy(dosage = it)) })
                ReminderInput("Hướng dẫn (tùy chọn)", draft.instructions, { onDraftChange(draft.copy(instructions = it)) })
            }
            "APPOINTMENT" -> {
                ReminderInput("Cơ sở y tế (tùy chọn)", draft.appointmentProvider, { onDraftChange(draft.copy(appointmentProvider = it)) })
                ReminderInput("Địa điểm (tùy chọn)", draft.appointmentLocation, { onDraftChange(draft.copy(appointmentLocation = it)) })
                ReminderInput(
                    "Nhắc trước (phút)",
                    draft.appointmentLeadMinutes,
                    { onDraftChange(draft.copy(appointmentLeadMinutes = it.filter(Char::isDigit))) },
                    keyboardType = KeyboardType.Number
                )
            }
        }
        ReminderInput("Ghi chú (tùy chọn)", draft.notes, { onDraftChange(draft.copy(notes = it)) }, singleLine = false)
    }
}

@Composable
private fun RecurrenceSettings(draft: ReminderDraft, onDraftChange: (ReminderDraft) -> Unit, onDateClick: (ReminderDateTarget) -> Unit) {
    var oneTime by remember(draft.startDate, draft.endDate) { mutableStateOf(draft.startDate.isNotBlank() && draft.startDate == draft.endDate) }
    var showAdvanced by remember { mutableStateOf(false) }
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Lặp lại", fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Một lần", "Hàng ngày", "T2–T6").forEachIndexed { index, label ->
                    val selected = when (index) {
                        0 -> oneTime
                        1 -> !oneTime && draft.repeatDaySet() == (1..7).toSet()
                        else -> !oneTime && draft.repeatDaySet() == (1..5).toSet()
                    }
                    FilterChip(
                        selected = selected,
                        onClick = {
                            when (index) {
                                0 -> {
                                    val date = parseDate(draft.startDate) ?: LocalDate.now()
                                    oneTime = true
                                    onDraftChange(draft.copy(startDate = date.toString(), endDate = date.toString(), weekdays = date.dayOfWeek.value.toString()))
                                }
                                1 -> {
                                    oneTime = false
                                    onDraftChange(draft.copy(startDate = LocalDate.now().toString(), endDate = "", weekdays = "1,2,3,4,5,6,7"))
                                }
                                else -> {
                                    oneTime = false
                                    onDraftChange(draft.copy(startDate = LocalDate.now().toString(), endDate = "", weekdays = "1,2,3,4,5"))
                                }
                            }
                        },
                        label = { Text(label, maxLines = 1) },
                    )
                }
            }
            if (!oneTime) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    (1..7).forEach { day ->
                        val selected = day in draft.repeatDaySet()
                        val label = when (day) {
                            1 -> "T2"
                            2 -> "T3"
                            3 -> "T4"
                            4 -> "T5"
                            5 -> "T6"
                            6 -> "T7"
                            else -> "CN"
                        }
                        Box(
                            Modifier.size(42.dp).background(
                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                CircleShape,
                            ).clickable {
                                val days = draft.repeatDaySet().toMutableSet()
                                if (selected) { if (days.size > 1) days.remove(day) } else days.add(day)
                                oneTime = false
                                onDraftChange(
                                    draft.copy(weekdays = days.sorted().joinToString(","), endDate = if (draft.endDate == draft.startDate) "" else draft.endDate)
                                )
                            },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                label,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
            HorizontalDivider()
            TextButton(onClick = { showAdvanced = !showAdvanced }, modifier = Modifier.fillMaxWidth()) {
                Text(if (showAdvanced) "Ẩn thời gian áp dụng" else "Thời gian áp dụng · Tùy chọn")
            }
            if (showAdvanced) {
                DateSettingRow("Ngày bắt đầu", draft.startDate.ifBlank { "Chọn ngày" }, { onDateClick(ReminderDateTarget.START) })
                if (!oneTime) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        DateSettingRow(
                            "Ngày kết thúc",
                            draft.endDate.ifBlank { "Không giới hạn" },
                            { onDateClick(ReminderDateTarget.END) },
                            Modifier.weight(1f)
                        )
                        if (draft.endDate.isNotBlank()) TextButton(onClick = { onDraftChange(draft.copy(endDate = "")) }) { Text("Bỏ") }
                    }
                }
                Text(
                    "Múi giờ thiết bị: ${draft.timezone}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun DateSettingRow(label: String, value: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, Modifier.weight(1f))
        Text(value, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ReminderInput(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = modifier.fillMaxWidth(),
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 2,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        shape = RoundedCornerShape(16.dp),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WheelNumberPicker(
    label: String,
    values: IntRange,
    value: Int,
    modifier: Modifier = Modifier,
    onValueChange: (Int) -> Unit,
) {
    val initial = value.coerceIn(values.first, values.last)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initial)
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val selectedIndex by remember(listState) {
        derivedStateOf {
            val layout = listState.layoutInfo
            val center = (layout.viewportStartOffset + layout.viewportEndOffset) / 2
            layout.visibleItemsInfo.minByOrNull { item -> kotlin.math.abs(item.offset + item.size / 2 - center) }?.index ?: initial
        }
    }
    LaunchedEffect(value) {
        val target = value.coerceIn(values.first, values.last)
        if (!listState.isScrollInProgress && selectedIndex != target) listState.animateScrollToItem(target)
    }
    LaunchedEffect(selectedIndex, listState.isScrollInProgress) {
        if (!listState.isScrollInProgress && selectedIndex in values) {
            if (selectedIndex != value) onValueChange(selectedIndex)
        }
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(Modifier.fillMaxWidth().height(240.dp)) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().height(240.dp),
                contentPadding = PaddingValues(vertical = 96.dp),
                flingBehavior = rememberSnapFlingBehavior(lazyListState = listState, snapPosition = SnapPosition.Center),
            ) {
                items(values.toList(), key = { it }) { item ->
                    val distance = kotlin.math.abs(item - selectedIndex)
                    Box(
                        Modifier.fillMaxWidth().height(48.dp).clickable { scope.launch { listState.animateScrollToItem(item) } },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "%02d".format(item),
                            color = if (item == selectedIndex) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = if (item == selectedIndex) 32.sp else 23.sp,
                            fontWeight = if (item == selectedIndex) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.alpha((1f - distance * 0.2f).coerceAtLeast(0.24f)),
                        )
                    }
                }
            }
            Box(
                Modifier.align(Alignment.Center).fillMaxWidth().height(48.dp)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f), RoundedCornerShape(12.dp)),
            )
            LaunchedEffect(selectedIndex) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
        }
    }
}

@Composable
private fun categoryStyle(type: String): Triple<androidx.compose.ui.graphics.vector.ImageVector, androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color> = when (type) {
    "WATER" -> Triple(Icons.Rounded.WaterDrop, HealthPalette.NutritionAccent, HealthPalette.NutritionBackground)
    "SLEEP" -> Triple(Icons.Rounded.Nightlight, HealthPalette.SleepAccent, HealthPalette.SleepBackground)
    "MEDICATION" -> Triple(Icons.Rounded.Medication, HealthPalette.ActivityAccent, HealthPalette.ActivityBackground)
    else -> Triple(Icons.Rounded.MonitorHeart, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
}

private fun reminderSuggestedTitle(type: String): String = when (type) {
    "WATER" -> "Uống 1 ly nước"
    "SLEEP" -> "Chuẩn bị đi ngủ"
    "MEDICATION" -> "Uống thuốc sau ăn"
    "APPOINTMENT" -> "Lịch hẹn sức khỏe"
    else -> "Nhắc lịch sức khỏe"
}

private fun parseTime(value: String): LocalTime = runCatching { LocalTime.parse(value) }.getOrDefault(LocalTime.of(8, 0))
private fun parseDate(value: String): LocalDate? = runCatching { LocalDate.parse(value) }.getOrNull()
private fun appointmentDate(value: String): String = value.substringBefore(' ').takeIf(String::isNotBlank) ?: LocalDate.now().toString()
