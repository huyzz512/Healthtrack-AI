package com.healthtrackai.app.core.presentation

import org.junit.Assert.assertNull
import org.junit.Test

class FeatureAvailabilityTest {
    @Test
    fun connectedFeaturesDoNotShowUnavailableState() {
        assertNull(FoundationFeature.BodyMetrics.availability())
        assertNull(FoundationFeature.HealthProfile.availability())
        assertNull(FoundationFeature.Vitals.availability())
        assertNull(FoundationFeature.Reminders.availability())
        assertNull(FoundationFeature.Nutrition.availability())
        assertNull(FoundationFeature.Mood.availability())
        assertNull(FoundationFeature.MedicalRecords.availability())
        // These routes were integrated in the approved Phase 6–10 Android work.
        // Provider availability and runtime acceptance are checked inside each feature.
        assertNull(FoundationFeature.Activity.availability())
        assertNull(FoundationFeature.Analytics.availability())
        assertNull(FoundationFeature.Reports.availability())
        assertNull(FoundationFeature.AiAssistant.availability())
        assertNull(FoundationFeature.HealthConnect.availability())
        assertNull(FoundationFeature.SmartAlerts.availability())
    }

    @Test
    fun approvedIntegratedFeaturesDoNotShowFoundationPlaceholders() {
        listOf(
            FoundationFeature.Activity,
            FoundationFeature.Sleep,
            FoundationFeature.Analytics,
            FoundationFeature.Reports,
            FoundationFeature.AiAssistant,
            FoundationFeature.HealthConnect,
        ).forEach { feature ->
            assertNull("${feature.name} has an integrated route under CCR-008 through CCR-012", feature.availability())
        }
    }
}
