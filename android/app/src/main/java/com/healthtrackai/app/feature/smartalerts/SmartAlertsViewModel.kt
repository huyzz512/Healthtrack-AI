package com.healthtrackai.app.feature.smartalerts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.healthtrackai.app.core.network.contract.ApiFailure
import com.healthtrackai.app.core.network.contract.apiFailureMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import com.healthtrackai.app.feature.healthdata.*

data class SmartAlertsUiState(
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val options: SmartAlertOptionsDto? = null,
    val rules: List<SmartAlertRuleDto> = emptyList(),
    val alerts: List<SmartAlertDto> = emptyList(),
    val errorMessage: String? = null,
    val message: String? = null,
    val isEditorOpen: Boolean = false,
    val editingRule: SmartAlertRuleDto? = null,
    val selectedMetric: String = "",
    val lowerText: String = "",
    val upperText: String = "",
    val notificationsEnabled: Boolean = false,
    val fieldError: String? = null,
    val deletingRule: SmartAlertRuleDto? = null,
    val focusedAlertId: String? = null,
    val selectedSource:JsonObject=buildJsonObject {put("sourceType","USER_INPUT")},
)

sealed interface SmartAlertsEvent {
    data object Refresh : SmartAlertsEvent
    data object OpenCreate : SmartAlertsEvent
    data object CloseEditor : SmartAlertsEvent
    data class SelectMetric(val metric: String) : SmartAlertsEvent
    data class SelectSource(val source:JsonObject): SmartAlertsEvent
    data class SetLower(val value: String) : SmartAlertsEvent
    data class SetUpper(val value: String) : SmartAlertsEvent
    data class SetNotifications(val enabled: Boolean) : SmartAlertsEvent
    data object SaveRule : SmartAlertsEvent
    data class ToggleRule(val ruleId: String, val enabled: Boolean) : SmartAlertsEvent
    data class ToggleNotifications(val ruleId: String, val enabled: Boolean) : SmartAlertsEvent
    data class EditRule(val ruleId: String) : SmartAlertsEvent
    data object DeleteRuleRequested : SmartAlertsEvent
    data object CancelDelete : SmartAlertsEvent
    data object ConfirmDelete : SmartAlertsEvent
    data class SetAlertStatus(val alertId: String, val status: String) : SmartAlertsEvent
    data object DismissMessage : SmartAlertsEvent
}

class SmartAlertsViewModel(private val repository: SmartAlertsRepository,private val health:HealthDataContext?=null) : ViewModel() {
    private val _uiState = MutableStateFlow(SmartAlertsUiState())
    val uiState: StateFlow<SmartAlertsUiState> = _uiState.asStateFlow()
    private var refreshJob:Job?=null
    private var activeOwner:String?=null

    init { refresh() }
    init {if(health!=null)viewModelScope.launch {health.restoreOrNull();health.state.collectLatest {selection->refreshJob?.cancel();if(activeOwner!=selection.accountId){activeOwner=selection.accountId;_uiState.value=SmartAlertsUiState(isLoading=selection.accountId!=null)};if(selection.accountId==null)_uiState.value=SmartAlertsUiState(isLoading=false) else refresh()}}}

