package com.healthtrackai.app.feature.mood

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.MoodType
import com.healthtrackai.app.feature.journals.JournalContractSupport
import com.healthtrackai.app.feature.journals.JournalFailure
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

enum class MoodPage {
    ENTRY,
    HISTORY,
    TRENDS,
}

enum class MoodTrendRange(val days: Int, val label: String) {
    SEVEN_DAYS(7, "7 ngày"),
    FOURTEEN_DAYS(14, "14 ngày"),
    THIRTY_DAYS(30, "30 ngày"),
}

data class MoodUiState(
    val page: MoodPage = MoodPage.ENTRY,
    val selectedMood: MoodType? = null,
    val note: String = "",
    val editingEntry: MoodEntryDto? = null,
    val deleteTarget: MoodEntryDto? = null,
    val selectedFilter: MoodType? = null,
    val trendRange: MoodTrendRange = MoodTrendRange.SEVEN_DAYS,
    val entries: List<MoodEntryDto> = emptyList(),
    val pageNumber: Int = 1,
    val total: Int = 0,
    val trends: MoodTrendsDto? = null,
    val pendingCreates: Int = 0,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isLoadingTrends: Boolean = false,
    val isSaving: Boolean = false,
    val isOffline: Boolean = false,
    val validationMessage: String? = null,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val dataRevision: Int = 0,
) {
    val canLoadMore: Boolean
        get() = entries.size < total
}

sealed interface MoodUiEvent {
    data class SelectPage(val page: MoodPage) : MoodUiEvent
    data class SelectMood(val mood: MoodType) : MoodUiEvent
    data class NoteChanged(val value: String) : MoodUiEvent
    data object Save : MoodUiEvent
    data object CancelEdit : MoodUiEvent
    data class EditEntry(val id: String) : MoodUiEvent
    data class RequestDelete(val id: String) : MoodUiEvent
    data object ConfirmDelete : MoodUiEvent
    data object CancelDelete : MoodUiEvent
    data class SelectFilter(val mood: MoodType?) : MoodUiEvent
    data class SelectTrendRange(val range: MoodTrendRange) : MoodUiEvent
    data object Refresh : MoodUiEvent
    data object LoadMore : MoodUiEvent
    data object RetryPending : MoodUiEvent
    data object ClearMessage : MoodUiEvent
}

sealed interface MoodUiEffect {
    data object DataChanged : MoodUiEffect
}

