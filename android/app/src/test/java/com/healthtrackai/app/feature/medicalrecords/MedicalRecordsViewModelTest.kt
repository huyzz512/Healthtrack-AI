package com.healthtrackai.app.feature.medicalrecords

import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.ApiFailure
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageMeta
import java.io.File
import java.io.InputStream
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
class MedicalRecordsViewModelTest {
    @Test
    fun retryReusesTheSameKeyAndExactUploadRequest() = runMedicalTest {
        val repository = FakeMedicalRecordsRepository().apply { failUploadOnce = true }
        val viewModel = MedicalRecordsViewModel(repository, FakeMedicalRecordsCache(), ServerTimeProvider())
        advanceUntilIdle()

        viewModel.startCreate()
        val stagedFile = StagedMedicalFile(File("staged.upload"), "record.pdf", "application/pdf", 5)
        viewModel.updateDraft(
            requireNotNull(viewModel.uiState.value.draft).copy(
                title = "Lab result",
                type = MedicalDocumentType.LAB_RESULT,
                stagedFile = stagedFile,
            ),
        )
        viewModel.submitUpload()
        advanceUntilIdle()
        val failedOperation = requireNotNull(viewModel.uiState.value.pendingUpload)

        viewModel.retryPendingUpload()
        advanceUntilIdle()

        assertEquals(2, repository.uploadCalls.size)
        assertEquals(failedOperation, repository.uploadCalls[1])
        assertNull(viewModel.uiState.value.pendingUpload)
        assertEquals("Đã tải hồ sơ y tế lên máy chủ.", viewModel.uiState.value.statusMessage)
    }

    @Test
    fun unknownDocumentTypeDoesNotCrashAndUsesSafeLabel() = runMedicalTest {
        val record = medicalDocument().copy(type = "FUTURE_TYPE")
        val repository = FakeMedicalRecordsRepository().apply { records = listOf(record) }
        val viewModel = MedicalRecordsViewModel(repository, FakeMedicalRecordsCache(), ServerTimeProvider())
        advanceUntilIdle()

        viewModel.openDetail(record)
        advanceUntilIdle()

        assertEquals("Loại chưa nhận diện", MedicalDocumentType.fromWire(viewModel.uiState.value.selectedRecord!!.type).label)
    }

    @Test
    fun idempotencyConflictCannotBeRetriedUntilUserExplicitlyAbandonsIt() = runMedicalTest {
        val repository = FakeMedicalRecordsRepository().apply { failureCode = "IDEMPOTENCY_CONFLICT" }
        val viewModel = MedicalRecordsViewModel(repository, FakeMedicalRecordsCache(), ServerTimeProvider())
        advanceUntilIdle()
        viewModel.startCreate()
        viewModel.updateDraft(
            requireNotNull(viewModel.uiState.value.draft).copy(
                title = "Lab result",
                type = MedicalDocumentType.LAB_RESULT,
                stagedFile = StagedMedicalFile(File("staged.upload"), "record.pdf", "application/pdf", 5),
            ),
        )

        viewModel.submitUpload()
        advanceUntilIdle()
        viewModel.retryPendingUpload()
        advanceUntilIdle()

        assertEquals(1, repository.uploadCalls.size)
        assertTrue(!viewModel.uiState.value.pendingUploadCanRetry)
        viewModel.abandonConflictedUpload()
        assertNull(viewModel.uiState.value.pendingUpload)
        assertTrue(viewModel.uiState.value.draft?.stagedFile != null)
    }

    private fun runMedicalTest(block: suspend TestScope.() -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            block()
        } finally {
            Dispatchers.resetMain()
        }
    }

    private class FakeMedicalRecordsRepository : MedicalRecordsRepository {
        var failUploadOnce = false
        var failureCode: String? = null
        var records: List<MedicalDocumentDto> = emptyList()
        val uploadCalls = mutableListOf<PendingMedicalUpload>()

        override suspend fun list(query: MedicalRecordsQuery): ApiPageEnvelope<MedicalDocumentDto> =
            ApiPageEnvelope(records, ApiPageMeta(query.page, query.pageSize, records.size))

        override suspend fun get(id: String): MedicalDocumentDto =
            records.firstOrNull { it.id == id } ?: medicalDocument(id)

        override suspend fun upload(
            idempotencyKey: String,
            request: MedicalDocumentUploadRequest,
            onProgress: (Long, Long) -> Unit,
        ): MedicalDocumentDto {
            uploadCalls += PendingMedicalUpload(idempotencyKey, request)
            onProgress(request.file.sizeBytes, request.file.sizeBytes)
            failureCode?.let { throw ApiFailure(it) }
            if (failUploadOnce) {
                failUploadOnce = false
                throw ApiFailure("NETWORK_UNAVAILABLE")
            }
            return medicalDocument().copy(title = request.title, type = request.type)
        }

        override suspend fun update(id: String, request: MedicalDocumentPatchRequest): MedicalDocumentDto =
            medicalDocument(id)

        override suspend fun delete(id: String) = Unit

        override suspend fun downloadContent(id: String, expectedContentType: String): CachedMedicalFile =
            CachedMedicalFile(File("cached.pdf"), expectedContentType)
    }

    private class FakeMedicalRecordsCache : MedicalRecordsCache {
        override suspend fun cacheDownload(
            recordId: String,
            input: InputStream,
            contentType: String,
            declaredLength: Long?,
        ): CachedMedicalFile = CachedMedicalFile(File("cached.pdf"), contentType)

        override fun clearAll() = Unit
        override fun deleteStagedFile(stagedFile: StagedMedicalFile) = Unit
        override fun deleteRecordCache(recordId: String) = Unit
    }

    private companion object {
        fun medicalDocument(id: String = "00000000-0000-0000-0000-000000000051") = MedicalDocumentDto(
            id = id,
            title = "Lab result",
            type = "LAB_RESULT",
            documentDate = null,
            originalName = "record.pdf",
            contentType = "application/pdf",
            sizeBytes = 5,
            createdAt = "2026-03-01T10:00:00Z",
            updatedAt = "2026-03-01T10:00:00Z",
        )
    }
}
