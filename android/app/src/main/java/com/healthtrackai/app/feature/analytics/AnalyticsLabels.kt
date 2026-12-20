package com.healthtrackai.app.feature.analytics

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.healthtrackai.app.R

@StringRes
fun analyticsLabelId(value: String): Int = when (value) {
    "BODY_METRICS" -> R.string.analysis_body
    "VITAL_SIGNS" -> R.string.analysis_vitals
    "ACTIVITY" -> R.string.analysis_activity
    "NUTRITION" -> R.string.analysis_nutrition
    "MOOD", "mood" -> R.string.analysis_mood
    "GOALS" -> R.string.analysis_goals
    "SLEEP" -> R.string.analysis_sleep
    "USER_INPUT" -> R.string.analysis_manual
    "HEALTH_CONNECT" -> R.string.analysis_health_connect
    "AVAILABLE", "CONNECTED", "ACTIVE" -> R.string.analysis_available
    "READY" -> R.string.report_ready
    "PARTIAL" -> R.string.analysis_partial
    "NO_DATA", "OUTSIDE_RANGE" -> R.string.analysis_no_data
    "CONFLICTED" -> R.string.analysis_conflicted
    "SOURCE_UNAVAILABLE", "DISCONNECTED", "REVOKED" -> R.string.analysis_source_unavailable
    "LEGACY_UNSUPPORTED", "LEGACY_INCOMPLETE" -> R.string.analysis_legacy
    "REQUESTED" -> R.string.report_requested
    "GENERATING" -> R.string.report_generating
    "FAILED" -> R.string.report_failed
    "heightCm" -> R.string.analysis_height
    "weightKg" -> R.string.analysis_weight
    "bmi" -> R.string.analysis_bmi
    "heartRateBpm" -> R.string.smart_alert_metric_heart_rate
    "systolicMmHg" -> R.string.smart_alert_metric_systolic
    "diastolicMmHg" -> R.string.smart_alert_metric_diastolic
    "bodyTemperatureCelsius" -> R.string.smart_alert_metric_temperature
    "oxygenSaturationPercent" -> R.string.smart_alert_metric_oxygen
    "respiratoryRatePerMin" -> R.string.smart_alert_metric_respiratory
    "steps", "STEPS" -> R.string.analysis_steps
    "elapsedMinutes", "ACTIVE_MINUTES" -> R.string.analysis_duration
    "sessionCount", "WORKOUT_SESSIONS" -> R.string.analysis_sessions
    "distanceMeters", "DISTANCE" -> R.string.analysis_distance
    "caloriesBurnedKcal", "CALORIES_BURNED" -> R.string.analysis_burned
    "caloriesKcal" -> R.string.analysis_calories
    "HAPPY" -> R.string.analysis_happy
    "SAD" -> R.string.analysis_sad
    "NORMAL", "NEUTRAL" -> R.string.analysis_neutral
    "STRESSED" -> R.string.analysis_stressed
    "TIRED" -> R.string.analysis_tired
    "ANXIOUS" -> R.string.analysis_anxious
    "EXCITED" -> R.string.analysis_excited
    else -> R.string.analysis_unknown
}

@Composable
fun analyticsLabel(value: String) = stringResource(analyticsLabelId(value))

fun analyticsUnit(unit: String) = when (unit) {
    "STEPS" -> "bước"; "MINUTES" -> "phút"; "SESSIONS" -> "buổi"; "METERS" -> "m"; "KCAL" -> "kcal"
    "breaths/min" -> "nhịp/phút"; "COUNT" -> "lần"; else -> unit
}
