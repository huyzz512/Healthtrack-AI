package com.healthtrackai.app.feature.medicalrecords

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.ApiFailure
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class MedicalRecordDraft(
    val title: String = "",
    val type: MedicalDocumentType = MedicalDocumentType.OTHER,
    val documentDate: LocalDate? = null,
    val stagedFile: StagedMedicalFile? = null,
)

data class PendingMedicalUpload(
    val idempotencyKey: String,
    val request: MedicalDocumentUploadRequest,
)

data class MedicalRecordsUiState(
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isDetailLoading: Boolean = false,
    val isPreparingFile: Boolean = false,
    val isUploading: Boolean = false,
    val isDownloading: Boolean = false,
    val isSaving: Boolean = false,
    val currentPage: Int = 0,
    val pageSize: Int = 20,
    val total: Int = 0,
    val records: List<MedicalDocumentDto> = emptyList(),
    val selectedRecord: MedicalDocumentDto? = null,
    val searchQuery: String = "",
    val selectedType: MedicalDocumentType? = null,
    val dateFrom: LocalDate? = null,
    val dateTo: LocalDate? = null,
    val draft: MedicalRecordDraft? = null,
    val isEditing: Boolean = false,
    val pendingUpload: PendingMedicalUpload? = null,
    val pendingUploadCanRetry: Boolean = true,
    val uploadProgress: Float = 0f,
    val retryRemainingSeconds: Int = 0,
    val isDeleteConfirmationOpen: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
) {
    val hasMore: Boolean
        get() = records.size < total
}

sealed interface MedicalRecordsUiEffect {
    data class OpenCachedContent(val file: CachedMedicalFile) : MedicalRecordsUiEffect
}

