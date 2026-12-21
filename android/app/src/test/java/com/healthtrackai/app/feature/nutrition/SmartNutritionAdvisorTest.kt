package com.healthtrackai.app.feature.nutrition

import com.healthtrackai.app.core.network.contract.MealType
import com.healthtrackai.app.feature.bodymetrics.BodyMetricDto
import com.healthtrackai.app.feature.healthprofile.HealthProfileDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class SmartNutritionAdvisorTest {
    @Test
    fun `dynamic calorie budget incorporates body metrics and active minutes bonus`() {
        val body = BodyMetricDto(
            id = "bm-1",
            heightCm = 172.0,
            weightKg = 70.0,
            bmi = 23.7,
            sourceType = "USER_INPUT",
            measuredAt = "2026-12-20T08:00:00Z",
            version = 1,
            createdAt = "2026-12-20T08:00:00Z",
            updatedAt = "2026-12-20T08:00:00Z",
        )
        val profile = HealthProfileDto(
            birthDate = "1998-06-15",
            sex = "MALE",
            bloodType = "O+",
            allergies = emptyList(),
            medicalHistory = emptyList(),
            currentMedications = emptyList(),
            notes = null,
            version = 1,
            createdAt = null,
            updatedAt = null,
        )
        val budget = calculateDynamicCalorieBudget(
            bodyMetric = body,
            healthProfile = profile,
            consumedKcal = BigDecimal("1400"),
            activeMinutesToday = BigDecimal("40"),
            today = LocalDate.of(2026, 12, 20),
        )
        assertNotNull(budget)
        assertTrue(budget!!.isEstimatedFromBody)
        assertEquals(200, budget.activityBonusKcal)
        assertEquals(budget.baseReferenceKcal + 200, budget.totalBudgetKcal)
        assertEquals(budget.totalBudgetKcal - 1400, budget.remainingKcal)
    }

    @Test
    fun `suggestVietnameseMeals fits remaining calorie budget and smart swap flags high-calorie drink`() {
        val suggestions = suggestVietnameseMeals(remainingKcal = 350, limit = 3)
        assertEquals(3, suggestions.size)
        assertTrue(suggestions.all { it.caloriesKcal <= 390 })

        val entry = FoodEntryDto(
            id = "f-1",
            foodName = "Trà sữa full topping",
            portion = BigDecimal("1"),
            portionUnit = "SERVING",
            caloriesKcal = BigDecimal("520"),
            mealType = MealType.SNACK.wireValue,
            consumedAt = "2026-12-20T08:00:00Z",
            version = 1,
            createdAt = "2026-12-20T08:00:00Z",
            updatedAt = "2026-12-20T08:00:00Z",
        )
        val swap = findSmartSwap(listOf(entry))
        assertNotNull(swap)
        assertTrue(swap!!.savedKcal >= 100)
        assertNull(findSmartSwap(emptyList()))
    }

    @Test
    fun `parseVoiceMealInput extracts dish name, portion, calories, and meal type`() {
        val parsed = parseVoiceMealInput("Sáng nay ăn 1 tô phở bò 450 calo", currentHour = 8)
        assertEquals("1 tô phở bò", parsed.foodName)
        assertEquals("1", parsed.portion)
        assertEquals("SERVING", parsed.portionUnit)
        assertEquals("450", parsed.caloriesKcal)
        assertEquals(MealType.BREAKFAST, parsed.mealType)

        val inferred = parseVoiceMealInput("200g gỏi cuốn", currentHour = 19)
        assertEquals("200", inferred.portion)
        assertEquals("G", inferred.portionUnit)
        assertEquals("240", inferred.caloriesKcal)
        assertEquals(MealType.DINNER, inferred.mealType)
    }
}
