package com.healthtrackai.app.core.navigation

import com.healthtrackai.app.core.presentation.FoundationFeature
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureNavigationTest {
    @Test
    fun everyFeatureHasAnExplicitNavigationTarget() {
        FoundationFeature.entries.forEach { feature ->
            when (val target = feature.navigationTarget()) {
                is FeatureNavigationTarget.Detail ->
                    assertEquals(feature, FoundationFeature.fromRoute(target.route))
                is FeatureNavigationTarget.Root ->
                    assertTrue(feature == FoundationFeature.Auth || feature == FoundationFeature.Account)
                is FeatureNavigationTarget.Tab ->
                    assertTrue(feature == FoundationFeature.Dashboard || feature == FoundationFeature.Analytics)
            }
        }
    }

    @Test
    fun featureRoutesMapToTheirScreens() {
        assertEquals(
            FeatureNavigationTarget.Root(RootNavigationDestination.AUTH),
            FoundationFeature.Auth.navigationTarget(),
        )
        assertEquals(
            FeatureNavigationTarget.Root(RootNavigationDestination.ACCOUNT),
            FoundationFeature.Account.navigationTarget(),
        )
        assertEquals(
            FeatureNavigationTarget.Tab(DashboardTabDestination.HOME),
            FoundationFeature.Dashboard.navigationTarget(),
        )
        assertEquals(
            FeatureNavigationTarget.Tab(DashboardTabDestination.INSIGHTS),
            FoundationFeature.Analytics.navigationTarget(),
        )
        FoundationFeature.entries
            .filter { it !in setOf(FoundationFeature.Auth, FoundationFeature.Account, FoundationFeature.Dashboard, FoundationFeature.Analytics) }
            .forEach { feature ->
                assertEquals(FeatureNavigationTarget.Detail(feature.route), feature.navigationTarget())
            }
    }
}
