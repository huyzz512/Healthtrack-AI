package com.healthtrackai.app.feature.nutrition

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.MealType
import com.healthtrackai.app.feature.journals.JournalContractSupport
import com.healthtrackai.app.feature.journals.JournalFailure
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

data class FoodDraft(
    val foodName: String = "",
    val portion: String = "",
    val portionUnit: String = "G",
    val caloriesKcal: String = "",
    val mealType: String = MealType.BREAKFAST.wireValue,
    val consumedAtLocal: String = "",
)

data class NutritionUiState(
    val today: LocalDate = LocalDate.now(),
    val selectedDate: LocalDate = today,
    val selectedMealFilter: MealType? = null,
    val summary: FoodSummaryDto? = null,
    val entries: List<FoodEntryDto> = emptyList(),
    val page: Int = 1,
    val total: Int = 0,
    val pendingCreates: Int = 0,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isSaving: Boolean = false,
    val isOffline: Boolean = false,
    val draft: FoodDraft? = null,
    val editingEntry: FoodEntryDto? = null,
    val deleteTarget: FoodEntryDto? = null,
    val portionChangedNeedsCalorieReview: Boolean = false,
    val validationMessage: String? = null,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val dataRevision: Int = 0,
) {
    val canLoadMore: Boolean
        get() = entries.size < total
}

sealed interface NutritionUiEvent {
    data class Refresh(val date: LocalDate? = null) : NutritionUiEvent
    data class SelectMealFilter(val mealType: MealType?) : NutritionUiEvent
    data object NewEntry : NutritionUiEvent
    data class NewPrefilledEntry(
        val foodName: String,
        val portion: String,
        val portionUnit: String,
        val caloriesKcal: String,
        val mealType: String,
    ) : NutritionUiEvent
    data class ChangeDraft(val draft: FoodDraft) : NutritionUiEvent
    data object CloseEditor : NutritionUiEvent
    data object Save : NutritionUiEvent
    data class EditEntry(val id: String) : NutritionUiEvent
    data class RequestDelete(val id: String) : NutritionUiEvent
    data object ConfirmDelete : NutritionUiEvent
    data object CancelDelete : NutritionUiEvent
    data object LoadMore : NutritionUiEvent
    data object RetryPending : NutritionUiEvent
    data object ClearMessage : NutritionUiEvent
}

sealed interface NutritionUiEffect {
    data object DataChanged : NutritionUiEffect
}