class MedicalRecordsViewModel(
    private val repository: MedicalRecordsRepository,
    private val fileCache: MedicalRecordsCache,
    private val serverTimeProvider: ServerTimeProvider,
) : ViewModel() {
    private val _uiState = MutableStateFlow(MedicalRecordsUiState())
    val uiState: StateFlow<MedicalRecordsUiState> = _uiState.asStateFlow()
    private val effectChannel = kotlinx.coroutines.channels.Channel<MedicalRecordsUiEffect>(
        kotlinx.coroutines.channels.Channel.BUFFERED,
    )
    val effects = effectChannel.receiveAsFlow()
    private var listRequestSequence = 0
    private var detailRequestSequence = 0
    private var searchJob: Job? = null
    private var uploadJob: Job? = null
    private var downloadJob: Job? = null
    private var retryCountdownJob: Job? = null

    init {
        refresh()
    }

    fun refresh() {
        val sequence = ++listRequestSequence
        val query = createQuery(_uiState.value, page = 1) ?: return
        _uiState.value = _uiState.value.copy(isLoading = true, isLoadingMore = false, errorMessage = null)
        viewModelScope.launch {
            try {
                val page = repository.list(query)
                if (sequence == listRequestSequence) applyPage(page, append = false)
            } catch (failure: ApiFailure) {
                if (sequence == listRequestSequence) {
                    _uiState.value = _uiState.value.copy(isLoading = false, errorMessage = failure.message)
                }
            } catch (failure: IOException) {
                if (sequence == listRequestSequence) {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        errorMessage = "Không thể tải hồ sơ y tế. Hãy kiểm tra kết nối rồi thử lại.",
                    )
                }
            }
        }
    }

    fun loadMore() {
        val state = _uiState.value
        if (state.isLoading || state.isLoadingMore || !state.hasMore) return
        val query = createQuery(state, page = state.currentPage + 1) ?: return
        val sequence = listRequestSequence
        _uiState.value = state.copy(isLoadingMore = true, errorMessage = null)
        viewModelScope.launch {
            try {
                val page = repository.list(query)
                if (sequence == listRequestSequence) applyPage(page, append = true)
            } catch (failure: ApiFailure) {
                if (sequence == listRequestSequence) {
                    _uiState.value = _uiState.value.copy(isLoadingMore = false, errorMessage = failure.message)
                }
            } catch (failure: IOException) {
                if (sequence == listRequestSequence) {
                    _uiState.value = _uiState.value.copy(
                        isLoadingMore = false,
                        errorMessage = "Không thể tải thêm hồ sơ y tế. Hãy thử lại.",
                    )
                }
            }
        }
    }

    fun setSearchQuery(value: String) {
        val safeValue = value.codePoints()
            .limit(MAX_SEARCH_CODE_POINTS.toLong())
            .toArray()
            .let { String(it, 0, it.size) }
        _uiState.value = _uiState.value.copy(searchQuery = safeValue, errorMessage = null)
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MILLIS)
            refresh()
        }
    }

    fun selectType(type: MedicalDocumentType?) {
        if (type == MedicalDocumentType.UNKNOWN) return
        _uiState.value = _uiState.value.copy(selectedType = type, errorMessage = null)
        refresh()
    }

    fun setDateFrom(date: LocalDate?) {
        val state = _uiState.value
        if (date != null && state.dateTo != null && date.isAfter(state.dateTo)) {
            _uiState.value = state.copy(errorMessage = "Ngày bắt đầu không thể sau ngày kết thúc.")
            return
        }
        _uiState.value = state.copy(dateFrom = date, errorMessage = null)
        refresh()
    }

    fun setDateTo(date: LocalDate?) {
        val state = _uiState.value
        if (date != null && state.dateFrom != null && date.isBefore(state.dateFrom)) {
            _uiState.value = state.copy(errorMessage = "Ngày kết thúc không thể trước ngày bắt đầu.")
            return
        }
        _uiState.value = state.copy(dateTo = date, errorMessage = null)
        refresh()
    }

    fun clearDateRange() {
        _uiState.value = _uiState.value.copy(dateFrom = null, dateTo = null, errorMessage = null)
        refresh()
    }

    fun openDetail(record: MedicalDocumentDto) {
        val sequence = ++detailRequestSequence
        _uiState.value = _uiState.value.copy(selectedRecord = record, isDetailLoading = true, errorMessage = null)
        viewModelScope.launch {
            try {
                val current = repository.get(record.id)
                if (sequence == detailRequestSequence) {
                    _uiState.value = _uiState.value.copy(
                        selectedRecord = current,
                        records = _uiState.value.records.map { if (it.id == current.id) current else it },
                        isDetailLoading = false,
                    )
                }
            } catch (failure: ApiFailure) {
                if (sequence == detailRequestSequence) {
                    _uiState.value = _uiState.value.copy(isDetailLoading = false, errorMessage = failure.message)
                }
            } catch (failure: IOException) {
                if (sequence == detailRequestSequence) {
                    _uiState.value = _uiState.value.copy(
                        isDetailLoading = false,
                        errorMessage = "Không thể tải chi tiết hồ sơ y tế. Hãy thử lại.",
                    )
                }
            }
        }
    }

    fun closeDetail() {
        detailRequestSequence += 1
        _uiState.value = _uiState.value.copy(
            selectedRecord = null,
            isDetailLoading = false,
            isDeleteConfirmationOpen = false,
            errorMessage = null,
        )
    }

    fun startCreate() {
        if (_uiState.value.pendingUpload != null) {
            _uiState.value = _uiState.value.copy(
                errorMessage = "Hãy thử lại lần tải lên đang chờ trước khi bắt đầu hồ sơ mới.",
            )
            return
        }
        _uiState.value = _uiState.value.copy(
            draft = MedicalRecordDraft(),
            isEditing = false,
            errorMessage = null,
            statusMessage = null,
        )
    }

    fun startEdit() {
        val record = _uiState.value.selectedRecord ?: return
        _uiState.value = _uiState.value.copy(
            draft = MedicalRecordDraft(
                title = record.title,
                type = MedicalDocumentType.fromWire(record.type),
                documentDate = record.documentDate?.let(::parseDate),
            ),
            isEditing = true,
            errorMessage = null,
        )
    }

    fun updateDraft(draft: MedicalRecordDraft) {
        _uiState.value = _uiState.value.copy(draft = draft, errorMessage = null)
    }

    fun setFilePreparing() {
        _uiState.value = _uiState.value.copy(isPreparingFile = true, errorMessage = null)
    }

    fun setStagedFile(file: StagedMedicalFile) {
        val oldFile = _uiState.value.draft?.stagedFile
        _uiState.value = _uiState.value.copy(
            draft = _uiState.value.draft?.copy(stagedFile = file),
            isPreparingFile = false,
            errorMessage = null,
        )
        if (oldFile != null && oldFile.file != file.file) cleanupStagedFile(oldFile)
    }

    fun filePreparationCancelled() {
        _uiState.value = _uiState.value.copy(isPreparingFile = false)
    }

    fun filePreparationFailed(failure: Throwable) {
        val message = when (failure) {
            is MedicalFileValidationException -> failure.message
            is MedicalFileAccessException -> failure.message
            else -> "Không thể kiểm tra tệp đã chọn. Hãy thử chọn lại."
        }
        _uiState.value = _uiState.value.copy(isPreparingFile = false, errorMessage = message)
    }

    fun cancelEditor() {
        val state = _uiState.value
        val file = state.draft?.stagedFile
        _uiState.value = state.copy(
            draft = null,
            isEditing = false,
            isPreparingFile = false,
            errorMessage = null,
        )
        if (state.pendingUpload == null && file != null) cleanupStagedFile(file)
    }

    fun submitUpload() {
        val state = _uiState.value
        if (state.isUploading || state.isPreparingFile) return
        val draft = state.draft ?: return
        val file = draft.stagedFile
        if (file == null) {
            _uiState.value = state.copy(errorMessage = "Hãy chọn tệp hồ sơ y tế.")
            return
        }
        val title = draft.title.trim()
        if (title.codePointCount(0, title.length) !in 1..MAX_TITLE_CODE_POINTS) {
            _uiState.value = state.copy(errorMessage = "Tiêu đề phải có từ 1 đến 150 ký tự.")
            return
        }
        if (draft.type.wireValue == null) {
            _uiState.value = state.copy(errorMessage = "Hãy chọn loại hồ sơ.")
            return
        }
        if (draft.documentDate?.isAfter(maximumDocumentDate()) == true) {
            _uiState.value = state.copy(errorMessage = "Ngày tài liệu không thể ở tương lai.")
            return
        }
        val request = MedicalDocumentUploadRequest(
            title = title,
            type = draft.type.wireValue,
            documentDate = draft.documentDate?.toString(),
            file = file,
        )
        val pending = PendingMedicalUpload(UUID.randomUUID().toString(), request)
        _uiState.value = state.copy(pendingUpload = pending, pendingUploadCanRetry = true)
        uploadPending(pending)
    }

    fun retryPendingUpload() {
        val state = _uiState.value
        val pending = state.pendingUpload ?: return
        if (state.isUploading || state.retryRemainingSeconds > 0 || !state.pendingUploadCanRetry) return
        uploadPending(pending)
    }

    fun cancelUpload() {
        val state = _uiState.value
        if (!state.isUploading) return
        uploadJob?.cancel()
        _uiState.value = state.copy(
            isUploading = false,
            uploadProgress = 0f,
            statusMessage = "Đã dừng truyền. Nếu máy chủ chưa xác nhận, hãy thử lại cùng thao tác.",
            errorMessage = null,
        )
    }

    fun abandonConflictedUpload() {
        val state = _uiState.value
        if (state.pendingUpload == null || state.isUploading || state.pendingUploadCanRetry) return
        _uiState.value = state.copy(
            pendingUpload = null,
            pendingUploadCanRetry = true,
            uploadProgress = 0f,
            errorMessage = null,
            statusMessage = "Đã bỏ thao tác đang xung đột. Kiểm tra thông tin trước khi gửi yêu cầu mới.",
        )
    }

    fun downloadContent(record: MedicalDocumentDto) {
        if (_uiState.value.isDownloading || _uiState.value.retryRemainingSeconds > 0) return
        _uiState.value = _uiState.value.copy(isDownloading = true, errorMessage = null)
        downloadJob = viewModelScope.launch {
            try {
                val file = repository.downloadContent(record.id, record.contentType)
                _uiState.value = _uiState.value.copy(isDownloading = false, retryRemainingSeconds = 0)
                effectChannel.send(MedicalRecordsUiEffect.OpenCachedContent(file))
            } catch (failure: ApiFailure) {
                _uiState.value = _uiState.value.copy(isDownloading = false, errorMessage = failure.message)
                updateRetryCountdown(failure)
            } catch (failure: MedicalFileValidationException) {
                _uiState.value = _uiState.value.copy(isDownloading = false, errorMessage = failure.message)
            } catch (failure: MedicalFileAccessException) {
                _uiState.value = _uiState.value.copy(isDownloading = false, errorMessage = failure.message)
            } catch (failure: IOException) {
                _uiState.value = _uiState.value.copy(
                    isDownloading = false,
                    errorMessage = "Không thể tải hồ sơ y tế. Hãy kiểm tra kết nối rồi thử lại.",
                )
            }
        }
    }

    fun requestDelete() {
        _uiState.value = _uiState.value.copy(isDeleteConfirmationOpen = true, errorMessage = null)
    }

    fun cancelDelete() {
        _uiState.value = _uiState.value.copy(isDeleteConfirmationOpen = false)
    }

    fun confirmDelete() {
        val record = _uiState.value.selectedRecord ?: return
        if (_uiState.value.isSaving) return
        _uiState.value = _uiState.value.copy(isSaving = true, isDeleteConfirmationOpen = false, errorMessage = null)
        viewModelScope.launch {
            try {
                repository.delete(record.id)
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    selectedRecord = null,
                    statusMessage = "Đã xóa mềm hồ sơ y tế.",
                )
                cleanupRecordCache(record.id)
                refresh()
            } catch (failure: ApiFailure) {
                _uiState.value = _uiState.value.copy(isSaving = false, errorMessage = failure.message)
                updateRetryCountdown(failure)
            } catch (failure: IOException) {
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    errorMessage = "Không thể xóa hồ sơ y tế. Hãy thử lại.",
                )
            }
        }
    }

    fun saveMetadata() {
        val state = _uiState.value
        val draft = state.draft ?: return
        val record = state.selectedRecord ?: return
        val documentDate = draft.documentDate?.toString()
        val request = MedicalDocumentPatchRequest(
            title = draft.title.trim().takeIf { it != record.title },
            type = draft.type.wireValue?.takeIf { it != record.type },
            documentDate = documentDate,
            documentDateProvided = documentDate != record.documentDate,
        )
        if (request.title == null && request.type == null && !request.documentDateProvided) {
            _uiState.value = state.copy(errorMessage = "Không có thay đổi để lưu.")
            return
        }
        if (_uiState.value.isSaving) return
        _uiState.value = state.copy(isSaving = true, errorMessage = null)
        viewModelScope.launch {
            try {
                val updated = repository.update(record.id, request)
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    draft = null,
                    selectedRecord = updated,
                    records = _uiState.value.records.map { if (it.id == updated.id) updated else it },
                    statusMessage = "Đã cập nhật thông tin hồ sơ y tế.",
                )
                refresh()
            } catch (failure: ApiFailure) {
                _uiState.value = _uiState.value.copy(isSaving = false, errorMessage = failure.message)
                updateRetryCountdown(failure)
            } catch (failure: IOException) {
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    errorMessage = "Không thể cập nhật hồ sơ y tế. Hãy thử lại.",
                )
            }
        }
    }

    fun dismissError() {
        _uiState.value = _uiState.value.copy(errorMessage = null)
    }

    fun maximumDocumentDate(): LocalDate =
        serverTimeProvider.now().atZone(ZoneOffset.UTC).toLocalDate()

    fun openContentFailed() {
        _uiState.value = _uiState.value.copy(
            errorMessage = "Không tìm thấy ứng dụng phù hợp để mở tệp. Tệp vẫn nằm trong bộ nhớ riêng của ứng dụng.",
        )
    }

    private fun uploadPending(pending: PendingMedicalUpload) {
        if (_uiState.value.isUploading || _uiState.value.retryRemainingSeconds > 0) return
        retryCountdownJob?.cancel()
        _uiState.value = _uiState.value.copy(
            isUploading = true,
            uploadProgress = 0f,
            retryRemainingSeconds = 0,
            pendingUploadCanRetry = true,
            errorMessage = null,
            statusMessage = null,
        )
        uploadJob = viewModelScope.launch {
            try {
                val uploaded = repository.upload(pending.idempotencyKey, pending.request) { sent, total ->
                    if (total > 0) {
                        val progress = (sent.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                        val current = _uiState.value
                        if (current.isUploading && current.pendingUpload?.idempotencyKey == pending.idempotencyKey) {
                            _uiState.value = current.copy(uploadProgress = progress)
                        }
                    }
                }
                _uiState.value = _uiState.value.copy(
                    isUploading = false,
                    pendingUpload = null,
                    draft = null,
                    isEditing = false,
                    uploadProgress = 1f,
                    selectedRecord = uploaded,
                    statusMessage = "Đã tải hồ sơ y tế lên máy chủ.",
                )
                cleanupStagedFile(pending.request.file)
                refresh()
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: ApiFailure) {
                handleUploadFailure(pending, failure)
            } catch (failure: IOException) {
                _uiState.value = _uiState.value.copy(
                    isUploading = false,
                    uploadProgress = 0f,
                    errorMessage = "Không thể tải tệp lên máy chủ. Có thể thử lại cùng thao tác.",
                )
            }
        }
    }

    private fun handleUploadFailure(pending: PendingMedicalUpload, failure: ApiFailure) {
        val rejectedBeforeStorage = failure.code in setOf(
            "FILE_TYPE_UNSUPPORTED",
            "FILE_TOO_LARGE",
            "REQUEST_TOO_LARGE",
        )
        val validationRejected = failure.code == "VALIDATION_FAILED"
        val deletedReplay = failure.code == "RESOURCE_DELETED"
        _uiState.value = _uiState.value.copy(
            isUploading = false,
            pendingUpload = if (rejectedBeforeStorage || validationRejected || deletedReplay) null else pending,
            pendingUploadCanRetry = failure.code != "IDEMPOTENCY_CONFLICT",
            draft = when {
                deletedReplay -> null
                rejectedBeforeStorage -> _uiState.value.draft?.copy(stagedFile = null)
                else -> _uiState.value.draft
            },
            uploadProgress = 0f,
            errorMessage = failure.message,
            statusMessage = if (deletedReplay) "Thao tác trước đó đã bị xóa; không tạo lại hồ sơ." else null,
        )
        updateRetryCountdown(failure)
        if (rejectedBeforeStorage || deletedReplay) cleanupStagedFile(pending.request.file)
    }

    private fun updateRetryCountdown(failure: ApiFailure) {
        val seconds = when (failure.code) {
            "FILE_TRANSFER_LIMITED" -> (failure.retryAfterSeconds ?: DEFAULT_TRANSFER_RETRY_SECONDS)
                .coerceIn(1, MAX_RETRY_SECONDS)
                .toInt()
            "UPLOAD_IN_PROGRESS" -> UPLOAD_IN_PROGRESS_RETRY_SECONDS
            else -> return
        }
        retryCountdownJob?.cancel()
        _uiState.value = _uiState.value.copy(retryRemainingSeconds = seconds)
        retryCountdownJob = viewModelScope.launch {
            var remaining = seconds
            while (remaining > 0) {
                delay(1_000)
                remaining -= 1
                _uiState.value = _uiState.value.copy(retryRemainingSeconds = remaining)
            }
        }
    }

    private fun createQuery(state: MedicalRecordsUiState, page: Int): MedicalRecordsQuery? {
        if (state.dateFrom != null && state.dateTo != null && state.dateFrom.isAfter(state.dateTo)) {
            _uiState.value = state.copy(errorMessage = "Khoảng ngày không hợp lệ.")
            return null
        }
        return MedicalRecordsQuery(
            page = page,
            pageSize = state.pageSize.coerceIn(1, MAX_PAGE_SIZE),
            query = state.searchQuery.trim().takeIf(String::isNotEmpty),
            type = state.selectedType?.wireValue,
            dateFrom = state.dateFrom?.toString(),
            dateTo = state.dateTo?.toString(),
        )
    }

    private fun applyPage(page: ApiPageEnvelope<MedicalDocumentDto>, append: Boolean) {
        val state = _uiState.value
        val records = if (append) state.records + page.data else page.data
        _uiState.value = state.copy(
            isLoading = false,
            isLoadingMore = false,
            currentPage = page.meta.page,
            total = page.meta.total,
            records = records.distinctBy(MedicalDocumentDto::id),
        )
    }

    private fun parseDate(value: String): LocalDate? =
        com.healthtrackai.app.core.network.contract.ContractFormats.parseLocalDateOrNull(value)

    private fun cleanupStagedFile(file: StagedMedicalFile) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                fileCache.deleteStagedFile(file)
            } catch (failure: IOException) {
                _uiState.value = _uiState.value.copy(
                    errorMessage = "Thao tác đã hoàn tất nhưng không dọn được tệp tạm riêng của ứng dụng.",
                )
            }
        }
    }

    private fun cleanupRecordCache(recordId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                fileCache.deleteRecordCache(recordId)
            } catch (failure: IOException) {
                _uiState.value = _uiState.value.copy(
                    errorMessage = "Hồ sơ đã xóa nhưng không dọn được bản xem tạm.",
                )
            }
        }
    }

    override fun onCleared() {
        uploadJob?.cancel()
        downloadJob?.cancel()
        searchJob?.cancel()
        retryCountdownJob?.cancel()
        super.onCleared()
    }

    private companion object {
        const val MAX_PAGE_SIZE = 100
        const val MAX_SEARCH_CODE_POINTS = 150
        const val SEARCH_DEBOUNCE_MILLIS = 350L
        const val DEFAULT_TRANSFER_RETRY_SECONDS = 5L
        const val MAX_RETRY_SECONDS = 300L
        const val UPLOAD_IN_PROGRESS_RETRY_SECONDS = 2
        const val MAX_TITLE_CODE_POINTS = 150
    }
}
