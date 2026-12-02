package com.healthtrackai.app.feature.medicalrecords

import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageMeta
import com.healthtrackai.app.feature.auth.FakeAuthRepository
import java.io.File
import java.io.InputStream
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.ResponseBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class MedicalRecordsRepositoryTest {
    @Test
    fun listForwardsPaginationSearchAndDocumentFilters() = runTest {
        val api = FakeMedicalRecordsApi()
        val query = MedicalRecordsQuery(
            page = 2,
            pageSize = 50,
            query = " xét nghiệm ",
            type = "LAB_RESULT",
            dateFrom = "2026-03-01",
            dateTo = "2026-03-31",
        )

        repository(api).list(query)

        assertEquals(query.copy(query = "xét nghiệm"), api.lastQuery)
    }

    @Test
    fun rejectsPageSizeAboveContractLimitBeforeRequest() = runTest {
        val api = FakeMedicalRecordsApi()
        val failure = try {
            repository(api).list(MedicalRecordsQuery(pageSize = 101))
            error("Expected invalid page size")
        } catch (failure: MedicalRecordsFailure) {
            failure
        }

        assertEquals("VALIDATION_FAILED", failure.code)
        assertNull(api.lastQuery)
    }

    @Test
    fun uploadRetainsIdempotencyKeyAndMultipartMetadata() = runTest {
        val api = FakeMedicalRecordsApi()
        val file = File.createTempFile("medical-record-test", ".pdf").apply {
            writeBytes(byteArrayOf(0x25, 0x50, 0x44, 0x46, 0x2D))
        }
        try {
            val staged = StagedMedicalFile(file, "record.pdf", "application/pdf", file.length())
            val key = "a18b9030-9538-4a2d-a984-6dca5c42e961"

            repository(api).upload(
                key,
                MedicalDocumentUploadRequest(
                    "Lab result",
                    "LAB_RESULT",
                    LocalDate.now(ZoneOffset.UTC).minusDays(1).toString(),
                    staged,
                ),
            ) { _, _ -> }

            assertEquals(key, api.lastIdempotencyKey)
            assertEquals("Lab result", api.lastTitle)
            assertEquals("LAB_RESULT", api.lastType)
            assertEquals(LocalDate.now(ZoneOffset.UTC).minusDays(1).toString(), api.lastDocumentDate)
            assertEquals("record.pdf", api.lastFile?.headers?.get("Content-Disposition")?.let(::extractFilename))
        } finally {
            file.delete()
        }
    }

    @Test
    fun patchSerializesExplicitNullWhenClearingDocumentDate() = runTest {
        val api = FakeMedicalRecordsApi()

        repository(api).update(
            DOCUMENT_ID,
            MedicalDocumentPatchRequest(documentDate = null, documentDateProvided = true),
        )

        assertEquals(JsonNull, api.lastPatch?.get("documentDate"))
    }

    @Test
    fun mapsTransferLimitAndRetryDelayWithoutFallbackSuccess() = runTest {
        val api = FakeMedicalRecordsApi().apply {
            uploadResponse = Response.error(
                429,
                """{"error":{"code":"FILE_TRANSFER_LIMITED","message":"limited","details":{"retryAfterSeconds":5},"traceId":"test-trace"}}"""
                    .toResponseBody("application/json".toMediaType()),
            )
        }
        val file = File.createTempFile("medical-record-test", ".pdf").apply {
            writeBytes(byteArrayOf(0x25, 0x50, 0x44, 0x46, 0x2D))
        }
        try {
            val failure = try {
                repository(api).upload(
                    "a18b9030-9538-4a2d-a984-6dca5c42e961",
                    MedicalDocumentUploadRequest(
                        "Lab result",
                        "LAB_RESULT",
                        null,
                        StagedMedicalFile(file, "record.pdf", "application/pdf", file.length()),
                    ),
                ) { _, _ -> }
                error("Expected transfer limit")
            } catch (failure: MedicalRecordsFailure) {
                failure
            }

            assertEquals("FILE_TRANSFER_LIMITED", failure.code)
            assertEquals(5L, failure.retryAfterSeconds)
        } finally {
            file.delete()
        }
    }

    private fun repository(api: FakeMedicalRecordsApi) = DefaultMedicalRecordsRepository(
        api = api,
        authRepository = object : FakeAuthRepository() {
            override suspend fun <T> authorizedRequest(request: suspend () -> Response<T>): Response<T> = request()
        },
        json = Json { ignoreUnknownKeys = true },
        serverTimeProvider = ServerTimeProvider(),
        fileCache = FakeMedicalRecordsCache(),
    )

    private class FakeMedicalRecordsApi : MedicalRecordsApi {
        var lastQuery: MedicalRecordsQuery? = null
        var lastIdempotencyKey: String? = null
        var lastTitle: String? = null
        var lastType: String? = null
        var lastDocumentDate: String? = null
        var lastFile: MultipartBody.Part? = null
        var lastPatch: kotlinx.serialization.json.JsonObject? = null
        var uploadResponse: Response<ApiDataEnvelope<MedicalDocumentDto>>? = null

        override suspend fun list(
            page: Int,
            pageSize: Int,
            query: String?,
            type: String?,
            dateFrom: String?,
            dateTo: String?,
        ): Response<ApiPageEnvelope<MedicalDocumentDto>> {
            lastQuery = MedicalRecordsQuery(page, pageSize, query, type, dateFrom, dateTo)
            return Response.success(ApiPageEnvelope(emptyList(), ApiPageMeta(page, pageSize, 0)))
        }

        override suspend fun upload(
            idempotencyKey: String,
            title: RequestBody,
            type: RequestBody,
            documentDate: RequestBody?,
            file: MultipartBody.Part,
        ): Response<ApiDataEnvelope<MedicalDocumentDto>> {
            lastIdempotencyKey = idempotencyKey
            lastTitle = title.readText()
            lastType = type.readText()
            lastDocumentDate = documentDate?.readText()
            lastFile = file
            return uploadResponse ?: Response.success(ApiDataEnvelope(medicalDocument()))
        }

        override suspend fun get(id: String): Response<ApiDataEnvelope<MedicalDocumentDto>> =
            Response.success(ApiDataEnvelope(medicalDocument(id)))

        override suspend fun update(
            id: String,
            request: kotlinx.serialization.json.JsonObject,
        ): Response<ApiDataEnvelope<MedicalDocumentDto>> {
            lastPatch = request
            return Response.success(ApiDataEnvelope(medicalDocument(id)))
        }

        override suspend fun delete(id: String): Response<Unit> = Response.success(Unit)

        override suspend fun content(id: String): Response<ResponseBody> =
            Response.success(byteArrayOf(0x25, 0x50, 0x44, 0x46, 0x2D).toResponseBody())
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
        const val DOCUMENT_ID = "00000000-0000-0000-0000-000000000051"

        fun medicalDocument(id: String = DOCUMENT_ID) = MedicalDocumentDto(
            id = id,
            title = "Lab result",
            type = "LAB_RESULT",
            documentDate = "2026-03-01",
            originalName = "record.pdf",
            contentType = "application/pdf",
            sizeBytes = 5,
            createdAt = "2026-03-01T10:00:00Z",
            updatedAt = "2026-03-01T10:00:00Z",
        )
    }
}

private fun RequestBody.readText(): String = Buffer().also(::writeTo).readUtf8()

private fun extractFilename(contentDisposition: String): String? =
    Regex("""filename="([^"]+)"""").find(contentDisposition)?.groupValues?.getOrNull(1)
