package com.healthtrackai.app.feature.bodymetrics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.ApiFailure
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

data class BodyMetricDraft(
    val measuredAt: String,
    val heightCm: String = "",
    val weightKg: String = "",
)

data class PendingBodyMetricCreate(
    val idempotencyKey: String,
    val request: BodyMetricCreateRequest,
)

data class BodyMetricsUiState(
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isDetailLoading: Boolean = false,
    val isSaving: Boolean = false,
    val currentPage: Int = 0,
    val pageSize: Int = 20,
    val total: Int = 0,
    val metrics: List<BodyMetricDto> = emptyList(),
    val selectedMetric: BodyMetricDto? = null,
    val draft: BodyMetricDraft? = null,
    val isEditing: Boolean = false,
    val pendingCreate: PendingBodyMetricCreate? = null,
    val isDeleteConfirmationOpen: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
) {
    val hasMore: Boolean
        get() = metrics.size < total
}

sealed interface BodyMetricsUiEffect {
    data object DataChanged : BodyMetricsUiEffect
}

class BodyMetricsViewModel(
    private val repository: BodyMetricsRepository,
    private val serverTimeProvider: ServerTimeProvider,
) : ViewModel() {
    private val _uiState = MutableStateFlow(BodyMetricsUiState())
    val uiState: StateFlow<BodyMetricsUiState> = _uiState.asStateFlow()
    private val effectChannel = Channel<BodyMetricsUiEffect>(Channel.BUFFERED)
    val effects = effectChannel.receiveAsFlow()
    private var listRequestSequence = 0
    private var detailRequestSequence = 0

    init {
        refresh()
    }

    fun refresh() {
        val sequence = ++listRequestSequence
        _uiState.value = _uiState.value.copy(
            isLoading = true,
            isLoadingMore = false,
            errorMessage = null,
        )
        viewModelScope.launch {
            try {
                val page = repository.list(BodyMetricQuery(page = 1, pageSize = _uiState.value.pageSize))
                if (sequence == listRequestSequence) {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        currentPage = page.meta.page,
                        total = page.meta.total,
                        metrics = page.data.distinctBy(BodyMetricDto::id),
                        errorMessage = null,
                    )
                }
            } catch (failure: ApiFailure) {
                if (sequence == listRequestSequence) {
                    _uiState.value = _uiState.value.copy(isLoading = false, errorMessage = failure.message)
                }
            }
        }
    }

    fun loadMore() {
        val state = _uiState.value
        if (state.isLoading || state.isLoadingMore || !state.hasMore) return
        val sequence = listRequestSequence
        val nextPage = state.currentPage + 1
        _uiState.value = state.copy(isLoadingMore = true, errorMessage = null)
        viewModelScope.launch {
            try {
                val page = repository.list(BodyMetricQuery(page = nextPage, pageSize = state.pageSize))
                if (sequence == listRequestSequence) {
                    _uiState.value = _uiState.value.copy(
                        isLoadingMore = false,
                        currentPage = page.meta.page,
                        total = page.meta.total,
                        metrics = (_uiState.value.metrics + page.data).distinctBy(BodyMetricDto::id),
                        errorMessage = null,
                    )
                }
            } catch (failure: ApiFailure) {
                if (sequence == listRequestSequence) {
                    _uiState.value = _uiState.value.copy(isLoadingMore = false, errorMessage = failure.message)
                }
            }
        }
    }

    fun openDetail(metric: BodyMetricDto) {
        val sequence = ++detailRequestSequence
        _uiState.value = _uiState.value.copy(
            selectedMetric = metric,
            isDetailLoading = true,
            errorMessage = null,
        )
        viewModelScope.launch {
            try {
                val current = repository.get(metric.id)
                if (sequence == detailRequestSequence) {
                    _uiState.value = _uiState.value.copy(selectedMetric = current, isDetailLoading = false)
                }
            } catch (failure: ApiFailure) {
                if (sequence == detailRequestSequence) {
                    _uiState.value = _uiState.value.copy(isDetailLoading = false, errorMessage = failure.message)
                }
            }
        }
    }
    fun openResource(id: String) { viewModelScope.launch { try {openDetail(repository.get(id))} catch(e:ApiFailure){_uiState.value=_uiState.value.copy(errorMessage=e.message)} } }

    fun closeDetail() {
        detailRequestSequence += 1
        _uiState.value = _uiState.value.copy(
            selectedMetric = null,
            isDetailLoading = false,
            isDeleteConfirmationOpen = false,
        )
    }

    fun startCreate() {
        val measuredAt = serverTimeProvider.now().truncatedTo(ChronoUnit.MILLIS).toString()
        _uiState.value = _uiState.value.copy(
            draft = BodyMetricDraft(measuredAt = measuredAt),
            isEditing = false,
            pendingCreate = null,
            errorMessage = null,
        )
    }

    fun startEdit() {
        val metric = _uiState.value.selectedMetric ?: return
        if (metric.sourceType != USER_INPUT_SOURCE) {
            _uiState.value = _uiState.value.copy(errorMessage = "Chỉ số từ nguồn ngoài chỉ xem được, không thể chỉnh sửa.")
            return
        }
        _uiState.value = _uiState.value.copy(
            draft = BodyMetricDraft(
                measuredAt = metric.measuredAt,
                heightCm = metric.heightCm?.toString().orEmpty(),
                weightKg = metric.weightKg?.toString().orEmpty(),
            ),
            isEditing = true,
            errorMessage = null,
        )
    }

    fun updateDraft(draft: BodyMetricDraft) {
        _uiState.value = _uiState.value.copy(
            draft = draft,
            pendingCreate = null,
            errorMessage = null,
        )
    }

    fun cancelEditor() {
        _uiState.value = _uiState.value.copy(
            draft = null,
            pendingCreate = null,
            isEditing = false,
            errorMessage = null,
        )
    }

    fun save() {
        val state = _uiState.value
        val draft = state.draft ?: return
        if (state.isSaving) return
        if (state.isEditing) saveEdit(draft) else saveCreate(draft, state.pendingCreate)
    }

    fun requestDelete() {
        val metric = _uiState.value.selectedMetric ?: return
        if (metric.sourceType != USER_INPUT_SOURCE) {
            _uiState.value = _uiState.value.copy(errorMessage = "Chỉ số từ nguồn ngoài chỉ xem được, không thể xóa.")
            return
        }
        _uiState.value = _uiState.value.copy(isDeleteConfirmationOpen = true, errorMessage = null)
    }

    fun cancelDelete() {
        _uiState.value = _uiState.value.copy(isDeleteConfirmationOpen = false)
    }

    fun confirmDelete() {
        val metric = _uiState.value.selectedMetric ?: return
        if (_uiState.value.isSaving) return
        if (metric.sourceType != USER_INPUT_SOURCE) {
            requestDelete()
            return
        }
        _uiState.value = _uiState.value.copy(isSaving = true, isDeleteConfirmationOpen = false, errorMessage = null)
        viewModelScope.launch {
            try {
                repository.delete(metric.id, metric.version)
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    selectedMetric = null,
                    statusMessage = "Đã xóa số đo trên máy chủ.",
                )
                refresh()
                effectChannel.send(BodyMetricsUiEffect.DataChanged)
            } catch (failure: BodyMetricsFailure) {
                if (failure.code == "VERSION_CONFLICT") {
                    reloadAfterConflict(metric.id)
                } else {
                    _uiState.value = _uiState.value.copy(isSaving = false, errorMessage = failure.message)
                }
            } catch (failure: ApiFailure) {
                _uiState.value = _uiState.value.copy(isSaving = false, errorMessage = failure.message)
            }
        }
    }

    private fun saveCreate(draft: BodyMetricDraft, pending: PendingBodyMetricCreate?) {
        val operation = pending ?: try {
            PendingBodyMetricCreate(
                idempotencyKey = UUID.randomUUID().toString(),
                request = BodyMetricCreateRequest(
                    measuredAt = draft.measuredAt,
                    heightCm = parseNumber(draft.heightCm),
                    weightKg = parseNumber(draft.weightKg),
                ),
            )
        } catch (_: IllegalArgumentException) {
            _uiState.value = _uiState.value.copy(errorMessage = INVALID_METRICS_MESSAGE)
            return
        }
        _uiState.value = _uiState.value.copy(
            isSaving = true,
            pendingCreate = operation,
            errorMessage = null,
            statusMessage = null,
        )
        viewModelScope.launch {
            try {
                val created = repository.create(operation.idempotencyKey, operation.request)
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    draft = null,
                    pendingCreate = null,
                    metrics = listOf(created) + _uiState.value.metrics.filterNot { it.id == created.id },
                    total = _uiState.value.total + 1,
                    selectedMetric = created,
                    statusMessage = "Đã lưu số đo lên máy chủ.",
                )
                refresh()
                effectChannel.send(BodyMetricsUiEffect.DataChanged)
            } catch (failure: ApiFailure) {
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    pendingCreate = operation,
                    errorMessage = failure.message,
                )
            }
        }
    }

    private fun saveEdit(draft: BodyMetricDraft) {
        val metric = _uiState.value.selectedMetric ?: return
        if (metric.sourceType != USER_INPUT_SOURCE) {
            _uiState.value = _uiState.value.copy(errorMessage = "Chỉ số từ nguồn ngoài chỉ xem được, không thể chỉnh sửa.")
            return
        }
        val request = try {
            BodyMetricPatchRequest(
                expectedVersion = metric.version,
                measuredAt = draft.measuredAt,
                heightCm = parseNumber(draft.heightCm),
                weightKg = parseNumber(draft.weightKg),
            )
        } catch (_: IllegalArgumentException) {
            _uiState.value = _uiState.value.copy(errorMessage = INVALID_METRICS_MESSAGE)
            return
        }
        _uiState.value = _uiState.value.copy(isSaving = true, errorMessage = null, statusMessage = null)
        viewModelScope.launch {
            try {
                val updated = repository.update(metric.id, request)
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    selectedMetric = updated,
                    draft = null,
                    isEditing = false,
                    metrics = _uiState.value.metrics.map { if (it.id == updated.id) updated else it },
                    statusMessage = "Đã cập nhật số đo trên máy chủ.",
                )
                effectChannel.send(BodyMetricsUiEffect.DataChanged)
            } catch (failure: BodyMetricsFailure) {
                if (failure.code == "VERSION_CONFLICT") {
                    reloadAfterConflict(metric.id)
                } else {
                    _uiState.value = _uiState.value.copy(isSaving = false, errorMessage = failure.message)
                }
            } catch (failure: ApiFailure) {
                _uiState.value = _uiState.value.copy(isSaving = false, errorMessage = failure.message)
            }
        }
    }

    private suspend fun reloadAfterConflict(id: String) {
        var current: BodyMetricDto? = null
        var detailFailure: ApiFailure? = null
        var page: ApiPageEnvelope<BodyMetricDto>? = null
        var listFailure: ApiFailure? = null
        try {
            current = repository.get(id)
        } catch (failure: ApiFailure) {
            detailFailure = failure
        }
        try {
            page = repository.list(BodyMetricQuery(page = 1, pageSize = _uiState.value.pageSize))
        } catch (failure: ApiFailure) {
            listFailure = failure
        }
        val refreshMessage = when {
            detailFailure == null && listFailure == null ->
                "Bản ghi đã thay đổi ở nơi khác. Đã tải lại dữ liệu mới; hãy kiểm tra trước khi sửa tiếp."
            detailFailure != null && listFailure != null ->
                "Bản ghi đã thay đổi ở nơi khác nhưng không thể tải lại dữ liệu mới. ${detailFailure.message} ${listFailure.message}"
            detailFailure != null ->
                "Bản ghi đã thay đổi ở nơi khác nhưng không thể tải lại chi tiết. ${detailFailure.message}"
            else ->
                "Đã tải lại chi tiết bản ghi, nhưng không thể tải lại lịch sử. ${listFailure?.message.orEmpty()}"
        }
        _uiState.value = _uiState.value.copy(
            isSaving = false,
            isLoading = false,
            isLoadingMore = false,
            currentPage = page?.meta?.page ?: _uiState.value.currentPage,
            total = page?.meta?.total ?: _uiState.value.total,
            metrics = page?.data ?: _uiState.value.metrics,
            selectedMetric = current,
            draft = null,
            isEditing = false,
            isDeleteConfirmationOpen = false,
            errorMessage = refreshMessage,
        )
    }

    private fun parseNumber(value: String): Double {
        val normalized = value.trim().replace(',', '.')
        return normalized.toDoubleOrNull()?.takeIf(Double::isFinite)
            ?: throw IllegalArgumentException(INVALID_METRICS_MESSAGE)
    }

    private companion object {
        const val USER_INPUT_SOURCE = "USER_INPUT"
        const val INVALID_METRICS_MESSAGE = "Hãy nhập chiều cao và cân nặng hợp lệ."
    }
}
