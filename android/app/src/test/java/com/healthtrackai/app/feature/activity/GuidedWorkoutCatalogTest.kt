package com.healthtrackai.app.feature.activity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidedWorkoutCatalogTest {
    @Test
    fun `recommends gentle recovery workout when energy is low and respects time budget`() {
        val shortLow = recommendGuidedWorkout(EnergyLevel.LOW, maxMinutes = 5)
        assertEquals("YOGA", shortLow.activityType)
        assertTrue(shortLow.durationMinutes <= 5)

        val medWalk = recommendGuidedWorkout(EnergyLevel.MEDIUM, maxMinutes = 10)
        assertEquals("WALKING", medWalk.activityType)
        assertTrue(medWalk.steps.isNotEmpty())

        val highCardio = recommendGuidedWorkout(EnergyLevel.HIGH, maxMinutes = 15)
        assertEquals("STRENGTH_TRAINING", highCardio.activityType)
        assertEquals(15, highCardio.durationMinutes)
    }
}