    fun onEvent(event: SmartAlertsEvent) {
        when (event) {
            SmartAlertsEvent.Refresh -> refresh()
            SmartAlertsEvent.OpenCreate -> openEditor(null)
            SmartAlertsEvent.CloseEditor -> _uiState.value = _uiState.value.copy(isEditorOpen = false, editingRule = null, fieldError = null)
            is SmartAlertsEvent.SelectMetric -> _uiState.value = _uiState.value.copy(selectedMetric = event.metric, fieldError = null)
            is SmartAlertsEvent.SelectSource -> if(_uiState.value.editingRule==null)_uiState.value=_uiState.value.copy(selectedSource=event.source,selectedMetric=if(event.source.text("sourceType")=="HEALTH_CONNECT")"heartRateBpm" else _uiState.value.selectedMetric,fieldError=null)
            is SmartAlertsEvent.SetLower -> _uiState.value = _uiState.value.copy(lowerText = event.value, fieldError = null)
            is SmartAlertsEvent.SetUpper -> _uiState.value = _uiState.value.copy(upperText = event.value, fieldError = null)
            is SmartAlertsEvent.SetNotifications -> _uiState.value = _uiState.value.copy(notificationsEnabled = event.enabled)
            SmartAlertsEvent.SaveRule -> saveRule()
            is SmartAlertsEvent.ToggleRule -> mutateRule(event.ruleId) { rule, options ->
                repository.updateRule(rule, enabled = event.enabled, policyVersion = if(rule.sourceType=="HEALTH_CONNECT")"personal-threshold-info-hc-v2" else options.policyVersion)
            }
            is SmartAlertsEvent.ToggleNotifications -> mutateRule(event.ruleId) { rule, _ ->
                repository.updateRule(rule, notificationsEnabled = event.enabled)
            }
            is SmartAlertsEvent.EditRule -> _uiState.value.rules.firstOrNull { it.id == event.ruleId }?.let(::openEditor)
            SmartAlertsEvent.DeleteRuleRequested -> Unit
            SmartAlertsEvent.CancelDelete -> _uiState.value = _uiState.value.copy(deletingRule = null)
            SmartAlertsEvent.ConfirmDelete -> deleteRule()
            is SmartAlertsEvent.SetAlertStatus -> updateAlertStatus(event.alertId, event.status)
            SmartAlertsEvent.DismissMessage -> _uiState.value = _uiState.value.copy(message = null)
        }
    }

    fun focusAlert(id: String?) {
        if (id.isNullOrBlank()) return
        _uiState.value = _uiState.value.copy(focusedAlertId = id)
        if (_uiState.value.alerts.any { it.id == id }) return
        viewModelScope.launch {
            try {
                val alert = repository.alert(id)
                val current = _uiState.value.alerts
                if (current.none { it.id == id }) _uiState.value = _uiState.value.copy(alerts = listOf(alert) + current)
            } catch (failure: Throwable) {
                _uiState.value = _uiState.value.copy(errorMessage = messageFor(failure))
            }
        }
    }

    fun requestDelete(ruleId: String) {
        _uiState.value.rules.firstOrNull { it.id == ruleId }?.let { _uiState.value = _uiState.value.copy(deletingRule = it) }
    }

