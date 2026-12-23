package com.healthtrackai.app.feature.reminders

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewModelScope
import com.healthtrackai.app.ui.screens.today.TodayScreen
import com.healthtrackai.app.core.di.healthTrackEntryPoint
import com.healthtrackai.app.feature.nutrition.nutritionViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

data class RemindersUiState(
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val isOffline: Boolean = false,
    val selectedDate: LocalDate = LocalDate.now(),
    val reminders: List<ReminderDto> = emptyList(),
    val waterSummary: WaterSummaryDto? = null,
    val waterIntakes: List<WaterIntakeDto> = emptyList(),
    val pendingOperations: Int = 0,
    val dueSlots: Map<String, String> = emptyMap(),
    val reportedSlots: Set<String> = emptySet(),
    val vibrationByReminder: Map<String, Boolean> = emptyMap(),
    val showNotificationDetails: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
)

private val REMINDER_AUTH_FAILURE_CODES = setOf(
    "AUTH_REQUIRED",
    "AUTH_REFRESH_INVALID",
    "AUTH_TOKEN_EXPIRED",
    "AUTH_TOKEN_INVALID",
    "SESSION_STORAGE_ERROR",
)

sealed interface RemindersUiEvent {
    data class Refresh(val date: LocalDate? = null) : RemindersUiEvent
    data class Create(val draft: ReminderDraft) : RemindersUiEvent
    data class Update(val reminder: ReminderDto, val draft: ReminderDraft) : RemindersUiEvent
    data class SetStatus(val reminder: ReminderDto, val status: String) : RemindersUiEvent
    data class Delete(val reminder: ReminderDto) : RemindersUiEvent
    data class Report(val reminder: ReminderDto, val status: String) : RemindersUiEvent
    data class SetNotificationDetails(val enabled: Boolean) : RemindersUiEvent
    data class AddWater(val amountMl: Int, val date: LocalDate? = null) : RemindersUiEvent
    data class UpdateWater(val intake: WaterIntakeDto, val amountMl: Int) : RemindersUiEvent
    data class DeleteWater(val intake: WaterIntakeDto) : RemindersUiEvent
    data object ClearMessage : RemindersUiEvent
}

