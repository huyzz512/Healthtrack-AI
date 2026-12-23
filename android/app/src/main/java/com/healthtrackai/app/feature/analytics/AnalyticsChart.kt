package com.healthtrackai.app.feature.analytics

import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.Icons
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import com.healthtrackai.app.ui.components.HealthEmptyState
import com.healthtrackai.app.core.presentation.formatHealthDate
import com.healthtrackai.app.core.presentation.formatHealthDecimal
import com.healthtrackai.app.core.presentation.formatHealthNumber
import com.healthtrackai.app.core.presentation.formatHealthOneDecimal
import com.healthtrackai.app.core.presentation.formatHealthPercent

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import java.time.LocalDate
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.healthtrackai.app.R
import kotlinx.serialization.json.*
import java.math.BigDecimal
import java.math.RoundingMode

data class AnalyticsPoint(val date: String, val value: Double?, val display: String, val state: String)

data class PeriodComparison(
    val observedCount: Int,
    val totalCount: Int,
    val minValue: Double,
    val maxValue: Double,
    val firstHalfAverage: Double,
    val secondHalfAverage: Double,
    val deltaPercent: Double?,
)

/**
 * Pure descriptive comparison across observed values only (never interpolates missing days).
 * Requires at least 4 observed points to compare first half vs second half meaningfully.
 */
fun computePeriodComparison(points: List<AnalyticsPoint>): PeriodComparison? {
    val observed = points.mapNotNull { it.value }
    if (observed.size < 4) return null
    val split = observed.size / 2
    val firstHalf = observed.take(split)
    val secondHalf = observed.drop(split)
    val firstAvg = firstHalf.average()
    val secondAvg = secondHalf.average()
    val deltaPercent = if (kotlin.math.abs(firstAvg) > 1e-9) {
        ((secondAvg - firstAvg) / kotlin.math.abs(firstAvg)) * 100.0
    } else {
        null
    }
    return PeriodComparison(
        observedCount = observed.size,
        totalCount = points.size,
        minValue = observed.min(),
        maxValue = observed.max(),
        firstHalfAverage = firstAvg,
        secondHalfAverage = secondAvg,
        deltaPercent = deltaPercent,
    )
}

/** Values remain absent for unavailable states; exact fractions are rounded only for display. */
fun analyticsDecimal(value: JsonObject): String? {
    if (value.text("state") !in setOf("AVAILABLE", "PARTIAL")) return null
    val exact = value["exactValue"] as? JsonObject
    val number = if (exact != null) runCatching {
        BigDecimal(requireNotNull(exact.text("numerator"))).divide(BigDecimal(requireNotNull(exact.text("denominator"))), 2, RoundingMode.HALF_UP)
    }.getOrNull() else value.text("value")?.toBigDecimalOrNull()?.setScale(2, RoundingMode.HALF_UP)
    return number?.toPlainString()
}

fun analyticsPoints(series: JsonObject): List<AnalyticsPoint> = series.objects("buckets").map { bucket ->
    val text = analyticsDecimal(bucket)
    AnalyticsPoint(bucket.text("date").orEmpty(), text?.toDoubleOrNull()?.takeIf { it.isFinite() }, text ?: "—", bucket.text("state").orEmpty())
}

private fun formatChartValue(value: Double, unit: String): String {
    val integerUnits = setOf("kcal", "mmHg", "bpm", "bước", "phút", "buổi", "m", "lần")
    return if (unit in integerUnits) {
        formatHealthPercent(value)
    } else {
        formatHealthOneDecimal(value)
    }
}

private fun formatChartDecimalText(raw: String?, unit: String): String {
    val parsed = raw?.toDoubleOrNull() ?: return raw ?: "—"
    return formatChartValue(parsed, unit)
}

private fun formatDeltaPercent(pct: Double): String {
    val absPct = kotlin.math.abs(pct)
    val sign = if (pct > 0.05) "+" else if (pct < -0.05) "-" else ""
    val mag = when {
        absPct < 0.05 -> "0"
        absPct < 1.0 -> formatHealthOneDecimal(absPct)
        else -> formatHealthPercent(absPct)
    }
    return "$sign$mag%"
}

