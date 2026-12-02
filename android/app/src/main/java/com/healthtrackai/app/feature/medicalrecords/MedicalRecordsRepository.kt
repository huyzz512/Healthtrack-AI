package com.healthtrackai.app.feature.medicalrecords

import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiFailure
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import com.healthtrackai.app.core.network.contract.ContractFormats
import com.healthtrackai.app.core.network.contract.parseApiFailure
import com.healthtrackai.app.feature.auth.AuthRepository
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.Buffer
import okio.BufferedSink
import okio.ForwardingSink
import okio.buffer
import retrofit2.Response

data class MedicalRecordsQuery(
    val page: Int = 1,
    val pageSize: Int = 20,
    val query: String? = null,
    val type: String? = null,
    val dateFrom: String? = null,
    val dateTo: String? = null,
)

data class MedicalDocumentUploadRequest(
    val title: String,
    val type: String,
    val documentDate: String?,
    val file: StagedMedicalFile,
)

data class MedicalDocumentPatchRequest(
    val title: String? = null,
    val type: String? = null,
    val documentDate: String? = null,
    val documentDateProvided: Boolean = false,
)

class MedicalRecordsFailure(
    code: String,
    httpStatus: Int? = null,
    cause: Throwable? = null,
    traceId: String? = null,
    details: kotlinx.serialization.json.JsonElement? = null,
    retryAfterSeconds: Long? = null,
) : ApiFailure(code, httpStatus, traceId, details, retryAfterSeconds, cause)

interface MedicalRecordsRepository {
    suspend fun list(query: MedicalRecordsQuery = MedicalRecordsQuery()): ApiPageEnvelope<MedicalDocumentDto>
    suspend fun get(id: String): MedicalDocumentDto
    suspend fun upload(
        idempotencyKey: String,
        request: MedicalDocumentUploadRequest,
        onProgress: (Long, Long) -> Unit,
    ): MedicalDocumentDto
    suspend fun update(id: String, request: MedicalDocumentPatchRequest): MedicalDocumentDto
    suspend fun delete(id: String)
    suspend fun downloadContent(id: String, expectedContentType: String): CachedMedicalFile
}

