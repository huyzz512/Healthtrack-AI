package com.healthtrackai.app.feature.vitals

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.ApiFailure
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import com.healthtrackai.app.feature.smartalerts.SmartAlertDto
import com.healthtrackai.app.feature.smartalerts.SmartAlertsRepository
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

enum class VitalMetricFilter(val wireValue: String?, val label: String) {
    ALL(null, "Tất cả"),
    HEART_RATE("HEART_RATE", "Nhịp tim"),
    BLOOD_PRESSURE("BLOOD_PRESSURE", "Huyết áp"),
    BODY_TEMPERATURE("BODY_TEMPERATURE", "Nhiệt độ"),
    RESPIRATORY_RATE("RESPIRATORY_RATE", "Nhịp thở"),
    OXYGEN_SATURATION("OXYGEN_SATURATION", "SpO₂"),
}

enum class VitalSourceFilter(val wireValue: String?, val label: String) {
    ALL(null, "Mọi nguồn"),
    USER_INPUT("USER_INPUT", "Tự nhập"),
    HEALTH_CONNECT("HEALTH_CONNECT", "Health Connect"),
    IMPORTED("IMPORTED", "Đã nhập"),
    SYSTEM_GENERATED("SYSTEM_GENERATED", "Hệ thống"),
}

data class VitalSignsDraft(
    val measuredAt: String,
    val heartRateBpm: String = "",
    val systolicMmHg: String = "",
    val diastolicMmHg: String = "",
    val bodyTemperatureCelsius: String = "",
    val respiratoryRatePerMin: String = "",
    val oxygenSaturationPercent: String = "",
)

data class PendingVitalSignsCreate(
    val idempotencyKey: String,
    val request: VitalSignsCreateRequest,
)

data class VitalSignsUiState(
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isDetailLoading: Boolean = false,
    val isSaving: Boolean = false,
    val currentPage: Int = 0,
    val pageSize: Int = 20,
    val total: Int = 0,
    val records: List<VitalSignDto> = emptyList(),
    val selectedRecord: VitalSignDto? = null,
    val selectedMetric: VitalMetricFilter = VitalMetricFilter.HEART_RATE,
    val selectedSource: VitalSourceFilter = VitalSourceFilter.ALL,
    val fromDate: LocalDate? = null,
    val toDate: LocalDate? = null,
    val draft: VitalSignsDraft? = null,
    val isEditing: Boolean = false,
    val pendingCreate: PendingVitalSignsCreate? = null,
    val isDeleteConfirmationOpen: Boolean = false,
    val errorMessage: String? = null,
    val fieldErrors: Map<String, String> = emptyMap(),
    val statusMessage: String? = null,
    val triggeredAlert: SmartAlertDto? = null,
) {
    val hasMore: Boolean
        get() = records.size < total
}

