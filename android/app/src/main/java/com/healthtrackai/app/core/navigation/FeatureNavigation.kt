package com.healthtrackai.app.core.navigation

import com.healthtrackai.app.core.presentation.FoundationFeature

enum class RootNavigationDestination {
    AUTH,
    ACCOUNT,
}

enum class DashboardTabDestination {
    HOME,
    INSIGHTS,
}

sealed interface FeatureNavigationTarget {
    data class Root(val destination: RootNavigationDestination) : FeatureNavigationTarget
    data class Tab(val destination: DashboardTabDestination) : FeatureNavigationTarget
    data class Detail(val route: String) : FeatureNavigationTarget
}

fun FoundationFeature.navigationTarget(): FeatureNavigationTarget = when (this) {
    FoundationFeature.Auth -> FeatureNavigationTarget.Root(RootNavigationDestination.AUTH)
    FoundationFeature.Account -> FeatureNavigationTarget.Root(RootNavigationDestination.ACCOUNT)
    FoundationFeature.Dashboard -> FeatureNavigationTarget.Tab(DashboardTabDestination.HOME)
    FoundationFeature.Analytics -> FeatureNavigationTarget.Tab(DashboardTabDestination.INSIGHTS)
    FoundationFeature.MedicalRecords,
    FoundationFeature.HealthProfile,
    FoundationFeature.BodyMetrics,
    FoundationFeature.Vitals,
    FoundationFeature.Reminders,
    FoundationFeature.Nutrition,
    FoundationFeature.Mood,
    FoundationFeature.HealthConnect,
    FoundationFeature.AiAssistant,
    FoundationFeature.Activity,
    FoundationFeature.SmartAlerts,
    FoundationFeature.Reports,
    FoundationFeature.Sleep,
    -> FeatureNavigationTarget.Detail(route)
}
