package com.healthtrackai.app.feature.analytics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class CorrelationInsight(
    val id: String,
    val title: String,
    val detail: String,
    val sampleDays: Int,
    val kind: String, // "BASELINE" or "CORRELATION"
)

/**
 * Derives cautious, sample-backed personal baseline shifts and cross-metric co-occurrence patterns
 * strictly from real server analytics buckets. Never claims medical causation.
 */
fun computeAnalyticsInsights(analyticsResult: JsonObject?): List<CorrelationInsight> {
    if (analyticsResult == null) return emptyList()
    val sections = runCatching { analyticsResult["sections"]?.jsonArray }.getOrNull().orEmpty()
        .mapNotNull { runCatching { it.jsonObject }.getOrNull() }
    if (sections.isEmpty()) return emptyList()

    val seriesByMetric = mutableMapOf<String, Map<String, Double>>()
    val moodByDate = mutableMapOf<String, String>()

    sections.forEach { section ->
        val seriesList = runCatching { section["series"]?.jsonArray }.getOrNull().orEmpty()
            .mapNotNull { runCatching { it.jsonObject }.getOrNull() }
        seriesList.forEach { series ->
            val metric = series["metric"]?.jsonPrimitive?.contentOrNull ?: return@forEach
            val buckets = runCatching { series["buckets"]?.jsonArray }.getOrNull().orEmpty()
                .mapNotNull { runCatching { it.jsonObject }.getOrNull() }
            val values = linkedMapOf<String, Double>()
            buckets.forEach { bucket ->
                val date = bucket["date"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                val state = bucket["state"]?.jsonPrimitive?.contentOrNull
                if (state == "AVAILABLE") {
                    bucket["value"]?.jsonPrimitive?.doubleOrNull?.let { values[date] = it }
                    bucket["latestMood"]?.jsonPrimitive?.contentOrNull?.let { moodByDate[date] = it }
                }
            }
            if (values.isNotEmpty()) {
                seriesByMetric[metric] = values
            }
        }
    }

    val insights = mutableListOf<CorrelationInsight>()

    // 1. Personal Baseline Shift (3 consecutive recent days deviating from user's own period mean)
    val baselineSpecs = listOf(
        Triple("heartRateBpm", "Nhịp tim nghỉ", "bpm"),
        Triple("systolicMmHg", "Huyết áp tâm thu", "mmHg"),
        Triple("elapsedMinutes", "Thời lượng ngủ", "phút"),
    )
    baselineSpecs.forEach { (metric, label, unit) ->
        val map = seriesByMetric[metric] ?: return@forEach
        if (map.size < 7) return@forEach
        val ordered = map.entries.sortedBy { it.key }.map { it.value }
        val baselineSlice = ordered.dropLast(3)
        val recentSlice = ordered.takeLast(3)
        val mean = baselineSlice.average()
        val variance = baselineSlice.map { (it - mean) * (it - mean) }.average()
        val stdDev = sqrt(variance).coerceAtLeast(if (metric == "elapsedMinutes") 20.0 else 3.0)
        val recentMean = recentSlice.average()
        val delta = recentMean - mean
        val allAbove = recentSlice.all { it > mean + stdDev * 0.7 }
        val allBelow = recentSlice.all { it < mean - stdDev * 0.7 }
        if (allAbove || allBelow) {
            val direction = if (delta > 0) "cao hơn" else "thấp hơn"
            insights += CorrelationInsight(
                id = "baseline-$metric",
                title = "$label 3 ngày gần đây $direction đường nền cá nhân",
                detail = "Trung bình 3 ngày gần nhất đạt ${recentMean.roundToInt()} $unit so với mức nền ${mean.roundToInt()} $unit của bạn (chênh ${if (delta > 0) "+" else ""}${delta.roundToInt()} $unit, n = ${map.size} ngày). Nên theo dõi thêm và nghỉ ngơi hợp lý.",
                sampleDays = map.size,
                kind = "BASELINE",
            )
        }
    }

    // 2. Cross-Metric Co-occurrence: Sleep (< 6h) vs Resting Heart Rate
    val sleepMap = seriesByMetric["elapsedMinutes"]
    val hrMap = seriesByMetric["heartRateBpm"]
    if (sleepMap != null && hrMap != null) {
        val overlap = sleepMap.keys.intersect(hrMap.keys)
        val shortSleepHr = overlap.filter { (sleepMap[it] ?: 0.0) < 360.0 }.mapNotNull { hrMap[it] }
        val normalSleepHr = overlap.filter { (sleepMap[it] ?: 0.0) >= 360.0 }.mapNotNull { hrMap[it] }
        if (overlap.size >= 5 && shortSleepHr.size >= 2 && normalSleepHr.size >= 2) {
            val diff = shortSleepHr.average() - normalSleepHr.average()
            if (abs(diff) >= 3.0) {
                val direction = if (diff > 0) "cao hơn" else "thấp hơn"
                insights += CorrelationInsight(
                    id = "corr-sleep-hr",
                    title = "Ngày ngủ dưới 6 giờ thường đi kèm nhịp tim $direction",
                    detail = "Trong ${overlap.size} ngày có đủ dữ liệu, ngày ngủ < 6 giờ có nhịp tim trung bình ${shortSleepHr.average().roundToInt()} bpm so với ${normalSleepHr.average().roundToInt()} bpm ở ngày ngủ đủ (${if (diff > 0) "+" else ""}${diff.roundToInt()} bpm).",
                    sampleDays = overlap.size,
                    kind = "CORRELATION",
                )
            }
        }
    }

    // 3. Cross-Metric Co-occurrence: Sleep (< 6h) vs Mood
    if (sleepMap != null && moodByDate.isNotEmpty()) {
        val overlap = sleepMap.keys.intersect(moodByDate.keys)
        val lowMoods = setOf("SAD", "STRESSED", "ANXIOUS", "TIRED", "ANGRY")
        val shortDays = overlap.filter { (sleepMap[it] ?: 0.0) < 360.0 }
        val normalDays = overlap.filter { (sleepMap[it] ?: 0.0) >= 360.0 }
        if (overlap.size >= 5 && shortDays.size >= 2 && normalDays.size >= 2) {
            val shortLowRate = shortDays.count { moodByDate[it] in lowMoods }.toDouble() / shortDays.size
            val normalLowRate = normalDays.count { moodByDate[it] in lowMoods }.toDouble() / normalDays.size
            if (shortLowRate - normalLowRate >= 0.25) {
                insights += CorrelationInsight(
                    id = "corr-sleep-mood",
                    title = "Ngủ ít thường đi kèm tâm trạng kém tích cực hơn",
                    detail = "Trong ${overlap.size} ngày theo dõi, ${(shortLowRate * 100).roundToInt()}% ngày ngủ < 6 giờ ghi nhận tâm trạng mệt/căng thẳng so với ${(normalLowRate * 100).roundToInt()}% ở ngày ngủ đủ giấc.",
                    sampleDays = overlap.size,
                    kind = "CORRELATION",
                )
            }
        }
    }

    // 4. Cross-Metric Co-occurrence: Activity (steps/duration) vs Mood
    val activityMap = seriesByMetric["steps"] ?: seriesByMetric["durationMinutes"]
    if (activityMap != null && moodByDate.isNotEmpty()) {
        val overlap = activityMap.keys.intersect(moodByDate.keys)
        val positiveMoods = setOf("HAPPY", "CALM", "ENERGETIC", "GRATEFUL")
        if (overlap.size >= 5) {
            val median = overlap.mapNotNull { activityMap[it] }.sorted().let { it[it.size / 2] }
            val activeDays = overlap.filter { (activityMap[it] ?: 0.0) >= median && (activityMap[it] ?: 0.0) > 0.0 }
            val quietDays = overlap.filter { (activityMap[it] ?: 0.0) < median }
            if (activeDays.size >= 2 && quietDays.size >= 2) {
                val activePos = activeDays.count { moodByDate[it] in positiveMoods }.toDouble() / activeDays.size
                val quietPos = quietDays.count { moodByDate[it] in positiveMoods }.toDouble() / quietDays.size
                if (activePos - quietPos >= 0.2) {
                    insights += CorrelationInsight(
                        id = "corr-activity-mood",
                        title = "Ngày vận động nhiều thường đi kèm tâm trạng tốt hơn",
                        detail = "Trong ${overlap.size} ngày ghi nhận, ${(activePos * 100).roundToInt()}% ngày vận động trên mức trung vị đi kèm tâm trạng tích cực so với ${(quietPos * 100).roundToInt()}% ngày ít vận động.",
                        sampleDays = overlap.size,
                        kind = "CORRELATION",
                    )
                }
            }
        }
    }

    return insights.take(3)
}

@Composable
fun CorrelationInsightsCard(
    insights: List<CorrelationInsight>,
    modifier: Modifier = Modifier,
) {
    if (insights.isEmpty()) return
    var showInfo by remember { mutableStateOf(false) }
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Rounded.AutoGraph, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    "Xu hướng đáng chú ý",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { showInfo = true }) {
                    Icon(Icons.Outlined.Info, contentDescription = "Thông tin tham khảo", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
            insights.forEach { insight ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (insight.kind == "BASELINE") MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(insight.title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                        Text(insight.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    if (showInfo) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            title = { Text("Xu hướng đáng chú ý") },
            text = {
                Text(
                    "Phát hiện xu hướng thường đi kèm từ dữ liệu thực của bạn. Nội dung chỉ mang tính tham khảo, không phải kết luận hay chẩn đoán y khoa.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = { showInfo = false }) { Text("Đã hiểu") }
            },
        )
    }
}