class RemindersViewModel @Inject constructor(
    private val repository: RemindersRepository,
    private val scheduler: ReminderScheduling,
    private val notificationPreferences: ReminderNotificationSettings,
    private val json: Json,
) : ViewModel() {
    private val _uiState = MutableStateFlow(RemindersUiState())
    val uiState: StateFlow<RemindersUiState> = _uiState.asStateFlow()
    private var requestSequence = 0

    init {
        viewModelScope.launch {
            notificationPreferences.showDetails.collect { showDetails ->
                _uiState.value = _uiState.value.copy(showNotificationDetails = showDetails)
            }
        }
        onEvent(RemindersUiEvent.Refresh())
    }

    fun onEvent(event: RemindersUiEvent) {
        when (event) {
            is RemindersUiEvent.Refresh -> refresh(event.date ?: _uiState.value.selectedDate)
            is RemindersUiEvent.Create -> create(event.draft)
            is RemindersUiEvent.Update -> update(event.reminder, event.draft)
            is RemindersUiEvent.SetStatus -> setStatus(event.reminder, event.status)
            is RemindersUiEvent.Delete -> delete(event.reminder)
            is RemindersUiEvent.Report -> report(event.reminder, event.status)
            is RemindersUiEvent.SetNotificationDetails -> viewModelScope.launch {
                notificationPreferences.setShowDetails(event.enabled)
            }
            is RemindersUiEvent.AddWater -> addWater(event.amountMl, event.date ?: _uiState.value.selectedDate)
            is RemindersUiEvent.UpdateWater -> updateWater(event.intake, event.amountMl)
            is RemindersUiEvent.DeleteWater -> deleteWater(event.intake)
            RemindersUiEvent.ClearMessage -> _uiState.value = _uiState.value.copy(statusMessage = null)
        }
    }

    private fun refresh(date: LocalDate) {
        val sequence = ++requestSequence
        val dateChanged = date != _uiState.value.selectedDate
        _uiState.value = _uiState.value.copy(
            isLoading = true,
            selectedDate = date,
            isOffline = false,
            errorMessage = null,
            waterSummary = if (dateChanged) null else _uiState.value.waterSummary,
            waterIntakes = if (dateChanged) emptyList() else _uiState.value.waterIntakes,
        )
        viewModelScope.launch {
            val accountId = try {
                repository.currentAccountId()
            } catch (failure: RemindersFailure) {
                finishOffline(sequence, date, failure.message, failure.code in REMINDER_AUTH_FAILURE_CODES)
                return@launch
            }
            if (accountId == null) {
                if (sequence == requestSequence) {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        reminders = emptyList(),
                        waterSummary = null,
                        waterIntakes = emptyList(),
                        errorMessage = null,
                    )
                }
                return@launch
            }
            var pendingMessage: String? = null
            try {
                val cachedBeforeRefresh = repository.cachedReminders()
                try {
                    repository.retryPendingOperations()
                } catch (failure: RemindersFailure) {
                    pendingMessage = failure.message
                }
                val reminders = repository.listAllReminders()
                val currentReminderIds = reminders.map(ReminderDto::id).toSet()
                cachedBeforeRefresh
                    .filterNot { it.id in currentReminderIds }
                    .forEach { scheduler.cancel(accountId, it.id) }
                scheduler.scheduleAllCached()
                val zone = ZoneId.systemDefault()
                val activeWaterReminders = reminders.filter {
                    it.type == "WATER" && it.status == "ACTIVE" && !it.requiresReview
                }
                val matchingWater = activeWaterReminders.filter { reminder ->
                    reminder.timezone == zone.id || runCatching {
                        ZoneId.of(reminder.timezone).rules == zone.rules
                    }.getOrDefault(false)
                }.singleOrNull() ?: activeWaterReminders.singleOrNull()
                val rawSummary = repository.waterSummary(
                    date.toString(),
                    matchingWater?.timezone ?: zone.id,
                    matchingWater?.id,
                )
                val summary = if (rawSummary.targetAmountMl == null && matchingWater?.targetAmountMl != null) {
                    rawSummary.copy(
                        reminderId = rawSummary.reminderId ?: matchingWater.id,
                        targetAmountMl = matchingWater.targetAmountMl,
                    )
                } else {
                    rawSummary
                }
                val from = date.atStartOfDay(zone).toInstant().toString()
                val to = date.plusDays(1).atStartOfDay(zone).toInstant().toString()
                val waterPage = repository.listWaterIntakes(from, to)
                val occurrencePage = repository.listOccurrences()
                val now = Instant.now()
                val dueSlots = reminders.mapNotNull { reminder ->
                    val due = ReminderScheduleEngine.latestDueAtOrBefore(reminder, now, json)
                    due?.let { reminder.id to it.toString() }
                }.toMap()
                val reported = occurrencePage.data.map { "${it.reminderId}:${Instant.parse(it.scheduledAt)}" }.toSet()
                val pendingCount = repository.pendingOperationCount()
                val vibrationByReminder = reminders.associate { reminder ->
                    reminder.id to runCatching { notificationPreferences.vibrationEnabled(accountId, reminder.id) }.getOrDefault(true)
                }
                if (sequence == requestSequence) {
                    _uiState.value = RemindersUiState(
                        selectedDate = date,
                        reminders = reminders,
                        waterSummary = summary,
                        waterIntakes = waterPage.data,
                        pendingOperations = pendingCount,
                        dueSlots = dueSlots,
                        reportedSlots = reported,
                        vibrationByReminder = vibrationByReminder,
                        statusMessage = pendingMessage,
                    )
                }
            } catch (failure: RemindersFailure) {
                finishOffline(
                    sequence,
                    date,
                    failure.message ?: "Không tải được dữ liệu từ máy chủ.",
                    failure.code in REMINDER_AUTH_FAILURE_CODES,
                )
            } catch (failure: ReminderScheduleException) {
                finishOffline(sequence, date, failure.message ?: "Cấu hình lịch nhắc không thể được xử lý.")
            }
        }
    }

    private suspend fun finishOffline(
        sequence: Int,
        date: LocalDate,
        message: String?,
        requiresSignIn: Boolean = false,
    ) {
        val cached = try {
            if (requiresSignIn) emptyList() else repository.cachedReminders()
        } catch (_: RemindersFailure) {
            emptyList()
        }
        val pending = try {
            if (requiresSignIn) 0 else repository.pendingOperationCount()
        } catch (_: RemindersFailure) {
            0
        }
        if (sequence == requestSequence) {
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                isOffline = !requiresSignIn,
                selectedDate = date,
                reminders = cached,
                waterSummary = null,
                waterIntakes = emptyList(),
                pendingOperations = pending,
                errorMessage = if (requiresSignIn) null else message,
                statusMessage = if (!requiresSignIn && pending > 0) "Có $pending yêu cầu được mã hóa đang chờ đồng bộ; số tổng nước chỉ phản ánh dữ liệu máy chủ." else null,
            )
        }
        if (!requiresSignIn) {
            try {
                scheduler.scheduleAllCached()
            } catch (failure: RemindersFailure) {
                if (sequence == requestSequence) _uiState.value = _uiState.value.copy(statusMessage = failure.message)
            }
        }
    }

    private fun create(draft: ReminderDraft) = performAction {
        val request = draft.toCreateRequest(json)
        val reminder = repository.createReminder(java.util.UUID.randomUUID().toString(), request)
        repository.currentAccountId()?.let { accountId ->
            runCatching { notificationPreferences.setVibrationEnabled(accountId, reminder.id, draft.vibrationEnabled) }
        }
        scheduler.schedule(reminder)
        refresh(_uiState.value.selectedDate)
        "Đã lưu nhắc lịch trên máy chủ."
    }

    private fun update(reminder: ReminderDto, draft: ReminderDraft) = performAction {
        val body = draft.toPatchJson(reminder.version, reminder, json)
        val updated = repository.updateReminder(reminder.id, body)
        repository.currentAccountId()?.let { accountId ->
            runCatching { notificationPreferences.setVibrationEnabled(accountId, reminder.id, draft.vibrationEnabled) }
        }
        scheduler.schedule(updated)
        refresh(_uiState.value.selectedDate)
        "Đã cập nhật nhắc lịch."
    }

    private fun setStatus(reminder: ReminderDto, status: String) = performAction {
        val updated = repository.updateReminder(
            reminder.id,
            kotlinx.serialization.json.buildJsonObject {
                put("expectedVersion", kotlinx.serialization.json.JsonPrimitive(reminder.version))
                put("status", kotlinx.serialization.json.JsonPrimitive(status))
            },
        )
        scheduler.schedule(updated)
        refresh(_uiState.value.selectedDate)
        if (status == "ACTIVE") "Đã bật nhắc lịch." else "Đã tạm dừng nhắc lịch."
    }

    private fun delete(reminder: ReminderDto) = performAction {
        repository.deleteReminder(reminder.id, reminder.version)
        repository.currentAccountId()?.let {
            scheduler.cancel(it, reminder.id)
            runCatching { notificationPreferences.clearVibrationSetting(it, reminder.id) }
        }
        refresh(_uiState.value.selectedDate)
        "Đã xóa mềm nhắc lịch trên máy chủ."
    }

    private fun report(reminder: ReminderDto, status: String) = performAction {
        val scheduledAt = _uiState.value.dueSlots[reminder.id]
            ?: throw RemindersFailure("REMINDER_INVALID_SCHEDULE")
        val dueKey = "${reminder.id}:${Instant.parse(scheduledAt)}"
        if (dueKey in _uiState.value.reportedSlots) {
            throw RemindersFailure("IDEMPOTENCY_CONFLICT")
        }
        val actedAt = Instant.now().truncatedTo(ChronoUnit.MILLIS)
        if (Instant.parse(scheduledAt).isAfter(actedAt)) throw RemindersFailure("REMINDER_INVALID_SCHEDULE")
        repository.reportOccurrence(
            reminder.id,
            OccurrenceReportRequest(reminder.version, scheduledAt, status, actedAt.toString()),
        )
        refresh(_uiState.value.selectedDate)
        "Đã gửi kết quả nhắc lịch."
    }

    private fun addWater(amountMl: Int, date: LocalDate) = performAction {
        require(amountMl in 1..Int.MAX_VALUE) { "Lượng nước cần lớn hơn 0 ml." }
        val serverNow = repository.serverNow()
        val zone = ZoneId.systemDefault()
        val serverToday = serverNow.atZone(zone).toLocalDate()
        require(!date.isAfter(serverToday)) { "Không thể ghi nước cho ngày trong tương lai." }
        val consumedAt = if (date == serverToday) {
            serverNow
        } else {
            date.atTime(serverNow.atZone(zone).toLocalTime()).atZone(zone).toInstant()
        }.toString()
        repository.createWaterIntake(
            java.util.UUID.randomUUID().toString(),
            WaterIntakeCreateRequest(amountMl, consumedAt),
        )
        refresh(date)
        "Đã ghi nhận $amountMl ml nước."
    }

    private fun updateWater(intake: WaterIntakeDto, amountMl: Int) = performAction {
        require(amountMl in 1..Int.MAX_VALUE) { "Lượng nước cần lớn hơn 0 ml." }
        repository.updateWaterIntake(intake.id, WaterIntakePatchRequest(intake.version, amountMl = amountMl))
        refresh(_uiState.value.selectedDate)
        "Đã cập nhật lượng nước."
    }

    private fun deleteWater(intake: WaterIntakeDto) = performAction {
        repository.deleteWaterIntake(intake.id, intake.version)
        refresh(_uiState.value.selectedDate)
        "Đã xóa mềm bản ghi nước."
    }

    private fun performAction(action: suspend () -> String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSaving = true, errorMessage = null, statusMessage = null)
            try {
                val message = action()
                _uiState.value = _uiState.value.copy(isSaving = false, statusMessage = message)
            } catch (failure: IllegalArgumentException) {
                _uiState.value = _uiState.value.copy(isSaving = false, errorMessage = failure.message)
            } catch (failure: RemindersFailure) {
                val requiresSignIn = failure.code in REMINDER_AUTH_FAILURE_CODES
                val pendingCount = if (failure.code == "OPERATION_PENDING") {
                    try {
                        repository.pendingOperationCount()
                    } catch (storageFailure: RemindersFailure) {
                        _uiState.value.pendingOperations
                    }
                } else {
                    _uiState.value.pendingOperations
                }
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    pendingOperations = pendingCount,
                    errorMessage = if (requiresSignIn) null else failure.message,
                )
            } catch (failure: ReminderScheduleException) {
                _uiState.value = _uiState.value.copy(isSaving = false, errorMessage = failure.message)
            }

        }
    }
}

