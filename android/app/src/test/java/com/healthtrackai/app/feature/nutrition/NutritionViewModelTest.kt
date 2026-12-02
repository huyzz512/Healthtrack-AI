package com.healthtrackai.app.feature.nutrition

import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageMeta
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NutritionViewModelTest {
    @Test
    fun initialLoadRequestsSummaryAndListWithZoneId() = runNutritionTest {
        val repository = FakeNutritionRepository()
        val zone = ZoneId.of("Asia/Ho_Chi_Minh")
        val viewModel = NutritionViewModel(repository, ServerTimeProvider()) { zone }
        advanceUntilIdle()

        assertEquals("Asia/Ho_Chi_Minh", repository.lastSummaryTimezone)
        assertEquals("Asia/Ho_Chi_Minh", repository.lastListQuery?.timezone)
        assertEquals(zone.id, viewModel.uiState.value.summary?.timezone)
    }

    @Test
    fun editingPortionPromptsCalorieReviewWithoutChangingCalories() = runNutritionTest {
        val existing = foodEntry(portion = BigDecimal("1"), caloriesKcal = BigDecimal("200"))
        val repository = FakeNutritionRepository().apply {
            entries = listOf(existing)
            detailEntry = existing
        }
        val viewModel = NutritionViewModel(repository, ServerTimeProvider()) { ZoneId.of("UTC") }
        advanceUntilIdle()

        viewModel.onEvent(NutritionUiEvent.EditEntry(existing.id))
        advanceUntilIdle()
        val draft = requireNotNull(viewModel.uiState.value.draft)
        viewModel.onEvent(NutritionUiEvent.ChangeDraft(draft.copy(portion = "2")))

        assertTrue(viewModel.uiState.value.portionChangedNeedsCalorieReview)
        assertEquals("200", viewModel.uiState.value.draft?.caloriesKcal)
    }

    @Test
    fun nutritionEntryInvalidFromServerDisplaysDomainError() = runNutritionTest {
        val repository = FakeNutritionRepository().apply {
            createFailure = NutritionFailure("NUTRITION_ENTRY_INVALID", httpStatus = 422)
        }
        val viewModel = NutritionViewModel(repository, ServerTimeProvider()) { ZoneId.of("UTC") }
        advanceUntilIdle()

        viewModel.onEvent(NutritionUiEvent.NewEntry)
        val draft = requireNotNull(viewModel.uiState.value.draft)
        viewModel.onEvent(
            NutritionUiEvent.ChangeDraft(
                draft.copy(
                    foodName = "Cơm tấm",
                    portion = "1",
                    portionUnit = "SERVING",
                    caloriesKcal = "450",
                    consumedAtLocal = "01/12/2026 12:00",
                ),
            ),
        )
        viewModel.onEvent(NutritionUiEvent.Save)
        advanceUntilIdle()

        assertEquals("Thông tin dinh dưỡng chưa hợp lệ.", viewModel.uiState.value.errorMessage)
        assertTrue(viewModel.uiState.value.draft != null)
    }

    @Test
    fun versionConflictReloadsLatestEntryInsteadOfOverwriting() = runNutritionTest {
        val stale = foodEntry(version = 1, foodName = "Bún bò")
        val latest = foodEntry(version = 2, foodName = "Bún bò (mới)")
        val repository = FakeNutritionRepository().apply {
            entries = listOf(stale)
            detailEntry = stale
            updateFailure = NutritionFailure("VERSION_CONFLICT", httpStatus = 409)
            refreshedDetailEntry = latest
        }
        val viewModel = NutritionViewModel(repository, ServerTimeProvider()) { ZoneId.of("UTC") }
        advanceUntilIdle()

        viewModel.onEvent(NutritionUiEvent.EditEntry(stale.id))
        advanceUntilIdle()
        val draft = requireNotNull(viewModel.uiState.value.draft)
        viewModel.onEvent(
            NutritionUiEvent.ChangeDraft(
                draft.copy(foodName = "Bún bò sửa", consumedAtLocal = "30/11/2026 05:00"),
            ),
        )
        viewModel.onEvent(NutritionUiEvent.Save)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.draft)
        assertEquals(2, viewModel.uiState.value.entries.first().version)
        assertEquals("Bún bò (mới)", viewModel.uiState.value.entries.first().foodName)
        assertTrue(viewModel.uiState.value.statusMessage?.contains("đã thay đổi") == true)
    }

    private fun runNutritionTest(block: suspend TestScope.() -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            block()
        } finally {
            Dispatchers.resetMain()
        }
    }

    private class FakeNutritionRepository : NutritionRepository {
        var entries: List<FoodEntryDto> = emptyList()
        var detailEntry: FoodEntryDto? = null
        var refreshedDetailEntry: FoodEntryDto? = null
        var createFailure: NutritionFailure? = null
        var updateFailure: NutritionFailure? = null
        var lastSummaryTimezone: String? = null
        var lastListQuery: FoodEntriesQuery? = null
        private var getCalls = 0

        override suspend fun list(query: FoodEntriesQuery): ApiPageEnvelope<FoodEntryDto> {
            lastListQuery = query
            return ApiPageEnvelope(entries, ApiPageMeta(query.page, query.pageSize, entries.size))
        }

        override suspend fun summary(date: LocalDate, timezone: String): FoodSummaryDto {
            lastSummaryTimezone = timezone
            return FoodSummaryDto(
                date = date.toString(),
                timezone = timezone,
                totalCaloriesKcal = entries.fold(BigDecimal.ZERO) { acc, item -> acc + item.caloriesKcal },
                entryCount = entries.size,
                meals = listOf("BREAKFAST", "LUNCH", "DINNER", "SNACK").map { meal ->
                    val matching = entries.filter { it.mealType == meal }
                    FoodMealTotalDto(
                        mealType = meal,
                        caloriesKcal = matching.fold(BigDecimal.ZERO) { acc, item -> acc + item.caloriesKcal },
                        entryCount = matching.size,
                    )
                },
            )
        }

        override suspend fun get(id: String): FoodEntryDto {
            getCalls += 1
            return if (getCalls > 1 && refreshedDetailEntry != null) {
                refreshedDetailEntry!!
            } else {
                detailEntry ?: entries.first { it.id == id }
            }
        }

        override suspend fun create(idempotencyKey: String, request: FoodEntryCreateRequest): FoodEntryDto {
            createFailure?.let { throw it }
            return foodEntry(
                foodName = request.foodName,
                portion = request.portion,
                portionUnit = request.portionUnit,
                caloriesKcal = request.caloriesKcal,
                mealType = request.mealType,
                consumedAt = request.consumedAt,
            )
        }

        override suspend fun update(id: String, request: FoodEntryPatchRequest): FoodEntryDto {
            updateFailure?.let { throw it }
            return foodEntry(id = id, version = request.expectedVersion + 1)
        }

        override suspend fun delete(id: String, expectedVersion: Int) = Unit
        override suspend fun retryPendingCreates() = Unit
        override suspend fun pendingCreateCount(): Int = 0
    }
}