class MoodViewModel(
    private val repository: MoodRepository,
    private val serverTimeProvider: ServerTimeProvider,
    private val zoneProvider: () -> ZoneId = { ZoneId.systemDefault() },
) : ViewModel() {
    private val _uiState = MutableStateFlow(MoodUiState())
    val uiState: StateFlow<MoodUiState> = _uiState.asStateFlow()
    private val effectChannel = Channel<MoodUiEffect>(Channel.BUFFERED)
    val effects = effectChannel.receiveAsFlow()
    private var listSequence = 0
    private var trendsSequence = 0

    init {
        refreshAll()
    }

    fun onEvent(event: MoodUiEvent) {
        when (event) {
            is MoodUiEvent.SelectPage -> {
                _uiState.value = _uiState.value.copy(
                    page = event.page,
                    validationMessage = null,
                    errorMessage = null,
                )
                if (event.page == MoodPage.TRENDS && _uiState.value.trends == null && !_uiState.value.isLoadingTrends) {
                    refreshTrends(_uiState.value.trendRange)
                }
            }
            is MoodUiEvent.SelectMood -> _uiState.value = _uiState.value.copy(
                selectedMood = event.mood,
                validationMessage = null,
                errorMessage = null,
                statusMessage = null,
            )
            is MoodUiEvent.NoteChanged -> _uiState.value = _uiState.value.copy(
                note = event.value,
                validationMessage = null,
                errorMessage = null,
                statusMessage = null,
            )
            MoodUiEvent.Save -> save()
            MoodUiEvent.CancelEdit -> _uiState.value = _uiState.value.copy(
                editingEntry = null,
                selectedMood = null,
                note = "",
                validationMessage = null,
                errorMessage = null,
            )
            is MoodUiEvent.EditEntry -> startEdit(event.id)
            is MoodUiEvent.RequestDelete -> {
                val target = _uiState.value.entries.firstOrNull { it.id == event.id }
                _uiState.value = _uiState.value.copy(deleteTarget = target)
            }
            MoodUiEvent.ConfirmDelete -> delete()
            MoodUiEvent.CancelDelete -> _uiState.value = _uiState.value.copy(deleteTarget = null)
            is MoodUiEvent.SelectFilter -> {
                if (_uiState.value.selectedFilter != event.mood) {
                    _uiState.value = _uiState.value.copy(selectedFilter = event.mood)
                    refreshHistory()
                }
            }
            is MoodUiEvent.SelectTrendRange -> {
                _uiState.value = _uiState.value.copy(trendRange = event.range)
                refreshTrends(event.range)
            }
            MoodUiEvent.Refresh, MoodUiEvent.RetryPending -> refreshAll()
            MoodUiEvent.LoadMore -> loadMore()
            MoodUiEvent.ClearMessage -> _uiState.value = _uiState.value.copy(
                statusMessage = null,
                errorMessage = null,
            )
        }
    }

    private fun refreshAll() {
        val sequence = ++listSequence
        val trendSeq = ++trendsSequence
        val filter = _uiState.value.selectedFilter
        val range = _uiState.value.trendRange
        _uiState.value = _uiState.value.copy(
            isLoading = true,
            isLoadingMore = false,
            isLoadingTrends = true,
            isOffline = false,
            errorMessage = null,
            statusMessage = null,
        )
        viewModelScope.launch {
            var pendingMessage: String? = null
            var pendingSynced = false
            val pendingBefore = try {
                repository.pendingCreateCount()
            } catch (_: MoodFailure) {
                0
            }
            if (pendingBefore > 0) {
                try {
                    repository.retryPendingCreates()
                    pendingSynced = true
                } catch (failure: MoodFailure) {
                    if (failure.code !in AUTH_FAILURE_CODES) {
                        pendingMessage = failure.message
                    }
                } catch (failure: JournalFailure) {
                    pendingMessage = failure.message
                }
            }

            try {
                val page = repository.list(
                    MoodEntriesQuery(
                        page = 1,
                        pageSize = PAGE_SIZE,
                        mood = filter?.takeIf { it != MoodType.UNKNOWN }?.wireValue,
                    ),
                )
                val zone = zoneProvider()
                val endDate = currentLocalDate(zone)
                val startDate = endDate.minusDays((range.days - 1).toLong())
                val trends = repository.trends(
                    MoodTrendsQuery(
                        startDate = startDate,
                        endDate = endDate,
                        timezone = zone.id,
                    ),
                )
                val pending = repository.pendingCreateCount()
                if (sequence == listSequence && trendSeq == trendsSequence) {
                    val syncedMessage = if (pendingSynced && pending == 0) {
                        "Đã đồng bộ bản ghi tâm trạng đang chờ."
                    } else {
                        null
                    }
                    _uiState.value = _uiState.value.copy(
                        entries = sortEntries(page.data),
                        pageNumber = page.meta.page,
                        total = page.meta.total,
                        trends = trends,
                        pendingCreates = pending,
                        isLoading = false,
                        isLoadingTrends = false,
                        isOffline = false,
                        errorMessage = null,
                        statusMessage = pendingMessage ?: syncedMessage ?: pendingMessageFor(pending),
                    )
                    if (pendingSynced) effectChannel.trySend(MoodUiEffect.DataChanged)
                }
            } catch (failure: MoodFailure) {
                finishFailure(sequence, trendSeq, failure, pendingMessage)
            } catch (failure: JournalFailure) {
                finishFailure(sequence, trendSeq, MoodFailure(failure.code, cause = failure), pendingMessage)
            }
        }
    }

    private fun refreshHistory() {
        val sequence = ++listSequence
        val filter = _uiState.value.selectedFilter
        _uiState.value = _uiState.value.copy(
            isLoading = true,
            isLoadingMore = false,
            errorMessage = null,
        )
        viewModelScope.launch {
            try {
                val page = repository.list(
                    MoodEntriesQuery(
                        page = 1,
                        pageSize = PAGE_SIZE,
                        mood = filter?.takeIf { it != MoodType.UNKNOWN }?.wireValue,
                    ),
                )
                val pending = repository.pendingCreateCount()
                if (sequence == listSequence) {
                    _uiState.value = _uiState.value.copy(
                        entries = sortEntries(page.data),
                        pageNumber = page.meta.page,
                        total = page.meta.total,
                        pendingCreates = pending,
                        isLoading = false,
                        isOffline = false,
                    )
                }
            } catch (failure: MoodFailure) {
                finishFailure(sequence, trendsSequence, failure, null)
            }
        }
    }

    private fun refreshTrends(range: MoodTrendRange) {
        val sequence = ++trendsSequence
        _uiState.value = _uiState.value.copy(isLoadingTrends = true, errorMessage = null)
        viewModelScope.launch {
            try {
                val zone = zoneProvider()
                val endDate = currentLocalDate(zone)
                val startDate = endDate.minusDays((range.days - 1).toLong())
                val trends = repository.trends(
                    MoodTrendsQuery(
                        startDate = startDate,
                        endDate = endDate,
                        timezone = zone.id,
                    ),
                )
                if (sequence == trendsSequence) {
                    _uiState.value = _uiState.value.copy(
                        trends = trends,
                        isLoadingTrends = false,
                        isOffline = false,
                    )
                }
            } catch (failure: MoodFailure) {
                if (sequence == trendsSequence) {
                    _uiState.value = _uiState.value.copy(
                        isLoadingTrends = false,
                        isOffline = failure.code in NETWORK_FAILURES,
                        errorMessage = if (failure.code in AUTH_FAILURE_CODES) null else failure.message,
                    )
                }
            }
        }
    }

    private fun startEdit(id: String) {
        if (_uiState.value.isSaving) return
        _uiState.value = _uiState.value.copy(isSaving = true, errorMessage = null, statusMessage = null)
        viewModelScope.launch {
            try {
                val entry = repository.get(id)
                val parsedMood = MoodType.fromWire(entry.mood).takeIf { it != MoodType.UNKNOWN }
                _uiState.value = _uiState.value.copy(
                    page = MoodPage.ENTRY,
                    editingEntry = entry,
                    selectedMood = parsedMood,
                    note = entry.note.orEmpty(),
                    isSaving = false,
                    validationMessage = null,
                )
            } catch (failure: MoodFailure) {
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    errorMessage = failure.message,
                )
                if (failure.code == "RESOURCE_NOT_FOUND" || failure.code == "RESOURCE_DELETED") {
                    refreshAll()
                }
            }
        }
    }

    private fun save() {
        val current = _uiState.value
        if (current.isSaving) return
        val mood = current.selectedMood?.takeIf { it != MoodType.UNKNOWN }
        if (mood == null) {
            _uiState.value = current.copy(validationMessage = "Vui lòng chọn trạng thái tâm trạng.")
            return
        }
        val trimmedNote = current.note.trim().takeIf(String::isNotEmpty)
        if (trimmedNote != null && (
                JournalContractSupport.containsUnsafeTextChars(trimmedNote) ||
                    trimmedNote.codePointCount(0, trimmedNote.length) > MAX_NOTE_CODE_POINTS
                )
        ) {
            _uiState.value = current.copy(
                validationMessage = "Ghi chú tối đa 1.000 ký tự và không chứa ký tự điều khiển không hợp lệ.",
            )
            return
        }

        _uiState.value = current.copy(isSaving = true, validationMessage = null, errorMessage = null)
        viewModelScope.launch {
            val editTarget = current.editingEntry
            try {
                if (editTarget == null) {
                    val capturedAt = serverTimeProvider.now().truncatedTo(ChronoUnit.MILLIS).toString()
                    repository.create(
                        idempotencyKey = UUID.randomUUID().toString(),
                        request = MoodEntryCreateRequest(
                            mood = mood.wireValue,
                            note = trimmedNote,
                            recordedAt = capturedAt,
                        ),
                    )
                } else {
                    repository.update(
                        editTarget.id,
                        MoodEntryPatchRequest(
                            expectedVersion = editTarget.version,
                            mood = mood.wireValue,
                            note = trimmedNote,
                        ),
                    )
                }
                val message = if (editTarget == null) {
                    "Đã lưu nhật ký tâm trạng trên máy chủ."
                } else {
                    "Đã cập nhật nhật ký tâm trạng."
                }
                _uiState.value = _uiState.value.copy(
                    page = MoodPage.HISTORY,
                    selectedMood = null,
                    note = "",
                    editingEntry = null,
                    isSaving = false,
                    statusMessage = message,
                    dataRevision = _uiState.value.dataRevision + 1,
                )
                effectChannel.trySend(MoodUiEffect.DataChanged)
                refreshAll()
            } catch (failure: MoodFailure) {
                if (failure.code == "VERSION_CONFLICT" && editTarget != null) {
                    resolveVersionConflict(editTarget.id)
                } else if (failure.code == "OPERATION_PENDING") {
                    _uiState.value = _uiState.value.copy(
                        page = MoodPage.HISTORY,
                        selectedMood = null,
                        note = "",
                        editingEntry = null,
                        isSaving = false,
                        errorMessage = null,
                        statusMessage = failure.message,
                    )
                    refreshAll()
                } else {
                    _uiState.value = _uiState.value.copy(
                        isSaving = false,
                        errorMessage = failure.message,
                    )
                }
            }
        }
    }

    private fun delete() {
        val target = _uiState.value.deleteTarget ?: return
        if (_uiState.value.isSaving) return
        _uiState.value = _uiState.value.copy(isSaving = true, errorMessage = null)
        viewModelScope.launch {
            try {
                repository.delete(target.id, target.version)
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    deleteTarget = null,
                    statusMessage = "Đã xóa mềm nhật ký tâm trạng.",
                    dataRevision = _uiState.value.dataRevision + 1,
                )
                effectChannel.trySend(MoodUiEffect.DataChanged)
                refreshAll()
            } catch (failure: MoodFailure) {
                if (failure.code == "VERSION_CONFLICT") {
                    _uiState.value = _uiState.value.copy(deleteTarget = null)
                    resolveVersionConflict(target.id)
                } else {
                    _uiState.value = _uiState.value.copy(
                        isSaving = false,
                        deleteTarget = null,
                        errorMessage = failure.message,
                    )
                    if (failure.code == "RESOURCE_NOT_FOUND" || failure.code == "RESOURCE_DELETED") {
                        refreshAll()
                    }
                }
            }
        }
    }

    private fun resolveVersionConflict(id: String) {
        viewModelScope.launch {
            try {
                val latest = repository.get(id)
                _uiState.value = _uiState.value.copy(
                    entries = sortEntries(_uiState.value.entries.map { if (it.id == id) latest else it }),
                    page = MoodPage.HISTORY,
                    selectedMood = null,
                    note = "",
                    editingEntry = null,
                    deleteTarget = null,
                    isSaving = false,
                    statusMessage = "Bản ghi đã thay đổi trên máy chủ. Đã tải lại bản mới nhất; hãy kiểm tra trước khi sửa tiếp.",
                    errorMessage = null,
                )
            } catch (failure: MoodFailure) {
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    editingEntry = null,
                    deleteTarget = null,
                    errorMessage = failure.message,
                )
                if (failure.code == "RESOURCE_NOT_FOUND" || failure.code == "RESOURCE_DELETED") {
                    refreshAll()
                }
            }
        }
    }

    private fun loadMore() {
        val current = _uiState.value
        if (current.isLoading || current.isLoadingMore || !current.canLoadMore) return
        val nextPage = current.pageNumber + 1
        _uiState.value = current.copy(isLoadingMore = true, errorMessage = null)
        viewModelScope.launch {
            try {
                val page = repository.list(
                    MoodEntriesQuery(
                        page = nextPage,
                        pageSize = PAGE_SIZE,
                        mood = current.selectedFilter?.takeIf { it != MoodType.UNKNOWN }?.wireValue,
                    ),
                )
                _uiState.value = _uiState.value.copy(
                    entries = sortEntries((_uiState.value.entries + page.data).distinctBy(MoodEntryDto::id)),
                    pageNumber = page.meta.page,
                    total = page.meta.total,
                    isLoadingMore = false,
                    errorMessage = null,
                )
            } catch (failure: MoodFailure) {
                _uiState.value = _uiState.value.copy(isLoadingMore = false, errorMessage = failure.message)
            }
        }
    }

    private fun finishFailure(
        sequence: Int,
        trendSeq: Int,
        failure: MoodFailure,
        pendingMessage: String?,
    ) {
        if (sequence != listSequence) return
        viewModelScope.launch {
            val pending = try {
                repository.pendingCreateCount()
            } catch (_: MoodFailure) {
                0
            } catch (_: JournalFailure) {
                0
            }
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                isLoadingMore = false,
                isLoadingTrends = if (trendSeq == trendsSequence) false else _uiState.value.isLoadingTrends,
                isOffline = failure.code in NETWORK_FAILURES,
                pendingCreates = pending,
                errorMessage = if (failure.code in AUTH_FAILURE_CODES) null else failure.message,
                statusMessage = pendingMessage ?: pendingMessageFor(pending),
            )
        }
    }

    private fun currentLocalDate(zone: ZoneId): LocalDate =
        serverTimeProvider.now().atZone(zone).toLocalDate()

    private fun sortEntries(items: List<MoodEntryDto>): List<MoodEntryDto> =
        items.sortedWith(
            compareByDescending<MoodEntryDto> { Instant.parse(it.recordedAt) }
                .thenByDescending { it.id },
        )

    private companion object {
        const val PAGE_SIZE = 20
        const val MAX_NOTE_CODE_POINTS = 1_000
        val AUTH_FAILURE_CODES = setOf(
            "AUTH_REQUIRED",
            "AUTH_REFRESH_INVALID",
            "AUTH_TOKEN_EXPIRED",
            "AUTH_TOKEN_INVALID",
            "SESSION_STORAGE_ERROR",
        )
        val NETWORK_FAILURES = setOf("NETWORK_UNAVAILABLE", "SERVER_UNAVAILABLE", "DATABASE_UNAVAILABLE")

        fun pendingMessageFor(count: Int): String? =
            if (count > 0) "Có $count bản ghi tâm trạng được mã hóa đang chờ đồng bộ." else null
    }
}

private val MOOD_LABELS = mapOf(
    MoodType.HAPPY to "Vui vẻ",
    MoodType.NORMAL to "Bình thường",
    MoodType.SAD to "Buồn bã",
    MoodType.STRESSED to "Căng thẳng",
    MoodType.ANXIOUS to "Lo lắng",
    MoodType.UNKNOWN to "Không xác định",
)

fun moodTypeLabel(value: String): String =
    MOOD_LABELS[MoodType.fromWire(value)] ?: "Không xác định"

fun moodTypeLabel(type: MoodType): String =
    MOOD_LABELS[type] ?: "Không xác định"