class NutritionViewModel(
    private val repository: NutritionRepository,
    private val serverTimeProvider: ServerTimeProvider,
    private val zoneProvider: () -> ZoneId = { ZoneId.systemDefault() },
) : ViewModel() {
    private val _uiState = MutableStateFlow(
        NutritionUiState(
            today = currentLocalDate(),
            selectedDate = currentLocalDate(),
        ),
    )
    val uiState: StateFlow<NutritionUiState> = _uiState.asStateFlow()
    private val effectChannel = Channel<NutritionUiEffect>(Channel.BUFFERED)
    val effects = effectChannel.receiveAsFlow()
    private var requestSequence = 0

    init {
        refresh(currentLocalDate())
    }

    fun onEvent(event: NutritionUiEvent) {
        when (event) {
            is NutritionUiEvent.Refresh -> refresh(event.date ?: _uiState.value.selectedDate)
            is NutritionUiEvent.SelectMealFilter -> {
                if (_uiState.value.selectedMealFilter != event.mealType) {
                    _uiState.value = _uiState.value.copy(selectedMealFilter = event.mealType)
                    refresh(_uiState.value.selectedDate)
                }
            }
            NutritionUiEvent.NewEntry -> _uiState.value = _uiState.value.copy(
                draft = FoodDraft(consumedAtLocal = newEntryDateTime()),
                editingEntry = null,
                portionChangedNeedsCalorieReview = false,
                validationMessage = null,
                statusMessage = null,
                errorMessage = null,
            )
            is NutritionUiEvent.NewPrefilledEntry -> _uiState.value = _uiState.value.copy(
                draft = FoodDraft(
                    foodName = event.foodName,
                    portion = event.portion,
                    portionUnit = event.portionUnit,
                    caloriesKcal = event.caloriesKcal,
                    mealType = event.mealType,
                    consumedAtLocal = newEntryDateTime(),
                ),
                editingEntry = null,
                portionChangedNeedsCalorieReview = false,
                validationMessage = null,
                statusMessage = null,
                errorMessage = null,
            )
            is NutritionUiEvent.ChangeDraft -> {
                val editing = _uiState.value.editingEntry
                val portionChanged = editing != null && (
                    event.draft.portion.trim() != editing.portion.toPlainString() ||
                        event.draft.portionUnit != editing.portionUnit
                    ) && event.draft.caloriesKcal.trim() == editing.caloriesKcal.toPlainString()
                _uiState.value = _uiState.value.copy(
                    draft = event.draft,
                    portionChangedNeedsCalorieReview = portionChanged,
                    validationMessage = null,
                    errorMessage = null,
                    statusMessage = null,
                )
            }
            NutritionUiEvent.CloseEditor -> _uiState.value = _uiState.value.copy(
                draft = null,
                editingEntry = null,
                portionChangedNeedsCalorieReview = false,
                validationMessage = null,
            )
            NutritionUiEvent.Save -> save()
            is NutritionUiEvent.EditEntry -> edit(event.id)
            is NutritionUiEvent.RequestDelete -> {
                val target = _uiState.value.entries.firstOrNull { it.id == event.id }
                _uiState.value = _uiState.value.copy(deleteTarget = target)
            }
            NutritionUiEvent.ConfirmDelete -> delete()
            NutritionUiEvent.CancelDelete -> _uiState.value = _uiState.value.copy(deleteTarget = null)
            NutritionUiEvent.LoadMore -> loadMore()
            NutritionUiEvent.RetryPending -> refresh(_uiState.value.selectedDate)
            NutritionUiEvent.ClearMessage -> _uiState.value = _uiState.value.copy(
                statusMessage = null,
                errorMessage = null,
            )
        }
    }

    private fun refresh(date: LocalDate) {
        val sequence = ++requestSequence
        val today = currentLocalDate()
        val mealFilter = _uiState.value.selectedMealFilter
        _uiState.value = _uiState.value.copy(
            today = today,
            selectedDate = date,
            isLoading = true,
            isLoadingMore = false,
            isOffline = false,
            summary = null,
            entries = emptyList(),
            page = 1,
            total = 0,
            errorMessage = null,
            statusMessage = null,
        )
        viewModelScope.launch {
            var pendingMessage: String? = null
            var pendingSynced = false
            val pendingBefore = try {
                repository.pendingCreateCount()
            } catch (_: NutritionFailure) {
                0
            }
            if (pendingBefore > 0) {
                try {
                    repository.retryPendingCreates()
                    pendingSynced = true
                } catch (failure: NutritionFailure) {
                    if (failure.code !in AUTH_FAILURE_CODES) {
                        pendingMessage = failure.message
                    }
                } catch (failure: JournalFailure) {
                    pendingMessage = failure.message
                }
            }
            try {
                val zone = zoneProvider()
                val summary = repository.summary(date, zone.id)
                val page = repository.list(
                    FoodEntriesQuery(
                        page = 1,
                        pageSize = PAGE_SIZE,
                        date = date.toString(),
                        timezone = zone.id,
                        mealType = mealFilter?.takeIf { it != MealType.UNKNOWN }?.wireValue,
                    ),
                )
                val pending = repository.pendingCreateCount()
                if (sequence == requestSequence) {
                    val syncedMessage = if (pendingSynced && pending == 0) {
                        "Đã đồng bộ bản ghi dinh dưỡng đang chờ."
                    } else {
                        null
                    }
                    _uiState.value = _uiState.value.copy(
                        summary = summary,
                        entries = sortEntries(page.data),
                        page = page.meta.page,
                        total = page.meta.total,
                        pendingCreates = pending,
                        isLoading = false,
                        isOffline = false,
                        errorMessage = null,
                        statusMessage = pendingMessage ?: syncedMessage ?: pendingMessageFor(pending),
                    )
                    if (pendingSynced) effectChannel.trySend(NutritionUiEffect.DataChanged)
                }
            } catch (failure: NutritionFailure) {
                finishFailure(sequence, failure, pendingMessage)
            } catch (failure: JournalFailure) {
                finishFailure(sequence, NutritionFailure(failure.code, cause = failure), pendingMessage)
            }
        }
    }

    private fun edit(id: String) {
        if (_uiState.value.isSaving) return
        _uiState.value = _uiState.value.copy(isSaving = true, errorMessage = null, statusMessage = null)
        viewModelScope.launch {
            try {
                val entry = repository.get(id)
                _uiState.value = _uiState.value.copy(
                    draft = entry.toDraft(),
                    editingEntry = entry,
                    portionChangedNeedsCalorieReview = false,
                    isSaving = false,
                    validationMessage = null,
                )
            } catch (failure: NutritionFailure) {
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    errorMessage = failure.message,
                )
                if (failure.code == "RESOURCE_NOT_FOUND" || failure.code == "RESOURCE_DELETED") {
                    refresh(_uiState.value.selectedDate)
                }
            }
        }
    }

    private fun save() {
        val current = _uiState.value
        val draft = current.draft ?: return
        if (current.isSaving) return
        val request = draft.toCreateRequest()
        if (request == null) {
            _uiState.value = current.copy(
                validationMessage = "Vui lòng kiểm tra lại các thông tin được đánh dấu ở trên.",
            )
            return
        }
        _uiState.value = current.copy(isSaving = true, validationMessage = null, errorMessage = null)
        viewModelScope.launch {
            val editTarget = current.editingEntry
            try {
                if (editTarget == null) {
                    repository.create(UUID.randomUUID().toString(), request)
                } else {
                    repository.update(
                        editTarget.id,
                        FoodEntryPatchRequest(
                            expectedVersion = editTarget.version,
                            foodName = request.foodName,
                            portion = request.portion,
                            portionUnit = request.portionUnit,
                            caloriesKcal = request.caloriesKcal,
                            mealType = request.mealType,
                            consumedAt = request.consumedAt,
                        ),
                    )
                }
                val message = if (editTarget == null) {
                    "Đã lưu nhật ký bữa ăn trên máy chủ."
                } else {
                    "Đã cập nhật nhật ký bữa ăn."
                }
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    draft = null,
                    editingEntry = null,
                    portionChangedNeedsCalorieReview = false,
                    statusMessage = message,
                    dataRevision = _uiState.value.dataRevision + 1,
                )
                effectChannel.trySend(NutritionUiEffect.DataChanged)
                refresh(_uiState.value.selectedDate)
            } catch (failure: NutritionFailure) {
                if (failure.code == "VERSION_CONFLICT" && editTarget != null) {
                    resolveVersionConflict(editTarget.id)
                } else if (failure.code == "OPERATION_PENDING") {
                    _uiState.value = _uiState.value.copy(
                        isSaving = false,
                        draft = null,
                        editingEntry = null,
                        portionChangedNeedsCalorieReview = false,
                        errorMessage = null,
                        statusMessage = failure.message,
                    )
                    refresh(_uiState.value.selectedDate)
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
                    statusMessage = "Đã xóa mềm nhật ký bữa ăn.",
                    dataRevision = _uiState.value.dataRevision + 1,
                )
                effectChannel.trySend(NutritionUiEffect.DataChanged)
                refresh(_uiState.value.selectedDate)
            } catch (failure: NutritionFailure) {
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
                        refresh(_uiState.value.selectedDate)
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
                    entries = sortEntries(
                        _uiState.value.entries.map { if (it.id == id) latest else it },
                    ),
                    isSaving = false,
                    draft = null,
                    editingEntry = null,
                    portionChangedNeedsCalorieReview = false,
                    deleteTarget = null,
                    statusMessage = "Bản ghi đã thay đổi trên máy chủ. Đã tải lại bản mới nhất; hãy kiểm tra trước khi sửa tiếp.",
                    errorMessage = null,
                )
            } catch (failure: NutritionFailure) {
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    draft = null,
                    editingEntry = null,
                    portionChangedNeedsCalorieReview = false,
                    deleteTarget = null,
                    errorMessage = failure.message,
                )
                if (failure.code == "RESOURCE_NOT_FOUND" || failure.code == "RESOURCE_DELETED") {
                    refresh(_uiState.value.selectedDate)
                }
            }
        }
    }

    private fun loadMore() {
        val current = _uiState.value
        if (current.isLoading || current.isLoadingMore || !current.canLoadMore) return
        val nextPage = current.page + 1
        _uiState.value = current.copy(isLoadingMore = true, errorMessage = null)
        viewModelScope.launch {
            try {
                val zone = zoneProvider()
                val page = repository.list(
                    FoodEntriesQuery(
                        page = nextPage,
                        pageSize = PAGE_SIZE,
                        date = current.selectedDate.toString(),
                        timezone = zone.id,
                        mealType = current.selectedMealFilter?.takeIf { it != MealType.UNKNOWN }?.wireValue,
                    ),
                )
                _uiState.value = _uiState.value.copy(
                    entries = sortEntries((_uiState.value.entries + page.data).distinctBy(FoodEntryDto::id)),
                    page = page.meta.page,
                    total = page.meta.total,
                    isLoadingMore = false,
                    errorMessage = null,
                )
            } catch (failure: NutritionFailure) {
                _uiState.value = _uiState.value.copy(isLoadingMore = false, errorMessage = failure.message)
            }
        }
    }

    private fun finishFailure(
        sequence: Int,
        failure: NutritionFailure,
        pendingMessage: String?,
    ) {
        if (sequence != requestSequence) return
        viewModelScope.launch {
            val pending = try {
                repository.pendingCreateCount()
            } catch (_: NutritionFailure) {
                0
            } catch (_: JournalFailure) {
                0
            }
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                isLoadingMore = false,
                isOffline = failure.code in NETWORK_FAILURES,
                pendingCreates = pending,
                errorMessage = if (failure.code in AUTH_FAILURE_CODES) null else failure.message,
                statusMessage = pendingMessage ?: pendingMessageFor(pending),
            )
        }
    }

    private fun FoodDraft.toCreateRequest(): FoodEntryCreateRequest? {
        val trimmedName = foodName.trim()
        if (trimmedName.isEmpty() ||
            JournalContractSupport.containsUnsafeTextChars(trimmedName) ||
            trimmedName.codePointCount(0, trimmedName.length) !in 1..150
        ) {
            return null
        }
        if (portionUnit !in ALLOWED_PORTION_UNITS || mealType !in ALLOWED_MEAL_TYPES) return null
        val portionValue = portion.toContractDecimal() ?: return null
        if (portionValue < MIN_PORTION || portionValue > JournalContractSupport.MAX_DECIMAL ||
            portionValue.stripTrailingZeros().scale() > 2
        ) {
            return null
        }
        val caloriesValue = caloriesKcal.toContractDecimal() ?: return null
        if (caloriesValue < BigDecimal.ZERO || caloriesValue > JournalContractSupport.MAX_DECIMAL ||
            caloriesValue.stripTrailingZeros().scale() > 2
        ) {
            return null
        }
        val localDateTime = parseFoodDateTime(consumedAtLocal) ?: return null
        val zone = zoneProvider()
        if (zone.rules.getValidOffsets(localDateTime).isEmpty()) return null
        val consumedInstant = runCatching {
            localDateTime.atZone(zone).toInstant().truncatedTo(ChronoUnit.MILLIS)
        }.getOrNull() ?: return null
        if (consumedInstant.isAfter(serverTimeProvider.now())) return null
        return FoodEntryCreateRequest(
            foodName = trimmedName,
            portion = portionValue,
            portionUnit = portionUnit,
            caloriesKcal = caloriesValue,
            mealType = mealType,
            consumedAt = consumedInstant.toString(),
        )
    }

    private fun FoodEntryDto.toDraft(): FoodDraft {
        val local = runCatching {
            LocalDateTime.ofInstant(Instant.parse(consumedAt), zoneProvider())
        }.getOrNull()
        return FoodDraft(
            foodName = foodName,
            portion = portion.toPlainString(),
            portionUnit = portionUnit,
            caloriesKcal = caloriesKcal.toPlainString(),
            mealType = MealType.fromWire(mealType).takeIf { it != MealType.UNKNOWN }?.wireValue ?: MealType.BREAKFAST.wireValue,
            consumedAtLocal = local?.format(FOOD_DATE_TIME_FORMATTER).orEmpty(),
        )
    }

    private fun currentLocalDate(): LocalDate =
        serverTimeProvider.now().atZone(zoneProvider()).toLocalDate()

    private fun sortEntries(items: List<FoodEntryDto>): List<FoodEntryDto> =
        items.sortedWith(
            compareByDescending<FoodEntryDto> { Instant.parse(it.consumedAt) }
                .thenByDescending { it.id },
        )

    private fun newEntryDateTime(): String {
        val now = LocalDateTime.ofInstant(serverTimeProvider.now(), zoneProvider())
            .truncatedTo(ChronoUnit.MINUTES)
        val date = _uiState.value.selectedDate
        val selected = LocalDateTime.of(date, now.toLocalTime())
        val value = if (selected.isAfter(now)) now else selected
        return value.format(FOOD_DATE_TIME_FORMATTER)
    }

    private fun String.toContractDecimal(): BigDecimal? =
        trim().replace(',', '.').takeIf { it.isNotEmpty() }?.toBigDecimalOrNull()

    private companion object {
        const val PAGE_SIZE = 20
        val MIN_PORTION = BigDecimal("0.01")
        val ALLOWED_PORTION_UNITS = setOf("G", "ML", "SERVING")
        val ALLOWED_MEAL_TYPES = MealType.entries
            .filter { it != MealType.UNKNOWN }
            .map(MealType::wireValue)
            .toSet()
        val AUTH_FAILURE_CODES = setOf(
            "AUTH_REQUIRED",
            "AUTH_REFRESH_INVALID",
            "AUTH_TOKEN_EXPIRED",
            "AUTH_TOKEN_INVALID",
            "SESSION_STORAGE_ERROR",
        )
        val NETWORK_FAILURES = setOf("NETWORK_UNAVAILABLE", "SERVER_UNAVAILABLE", "DATABASE_UNAVAILABLE")
        val FOOD_DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/uuuu HH:mm", Locale.forLanguageTag("vi-VN"))
        val FOOD_DATE_TIME_PARSER = DateTimeFormatter.ofPattern("dd/MM/uuuu HH:mm", Locale.ROOT)
        val FOOD_DATE_TIME_STRICT = FOOD_DATE_TIME_PARSER.withResolverStyle(ResolverStyle.STRICT)

        fun parseFoodDateTime(value: String): LocalDateTime? = try {
            LocalDateTime.parse(value.trim(), FOOD_DATE_TIME_STRICT)
        } catch (_: DateTimeParseException) {
            null
        }

        fun pendingMessageFor(count: Int): String? =
            if (count > 0) "Có $count bản ghi dinh dưỡng được mã hóa đang chờ đồng bộ." else null
    }
}

private val MEAL_TYPE_LABELS = mapOf(
    MealType.BREAKFAST to "Bữa sáng",
    MealType.LUNCH to "Bữa trưa",
    MealType.DINNER to "Bữa tối",
    MealType.SNACK to "Bữa phụ",
    MealType.UNKNOWN to "Khác",
)

fun mealTypeLabel(value: String): String =
    MEAL_TYPE_LABELS[MealType.fromWire(value)] ?: "Khác"
