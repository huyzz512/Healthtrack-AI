package com.healthtrackai.app.ui.components

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.healthtrackai.app.core.network.contract.ContractFormats
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun DatePickerField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    emptyLabel: String = "Chọn ngày",
    error: String? = null,
    maxDate: String? = null,
    allowClear: Boolean = true,
    enabled: Boolean = true,
) {
    val context = LocalContext.current
    val parsed = value.takeIf(String::isNotBlank)?.let(ContractFormats::parseLocalDateOrNull)
    val todayLimit = maxDate?.let(ContractFormats::parseLocalDateOrNull)
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = {
                val initial = parsed ?: todayLimit ?: LocalDate.now()
                DatePickerDialog(
                    context,
                    { _, year, month, day ->
                        onValueChange(LocalDate.of(year, month + 1, day).format(DateTimeFormatter.ISO_LOCAL_DATE))
                    },
                    initial.year,
                    initial.monthValue - 1,
                    initial.dayOfMonth,
                ).apply {
                    if (todayLimit != null) datePicker.maxDate = todayLimit.toEpochDay().let { it * 86_400_000L }
                }.show()
            },
            enabled = enabled,
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Rounded.CalendarMonth, contentDescription = null)
            val displayValue = parsed?.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) ?: value.ifBlank { emptyLabel }
            Text("  $label: $displayValue")
        }
        if (allowClear && value.isNotBlank()) {
            TextButton(onClick = { onValueChange("") }, enabled = enabled) { Text("Xóa") }
        }
    }
    if (error != null) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
}