class VitalSignsViewModel(
    private val repository: VitalSignsRepository,
    private val serverTimeProvider: ServerTimeProvider,
    private val zoneId: ZoneId = ZoneId.systemDefault(),
    private val smartAlertsRepository: SmartAlertsRepository? = null,
) : ViewModel() {
    private val today = serverTimeProvider.now().atZone(zoneId).toLocalDate()
    private val _uiState = MutableStateFlow(
        VitalSignsUiState(
            fromDate = today.minusDays(6),
            toDate = today,
        ),
    )
    val uiState: StateFlow<VitalSignsUiState> = _uiState.asStateFlow()
    private var listRequestSequence = 0
    private var detailRequestSequence = 0

    init {
        refresh()
    }

    fun refresh() {
        val sequence = ++listRequestSequence
        val state = _uiState.value
        val query = createQuery(state, page = 1)
        if (query == null) return
        _uiState.value = state.copy(isLoading = true, isLoadingMore = false, errorMessage = null)
        viewModelScope.launch {
            try {
                val page = repository.list(query)
                if (sequence == listRequestSequence) {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        currentPage = page.meta.page,
                        total = page.meta.total,
                        records = page.data.distinctBy(VitalSignDto::id),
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
        val query = createQuery(state, page = state.currentPage + 1) ?: return
        _uiState.value = state.copy(isLoadingMore = true, errorMessage = null)
        viewModelScope.launch {
            try {
                val page = repository.list(query)
                if (sequence == listRequestSequence) {
                    _uiState.value = _uiState.value.copy(
                        isLoadingMore = false,
                        currentPage = page.meta.page,
                        total = page.meta.total,
                        records = (_uiState.value.records + page.data).distinctBy(VitalSignDto::id),
                    )
                }
            } catch (failure: ApiFailure) {
                if (sequence == listRequestSequence) {
                    _uiState.value = _uiState.value.copy(isLoadingMore = false, errorMessage = failure.message)
                }
            }
        }
    }

    fun selectMetric(metric: VitalMetricFilter) {
        _uiState.value = _uiState.value.copy(selectedMetric = metric)
        refresh()
    }

    fun selectSource(source: VitalSourceFilter) {
        _uiState.value = _uiState.value.copy(selectedSource = source)
        refresh()
    }

    fun setFromDate(date: LocalDate?) {
        val state = _uiState.value
        if (date != null && state.toDate != null && date.isAfter(state.toDate)) {
            _uiState.value = state.copy(errorMessage = "Ngày bắt đầu không thể sau ngày kết thúc.")
            return
        }
        _uiState.value = state.copy(fromDate = date, errorMessage = null)
        refresh()
    }

    fun setToDate(date: LocalDate?) {
        val state = _uiState.value
        if (date != null && state.fromDate != null && date.isBefore(state.fromDate)) {
            _uiState.value = state.copy(errorMessage = "Ngày kết thúc không thể trước ngày bắt đầu.")
            return
        }
        _uiState.value = state.copy(toDate = date, errorMessage = null)
        refresh()
    }

    fun clearDateRange() {
        _uiState.value = _uiState.value.copy(fromDate = null, toDate = null, errorMessage = null)
        refresh()
    }

    fun openDetail(record: VitalSignDto) {
        val sequence = ++detailRequestSequence
        _uiState.value = _uiState.value.copy(selectedRecord = record, isDetailLoading = true, errorMessage = null)
        viewModelScope.launch {
            try {
                val latest = repository.get(record.id)
                if (sequence == detailRequestSequence) {
                    _uiState.value = _uiState.value.copy(
                        selectedRecord = latest,
                        records = _uiState.value.records.map { if (it.id == latest.id) latest else it },
                        isDetailLoading = false,
                    )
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
            selectedRecord = null,
            isDetailLoading = false,
            isDeleteConfirmationOpen = false,
            errorMessage = null,
        )
    }

    fun startCreate() {
        _uiState.value = _uiState.value.copy(
            draft = VitalSignsDraft(measuredAt = serverTimeProvider.now().truncatedTo(ChronoUnit.MILLIS).toString()),
            isEditing = false,
            pendingCreate = null,
            errorMessage = null,
            fieldErrors = emptyMap(),
            statusMessage = null,
        )
    }

    fun startEdit() {
        val record = _uiState.value.selectedRecord ?: return
        if (record.sourceType != USER_INPUT_SOURCE) {
            _uiState.value = _uiState.value.copy(errorMessage = "Bản ghi từ nguồn khác chỉ xem được, không thể chỉnh sửa.")
            return
        }
        _uiState.value = _uiState.value.copy(
            draft = VitalSignsDraft(
                measuredAt = record.measuredAt,
                heartRateBpm = record.heartRateBpm?.toDisplayNumber().orEmpty(),
                systolicMmHg = record.systolicMmHg?.toDisplayNumber().orEmpty(),
                diastolicMmHg = record.diastolicMmHg?.toDisplayNumber().orEmpty(),
                bodyTemperatureCelsius = record.bodyTemperatureCelsius?.toDisplayNumber().orEmpty(),
                respiratoryRatePerMin = record.respiratoryRatePerMin?.toDisplayNumber().orEmpty(),
                oxygenSaturationPercent = record.oxygenSaturationPercent?.toDisplayNumber().orEmpty(),
            ),
            isEditing = true,
            errorMessage = null,
            fieldErrors = emptyMap(),
        )
    }

    fun updateDraft(draft: VitalSignsDraft) {
        _uiState.value = _uiState.value.copy(
            draft = draft,
            pendingCreate = null,
            errorMessage = null,
            fieldErrors = emptyMap(),
        )
    }

    fun cancelEditor() {
        _uiState.value = _uiState.value.copy(
            draft = null,
            pendingCreate = null,
            isEditing = false,
            errorMessage = null,
            fieldErrors = emptyMap(),
        )
    }

    fun save() {
        val state = _uiState.value
        val draft = state.draft ?: return
        if (state.isSaving) return
        if (state.isEditing) saveEdit(draft) else saveCreate(draft, state.pendingCreate)
    }

    fun requestDelete() {
        val record = _uiState.value.selectedRecord ?: return
        if (record.sourceType != USER_INPUT_SOURCE) {
            _uiState.value = _uiState.value.copy(errorMessage = "Bản ghi từ nguồn khác chỉ xem được, không thể xóa.")
            return
        }
        _uiState.value = _uiState.value.copy(isDeleteConfirmationOpen = true, errorMessage = null)
    }

    fun cancelDelete() {
        _uiState.value = _uiState.value.copy(isDeleteConfirmationOpen = false)
    }

    fun confirmDelete() {
        val record = _uiState.value.selectedRecord ?: return
        if (_uiState.value.isSaving) return
        if (record.sourceType != USER_INPUT_SOURCE) {
            requestDelete()
            return
        }
        _uiState.value = _uiState.value.copy(isSaving = true, isDeleteConfirmationOpen = false, errorMessage = null)
        viewModelScope.launch {
            try {
                repository.delete(record.id, record.version)
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    selectedRecord = null,
                    statusMessage = "Đã xóa dấu hiệu sinh tồn trên máy chủ.",
                )
                refresh()
            } catch (failure: VitalSignsFailure) {
                if (failure.code == "VERSION_CONFLICT") {
                    reloadAfterConflict(record.id)
                } else {
                    _uiState.value = _uiState.value.copy(isSaving = false, errorMessage = failure.message)
                }
            } catch (failure: ApiFailure) {
                _uiState.value = _uiState.value.copy(isSaving = false, errorMessage = failure.message)
            }
        }
    }

    fun dismissAlertBanner() {
        _uiState.value = _uiState.value.copy(triggeredAlert = null)
    }

    private fun checkTriggeredAlert(vitalId: String) {
        val alertsRepo = smartAlertsRepository ?: return
        viewModelScope.launch {
            try {
                val active = alertsRepo.alerts().data.firstOrNull { alert ->
                    alert.validity == "VALID" &&
                        alert.status == "ACTIVE" &&
                        alert.evidence?.sourceId == vitalId
                }
                _uiState.value = _uiState.value.copy(triggeredAlert = active)
            } catch (failure: Exception) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
            }
        }
    }

    private fun saveCreate(draft: VitalSignsDraft, pending: PendingVitalSignsCreate?) {
        val request = pending?.request ?: parseCreate(draft) ?: return
        val operation = pending ?: PendingVitalSignsCreate(UUID.randomUUID().toString(), request)
        _uiState.value = _uiState.value.copy(
            isSaving = true,
            pendingCreate = operation,
            errorMessage = null,
            fieldErrors = emptyMap(),
            statusMessage = null,
        )
        viewModelScope.launch {
            try {
                val created = repository.create(operation.idempotencyKey, operation.request)
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    draft = null,
                    pendingCreate = null,
                    records = listOf(created) + _uiState.value.records.filterNot { it.id == created.id },
                    total = _uiState.value.total + 1,
                    selectedRecord = created,
                    statusMessage = "Đã lưu dấu hiệu sinh tồn lên máy chủ.",
                )
                refresh()
                checkTriggeredAlert(created.id)
            } catch (failure: ApiFailure) {
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    pendingCreate = operation,
                    errorMessage = failure.message,
                    fieldErrors = serverFieldErrors(failure, draft),
                )
            }
        }
    }

    private fun saveEdit(draft: VitalSignsDraft) {
        val record = _uiState.value.selectedRecord ?: return
        if (record.sourceType != USER_INPUT_SOURCE) {
            _uiState.value = _uiState.value.copy(errorMessage = "Bản ghi từ nguồn khác chỉ xem được, không thể chỉnh sửa.")
            return
        }
        val request = parsePatch(record.version, draft) ?: return
        _uiState.value = _uiState.value.copy(
            isSaving = true,
            errorMessage = null,
            fieldErrors = emptyMap(),
        )
        viewModelScope.launch {
            try {
                val updated = repository.update(record.id, request)
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    draft = null,
                    selectedRecord = updated,
                    records = _uiState.value.records.map { if (it.id == updated.id) updated else it },
                    statusMessage = "Đã cập nhật dấu hiệu sinh tồn trên máy chủ.",
                )
                refresh()
                checkTriggeredAlert(updated.id)
            } catch (failure: VitalSignsFailure) {
                if (failure.code == "VERSION_CONFLICT") {
                    reloadAfterConflict(record.id)
                } else {
                    _uiState.value = _uiState.value.copy(
                        isSaving = false,
                        errorMessage = failure.message,
                        fieldErrors = serverFieldErrors(failure, draft),
                    )
                }
            } catch (failure: ApiFailure) {
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    errorMessage = failure.message,
                    fieldErrors = serverFieldErrors(failure, draft),
                )
            }
        }
    }

    private fun parseCreate(draft: VitalSignsDraft): VitalSignsCreateRequest? {
        val parsed = parseMeasurements(draft) ?: return null
        return VitalSignsCreateRequest(
            measuredAt = draft.measuredAt,
            heartRateBpm = parsed.heartRateBpm,
            systolicMmHg = parsed.systolicMmHg,
            diastolicMmHg = parsed.diastolicMmHg,
            bodyTemperatureCelsius = parsed.bodyTemperatureCelsius,
            respiratoryRatePerMin = parsed.respiratoryRatePerMin,
            oxygenSaturationPercent = parsed.oxygenSaturationPercent,
        )
    }

    private fun parsePatch(version: Int, draft: VitalSignsDraft): VitalSignsPatchRequest? {
        val parsed = parseMeasurements(draft) ?: return null
        return VitalSignsPatchRequest(
            expectedVersion = version,
            measuredAt = draft.measuredAt,
            heartRateBpm = parsed.heartRateBpm,
            systolicMmHg = parsed.systolicMmHg,
            diastolicMmHg = parsed.diastolicMmHg,
            bodyTemperatureCelsius = parsed.bodyTemperatureCelsius,
            respiratoryRatePerMin = parsed.respiratoryRatePerMin,
            oxygenSaturationPercent = parsed.oxygenSaturationPercent,
        )
    }

    private fun parseMeasurements(draft: VitalSignsDraft): ParsedVitalValues? {
        val errors = mutableMapOf<String, String>()
        val measuredAt = parseUtcInstant(draft.measuredAt)
        if (measuredAt == null || measuredAt.isAfter(serverTimeProvider.now())) {
            errors["measuredAt"] = "Chọn thời điểm UTC hợp lệ, không ở tương lai."
        }
        fun integer(value: String, key: String, minimum: Int, maximum: Int): Int? {
            if (value.isBlank()) return null
            val parsed = value.trim().toIntOrNull()
            if (parsed == null || parsed !in minimum..maximum) {
                errors[key] = "Nhập số nguyên từ $minimum đến $maximum theo đơn vị API."
                return null
            }
            return parsed
        }
        fun decimal(value: String, key: String, minimum: Double, maximum: Double): Double? {
            if (value.isBlank()) return null
            val normalized = value.trim().replace(',', '.')
            val parsed = normalized.toBigDecimalOrNull()
            if (parsed == null ||
                parsed < BigDecimal.valueOf(minimum) ||
                parsed > BigDecimal.valueOf(maximum) ||
                parsed.stripTrailingZeros().scale() > 2
            ) {
                errors[key] = "Nhập giá trị từ $minimum đến $maximum, tối đa 2 chữ số thập phân."
                return null
            }
            return parsed.toDouble()
        }

        val heartRate = integer(draft.heartRateBpm, "heartRateBpm", 20, 250)
        val systolic = integer(draft.systolicMmHg, "systolicMmHg", 50, 260)
        val diastolic = integer(draft.diastolicMmHg, "diastolicMmHg", 30, 180)
        val temperature = decimal(draft.bodyTemperatureCelsius, "bodyTemperatureCelsius", 30.0, 45.0)
        val respiratory = decimal(draft.respiratoryRatePerMin, "respiratoryRatePerMin", 4.0, 60.0)
        val oxygen = decimal(draft.oxygenSaturationPercent, "oxygenSaturationPercent", 50.0, 100.0)

        if ((draft.systolicMmHg.isBlank()) != (draft.diastolicMmHg.isBlank())) {
            errors["systolicMmHg"] = "Huyết áp cần có đủ cả hai chỉ số tâm thu và tâm trương."
            errors["diastolicMmHg"] = "Huyết áp cần có đủ cả hai chỉ số tâm thu và tâm trương."
        } else if (systolic != null && diastolic != null && systolic <= diastolic) {
            errors["systolicMmHg"] = "Nhập huyết áp tâm thu lớn hơn tâm trương."
            errors["diastolicMmHg"] = "Nhập huyết áp tâm trương nhỏ hơn tâm thu."
        }
        if (listOf(heartRate, systolic, diastolic, temperature, respiratory, oxygen).all { it == null } &&
            errors.keys.none { it != "measuredAt" }
        ) {
            errors["heartRateBpm"] = "Nhập ít nhất một dấu hiệu sinh tồn."
        }
        if (errors.isNotEmpty()) {
            _uiState.value = _uiState.value.copy(
                errorMessage = "Vui lòng kiểm tra các trường được đánh dấu.",
                fieldErrors = errors,
            )
            return null
        }
        return ParsedVitalValues(heartRate, systolic, diastolic, temperature, respiratory, oxygen)
    }

    private suspend fun reloadAfterConflict(id: String) {
        try {
            val current = repository.get(id)
            _uiState.value = _uiState.value.copy(
                isSaving = false,
                selectedRecord = current,
                draft = null,
                errorMessage = "Bản ghi đã thay đổi ở nơi khác. Đã tải phiên bản mới; hãy chọn lại thao tác.",
                fieldErrors = emptyMap(),
            )
            val query = createQuery(_uiState.value, page = 1)
            val page = if (query == null) null else repository.list(query)
            _uiState.value = _uiState.value.copy(
                currentPage = page?.meta?.page ?: _uiState.value.currentPage,
                total = page?.meta?.total ?: _uiState.value.total,
                records = page?.data?.distinctBy(VitalSignDto::id) ?: _uiState.value.records,
            )
        } catch (failure: ApiFailure) {
            _uiState.value = _uiState.value.copy(
                isSaving = false,
                errorMessage = "Bản ghi đã thay đổi ở nơi khác nhưng không tải lại được: ${failure.message}",
            )
        }
    }

    private fun serverFieldErrors(failure: ApiFailure, draft: VitalSignsDraft): Map<String, String> {
        val parsed = runCatching {
            val detail = failure.details?.jsonObject ?: return@runCatching emptyMap()
            val fields = (detail["fieldErrors"] ?: detail["fields"])?.jsonObject
            fields?.mapNotNull { (key, value) ->
                val message = value.jsonPrimitive.contentOrNull
                if (key in VITAL_FIELD_KEYS && !message.isNullOrBlank()) key to message else null
            }?.toMap().orEmpty()
        }.getOrDefault(emptyMap())
        if (parsed.isNotEmpty()) return parsed
        val fallback = when (failure.code) {
            "HEALTH_METRIC_INVALID" -> "Máy chủ chưa chấp nhận giá trị này theo giới hạn API."
            "VALIDATION_FAILED" -> "Trường này chưa hợp lệ theo yêu cầu của máy chủ."
            else -> return emptyMap()
        }
        return buildMap {
            if (draft.measuredAt.isNotBlank()) put("measuredAt", fallback)
            if (draft.heartRateBpm.isNotBlank()) put("heartRateBpm", fallback)
            if (draft.systolicMmHg.isNotBlank()) put("systolicMmHg", fallback)
            if (draft.diastolicMmHg.isNotBlank()) put("diastolicMmHg", fallback)
            if (draft.bodyTemperatureCelsius.isNotBlank()) put("bodyTemperatureCelsius", fallback)
            if (draft.respiratoryRatePerMin.isNotBlank()) put("respiratoryRatePerMin", fallback)
            if (draft.oxygenSaturationPercent.isNotBlank()) put("oxygenSaturationPercent", fallback)
        }
    }

    private fun createQuery(state: VitalSignsUiState, page: Int): VitalSignsQuery? {
        val from = state.fromDate?.atStartOfDay(zoneId)?.toInstant()?.toUtcQuery()
        val to = state.toDate?.plusDays(1)?.atStartOfDay(zoneId)?.toInstant()?.toUtcQuery()
        if (from != null && to != null && !parseUtcInstant(from)!!.isBefore(parseUtcInstant(to)!!)) {
            _uiState.value = state.copy(errorMessage = "Khoảng ngày không hợp lệ.")
            return null
        }
        return VitalSignsQuery(
            page = page,
            pageSize = state.pageSize.coerceIn(1, MAX_PAGE_SIZE),
            metric = state.selectedMetric.wireValue,
            sourceType = state.selectedSource.wireValue,
            from = from,
            to = to,
        )
    }

    private fun Instant.toUtcQuery(): String = truncatedTo(ChronoUnit.MILLIS).toString()

    private fun parseUtcInstant(value: String): Instant? =
        runCatching { Instant.parse(value) }.getOrNull()?.takeIf { UTC_INSTANT_PATTERN.matches(value) }

    private fun Double.toDisplayNumber(): String =
        BigDecimal.valueOf(this).stripTrailingZeros().toPlainString()

    private data class ParsedVitalValues(
        val heartRateBpm: Int?,
        val systolicMmHg: Int?,
        val diastolicMmHg: Int?,
        val bodyTemperatureCelsius: Double?,
        val respiratoryRatePerMin: Double?,
        val oxygenSaturationPercent: Double?,
    )

    private companion object {
        const val MAX_PAGE_SIZE = 100
        const val USER_INPUT_SOURCE = "USER_INPUT"
        val VITAL_FIELD_KEYS = setOf(
            "measuredAt",
            "heartRateBpm",
            "systolicMmHg",
            "diastolicMmHg",
            "bodyTemperatureCelsius",
            "respiratoryRatePerMin",
            "oxygenSaturationPercent",
        )
        val UTC_INSTANT_PATTERN = Regex(
            "^(?!0000)\\d{4}-\\d{2}-\\d{2}T(?:[01]\\d|2[0-3]):[0-5]\\d:[0-5]\\d(?:\\.\\d{1,3})?Z$",
        )
    }
}