private fun formatDeltaArrowPercent(pct: Double): String {
    val absPct = kotlin.math.abs(pct)
    val arrow = when {
        pct > 0.05 -> "↑ "
        pct < -0.05 -> "↓ "
        else -> ""
    }
    val mag = when {
        absPct < 0.05 -> "0"
        absPct < 1.0 -> formatHealthOneDecimal(absPct)
        else -> formatHealthPercent(absPct)
    }
    return "$arrow$mag%"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnalyticsSeries(series: JsonObject, section: String, summaryOnly: Boolean = false) {
    val title = analyticsLabel(series.text("metric").orEmpty())
    val unit = analyticsUnit(series.text("unit").orEmpty())
    val summary = series["summary"] as? JsonObject
    val buckets = series.objects("buckets")
    val counts = summary?.get("counts") as? JsonObject
    if (section == "MOOD") {
        val labels = (counts?.keys.orEmpty() + buckets.flatMap { (it["counts"] as? JsonObject)?.keys.orEmpty() }).toSet()
        if (labels.isEmpty()) {
            Text(stringResource(R.string.analysis_no_data), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return
        }
        if (summaryOnly) {
            val moodCounts = labels.map { mood ->
                mood to ((counts?.get(mood) as? JsonPrimitive)?.intOrNull ?: 0)
            }.sortedByDescending { it.second }
            val totalCheckins = moodCounts.sumOf { it.second }
            val maxCount = moodCounts.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (totalCheckins > 0) {
                    Text(
                        text = "$totalCheckins lượt ghi nhận",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                moodCounts.forEach { (mood, count) ->
                    val label = analyticsLabel(mood)
                    val isZero = count <= 0
                    val valueColor = if (isZero) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f) else MaterialTheme.colorScheme.primary
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isZero) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "$count lần",
                                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                fontWeight = if (isZero) FontWeight.Normal else FontWeight.Bold,
                                color = valueColor,
                            )
                        }
                        if (!isZero) {
                            LinearProgressIndicator(
                                progress = { (count.toFloat() / maxCount).coerceIn(0.08f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(5.dp),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                drawStopIndicator = {},
                            )
                        }
                    }
                }
            }
        } else {
            labels.forEachIndexed { idx, mood ->
                if (idx > 0) Spacer(Modifier.height(4.dp))
                val points = buckets.map { bucket ->
                    val count = ((bucket["counts"] as? JsonObject)?.get(mood) as? JsonPrimitive)?.intOrNull
                    val available = bucket.text("state") in setOf("AVAILABLE", "PARTIAL")
                    AnalyticsPoint(
                        bucket.text("date").orEmpty(),
                        if (available) count?.toDouble() else null,
                        if (available) count?.toString() ?: "—" else "—",
                        bucket.text("state").orEmpty(),
                    )
                }
                val label = analyticsLabel(mood)
                val countText = (counts?.get(mood) as? JsonPrimitive)?.contentOrNull ?: "—"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "$countText lần",
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                AnalyticsChart(points, label, "lần", bars = true)
            }
        }
    } else {
        val summaryRaw = summary?.let(::analyticsDecimal)
        val summaryDisplay = formatChartDecimalText(summaryRaw, unit)
        val source = series["source"] as? JsonObject
        val sourceLabel = source?.text("sourceType")?.let {
            listOfNotNull(analyticsLabel(it), source.text("sourceApp")).joinToString(" · ")
        }
        val points = remember(series) { analyticsPoints(series) }
        val comparison = remember(points) { computePeriodComparison(points) }

        if (summaryOnly) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        sourceLabel?.let {
                            Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = summaryDisplay,
                            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (unit.isNotBlank()) {
                            Text(
                                text = unit,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 2.dp),
                            )
                        }
                    }
                }
                comparison?.let { stats ->
                    val deltaText = stats.deltaPercent?.let(::formatDeltaArrowPercent)?.let { " · $it" }.orEmpty()
                    val summaryLine = if (section == "NUTRITION") {
                        "Tổng ${stats.observedCount}/${stats.totalCount} ngày · ${formatChartValue(stats.minValue, unit)}–${formatChartValue(stats.maxValue, unit)}/ngày$deltaText"
                    } else {
                        "${stats.observedCount}/${stats.totalCount} ngày · ${formatChartValue(stats.minValue, unit)}–${formatChartValue(stats.maxValue, unit)} $unit$deltaText"
                    }
                    Text(
                        text = summaryLine,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (section != "NUTRITION") {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = summaryDisplay,
                            style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (unit.isNotBlank()) {
                            Text(
                                text = unit,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 3.dp),
                            )
                        }
                    }
                    sourceLabel?.let { badge ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Text(
                                text = badge,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
                if (series.text("state") != "AVAILABLE") {
                    Text(
                        analyticsLabel(series.text("state").orEmpty()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            AnalyticsChart(points, title, unit, bars = section in setOf("NUTRITION", "ACTIVITY", "SLEEP"))
        }
    }
}

/** Each segment contains observed, consecutive calendar days; missing/invalid dates never bridge. */
fun analyticsLineSegments(points: List<AnalyticsPoint>): List<List<Int>> {
    val segments = mutableListOf<MutableList<Int>>()
    points.forEachIndexed { index, point ->
        if (point.value == null) return@forEachIndexed
        val previous = segments.lastOrNull()?.lastOrNull()
        val consecutive = previous != null && previous == index - 1 && runCatching {
            LocalDate.parse(points[previous].date).plusDays(1) == LocalDate.parse(point.date)
        }.getOrDefault(false)
        if (consecutive) segments.last().add(index) else segments.add(mutableListOf(index))
    }
    return segments
}

internal fun chartTickIndices(count: Int): List<Int> = when {
    count <= 0 -> emptyList()
    count <= 2 -> (0 until count).toList()
    else -> listOf(0, (count - 1) / 2, count - 1).distinct()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnalyticsChart(points: List<AnalyticsPoint>, title: String, unit: String, bars: Boolean) {
    var selected by remember(points) { mutableIntStateOf((points.size - 1).coerceAtLeast(0)) }
    val primary = MaterialTheme.colorScheme.primary
    val surfaceColor = MaterialTheme.colorScheme.surface
    val grid = MaterialTheme.colorScheme.outlineVariant
    val haptic = LocalHapticFeedback.current
    val baseDescription = stringResource(R.string.analysis_chart_description, title)
    val values = points.mapNotNull { it.value }
    if (points.isEmpty() || values.isEmpty()) {
        HealthEmptyState(Icons.Rounded.BarChart, stringResource(R.string.health_empty_analysis), stringResource(R.string.health_empty_analysis_hint))
        return
    }
    val comparison = remember(points) { computePeriodComparison(points) }
    val hasMissingDays = remember(points) { points.any { it.value == null } }
    var showMissingInfo by remember { mutableStateOf(false) }
    // Reset only the visual reveal when the dataset changes, never interpolate missing values.
    val reveal = key(points, bars) {
        var visible by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { visible = true }
        val fraction by animateFloatAsState(
            targetValue = if (visible) 1f else 0f,
            animationSpec = tween(280, easing = FastOutSlowInEasing),
            label = "analytics-data-reveal",
        )
        fraction
    }
    val segments = remember(points) { analyticsLineSegments(points) }
    val minimum = if (bars) minOf(0.0, values.min()) else values.min()
    val maximum = values.max()
    val spread = (maximum - minimum).takeIf { it > 0 } ?: maxOf(kotlin.math.abs(maximum) * 0.1, 1.0)
    val bottom = if (bars) minimum else minimum - spread * 0.1
    val top = maximum + spread * 0.1
    val point = points[selected]
    val pointDisplayValue = formatChartDecimalText(point.display, unit)
    val selectedDateText = formatHealthDate(point.date) ?: point.date
    val selectedText = "$selectedDateText · $pointDisplayValue $unit" +
        if (point.state != "AVAILABLE" && point.value != null) " · ${analyticsLabel(point.state)}" else ""
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "${formatChartValue(bottom, unit)} $unit",
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            "${formatChartValue(top, unit)} $unit",
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Canvas(Modifier.fillMaxWidth().height(160.dp)
        .semantics { contentDescription = "$baseDescription. Đang chọn: $selectedText" }
        .pointerInput(points) {
            detectTapGestures { tap ->
                val next = ((tap.x / size.width) * points.size).toInt().coerceIn(points.indices)
                if (next != selected) {
                    selected = next
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }
        }
        .pointerInput(points) {
            detectHorizontalDragGestures { change, _ ->
                change.consume()
                val next = ((change.position.x / size.width) * points.size).toInt().coerceIn(points.indices)
                if (next != selected) {
                    selected = next
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }
        }) {
        val step = size.width / points.size
        fun x(index: Int) = step * (index + 0.5f)
        fun y(value: Double) = (size.height * (1 - (value - bottom) / (top - bottom))).toFloat()
        repeat(4) { line ->
            val yy = size.height * line / 3
            drawLine(grid, Offset(0f, yy), Offset(size.width, yy), 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
        }
        drawRoundRect(primary.copy(alpha = 0.08f), Offset(x(selected) - step * 0.46f, 0f), Size(step * 0.92f, size.height), CornerRadius(6.dp.toPx()))
        drawLine(primary.copy(alpha = 0.4f), Offset(x(selected), 0f), Offset(x(selected), size.height), 2.dp.toPx())
        if (bars) {
            points.forEachIndexed { index, item ->
                item.value?.let { value ->
                    val baseline = y(0.0)
                    val animatedY = baseline + (y(value) - baseline) * reveal
                    val left = x(index) - step * 0.32f
                    val barTop = minOf(animatedY, baseline)
                    val height = kotlin.math.abs(baseline - animatedY).coerceAtLeast(1.dp.toPx() * reveal)
                    val width = step * 0.64f
                    val radius = minOf(5.dp.toPx(), width / 2, height / 2)
                    // Extend below the clip to retain square baseline corners.
                    clipRect(left = left, top = barTop, right = left + width, bottom = barTop + height) {
                        drawRoundRect(primary.copy(alpha = if (index == selected) 1f else 0.55f),
                            Offset(left, barTop), Size(width, height + radius), CornerRadius(radius))
                    }
                }
            }
        } else {
            clipRect(right = size.width * reveal) {
                segments.forEach { segment ->
                    if (segment.size > 1) {
                        val line = Path().apply {
                            moveTo(x(segment.first()), y(requireNotNull(points[segment.first()].value)))
                            segment.drop(1).forEach { index -> lineTo(x(index), y(requireNotNull(points[index].value))) }
                        }
                        val area = Path().apply {
                            addPath(line)
                            lineTo(x(segment.last()), size.height)
                            lineTo(x(segment.first()), size.height)
                            close()
                        }
                        drawPath(area, Brush.verticalGradient(listOf(primary.copy(alpha = 0.18f), primary.copy(alpha = 0.01f))))
                        drawPath(line, primary, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
                points.forEachIndexed { index, item ->
                    item.value?.let { value ->
                        val center = Offset(x(index), y(value))
                        if (index == selected) {
                            drawCircle(primary.copy(alpha = 0.18f), 10.dp.toPx(), center)
                            drawCircle(surfaceColor, 6.dp.toPx(), center)
                        }
                        drawCircle(primary, if (index == selected) 4.dp.toPx() else 3.dp.toPx(), center)
                    }
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        chartTickIndices(points.size).forEach { index ->
            Text(
                formatHealthDate(points[index].date)?.take(5) ?: points[index].date,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = if (index == selected) primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(
                onClick = { selected--; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
                enabled = selected > 0,
            ) {
                Icon(Icons.Rounded.ChevronLeft, contentDescription = stringResource(R.string.analysis_previous))
            }
            Text(
                text = selectedText,
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            IconButton(
                onClick = { selected++; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
                enabled = selected < points.lastIndex,
            ) {
                Icon(Icons.Rounded.ChevronRight, contentDescription = stringResource(R.string.analysis_next))
            }
        }
    }
    if (comparison != null || hasMissingDays) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val stripText = comparison?.let { stats ->
                val deltaText = stats.deltaPercent?.let(::formatDeltaPercent)?.let { " · $it" }.orEmpty()
                "${stats.observedCount}/${stats.totalCount} ngày có dữ liệu · ${formatChartValue(stats.minValue, unit)}–${formatChartValue(stats.maxValue, unit)} $unit$deltaText"
            } ?: "Một số ngày chưa có dữ liệu"
            Text(
                text = stripText,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (hasMissingDays) {
                IconButton(
                    onClick = { showMissingInfo = true },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = "Giải thích khoảng trống biểu đồ",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
    if (showMissingInfo) {
        AlertDialog(
            onDismissRequest = { showMissingInfo = false },
            title = { Text("Cách đọc biểu đồ") },
            text = {
                Text(
                    "Khoảng trống trên biểu đồ thể hiện ngày chưa có số đo. Ứng dụng không tự điền số 0 hoặc nối liền qua ngày thiếu dữ liệu.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = { showMissingInfo = false }) { Text("Đã hiểu") }
            },
        )
    }
}

