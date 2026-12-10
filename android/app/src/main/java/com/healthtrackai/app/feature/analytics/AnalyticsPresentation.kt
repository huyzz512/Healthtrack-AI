package com.healthtrackai.app.feature.analytics

import com.healthtrackai.app.feature.healthdata.*
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.json.*

internal val analysisMetricLabels = mapOf(
    "heightCm" to "Chiều cao", "weightKg" to "Cân nặng", "bmi" to "BMI",
    "heartRateBpm" to "Nhịp tim", "systolicMmHg" to "Huyết áp tâm thu", "diastolicMmHg" to "Huyết áp tâm trương",
    "bodyTemperatureCelsius" to "Nhiệt độ cơ thể", "oxygenSaturationPercent" to "SpO₂", "respiratoryRatePerMin" to "Nhịp thở",
    "steps" to "Số bước", "elapsedMinutes" to "Thời lượng", "sessionCount" to "Buổi vận động",
    "distanceMeters" to "Quãng đường", "caloriesBurnedKcal" to "Năng lượng tiêu hao", "caloriesKcal" to "Năng lượng đã nạp", "mood" to "Tâm trạng gần nhất",
)
internal fun analysisStateLabel(state: String?) = when (state) {
    "AVAILABLE" -> "Có dữ liệu"
    "PARTIAL" -> "Cập nhật một phần"
    "SOURCE_UNAVAILABLE" -> "Nguồn chưa khả dụng"
    "CONFLICTED" -> "Dữ liệu cần kiểm tra"
    "LEGACY_UNSUPPORTED" -> "Chưa hỗ trợ dữ liệu này"
    "OUTSIDE_RANGE" -> "Ngoài khoảng có dữ liệu"
    else -> "Chưa có dữ liệu"
}
internal fun analysisStateHelp(state: String?) = when (state) {
    "PARTIAL" -> "Nguồn chưa cập nhật đủ khoảng đã chọn. Số gần nhất, nếu có, được giữ kèm thời điểm cập nhật."
    "SOURCE_UNAVAILABLE" -> "Nguồn đã chọn chưa cung cấp chỉ số này. Kiểm tra nguồn và quyền đồng bộ."
    "CONFLICTED" -> "Có dữ liệu chồng lấn hoặc không hợp lệ; chưa thể hiển thị tổng."
    "LEGACY_UNSUPPORTED" -> "Dữ liệu này chưa đủ thông tin để phân tích."
    "OUTSIDE_RANGE" -> "Chọn khoảng ngày khác để xem dữ liệu đã ghi."
    else -> "Chưa có bản ghi phù hợp trong khoảng ngày và nguồn đã chọn."
}
internal fun analysisNumber(value: String): String = value.toBigDecimalOrNull()?.let {
    NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN")).apply { maximumFractionDigits = 1 }.format(it)
} ?: "—"
internal fun analysisUnit(unit: String?) = when (unit) {
    "STEPS" -> "bước"; "MINUTES", "ACTIVE_MINUTES" -> "phút"; "SESSIONS", "WORKOUT_SESSIONS" -> "buổi"
    "METERS", "DISTANCE" -> "m"; "KCAL", "CALORIES_BURNED" -> "kcal"; "COUNT" -> "lần"; "breaths/min" -> "lần/phút"
    "kg", "cm", "kg/m²", "bpm", "mmHg", "°C", "%" -> unit
    else -> ""
}
internal fun analysisMood(value: String?) = com.healthtrackai.app.feature.mood.moodTypeLabel(value.orEmpty())
internal fun analysisDate(value: String?, pattern: String = "dd/MM/yyyy"): String =
    runCatching { LocalDate.parse(value).format(DateTimeFormatter.ofPattern(pattern)) }.getOrDefault("—")
internal fun analysisTime(value: String?): String =
    runCatching { Instant.parse(value).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")) }.getOrDefault("—")

internal data class AnalysisMetric(val label: String, val value: String?, val caption: String, val updatedAt: String?, val state: String?)

internal fun analysisMetric(result: JsonObject, section: String, series: JsonObject): AnalysisMetric {
    val key = series.text("metric").orEmpty()
    val snapshot = healthMetricSnapshot(result, section, key)
    val summary = snapshot?.summary
    val raw = summary?.text("value")
    val value = if (key == "mood") summary?.text("latestMood")?.let(::analysisMood)
        else raw?.toBigDecimalOrNull()?.let { "${analysisNumber(raw)} ${analysisUnit(series.text("unit"))}".trim() }
    val caption = when(series.text("aggregation")) {
        "MEAN" -> "Trung bình trong khoảng đã chọn"
        "COUNTS" -> "Lần ghi tâm trạng gần nhất"
        "UNION" -> "Thời lượng ghi nhận trong khoảng đã chọn"
        else -> "Tổng trong khoảng đã chọn"
    }
    val label = if(key == "elapsedMinutes") when(section) { "SLEEP" -> "Thời gian ngủ"; "ACTIVITY" -> "Thời gian vận động"; else -> "Thời lượng" } else analysisMetricLabels[key] ?: "Chỉ số khác"
    return AnalysisMetric(label, value, caption, snapshot?.updatedAt, series.text("state"))
}
