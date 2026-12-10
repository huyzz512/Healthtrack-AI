package com.healthtrackai.app.feature.healthdata

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import com.healthtrackai.app.feature.bodymetrics.*

@Composable
fun LatestMeasurementsSummary(state: HealthOverviewState, bodyMetric: BodyMetricDto?, bodyLoading: Boolean, bodyError: String?, onOpenBody: () -> Unit) {
    val manual = bodyMetric.manualBodyRecord()
    val measurements = listOf(
        Triple("Cân nặng", "weightKg", "kg"),
        Triple("Chiều cao", "heightCm", "cm"),
        Triple("Nhịp tim", "heartRateBpm", "bpm"),
    ).map { (label, key, unit) ->
        if(key != "heartRateBpm") {
            val value = if(key == "weightKg") manual?.weightKg else manual?.heightCm
            return@map MeasurementSummary(label, value?.let(::bodyMeasurementNumber), unit, manual?.measuredAt, manual?.sourceType)
        }
        val row = state.latest.firstOrNull {
            it.summary.text(key) != null || key == "heartRateBpm" && it.summary.text("lastBpm") != null
        }
        val value = row?.summary?.text(key) ?: if (key == "heartRateBpm") row?.summary?.text("lastBpm") else null
        MeasurementSummary(label, value?.replace('.', ','), unit, row?.observedAt, row?.source?.sourceType)
    }
    val sources = measurements.mapNotNull { it.sourceType }.distinct()
    val commonSource = sources.singleOrNull()
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Số đo gần nhất", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                commonSource?.let { Text(measurementSource(it), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth < 280.dp || LocalDensity.current.fontScale >= 1.5f) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        measurements.forEach { measurement ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(measurement.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    MeasurementTime(measurement, commonSource == null)
                                }
                                MeasurementValue(measurement)
                            }
                        }
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        measurements.forEach { measurement ->
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(measurement.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                MeasurementValue(measurement)
                                MeasurementTime(measurement, commonSource == null)
                            }
                        }
                    }
                }
            }
            TextButton(onClick = onOpenBody) { Text("Nhập số đo") }
            if (state.loading || bodyLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (state.error != null) Text("Chưa cập nhật được sinh hiệu. Hãy thử tải lại.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            if (bodyError != null) Text("Chưa cập nhật được số đo bạn nhập; đang giữ số đã xác nhận nếu có.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}

private data class MeasurementSummary(val label: String, val value: String?, val unit: String, val observedAt: String?, val sourceType: String?)

@Composable
private fun MeasurementValue(measurement: MeasurementSummary) {
    Column {
        Text(measurement.value ?: "—", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text(measurement.unit, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun MeasurementTime(measurement: MeasurementSummary, showSource: Boolean) {
    val time = runCatching {
        Instant.parse(measurement.observedAt).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))
    }.getOrNull()
    Text(time ?: "Chưa có số đo", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (showSource) measurement.sourceType?.let {
        Text(measurementSource(it), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun measurementSource(source: String): String = when (source) {
    "HEALTH_CONNECT" -> "Health Connect"
    "USER_INPUT" -> "Bạn tự nhập"
    else -> "Nguồn khác"
}
