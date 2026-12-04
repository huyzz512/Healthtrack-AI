package com.healthtrackai.app.feature.mood

import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageMeta
import com.healthtrackai.app.core.network.contract.MoodType
import java.time.Instant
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
class MoodViewModelTest {
    @Test
    fun trendsKeepEmptyDaysWithoutImputingNormalAndCapAt31Days() = runMoodTest {
        val repository = FakeMoodRepository()
        val viewModel = MoodViewModel(repository, ServerTimeProvider()) { ZoneId.of("Asia/Ho_Chi_Minh") }
        advanceUntilIdle()

        viewModel.onEvent(MoodUiEvent.SelectTrendRange(MoodTrendRange.THIRTY_DAYS))
        advanceUntilIdle()

        val lastTrendsQuery = requireNotNull(repository.lastTrendsQuery)
        val days = viewModel.uiState.value.trends?.days.orEmpty()
        assertEquals("Asia/Ho_Chi_Minh", lastTrendsQuery.timezone)
        assertEquals(30, days.size)
        assertTrue(days.all { it.entryCount == 0 && it.latestMood == null && it.counts.NORMAL == 0 })
    }

    @Test
    fun moodEntryInvalidFromServerShowsDomainErrorAndKeepsDraft() = runMoodTest {
        val repository = FakeMoodRepository().apply {
            createFailure = MoodFailure("MOOD_ENTRY_INVALID", httpStatus = 422)
        }
        val viewModel = MoodViewModel(repository, ServerTimeProvider()) { ZoneId.of("UTC") }
        advanceUntilIdle()

        viewModel.onEvent(MoodUiEvent.SelectMood(MoodType.ANXIOUS))
        viewModel.onEvent(MoodUiEvent.NoteChanged("Ghi chú kiểm thử"))
        viewModel.onEvent(MoodUiEvent.Save)
        advanceUntilIdle()

        assertEquals("Thông tin tâm trạng chưa hợp lệ.", viewModel.uiState.value.errorMessage)
        assertEquals(MoodType.ANXIOUS, viewModel.uiState.value.selectedMood)
    }

    @Test
    fun versionConflictReloadsLatestRecordAndClearsEditingState() = runMoodTest {
        val stale = moodEntry(version = 1, mood = "NORMAL", note = "Cũ")
        val latest = moodEntry(version = 2, mood = "HAPPY", note = "Mới")
        val repository = FakeMoodRepository().apply {
            entries = listOf(stale)
            detailEntry = stale
            refreshedDetailEntry = latest
            updateFailure = MoodFailure("VERSION_CONFLICT", httpStatus = 409)
        }
        val viewModel = MoodViewModel(repository, ServerTimeProvider()) { ZoneId.of("UTC") }
        advanceUntilIdle()

        viewModel.onEvent(MoodUiEvent.EditEntry(stale.id))
        advanceUntilIdle()
        viewModel.onEvent(MoodUiEvent.SelectMood(MoodType.SAD))
        viewModel.onEvent(MoodUiEvent.Save)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.editingEntry)
        assertEquals(MoodPage.HISTORY, viewModel.uiState.value.page)
        assertEquals(2, viewModel.uiState.value.entries.first().version)
        assertEquals("HAPPY", viewModel.uiState.value.entries.first().mood)
        assertTrue(viewModel.uiState.value.statusMessage?.contains("đã thay đổi") == true)
    }

    @Test
    fun offlineSaveRetainsCapturedRecordedAtAndPendingCount() = runMoodTest {
        val repository = FakeMoodRepository().apply {
            createFailure = MoodFailure("OPERATION_PENDING")
            pendingCount = 1
        }
        val viewModel = MoodViewModel(repository, ServerTimeProvider()) { ZoneId.of("UTC") }
        advanceUntilIdle()

        viewModel.onEvent(MoodUiEvent.SelectMood(MoodType.HAPPY))
        viewModel.onEvent(MoodUiEvent.Save)
        advanceUntilIdle()

        assertEquals(1, repository.createCalls.size)
        assertTrue(repository.createCalls[0].second.recordedAt.endsWith("Z"))
        assertEquals(1, viewModel.uiState.value.pendingCreates)
        assertEquals(MoodPage.HISTORY, viewModel.uiState.value.page)
    }

    private fun runMoodTest(block: suspend TestScope.() -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            block()
        } finally {
            Dispatchers.resetMain()
        }
    }

    private class FakeMoodRepository : MoodRepository {
        var entries: List<MoodEntryDto> = emptyList()
        var detailEntry: MoodEntryDto? = null
        var refreshedDetailEntry: MoodEntryDto? = null
        var createFailure: MoodFailure? = null
        var updateFailure: MoodFailure? = null
        var pendingCount: Int = 0
        var lastTrendsQuery: MoodTrendsQuery? = null
        val createCalls = mutableListOf<Pair<String, MoodEntryCreateRequest>>()
        private var getCalls = 0

        override suspend fun list(query: MoodEntriesQuery): ApiPageEnvelope<MoodEntryDto> =
            ApiPageEnvelope(entries, ApiPageMeta(query.page, query.pageSize, entries.size))

        override suspend fun get(id: String): MoodEntryDto {
            getCalls += 1
            return if (getCalls > 1 && refreshedDetailEntry != null) {
                refreshedDetailEntry!!
            } else {
                detailEntry ?: entries.first { it.id == id }
            }
        }

        override suspend fun create(idempotencyKey: String, request: MoodEntryCreateRequest): MoodEntryDto {
            createCalls += idempotencyKey to request
            createFailure?.let { throw it }
            return moodEntry(mood = request.mood, note = request.note, recordedAt = request.recordedAt)
        }

        override suspend fun update(id: String, request: MoodEntryPatchRequest): MoodEntryDto {
            updateFailure?.let { throw it }
            return moodEntry(id = id, version = request.expectedVersion + 1, mood = request.mood, note = request.note)
        }

        override suspend fun delete(id: String, expectedVersion: Int) = Unit

        override suspend fun trends(query: MoodTrendsQuery): MoodTrendsDto {
            lastTrendsQuery = query
            val days = generateSequence(query.startDate) { date ->
                if (date < query.endDate) date.plusDays(1) else null
            }.map { date ->
                MoodTrendDayDto(
                    date = date.toString(),
                    entryCount = 0,
                    counts = MoodTrendCountsDto(0, 0, 0, 0, 0),
                    latestMood = null,
                    latestRecordedAt = null,
                )
            }.toList()
            return MoodTrendsDto(
                startDate = query.startDate.toString(),
                endDate = query.endDate.toString(),
                timezone = query.timezone,
                entryCount = 0,
                days = days,
            )
        }

        override suspend fun retryPendingCreates() = Unit
        override suspend fun pendingCreateCount(): Int = pendingCount
    }
}