@Singleton
class DefaultMedicalRecordsRepository @Inject constructor(
    private val api: MedicalRecordsApi,
    private val authRepository: AuthRepository,
    private val json: Json,
    private val serverTimeProvider: ServerTimeProvider,
    private val fileCache: MedicalRecordsCache,
) : MedicalRecordsRepository {
    override suspend fun list(query: MedicalRecordsQuery): ApiPageEnvelope<MedicalDocumentDto> {
        validateQuery(query)
        val response = authorizedRequest {
            api.list(
                page = query.page,
                pageSize = query.pageSize,
                query = query.query?.trim()?.takeIf(String::isNotEmpty),
                type = query.type,
                dateFrom = query.dateFrom,
                dateTo = query.dateTo,
            )
        }
        if (!response.isSuccessful) {
            throw responseFailure(response.code(), response.errorBody()?.string(), response.headers()["Retry-After"])
        }
        val page = response.body() ?: throw MedicalRecordsFailure("SERVER_RESPONSE_INVALID", response.code())
        page.data.forEach(::validateResponse)
        return page
    }

    override suspend fun get(id: String): MedicalDocumentDto =
        data(authorizedRequest { api.get(requireId(id)) })

    override suspend fun upload(
        idempotencyKey: String,
        request: MedicalDocumentUploadRequest,
        onProgress: (Long, Long) -> Unit,
    ): MedicalDocumentDto {
        validateUuid(idempotencyKey)
        validateUpload(request)
        val fileBody = request.file.file.asRequestBody(request.file.contentType.toMediaType())
        val progressBody = ProgressRequestBody(fileBody, onProgress)
        val filePart = MultipartBody.Part.createFormData(
            name = "file",
            filename = request.file.originalName,
            body = progressBody,
        )
        val plainTextType = "text/plain; charset=utf-8".toMediaType()
        val title = request.title.trim().toRequestBody(plainTextType)
        val type = request.type.toRequestBody(plainTextType)
        val documentDate = request.documentDate?.toRequestBody(plainTextType)
        val response = authorizedRequest {
            api.upload(idempotencyKey, title, type, documentDate, filePart)
        }
        return data(response)
    }

    override suspend fun update(id: String, request: MedicalDocumentPatchRequest): MedicalDocumentDto {
        validateUuid(id)
        validatePatch(request)
        val body = request.toJsonObject()
        val response = authorizedRequest { api.update(id, body) }
        return data(response)
    }

    override suspend fun delete(id: String) {
        val response = authorizedRequest { api.delete(requireId(id)) }
        if (!response.isSuccessful) {
            throw responseFailure(response.code(), response.errorBody()?.string(), response.headers()["Retry-After"])
        }
    }

    override suspend fun downloadContent(id: String, expectedContentType: String): CachedMedicalFile {
        val response = authorizedRequest { api.content(requireId(id)) }
        if (!response.isSuccessful) {
            throw responseFailure(response.code(), response.errorBody()?.string(), response.headers()["Retry-After"])
        }
        val body = response.body() ?: throw MedicalRecordsFailure("SERVER_RESPONSE_INVALID", response.code())
        val responseContentType = response.headers()["Content-Type"]
            ?.substringBefore(';')
            ?.trim()
            ?: throw MedicalRecordsFailure("SERVER_RESPONSE_INVALID", response.code())
        if (responseContentType != expectedContentType) {
            body.close()
            throw MedicalRecordsFailure("SERVER_RESPONSE_INVALID", response.code())
        }
        val contentLength = response.headers()["Content-Length"]?.toLongOrNull()
        return fileCache.cacheDownload(id, body.byteStream(), responseContentType, contentLength)
    }

    private fun MedicalDocumentPatchRequest.toJsonObject(): JsonObject = buildJsonObject {
        title?.let { put("title", it.trim()) }
        type?.let { put("type", it) }
        if (documentDateProvided) {
            put("documentDate", documentDate?.let(::JsonPrimitive) ?: JsonNull)
        }
    }

    private suspend fun data(response: Response<ApiDataEnvelope<MedicalDocumentDto>>): MedicalDocumentDto {
        if (!response.isSuccessful) {
            throw responseFailure(response.code(), response.errorBody()?.string(), response.headers()["Retry-After"])
        }
        val document = response.body()?.data ?: throw MedicalRecordsFailure("SERVER_RESPONSE_INVALID", response.code())
        validateResponse(document)
        return document
    }

    private suspend fun <T> authorizedRequest(request: suspend () -> Response<T>): Response<T> =
        try {
            authRepository.authorizedRequest(request)
        } catch (failure: SerializationException) {
            throw MedicalRecordsFailure("SERVER_RESPONSE_INVALID", cause = failure)
        }

    private fun responseFailure(status: Int, body: String?, retryAfter: String?): MedicalRecordsFailure {
        val failure = parseApiFailure(status, body, json, retryAfter)
        return MedicalRecordsFailure(
            code = failure.code,
            httpStatus = failure.httpStatus,
            cause = failure,
            traceId = failure.traceId,
            details = failure.details,
            retryAfterSeconds = failure.retryAfterSeconds,
        )
    }

    private fun validateQuery(query: MedicalRecordsQuery) {
        if (query.page !in 1..MAX_PAGE ||
            query.pageSize !in 1..MAX_PAGE_SIZE ||
            (query.query != null && query.query.codePointCount(0, query.query.length) > MAX_TITLE_CODE_POINTS) ||
            (query.type != null && query.type !in DOCUMENT_TYPES)
        ) {
            throw MedicalRecordsFailure("VALIDATION_FAILED")
        }
        val from = query.dateFrom?.let(::parseDate)
        val to = query.dateTo?.let(::parseDate)
        if ((query.dateFrom != null && from == null) ||
            (query.dateTo != null && to == null) ||
            (from != null && to != null && from.isAfter(to))
        ) {
            throw MedicalRecordsFailure("VALIDATION_FAILED")
        }
    }

    private fun validateUpload(request: MedicalDocumentUploadRequest) {
        if (!isValidTitle(request.title) ||
            request.type !in DOCUMENT_TYPES ||
            (request.documentDate != null && !isValidDocumentDate(request.documentDate)) ||
            request.file.sizeBytes !in 1..MedicalFileValidator.MAX_FILE_BYTES ||
            !request.file.file.isFile ||
            request.file.file.length() != request.file.sizeBytes
        ) {
            throw MedicalRecordsFailure("VALIDATION_FAILED")
        }
        val format = MedicalFileValidator.resolveFormat(request.file.originalName, request.file.contentType)
        if (format.contentType != request.file.contentType) {
            throw MedicalRecordsFailure("FILE_TYPE_UNSUPPORTED")
        }
    }

    private fun validatePatch(request: MedicalDocumentPatchRequest) {
        if (request.title == null && request.type == null && !request.documentDateProvided) {
            throw MedicalRecordsFailure("VALIDATION_FAILED")
        }
        if ((request.title != null && !isValidTitle(request.title)) ||
            (request.type != null && request.type !in DOCUMENT_TYPES) ||
            (request.documentDateProvided && request.documentDate != null &&
                !isValidDocumentDate(request.documentDate))
        ) {
            throw MedicalRecordsFailure("VALIDATION_FAILED")
        }
    }

    private fun validateResponse(document: MedicalDocumentDto) {
        if (!isCanonicalUuid(document.id) ||
            !isValidTitle(document.title) ||
            document.sizeBytes !in 1..MedicalFileValidator.MAX_FILE_BYTES ||
            !isValidInstant(document.createdAt) ||
            !isValidInstant(document.updatedAt) ||
            (document.documentDate != null && parseDate(document.documentDate) == null) ||
            document.contentType !in CONTENT_TYPES
        ) {
            throw MedicalRecordsFailure("SERVER_RESPONSE_INVALID")
        }
    }

    private fun isValidTitle(value: String): Boolean {
        val trimmed = value.trim()
        val codePoints = trimmed.codePointCount(0, trimmed.length)
        return value == trimmed && codePoints in 1..MAX_TITLE_CODE_POINTS
    }

    private fun isValidDocumentDate(value: String): Boolean {
        val date = parseDate(value) ?: return false
        return !date.isAfter(serverTimeProvider.now().atZone(ZoneOffset.UTC).toLocalDate())
    }

    private fun parseDate(value: String): LocalDate? = ContractFormats.parseLocalDateOrNull(value)

    private fun isValidInstant(value: String): Boolean =
        runCatching { Instant.parse(value) }.isSuccess

    private fun requireId(value: String): String {
        validateUuid(value)
        return value
    }

    private fun validateUuid(value: String) {
        if (!isCanonicalUuid(value)) throw MedicalRecordsFailure("VALIDATION_FAILED")
    }

    private fun isCanonicalUuid(value: String): Boolean =
        runCatching { UUID.fromString(value).toString() == value.lowercase() }.getOrDefault(false)

    private companion object {
        const val MAX_PAGE = 1_000_000
        const val MAX_PAGE_SIZE = 100
        const val MAX_TITLE_CODE_POINTS = 150
        val DOCUMENT_TYPES = setOf("PRESCRIPTION", "LAB_RESULT", "MEDICAL_VISIT", "MEDICAL_IMAGE", "OTHER")
        val CONTENT_TYPES = setOf("application/pdf", "image/jpeg", "image/png")
    }
}

class ProgressRequestBody(
    private val delegate: RequestBody,
    private val onProgress: (Long, Long) -> Unit,
) : RequestBody() {
    override fun contentType() = delegate.contentType()

    override fun contentLength(): Long = delegate.contentLength()

    override fun writeTo(sink: BufferedSink) {
        val total = contentLength()
        var written = 0L
        val progressSink = object : ForwardingSink(sink) {
            override fun write(source: Buffer, byteCount: Long) {
                super.write(source, byteCount)
                written += byteCount
                onProgress(written, total)
            }
        }
        val bufferedSink = progressSink.buffer()
        delegate.writeTo(bufferedSink)
        bufferedSink.flush()
    }
}
