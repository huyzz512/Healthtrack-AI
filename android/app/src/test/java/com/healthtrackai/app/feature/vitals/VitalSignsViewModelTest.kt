package com.healthtrackai.app.feature.vitals

import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageMeta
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VitalSignsViewModelTest {
    @Test
    fun initialQueryUsesUtcRangeAndSelectedMetric() = runVitalTest {
        val repository = FakeVitalSignsRepository()
        val viewModel = VitalSignsViewModel(repository, ServerTimeProvider(), ZoneId.of("UTC"))
        advanceUntilIdle()

        assertEquals("HEART_RATE", repository.queries.last().metric)
        assertTrue(repository.queries.last().from?.endsWith("Z") == true)
        assertTrue(repository.queries.last().to?.endsWith("Z") == true)
        assertEquals(20, repository.queries.last().pageSize)
    }

    @Test
    fun retryReusesIdempotencyKeyAndExactCreateBody() = runVitalTest {
        val repository = FakeVitalSignsRepository().apply { failCreateOnce = true }
        val viewModel = VitalSignsViewModel(repository, ServerTimeProvider(), ZoneId.of("UTC"))
        advanceUntilIdle()

        viewModel.startCreate()
        viewModel.updateDraft(requireNotNull(viewModel.uiState.value.draft).copy(heartRateBpm = "72"))
        viewModel.save()
        advanceUntilIdle()
        val failedOperation = requireNotNull(viewModel.uiState.value.pendingCreate)

        viewModel.save()
        advanceUntilIdle()

        assertEquals(2, repository.createCalls.size)
        assertEquals(failedOperation.idempotencyKey to failedOperation.request, repository.createCalls[1])
        assertNull(viewModel.uiState.value.pendingCreate)
        assertEquals("Đã lưu dấu hiệu sinh tồn lên máy chủ.", viewModel.uiState.value.statusMessage)
    }

    @Test
    fun importedReadingsCannotBeEditedOrDeleted() = runVitalTest {
        val imported = vitalSign(id = VITAL_ID, sourceType = "HEALTH_CONNECT")
        val repository = FakeVitalSignsRepository().apply { records = listOf(imported) }
        val viewModel = VitalSignsViewModel(repository, ServerTimeProvider(), ZoneId.of("UTC"))
        advanceUntilIdle()

        viewModel.openDetail(imported)
        advanceUntilIdle()
        viewModel.startEdit()
        viewModel.requestDelete()

        assertNull(viewModel.uiState.value.draft)
        assertFalse(viewModel.uiState.value.isDeleteConfirmationOpen)
        assertEquals(0, repository.updateCalls)
        assertEquals(0, repository.deleteCalls)
        assertTrue(viewModel.uiState.value.errorMessage != null)
    }

    @Test
    fun invalidInputShowsFieldErrorWithoutCallingRepository() = runVitalTest {
        val repository = FakeVitalSignsRepository()
        val viewModel = VitalSignsViewModel(repository, ServerTimeProvider(), ZoneId.of("UTC"))
        advanceUntilIdle()

        viewModel.startCreate()
        viewModel.updateDraft(requireNotNull(viewModel.uiState.value.draft).copy(heartRateBpm = "251"))
        viewModel.save()

        assertEquals(0, repository.createCalls.size)
        assertTrue(viewModel.uiState.value.fieldErrors.containsKey("heartRateBpm"))
    }

    @Test
    fun versionConflictReloadsCurrentRecordAndDoesNotRetryEdit() = runVitalTest {
        val original = vitalSign(id = VITAL_ID, version = 1)
        val latest = original.copy(heartRateBpm = 76.0, version = 2)
        val repository = FakeVitalSignsRepository().apply {
            records = listOf(original)
            currentDetail = latest
            failUpdateWithConflict = true
        }
        val viewModel = VitalSignsViewModel(repository, ServerTimeProvider(), ZoneId.of("UTC"))
        advanceUntilIdle()

        viewModel.openDetail(original)
        advanceUntilIdle()
        viewModel.startEdit()
        viewModel.updateDraft(requireNotNull(viewModel.uiState.value.draft).copy(heartRateBpm = "80"))
        viewModel.save()
        advanceUntilIdle()

        assertEquals(1, repository.updateCalls)
        assertEquals(2, viewModel.uiState.value.selectedRecord?.version)
        assertEquals(76.0, viewModel.uiState.value.selectedRecord?.heartRateBpm ?: 0.0, 0.0)
        assertNull(viewModel.uiState.value.draft)
        assertTrue(viewModel.uiState.value.errorMessage?.contains("thay đổi ở nơi khác") == true)
    }

    @Test
    fun serverMetricErrorIsMappedToEnteredFields() = runVitalTest {
        val repository = FakeVitalSignsRepository().apply { failCreateWithMetricError = true }
        val viewModel = VitalSignsViewModel(repository, ServerTimeProvider(), ZoneId.of("UTC"))
        advanceUntilIdle()

        viewModel.startCreate()
        viewModel.updateDraft(requireNotNull(viewModel.uiState.value.draft).copy(heartRateBpm = "72"))
        viewModel.save()
        advanceUntilIdle()

        assertEquals("HEALTH_METRIC_INVALID", repository.lastCreateFailure?.code)
        assertTrue(viewModel.uiState.value.fieldErrors.containsKey("heartRateBpm"))
        assertTrue(viewModel.uiState.value.errorMessage != null)
    }

    private fun runVitalTest(block: suspend TestScope.() -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            block()
        } finally {
            Dispatchers.resetMain()
        }
    }

    private class FakeVitalSignsRepository : VitalSignsRepository {
        var records: List<VitalSignDto> = emptyList()
        var currentDetail: VitalSignDto? = null
        var failCreateOnce = false
        var failCreateWithMetricError = false
        var failUpdateWithConflict = false
        var updateCalls = 0
        var deleteCalls = 0
        var lastCreateFailure: VitalSignsFailure? = null
        val queries = mutableListOf<VitalSignsQuery>()
        val createCalls = mutableListOf<Pair<String, VitalSignsCreateRequest>>()

        override suspend fun list(query: VitalSignsQuery): ApiPageEnvelope<VitalSignDto> {
            queries += query
            return ApiPageEnvelope(records, ApiPageMeta(query.page, query.pageSize, records.size))
        }

        override suspend fun get(id: String): VitalSignDto =
            currentDetail ?: records.first { it.id == id }

        override suspend fun create(idempotencyKey: String, request: VitalSignsCreateRequest): VitalSignDto {
            createCalls += idempotencyKey to request
            if (failCreateOnce) {
                failCreateOnce = false
                throw VitalSignsFailure("NETWORK_UNAVAILABLE")
            }
            if (failCreateWithMetricError) {
                lastCreateFailure = VitalSignsFailure("HEALTH_METRIC_INVALID")
                throw lastCreateFailure!!
            }
            return vitalSign(id = CREATED_ID, measuredAt = request.measuredAt)
        }

        override suspend fun update(id: String, request: VitalSignsPatchRequest): VitalSignDto {
            updateCalls += 1
            if (failUpdateWithConflict) throw VitalSignsFailure("VERSION_CONFLICT", httpStatus = 409)
            return requireNotNull(currentDetail).copy(version = request.expectedVersion + 1)
        }

        override suspend fun delete(id: String, expectedVersion: Int) {
            deleteCalls += 1
        }
    }

    private companion object {
        const val VITAL_ID = "00000000-0000-0000-0000-000000000051"
        const val CREATED_ID = "00000000-0000-0000-0000-000000000052"
    }
}