@Composable
internal fun remindersViewModel(key: String): RemindersViewModel {
    val context = LocalContext.current.applicationContext
    val entryPoint = remember(context) { healthTrackEntryPoint(context) }
    val repository = remember(entryPoint) { entryPoint.remindersRepository() }
    val scheduler = remember(entryPoint) { entryPoint.reminderScheduler() }
    val notificationPreferences = remember(entryPoint) { entryPoint.reminderNotificationPreferences() }
    val json = remember(entryPoint) { entryPoint.json() }
    val factory = remember(repository, scheduler, notificationPreferences, json, key) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                RemindersViewModel(repository, scheduler, notificationPreferences, json) as T
        }
    }
    return viewModel(key = key, factory = factory)
}

@Composable
fun RemindersRoute(onBack: (() -> Unit)? = null) {
    val viewModel = remindersViewModel("reminders")
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current.applicationContext
    val json = remember(context) { healthTrackEntryPoint(context).json() }
    RemindersScreen(state, viewModel::onEvent, json, onBack)
}

@Composable
fun TodayRoute(onOpenNutrition: (LocalDate) -> Unit = {}, onOpenAnalytics: () -> Unit = {}) {
    val remindersVm = remindersViewModel("today")
    val reminderState by remindersVm.uiState.collectAsStateWithLifecycle()
    val nutritionVm = nutritionViewModel("today-nutrition")
    val nutritionState by nutritionVm.uiState.collectAsStateWithLifecycle()
    TodayScreen(
        reminderState = reminderState,
        onReminderEvent = remindersVm::onEvent,
        nutritionState = nutritionState,
        onNutritionEvent = nutritionVm::onEvent,
        onOpenNutrition = onOpenNutrition,
        onOpenAnalytics = onOpenAnalytics,
    )
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RemindersRepositoryModule {
    @Binds
    abstract fun bindRemindersRepository(implementation: DefaultRemindersRepository): RemindersRepository

    @Binds
    abstract fun bindReminderLocalStore(implementation: EncryptedReminderLocalStore): ReminderLocalStore

    @Binds
    abstract fun bindReminderScheduling(implementation: ReminderScheduler): ReminderScheduling

    @Binds
    abstract fun bindReminderNotificationSettings(implementation: ReminderNotificationPreferences): ReminderNotificationSettings
}
