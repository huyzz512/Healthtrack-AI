package com.healthtrackai.app.feature.healthprofile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.ApiFailure
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

data class HealthProfileEntryDraft(
    val key: String = UUID.randomUUID().toString(),
    val name: String = "",
    val notes: String = "",
)

data class HealthProfileMedicationDraft(
    val key: String = UUID.randomUUID().toString(),
    val name: String = "",
    val notes: String = "",
    val startDate: String = "",
    val endDate: String = "",
)

data class HealthProfileDraft(
    val birthDate: String = "",
    val sexWireValue: String = HealthSex.UNSPECIFIED.wireValue.orEmpty(),
    val sexChanged: Boolean = false,
    val bloodType: String = "",
    val allergies: List<HealthProfileEntryDraft> = emptyList(),
    val medicalHistory: List<HealthProfileEntryDraft> = emptyList(),
    val currentMedications: List<HealthProfileMedicationDraft> = emptyList(),
    val notes: String = "",
)

data class HealthProfileUiState(
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val profile: HealthProfileDto? = null,
    val draft: HealthProfileDraft? = null,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
)

sealed interface HealthProfileUiEffect {
    data object DataChanged : HealthProfileUiEffect
}

class HealthProfileViewModel(
    private val repository: HealthProfileRepository,
    private val serverTimeProvider: ServerTimeProvider,
) : ViewModel() {
    private val _uiState = MutableStateFlow(HealthProfileUiState())
    val uiState: StateFlow<HealthProfileUiState> = _uiState.asStateFlow()
    private val effectChannel = Channel<HealthProfileUiEffect>(Channel.BUFFERED)
    val effects = effectChannel.receiveAsFlow()
    private var loadSequence = 0

    init {
        refresh()
    }

    fun refresh() {
        val sequence = ++loadSequence
        _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
        viewModelScope.launch {
            try {
                val profile = repository.get()
                if (sequence == loadSequence) {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        profile = profile,
                        draft = profile.toDraft(),
                        errorMessage = null,
                    )
                }
            } catch (failure: ApiFailure) {
                if (sequence == loadSequence) {
                    _uiState.value = _uiState.value.copy(isLoading = false, errorMessage = failure.message)
                }
            }
        }
    }

    fun updateDraft(draft: HealthProfileDraft) {
        _uiState.value = _uiState.value.copy(draft = draft, errorMessage = null, statusMessage = null)
    }

    fun save() {
        val state = _uiState.value
        val profile = state.profile ?: return
        val draft = state.draft ?: return
        if (state.isSaving) return
        val request = draft.toPatchRequest(profile.version)
        _uiState.value = state.copy(isSaving = true, errorMessage = null, statusMessage = null)
        viewModelScope.launch {
            try {
                val updated = repository.update(request)
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    profile = updated,
                    draft = updated.toDraft(),
                    statusMessage = "Hồ sơ sức khỏe đã được lưu trên máy chủ.",
                    errorMessage = null,
                )
                effectChannel.send(HealthProfileUiEffect.DataChanged)
            } catch (failure: HealthProfileFailure) {
                if (failure.code == "VERSION_CONFLICT") {
                    reloadAfterConflict()
                } else {
                    _uiState.value = _uiState.value.copy(isSaving = false, errorMessage = failure.message)
                }
            } catch (failure: ApiFailure) {
                _uiState.value = _uiState.value.copy(isSaving = false, errorMessage = failure.message)
            }
        }
    }

    private suspend fun reloadAfterConflict() {
        try {
            val latest = repository.get()
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                isSaving = false,
                profile = latest,
                draft = latest.toDraft(),
                errorMessage = "Hồ sơ đã thay đổi ở nơi khác. Bản mới đã được tải; thay đổi chưa lưu đã được bỏ để tránh ghi đè.",
            )
        } catch (failure: ApiFailure) {
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                isSaving = false,
                errorMessage = "Phát hiện xung đột phiên bản nhưng không tải được hồ sơ mới. ${failure.message}",
            )
        }
    }

    private fun HealthProfileDto.toDraft(): HealthProfileDraft = HealthProfileDraft(
        birthDate = birthDate.orEmpty(),
        sexWireValue = sex,
        bloodType = bloodType.orEmpty(),
        allergies = allergies.map { HealthProfileEntryDraft(name = it.name, notes = it.notes.orEmpty()) },
        medicalHistory = medicalHistory.map { HealthProfileEntryDraft(name = it.name, notes = it.notes.orEmpty()) },
        currentMedications = currentMedications.map {
            HealthProfileMedicationDraft(
                name = it.name,
                notes = it.notes.orEmpty(),
                startDate = it.startDate.orEmpty(),
                endDate = it.endDate.orEmpty(),
            )
        },
        notes = notes.orEmpty(),
    )

    private fun HealthProfileDraft.toPatchRequest(expectedVersion: Int): HealthProfilePatchRequest =
        HealthProfilePatchRequest(
            expectedVersion = expectedVersion,
            birthDate = birthDate.trim().ifEmpty { null },
            sex = if (sexChanged) sexWireValue else null,
            bloodType = bloodType.trim().ifEmpty { null },
            allergies = allergies.map {
                HealthProfileNamedEntryInput(
                    name = it.name.trim(),
                    notes = it.notes.trim().ifEmpty { null },
                )
            },
            medicalHistory = medicalHistory.map {
                HealthProfileNamedEntryInput(
                    name = it.name.trim(),
                    notes = it.notes.trim().ifEmpty { null },
                )
            },
            currentMedications = currentMedications.map {
                HealthProfileMedicationInput(
                    name = it.name.trim(),
                    notes = it.notes.trim().ifEmpty { null },
                    startDate = it.startDate.trim().ifEmpty { null },
                    endDate = it.endDate.trim().ifEmpty { null },
                )
            },
            notes = notes.trim().ifEmpty { null },
        )

    fun todayUtc(): String =
        serverTimeProvider.now().atZone(ZoneOffset.UTC).toLocalDate().format(DateTimeFormatter.ISO_LOCAL_DATE)
}
