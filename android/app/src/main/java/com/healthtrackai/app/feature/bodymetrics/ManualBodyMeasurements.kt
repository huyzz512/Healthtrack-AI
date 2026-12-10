package com.healthtrackai.app.feature.bodymetrics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

fun BodyMetricDto?.manualBodyRecord(): BodyMetricDto? = this?.takeIf { it.sourceType == "USER_INPUT" }
fun bodyMeasurementNumber(value: Double): String = if (value.isFinite()) NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN")).apply { maximumFractionDigits = 2 }.format(value) else "—"
fun bodyMeasurementInput(value: Double?): String = value?.takeIf { it.isFinite() }?.let { BigDecimal.valueOf(it).stripTrailingZeros().toPlainString() }.orEmpty()
fun bodyMeasurementTime(value: String?): String = runCatching {
    Instant.parse(value).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))
}.getOrDefault("—")

@Composable
fun ManualBodyMeasurementsCard(record: BodyMetricDto?, loading: Boolean, error: String?, onOpen: () -> Unit) {
    val metric = record.manualBodyRecord()
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Số đo bạn nhập", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Số đo hiện tại · Bạn tự nhập",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = onOpen) { Text("Nhập số đo") }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val rows = listOf(
                    Triple("Chiều cao", metric?.heightCm, "cm"),
                    Triple("Cân nặng", metric?.weightKg, "kg"),
                    Triple("BMI", metric?.bmi, "kg/m²")
                )
                if (maxWidth < 280.dp || LocalDensity.current.fontScale >= 1.5f) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    rows.forEach { (label, value, unit) ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(label, style = MaterialTheme.typography.bodyMedium)
                            Text(value?.let { "${bodyMeasurementNumber(it)} $unit" } ?: "Chưa nhập", fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    rows.forEach { (label, value, unit) ->
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                value?.let(::bodyMeasurementNumber) ?: "—",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(unit, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (metric != null) Text(
                "Lần đo gần nhất: ${bodyMeasurementTime(metric.measuredAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            else if (!loading && error == null) Text("Bạn chưa nhập số đo. Chọn ‘Nhập số đo’ để bắt đầu.", style = MaterialTheme.typography.bodySmall)
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let {
                Text(
                    "Chưa cập nhật được số đo. ${if(metric != null) "Đang giữ số đã xác nhận gần nhất." else "Hãy thử tải lại."}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
