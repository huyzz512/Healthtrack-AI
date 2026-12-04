package com.healthtrackai.app.feature.reminders

import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageMeta
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RemindersViewModelTest {
    @After
    fun resetMainDispatcher() {
        Dispatchers.resetMain()
    }

    @Test
    fun addWaterSendsAmountAndExposesServerAcknowledgement() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repository = ViewModelRemindersRepository()
        val viewModel = RemindersViewModel(
            repository = repository,
            scheduler = NoOpReminderScheduling,
            notificationPreferences = TestReminderNotificationSettings(),
            json = Json,
        )
        advanceUntilIdle()

        val selectedDate = LocalDate.parse("2026-12-02")
        viewModel.onEvent(RemindersUiEvent.AddWater(350, selectedDate))
        advanceUntilIdle()

        assertEquals(350, repository.createdWater?.amountMl)
        assertEquals(
            selectedDate,
            Instant.parse(requireNotNull(repository.createdWater).consumedAt).atZone(ZoneId.systemDefault()).toLocalDate(),
        )
        assertEquals(1, repository.createWaterCallCount)
        assertFalse(viewModel.uiState.value.isSaving)
        assertEquals(0, viewModel.uiState.value.pendingOperations)
        assertEquals("Đã ghi nhận 350 ml nước.", viewModel.uiState.value.statusMessage)
    }

    @Test
    fun addWaterRejectsFutureDateWithoutSendingRequest() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repository = ViewModelRemindersRepository()
        val viewModel = RemindersViewModel(
            repository = repository,
            scheduler = NoOpReminderScheduling,
            notificationPreferences = TestReminderNotificationSettings(),
            json = Json,
        )
        advanceUntilIdle()

        viewModel.onEvent(RemindersUiEvent.AddWater(250, LocalDate.parse("2026-12-05")))
        advanceUntilIdle()

        assertEquals(0, repository.createWaterCallCount)
        assertEquals("Không thể ghi nước cho ngày trong tương lai.", viewModel.uiState.value.errorMessage)
    }
}

private object NoOpReminderScheduling : ReminderScheduling {
    override suspend fun schedule(reminder: ReminderDto) = Unit
    override suspend fun scheduleAllCached() = Unit
    override fun cancel(accountId: String, reminderId: String) = Unit
}

private class TestReminderNotificationSettings : ReminderNotificationSettings {
    private val details = MutableStateFlow(false)
    override val showDetails: Flow<Boolean> = details
    override suspend fun setShowDetails(enabled: Boolean) {
        details.value = enabled
    }
}

private class ViewModelRemindersRepository : RemindersRepository {
    var createdWater: WaterIntakeCreateRequest? = null
    var createWaterCallCount = 0

    override suspend fun serverNow() = Instant.parse("2026-12-04T08:00:00Z")
    override suspend fun currentAccountId(): String? = null
    override suspend fun listReminders(type: String?, status: String?, page: Int) = page<ReminderDto>(emptyList())
    override suspend fun listAllReminders() = emptyList<ReminderDto>()
    override suspend fun createReminder(key: String, request: ReminderCreateRequest): ReminderDto = error("Unused")
    override suspend fun getReminder(id: String): ReminderDto = error("Unused")
    override suspend fun updateReminder(id: String, request: JsonObject): ReminderDto = error("Unused")
    override suspend fun deleteReminder(id: String, expectedVersion: Int) = error("Unused")
    override suspend fun reportOccurrence(id: String, request: OccurrenceReportRequest): ReminderOccurrenceDto = error("Unused")
    override suspend fun listOccurrences(reminderId: String?, page: Int) = page<ReminderOccurrenceDto>(emptyList())
    override suspend fun listWaterIntakes(from: String?, to: String?, page: Int) = page<WaterIntakeDto>(emptyList())
    override suspend fun createWaterIntake(key: String, request: WaterIntakeCreateRequest): WaterIntakeDto {
        createdWater = request
        createWaterCallCount += 1
        return WaterIntakeDto("water-1", request.amountMl, request.consumedAt, 1, request.consumedAt, request.consumedAt)
    }
    override suspend fun getWaterIntake(id: String): WaterIntakeDto = error("Unused")
    override suspend fun updateWaterIntake(id: String, request: WaterIntakePatchRequest): WaterIntakeDto = error("Unused")
    override suspend fun deleteWaterIntake(id: String, expectedVersion: Int) = error("Unused")
    override suspend fun waterSummary(date: String, timezone: String, reminderId: String?) = error("Unused")
    override suspend fun cachedReminders() = emptyList<ReminderDto>()
    override suspend fun retryPendingOperations() = Unit
    override suspend fun pendingOperationCount() = 0

    private fun <T> page(items: List<T>) = ApiPageEnvelope(items, ApiPageMeta(1, 100, items.size))
}
