package com.healthtrackai.app.feature.healthprofile

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import com.healthtrackai.app.core.network.contract.ContractFormats

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HealthProfileScreen(
    state: HealthProfileUiState,
    todayUtc: String,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onDraftChange: (HealthProfileDraft) -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("Hồ sơ sức khỏe") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
                    }
                },
                actions = {
                    TextButton(onClick = onSave, enabled = !state.isSaving && state.profile != null) {
                        if (state.isSaving) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.Save, contentDescription = null)
                            Text("Lưu")
                        }
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).testTag("health-profile-list"),
            contentPadding = PaddingValues(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        Icons.Rounded.HealthAndSafety,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(30.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Thông tin cá nhân", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            state.profile?.let { "Phiên bản hồ sơ ${it.version} · dữ liệu lưu trên máy chủ" }
                                ?: "Thông tin sức khỏe do bạn cung cấp",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (state.errorMessage != null) {
                item { HealthProfileMessageCard(state.errorMessage, isError = true) }
            }
            if (state.statusMessage != null) {
                item { HealthProfileMessageCard(state.statusMessage, isError = false) }
            }
            if (state.isLoading && state.profile == null) {
                item {
                    Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) {
                        CircularProgressIndicator()
                    }
                }
            } else if (state.profile == null) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Không tải được hồ sơ sức khỏe từ máy chủ.")
                        Button(onClick = onRetry) { Text("Thử lại") }
                    }
                }
            } else {
                state.draft?.let { draft ->
                    item {
                        PersonalProfileCard(
                            draft = draft,
                            onDraftChange = onDraftChange,
                            onChooseBirthDate = {
                                showBirthDatePicker(context, draft.birthDate) { date ->
                                    onDraftChange(draft.copy(birthDate = date))
                                }
                            },
                        )
                    }
                    item {
                        NamedEntriesCard(
                            title = "Dị ứng",
                            description = "Các mục khai báo do bạn nhập.",
                            entries = draft.allergies,
                            onAdd = {
                                onDraftChange(draft.copy(allergies = draft.allergies + HealthProfileEntryDraft()))
                            },
                            onUpdate = { key, entry ->
                                onDraftChange(draft.copy(allergies = draft.allergies.map { if (it.key == key) entry else it }))
                            },
                            onRemove = { key ->
                                onDraftChange(draft.copy(allergies = draft.allergies.filterNot { it.key == key }))
                            },
                            enabled = draft.allergies.size < MAX_PROFILE_ENTRIES,
                        )
                    }
                    item {
                        NamedEntriesCard(
                            title = "Tiền sử sức khỏe",
                            description = "Thêm thông tin bạn muốn lưu trong hồ sơ.",
                            entries = draft.medicalHistory,
                            onAdd = {
                                onDraftChange(draft.copy(medicalHistory = draft.medicalHistory + HealthProfileEntryDraft()))
                            },
                            onUpdate = { key, entry ->
                                onDraftChange(draft.copy(medicalHistory = draft.medicalHistory.map { if (it.key == key) entry else it }))
                            },
                            onRemove = { key ->
                                onDraftChange(draft.copy(medicalHistory = draft.medicalHistory.filterNot { it.key == key }))
                            },
                            enabled = draft.medicalHistory.size < MAX_PROFILE_ENTRIES,
                        )
                    }
                    item {
                        MedicationsCard(
                            entries = draft.currentMedications,
                            onAdd = {
                                onDraftChange(
                                    draft.copy(currentMedications = draft.currentMedications + HealthProfileMedicationDraft()),
                                )
                            },
                            onUpdate = { key, entry ->
                                onDraftChange(
                                    draft.copy(
                                        currentMedications = draft.currentMedications.map { if (it.key == key) entry else it },
                                    ),
                                )
                            },
                            onRemove = { key ->
                                onDraftChange(
                                    draft.copy(currentMedications = draft.currentMedications.filterNot { it.key == key }),
                                )
                            },
                            enabled = draft.currentMedications.size < MAX_PROFILE_ENTRIES,
                        )
                    }
                    item {
                        HealthProfileSectionCard(
                            title = "Ghi chú",
                            description = "Tối đa 1.000 ký tự Unicode.",
                        ) {
                            OutlinedTextField(
                                value = draft.notes,
                                onValueChange = { onDraftChange(draft.copy(notes = it)) },
                                label = { Text("Ghi chú hồ sơ") },
                                placeholder = { Text("Thông tin bổ sung (không bắt buộc)") },
                                modifier = Modifier.fillMaxWidth(),
                                minLines = 3,
                                maxLines = 5,
                            )
                        }
                    }
                    item {
                        Text(
                            "Thông tin này do bạn tự khai báo, không phải xác nhận hoặc chẩn đoán y khoa.",
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonalProfileCard(
    draft: HealthProfileDraft,
    onDraftChange: (HealthProfileDraft) -> Unit,
    onChooseBirthDate: () -> Unit,
) {
    HealthProfileSectionCard(title = "Thông tin cơ bản", description = "Ngày sinh, giới tính và nhóm máu") {
        OutlinedButton(onClick = onChooseBirthDate, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.CalendarMonth, contentDescription = null)
            Text(
                draft.birthDate.ifBlank { "Chọn ngày sinh" },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (draft.birthDate.isNotBlank()) {
            TextButton(
                onClick = { onDraftChange(draft.copy(birthDate = "")) },
                modifier = Modifier.align(Alignment.End),
            ) {
                Text("Xóa ngày sinh")
            }
        }
        SexDropdown(draft = draft, onDraftChange = onDraftChange)
        OutlinedTextField(
            value = draft.bloodType,
            onValueChange = { onDraftChange(draft.copy(bloodType = it)) },
            label = { Text("Nhóm máu") },
            placeholder = { Text("Chưa ghi nhận") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SexDropdown(draft: HealthProfileDraft, onDraftChange: (HealthProfileDraft) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val sex = HealthSex.fromWire(draft.sexWireValue)
    Column {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Giới tính: ${sex.displayName()}", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            HealthSex.entries.filter { it != HealthSex.UNKNOWN }.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.displayName()) },
                    onClick = {
                        onDraftChange(draft.copy(sexWireValue = option.wireValue.orEmpty(), sexChanged = true))
                        expanded = false
                    },
                )
            }
        }
        if (sex == HealthSex.UNKNOWN) {
            Text(
                "Giá trị hiện tại chưa được hỗ trợ; hồ sơ sẽ giữ nguyên nếu bạn không chọn lại.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun NamedEntriesCard(
    title: String,
    description: String,
    entries: List<HealthProfileEntryDraft>,
    onAdd: () -> Unit,
    onUpdate: (String, HealthProfileEntryDraft) -> Unit,
    onRemove: (String) -> Unit,
    enabled: Boolean,
) {
    HealthProfileSectionCard(title = title, description = description) {
        entries.forEach { entry ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Mục ${entries.indexOf(entry) + 1}", modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                        IconButton(onClick = { onRemove(entry.key) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Xóa mục")
                        }
                    }
                    OutlinedTextField(
                        value = entry.name,
                        onValueChange = { onUpdate(entry.key, entry.copy(name = it)) },
                        label = { Text("Tên mục") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = entry.notes,
                        onValueChange = { onUpdate(entry.key, entry.copy(notes = it)) },
                        label = { Text("Ghi chú (không bắt buộc)") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 3,
                    )
                }
            }
        }
        TextButton(onClick = onAdd, enabled = enabled, modifier = Modifier.align(Alignment.Start)) {
            Icon(Icons.Rounded.Add, contentDescription = null)
            Text(if (enabled) "Thêm mục" else "Đã đủ 50 mục")
        }
        Text("Tên tối đa 150 ký tự; ghi chú tối đa 1.000 ký tự.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun MedicationsCard(
    entries: List<HealthProfileMedicationDraft>,
    onAdd: () -> Unit,
    onUpdate: (String, HealthProfileMedicationDraft) -> Unit,
    onRemove: (String) -> Unit,
    enabled: Boolean,
) {
    HealthProfileSectionCard(
        title = "Thuốc đang sử dụng",
        description = "Ngày dùng nhập theo định dạng YYYY-MM-DD; có thể để trống.",
    ) {
        entries.forEachIndexed { index, medication ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Thuốc ${index + 1}", modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                        IconButton(onClick = { onRemove(medication.key) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Xóa thuốc")
                        }
                    }
                    OutlinedTextField(
                        value = medication.name,
                        onValueChange = { onUpdate(medication.key, medication.copy(name = it)) },
                        label = { Text("Tên thuốc") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = medication.notes,
                        onValueChange = { onUpdate(medication.key, medication.copy(notes = it)) },
                        label = { Text("Ghi chú (không bắt buộc)") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 3,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = medication.startDate,
                            onValueChange = { onUpdate(medication.key, medication.copy(startDate = it)) },
                            label = { Text("Ngày bắt đầu") },
                            placeholder = { Text("YYYY-MM-DD") },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                        )
                        OutlinedTextField(
                            value = medication.endDate,
                            onValueChange = { onUpdate(medication.key, medication.copy(endDate = it)) },
                            label = { Text("Ngày kết thúc") },
                            placeholder = { Text("YYYY-MM-DD") },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                        )
                    }
                }
            }
        }
        TextButton(onClick = onAdd, enabled = enabled, modifier = Modifier.align(Alignment.Start)) {
            Icon(Icons.Rounded.Add, contentDescription = null)
            Text(if (enabled) "Thêm thuốc" else "Đã đủ 50 mục")
        }
    }
}

@Composable
private fun HealthProfileSectionCard(
    title: String,
    description: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            content()
        }
    }
}

@Composable
private fun HealthProfileMessageCard(message: String, isError: Boolean) {
    val background = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer
    val foreground = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = background),
        shape = RoundedCornerShape(14.dp),
    ) {
        Text(message, modifier = Modifier.padding(14.dp), color = foreground, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun showBirthDatePicker(context: android.content.Context, currentValue: String, onSelected: (String) -> Unit) {
    val current = currentValue.takeIf(String::isNotBlank)?.let(ContractFormats::parseLocalDateOrNull) ?: LocalDate.now()
    DatePickerDialog(
        context,
        { _, year, month, day ->
            onSelected(LocalDate.of(year, month + 1, day).format(DateTimeFormatter.ISO_LOCAL_DATE))
        },
        current.year,
        current.monthValue - 1,
        current.dayOfMonth,
    ).show()
}

private fun HealthSex.displayName(): String = when (this) {
    HealthSex.FEMALE -> "Nữ"
    HealthSex.MALE -> "Nam"
    HealthSex.OTHER -> "Khác"
    HealthSex.UNSPECIFIED -> "Chưa xác định"
    HealthSex.UNKNOWN -> "Giá trị chưa được hỗ trợ"
}

private const val MAX_PROFILE_ENTRIES = 50
