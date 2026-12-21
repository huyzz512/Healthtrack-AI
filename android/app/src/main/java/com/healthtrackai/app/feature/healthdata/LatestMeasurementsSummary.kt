package com.healthtrackai.app.feature.healthdata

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
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import com.healthtrackai.app.feature.bodymetrics.*
import com.healthtrackai.app.feature.vitals.VitalSignDto

@Composable
fun LatestMeasurementsSummary(
    state: HealthOverviewState,
    bodyMetric: BodyMetricDto?,
    bodyLoading: Boolean,
    bodyError: String?,
    latestVital: VitalSignDto? = null,
    onOpenBody: () -> Unit,
) {
    val manual = bodyMetric.manualBodyRecord()
    val measurements = listOf(
        Triple("Cân nặng", "weightKg", "kg"),
        Triple("Chiều cao", "heightCm", "cm"),
        Triple("Nhịp tim", "heartRateBpm", "bpm"),
    ).map { (label, key, unit) ->
        if (key != "heartRateBpm") {
            val value = if (key == "weightKg") manual?.weightKg else manual?.heightCm
            return@map MeasurementSummary(label, value?.let(::bodyMeasurementNumber), unit, manual?.measuredAt, manual?.sourceType)
        }
        val row = state.latest.firstOrNull {
            it.summary.text(key) != null || it.summary.text("lastBpm") != null
        }
        val hcValue = row?.summary?.text(key) ?: row?.summary?.text("lastBpm")
        if (hcValue != null) {
            MeasurementSummary(label, hcValue.replace('.', ','), unit, row?.observedAt, row?.source?.sourceType)
        } else {
            val manualHr = latestVital?.heartRateBpm?.let {
                com.healthtrackai.app.core.presentation.formatHealthOneDecimal(it)
            }
            MeasurementSummary(label, manualHr, unit, latestVital?.measuredAt, if (manualHr != null) "USER_INPUT" else null)
        }
    }
    val sources = measurements.mapNotNull { it.sourceType }.distinct()
    val commonSource = sources.singleOrNull()
    val formattedTimes = measurements.map { formatMeasurementTime(it.observedAt) }
    val uniqueNonNullTimes = formattedTimes.filterNotNull().distinct()
    val sharedTime = if (uniqueNonNullTimes.size == 1 && formattedTimes.all { it == null || it == uniqueNonNullTimes.first() }) {
        uniqueNonNullTimes.first()
    } else {
        null
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Số đo gần nhất", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                commonSource?.let {
                    Text(measurementSource(it), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth < 300.dp || LocalDensity.current.fontScale >= 1.35f) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        measurements.forEach { measurement ->
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(measurement.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (sharedTime == null) {
                                        MeasurementTime(measurement, commonSource == null)
                                    }
                                }
                                MeasurementValue(measurement)
                            }
                        }
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        measurements.forEach { measurement ->
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(measurement.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                MeasurementValue(measurement)
                                if (sharedTime == null) {
                                    MeasurementTime(measurement, commonSource == null)
                                }
                            }
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (sharedTime != null) {
                    Text(
                        "Cập nhật: $sharedTime",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                }
                TextButton(
                    onClick = onOpenBody,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text("Nhập số đo")
                }
            }
            if (state.loading || bodyLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (state.error != null) Text("Chưa cập nhật được sinh hiệu. Hãy thử tải lại.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            if (bodyError != null) Text("Chưa cập nhật được số đo bạn nhập; đang giữ số đã xác nhận nếu có.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}

private data class MeasurementSummary(val label: String, val value: String?, val unit: String, val observedAt: String?, val sourceType: String?)

@Composable
private fun MeasurementValue(measurement: MeasurementSummary) {
    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = measurement.value ?: "—",
            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
        Text(
            text = measurement.unit,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 3.dp),
        )
    }
}

private fun formatMeasurementTime(observedAt: String?): String? = runCatching {
    Instant.parse(observedAt).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm · dd/MM/yyyy"))
}.getOrNull()

@Composable
private fun MeasurementTime(measurement: MeasurementSummary, showSource: Boolean) {
    val time = formatMeasurementTime(measurement.observedAt)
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