    private fun refresh() {
        refreshJob?.cancel();refreshJob=viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
            try {
                val fence=health?.fence()
                val options = repository.options()
                val rules = repository.rules()
                val alerts = repository.alerts().data
                if(fence!=null&&!health.isCurrent(fence))throw CancellationException("Account changed")
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    options = options,
                    rules = rules,
                    alerts = alerts,
                    selectedMetric = _uiState.value.selectedMetric.takeIf { metric -> options.metrics.any { it.metric == metric } }
                        ?: options.metrics.firstOrNull()?.metric.orEmpty(),
                    errorMessage = null,
                )
            } catch(failure:CancellationException){throw failure} catch (failure: Throwable) {
                _uiState.value = _uiState.value.copy(isLoading = false, errorMessage = messageFor(failure))
            }
        }
    }

    private fun openEditor(rule: SmartAlertRuleDto?) {
        _uiState.value = _uiState.value.copy(
            isEditorOpen = true,
            editingRule = rule,
            selectedMetric = rule?.metric ?: _uiState.value.options?.metrics?.firstOrNull()?.metric.orEmpty(),
            lowerText = rule?.lower?.toPlainString().orEmpty(),
            upperText = rule?.upper?.toPlainString().orEmpty(),
            notificationsEnabled = rule?.notificationsEnabled ?: false,
            selectedSource=rule?.source ?: buildJsonObject {put("sourceType","USER_INPUT")},
            fieldError = null,
        )
    }

    private fun saveRule() {
        val state = _uiState.value
        val options = state.options ?: return
        val lower = state.lowerText.toThresholdOrNull()
        val upper = state.upperText.toThresholdOrNull()
        if ((state.lowerText.isNotBlank() && lower == null) || (state.upperText.isNotBlank() && upper == null)) {
            _uiState.value = state.copy(fieldError = "Nhập số hợp lệ cho các ngưỡng.")
            return
        }
        if (lower == null && upper == null) {
            _uiState.value = state.copy(fieldError = "Cần nhập ít nhất một ngưỡng.")
            return
        }
        if (lower != null && upper != null && lower >= upper) {
            _uiState.value = state.copy(fieldError = "Ngưỡng dưới phải nhỏ hơn ngưỡng trên.")
            return
        }
        if (state.selectedMetric !in options.metrics.map { it.metric }) {
            _uiState.value = state.copy(fieldError = "Hãy chọn chỉ số được hỗ trợ.")
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSaving = true, errorMessage = null)
            try {
                val existing = state.editingRule
                if (existing == null) {
                    repository.createRule(
                        SmartAlertRuleCreate(
                            metric = state.selectedMetric,
                            lower = lower,
                            upper = upper,
                            policyVersion = if(state.selectedSource.text("sourceType")=="HEALTH_CONNECT")"personal-threshold-info-hc-v2" else options.policyVersion,
                            notificationsEnabled = state.notificationsEnabled,
                            source=state.selectedSource.sourcePolicy(),
                        ),
                    )
                    _uiState.value = _uiState.value.copy(message = "Quy tắc đã lưu ở trạng thái tắt. Bật quy tắc khi bạn sẵn sàng.")
                } else {
                    repository.updateRule(
                        existing,
                        lower = lower,
                        upper = upper,
                        notificationsEnabled = state.notificationsEnabled,
                        policyVersion = if(existing.sourceType=="HEALTH_CONNECT")"personal-threshold-info-hc-v2" else options.policyVersion,
                    )
                    _uiState.value = _uiState.value.copy(message = "Quy tắc theo dõi đã được cập nhật.")
                }
                _uiState.value = _uiState.value.copy(isSaving = false, isEditorOpen = false, editingRule = null)
                refresh()
            } catch (failure: Throwable) {
                _uiState.value = _uiState.value.copy(isSaving = false, errorMessage = messageFor(failure))
            }
        }
    }

    private fun mutateRule(ruleId: String, block: suspend (SmartAlertRuleDto, SmartAlertOptionsDto) -> SmartAlertRuleDto) {
        val rule = _uiState.value.rules.firstOrNull { it.id == ruleId } ?: return
        val options = _uiState.value.options ?: return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSaving = true, errorMessage = null)
            try {
                block(rule, options)
                _uiState.value = _uiState.value.copy(isSaving = false, message = "Đã cập nhật quy tắc.")
                refresh()
            } catch (failure: Throwable) {
                _uiState.value = _uiState.value.copy(isSaving = false, errorMessage = messageFor(failure))
                if (failure is ApiFailure && failure.code == "VERSION_CONFLICT") refresh()
            }
        }
    }

    private fun deleteRule() {
        val rule = _uiState.value.deletingRule ?: return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSaving = true, errorMessage = null)
            try {
                repository.deleteRule(rule)
                _uiState.value = _uiState.value.copy(isSaving = false, deletingRule = null, message = "Đã xóa quy tắc theo dõi.")
                refresh()
            } catch (failure: Throwable) {
                _uiState.value = _uiState.value.copy(isSaving = false, errorMessage = messageFor(failure))
                if (failure is ApiFailure && failure.code == "VERSION_CONFLICT") refresh()
            }
        }
    }

    private fun updateAlertStatus(alertId: String, status: String) {
        val alert = _uiState.value.alerts.firstOrNull { it.id == alertId } ?: return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSaving = true, errorMessage = null)
            try {
                repository.updateAlert(alert, status)
                _uiState.value = _uiState.value.copy(isSaving = false, message = "Đã cập nhật trạng thái cảnh báo.")
                refresh()
            } catch (failure: Throwable) {
                _uiState.value = _uiState.value.copy(isSaving = false, errorMessage = messageFor(failure))
                if (failure is ApiFailure && failure.code == "VERSION_CONFLICT") refresh()
            }
        }
    }

    private fun messageFor(failure: Throwable): String = when (failure) {
        is ApiFailure -> apiFailureMessage(failure.code)
        else -> "Không thể kết nối máy chủ. Hãy thử tải lại khi có mạng."
    }

    private fun String.toThresholdOrNull(): Double? = if (isBlank()) null else replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
}

private fun Double.toPlainString(): String = java.math.BigDecimal.valueOf(this).stripTrailingZeros().toPlainString()
