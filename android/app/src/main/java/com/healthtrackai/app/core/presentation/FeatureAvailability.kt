package com.healthtrackai.app.core.presentation

import com.healthtrackai.app.core.common.LoadableState

enum class FeatureAvailabilityStatus(val label: String) {
    IN_DEVELOPMENT("Đang phát triển"),
    UNAVAILABLE("Chưa khả dụng"),
}

data class FeatureAvailability(
    val status: FeatureAvailabilityStatus,
    val state: LoadableState.Unavailable,
)

fun FoundationFeature.availability(): FeatureAvailability? = when (this) {
    FoundationFeature.Activity,
    FoundationFeature.Analytics,
    FoundationFeature.Reports,
    FoundationFeature.AiAssistant,
    FoundationFeature.HealthConnect,
    FoundationFeature.Sleep,
    -> FeatureAvailability(
        status = FeatureAvailabilityStatus.UNAVAILABLE,
        state = LoadableState.Unavailable(
            "Chức năng Android chưa được tích hợp đầy đủ. Không có dữ liệu để hiển thị.",
        ),
    )
    FoundationFeature.Auth,
    FoundationFeature.Dashboard,
    FoundationFeature.BodyMetrics,
    FoundationFeature.HealthProfile,
    FoundationFeature.Vitals,
    FoundationFeature.Reminders,
    FoundationFeature.Nutrition,
    FoundationFeature.Mood,
    FoundationFeature.MedicalRecords,
    FoundationFeature.Account,
    -> null
}
