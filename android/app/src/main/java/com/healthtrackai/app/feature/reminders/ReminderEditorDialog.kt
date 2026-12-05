package com.healthtrackai.app.feature.reminders

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
@Composable
internal fun ReminderEditorDialog(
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
                ReminderDraftField("Tên nhắc lịch", draft.title, { onDraftChange(draft.copy(title = it)) }, error = error)
                ReminderDraftField("Múi giờ IANA", draft.timezone, { onDraftChange(draft.copy(timezone = it)) }, error = error)
                ReminderDraftField("Ghi chú (không bắt buộc)", draft.notes, { onDraftChange(draft.copy(notes = it)) }, error = error)
                if (draft.type != "APPOINTMENT") {
                    ReminderDraftField("Ngày bắt đầu (yyyy-MM-dd)", draft.startDate, { onDraftChange(draft.copy(startDate = it)) }, error = error)
                    ReminderDraftField("Ngày kết thúc (để trống nếu không giới hạn)", draft.endDate, { onDraftChange(draft.copy(endDate = it)) }, error = error)
                    ReminderDraftField("Ngày lặp · ISO 1-7, phân tách bằng dấu phẩy", draft.weekdays, { onDraftChange(draft.copy(weekdays = it)) }, error = error)
                }
                when (draft.type) {
                    "WATER" -> {
                        ReminderDraftField("Mục tiêu do bạn chọn (ml)", draft.waterTargetMl, { onDraftChange(draft.copy(waterTargetMl = it)) }, KeyboardType.Number, error)
                        ReminderDraftField("Bắt đầu (HH:mm)", draft.waterStartTime, { onDraftChange(draft.copy(waterStartTime = it)) }, error = error)
                        ReminderDraftField("Kết thúc (HH:mm)", draft.waterEndTime, { onDraftChange(draft.copy(waterEndTime = it)) }, error = error)
                        ReminderDraftField("Khoảng cách (phút)", draft.waterIntervalMinutes, { onDraftChange(draft.copy(waterIntervalMinutes = it)) }, KeyboardType.Number, error)
                    }
                    "SLEEP" -> {
                        ReminderDraftField("Giờ đi ngủ (HH:mm)", draft.bedtime, { onDraftChange(draft.copy(bedtime = it)) }, error = error)
                        ReminderDraftField("Giờ thức dậy (HH:mm)", draft.wakeTime, { onDraftChange(draft.copy(wakeTime = it)) }, error = error)
                        ReminderDraftField("Nhắc trước (phút)", draft.sleepLeadMinutes, { onDraftChange(draft.copy(sleepLeadMinutes = it)) }, KeyboardType.Number, error)
                    }
                    "MEDICATION" -> {
                        ReminderDraftField("Tên thuốc", draft.medicationName, { onDraftChange(draft.copy(medicationName = it)) }, error = error)
                        ReminderDraftField("Liều dùng (văn bản do bạn nhập)", draft.dosage, { onDraftChange(draft.copy(dosage = it)) }, error = error)
                        ReminderDraftField("Hướng dẫn (không bắt buộc)", draft.instructions, { onDraftChange(draft.copy(instructions = it)) }, error = error)
                        ReminderDraftField("Giờ uống · HH:mm, phân tách bằng dấu phẩy", draft.medicationTimes, { onDraftChange(draft.copy(medicationTimes = it)) }, error = error)
                    }
                    "APPOINTMENT" -> {
                        ReminderDraftField("Thời gian hẹn (yyyy-MM-dd HH:mm)", draft.appointmentLocalDateTime, { onDraftChange(draft.copy(appointmentLocalDateTime = it)) }, error = error)
                        ReminderDraftField("Cơ sở y tế (không bắt buộc)", draft.appointmentProvider, { onDraftChange(draft.copy(appointmentProvider = it)) }, error = error)
                        ReminderDraftField("Địa điểm (không bắt buộc)", draft.appointmentLocation, { onDraftChange(draft.copy(appointmentLocation = it)) }, error = error)
                        ReminderDraftField("Nhắc trước (phút, 0-1439)", draft.appointmentLeadMinutes, { onDraftChange(draft.copy(appointmentLeadMinutes = it)) }, KeyboardType.Number, error)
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
private fun ReminderDraftField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    keyboardType: KeyboardType = KeyboardType.Text,
    error: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        modifier = Modifier.fillMaxWidth(),
        isError = error != null,
        supportingText = error?.let { message -> { Text(message) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
    )
}

