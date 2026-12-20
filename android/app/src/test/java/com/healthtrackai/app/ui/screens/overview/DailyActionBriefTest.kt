package com.healthtrackai.app.ui.screens.overview

import com.healthtrackai.app.feature.dashboard.ActivityOverview
import com.healthtrackai.app.feature.dashboard.DashboardUiState
import com.healthtrackai.app.feature.dashboard.OverviewGoalProgress
import com.healthtrackai.app.feature.dashboard.OverviewSummaryStatus
import com.healthtrackai.app.feature.healthprofile.HealthProfileDto
import com.healthtrackai.app.feature.mood.MoodTrendCountsDto
import com.healthtrackai.app.feature.mood.MoodTrendDayDto
import com.healthtrackai.app.feature.nutrition.FoodSummaryDto
import com.healthtrackai.app.feature.reminders.RemindersUiState
import com.healthtrackai.app.feature.reminders.WaterSummaryDto
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyActionBriefTest {
    @Test
    fun `signed out state produces no brief items`() {
        val items = buildDailyActionBrief(
            state = DashboardUiState(isAuthenticated = false),
            reminderState = null,
        )
        assertTrue(items.isEmpty())
    }

    @Test
    fun `prioritizes water gap, activity goal progress, and medical id setup up to 3 items`() {
        val state = DashboardUiState(
            isAuthenticated = true,
            activityOverview = ActivityOverview(
                status = OverviewSummaryStatus.AVAILABLE,
                minutes = BigDecimal("20"),
                goalProgress = OverviewGoalProgress(
                    percent = BigDecimal("50"),
                    unit = "MINUTES",
                ),
            ),
            healthProfile = HealthProfileDto(
                birthDate = null,
                sex = "UNSPECIFIED",
                bloodType = null,
                allergies = emptyList(),
                medicalHistory = emptyList(),
                currentMedications = emptyList(),
                notes = null,
                version = 0,
                createdAt = null,
                updatedAt = null,
            ),
            todayMood = MoodTrendDayDto(
                date = "2026-12-20",
                entryCount = 0,
                counts = MoodTrendCountsDto(0, 0, 0, 0, 0),
                latestMood = null,
                latestRecordedAt = null,
            ),
        )
        val reminders = RemindersUiState(
            waterSummary = WaterSummaryDto(
                date = "2026-12-20",
                timezone = "Asia/Ho_Chi_Minh",
                totalAmountMl = 1250,
                targetAmountMl = 2000,
                entryCount = 5,
            ),
        )

        val items = buildDailyActionBrief(state, reminders)

        assertEquals(3, items.size)
        assertEquals(DailyActionKind.ADD_WATER_250, items[0].kind)
        assertTrue(items[0].title.contains("750"))
        assertEquals(DailyActionKind.OPEN_ACTIVITY, items[1].kind)
        assertEquals(DailyActionKind.OPEN_HEALTH_PROFILE, items[2].kind)
    }

    @Test
    fun `shows completion highlight when water, mood, nutrition, and profile are complete`() {
        val state = DashboardUiState(
            isAuthenticated = true,
            activityOverview = ActivityOverview(
                status = OverviewSummaryStatus.AVAILABLE,
                minutes = BigDecimal("45"),
                goalProgress = OverviewGoalProgress(
                    percent = BigDecimal("100"),
                    unit = "MINUTES",
                ),
            ),
            activeGoalCount = 1,
            healthProfile = HealthProfileDto(
                birthDate = "2000-01-01",
                sex = "MALE",
                bloodType = "O+",
                allergies = emptyList(),
                medicalHistory = emptyList(),
                currentMedications = emptyList(),
                notes = null,
                version = 1,
                createdAt = "2026-12-20T00:00:00Z",
                updatedAt = "2026-12-20T00:00:00Z",
            ),
            todayMood = MoodTrendDayDto(
                date = "2026-12-20",
                entryCount = 1,
                counts = MoodTrendCountsDto(1, 0, 0, 0, 0),
                latestMood = "HAPPY",
                latestRecordedAt = "2026-12-20T08:00:00Z",
            ),
            foodSummary = FoodSummaryDto(
                date = "2026-12-20",
                timezone = "Asia/Ho_Chi_Minh",
                totalCaloriesKcal = BigDecimal("1800"),
                entryCount = 3,
                meals = emptyList(),
            ),
        )
        val reminders = RemindersUiState(
            waterSummary = WaterSummaryDto(
                date = "2026-12-20",
                timezone = "Asia/Ho_Chi_Minh",
                totalAmountMl = 2000,
                targetAmountMl = 2000,
                entryCount = 8,
            ),
        )

        val items = buildDailyActionBrief(state, reminders)

        assertEquals(1, items.size)
        assertTrue(items[0].isCompleteHighlight)
        assertEquals(DailyActionKind.OPEN_AI_ASSISTANT, items[0].kind)
    }
}
