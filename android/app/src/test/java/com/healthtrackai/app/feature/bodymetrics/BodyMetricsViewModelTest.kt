package com.healthtrackai.app.feature.bodymetrics

import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageMeta
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BodyMetricsViewModelTest {
    @Test
    fun createRetryReusesIdempotencyKeyAndExactRequest() = runBodyMetricTest {
        val repository = FakeBodyMetricsRepository().apply { failCreateOnce = true }
        val viewModel = BodyMetricsViewModel(repository, ServerTimeProvider())
        advanceUntilIdle()

        viewModel.startCreate()
        val draft = requireNotNull(viewModel.uiState.value.draft).copy(
            heightCm = "172.25",
            weightKg = "68,50",
        )
        viewModel.updateDraft(draft)
        viewModel.save()
        advanceUntilIdle()

        val failedOperation = requireNotNull(viewModel.uiState.value.pendingCreate)
        assertTrue(viewModel.uiState.value.errorMessage != null)
        viewModel.save()
        advanceUntilIdle()

        assertEquals(2, repository.createCalls.size)
        assertEquals(failedOperation.idempotencyKey, repository.createCalls[1].first)
        assertEquals(failedOperation.request, repository.createCalls[1].second)
        assertNull(viewModel.uiState.value.pendingCreate)
        assertEquals("Đã lưu số đo lên máy chủ.", viewModel.uiState.value.statusMessage)
    }

    @Test
    fun versionConflictReloadsServerVersionAndDoesNotRetryEdit() = runBodyMetricTest {
        val original = bodyMetric(
            id = METRIC_ID,
            measuredAt = "2026-03-01T10:00:00Z",
            version = 1,
        )
        val latest = original.copy(
            measuredAt = "2026-03-02T10:00:00Z",
            weightKg = 69.0,
            version = 2,
        )
        val repository = FakeBodyMetricsRepository().apply {
            metrics = listOf(original)
            currentDetail = latest
            failUpdateWithConflict = true
        }
        val viewModel = BodyMetricsViewModel(repository, ServerTimeProvider())
        advanceUntilIdle()

        viewModel.openDetail(original)
        advanceUntilIdle()
        viewModel.startEdit()
        val draft = requireNotNull(viewModel.uiState.value.draft).copy(weightKg = "70")
        viewModel.updateDraft(draft)
        viewModel.save()
        advanceUntilIdle()

        assertEquals(1, repository.updateCalls)
        assertEquals(2, viewModel.uiState.value.selectedMetric?.version)
        assertEquals(69.0, viewModel.uiState.value.selectedMetric?.weightKg ?: 0.0, 0.0)
        assertNull(viewModel.uiState.value.draft)
        assertTrue(viewModel.uiState.value.errorMessage?.contains("thay đổi ở nơi khác") == true)
    }

    @Test
    fun importedMeasurementsCannotBeEditedOrDeleted() = runBodyMetricTest {
        val imported = bodyMetric(id = METRIC_ID, sourceType = "HEALTH_CONNECT")
        val repository = FakeBodyMetricsRepository().apply { currentDetail = imported }
        val viewModel = BodyMetricsViewModel(repository, ServerTimeProvider())
        advanceUntilIdle()

        viewModel.openDetail(imported)
        advanceUntilIdle()
        viewModel.startEdit()
        viewModel.requestDelete()

        assertNull(viewModel.uiState.value.draft)
        assertFalse(viewModel.uiState.value.isDeleteConfirmationOpen)
        assertEquals(0, repository.updateCalls)
        assertEquals(0, repository.deleteCalls)
        assertNotNull(viewModel.uiState.value.errorMessage)
    }

    private fun runBodyMetricTest(block: suspend TestScope.() -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            block()
        } finally {
            Dispatchers.resetMain()
        }
    }

    private class FakeBodyMetricsRepository : BodyMetricsRepository {
        var metrics: List<BodyMetricDto> = emptyList()
        var currentDetail: BodyMetricDto? = null
        var failCreateOnce = false
        var failUpdateWithConflict = false
        var updateCalls = 0
        var deleteCalls = 0
        val createCalls = mutableListOf<Pair<String, BodyMetricCreateRequest>>()

        override suspend fun latest(): BodyMetricDto? = metrics.firstOrNull()

        override suspend fun list(query: BodyMetricQuery): ApiPageEnvelope<BodyMetricDto> =
            ApiPageEnvelope(metrics, ApiPageMeta(query.page, query.pageSize, metrics.size))

        override suspend fun get(id: String): BodyMetricDto =
            currentDetail ?: metrics.first { it.id == id }

        override suspend fun create(idempotencyKey: String, request: BodyMetricCreateRequest): BodyMetricDto {
            createCalls += idempotencyKey to request
            if (failCreateOnce) {
                failCreateOnce = false
                throw BodyMetricsFailure("NETWORK_UNAVAILABLE")
            }
            return bodyMetric(
                id = "00000000-0000-0000-0000-000000000021",
                measuredAt = request.measuredAt,
                version = 1,
            )
        }

        override suspend fun create(idempotencyKey: String, heightCm: Double, weightKg: Double): BodyMetricDto =
            create(idempotencyKey, BodyMetricCreateRequest(Instant.now().toString(), heightCm, weightKg))

        override suspend fun update(id: String, request: BodyMetricPatchRequest): BodyMetricDto {
            updateCalls += 1
            if (failUpdateWithConflict) throw BodyMetricsFailure("VERSION_CONFLICT", httpStatus = 409)
            return requireNotNull(currentDetail).copy(version = request.expectedVersion + 1)
        }

        override suspend fun delete(id: String, expectedVersion: Int) {
            deleteCalls += 1
        }
    }

    private companion object {
        const val METRIC_ID = "00000000-0000-0000-0000-000000000031"
    }
}
