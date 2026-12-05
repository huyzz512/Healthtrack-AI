package com.healthtrackai.app.feature.healthprofile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.ApiFailure
import com.healthtrackai.app.core.network.contract.ContractFormats
import java.time.LocalDate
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
    val bloodTypeChanged: Boolean = false,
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
    val baselineDraft: HealthProfileDraft? = null,
    val fieldErrors: Map<String, String> = emptyMap(),
    val errorMessage: String? = null,
    val statusMessage: String? = null,
) {
    val isDirty: Boolean
        get() = draft != null && baselineDraft != null && !draft.hasSameContent(baselineDraft)
}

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
                        baselineDraft = profile.toDraft(),
                        fieldErrors = emptyMap(),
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
        _uiState.value = _uiState.value.copy(draft = draft, fieldErrors = emptyMap(), errorMessage = null, statusMessage = null)
    }

    fun save() {
        val state = _uiState.value
        val profile = state.profile ?: return
        val draft = state.draft ?: return
        if (state.isSaving) return
        val validation = validateHealthProfileDraft(draft, todayUtcDate())
        if (validation.isNotEmpty()) {
            _uiState.value = state.copy(fieldErrors = validation, errorMessage = "Kiểm tra lại các trường được đánh dấu.", statusMessage = null)
            return
        }
        val cleanedDraft = draft.withoutEmptyEntries()
        val request = cleanedDraft.toPatchRequest(profile.version)
        _uiState.value = state.copy(isSaving = true, fieldErrors = emptyMap(), errorMessage = null, statusMessage = null)
        viewModelScope.launch {
            try {
                val updated = repository.update(request)
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    profile = updated,
                    draft = updated.toDraft(),
                    baselineDraft = updated.toDraft(),
                    fieldErrors = emptyMap(),
                    statusMessage = "Hồ sơ sức khỏe đã được lưu trên máy chủ.",
                    errorMessage = null,
                )
                effectChannel.send(HealthProfileUiEffect.DataChanged)
            } catch (failure: HealthProfileFailure) {
                if (failure.code == "VERSION_CONFLICT") {
                    reloadAfterConflict()
                } else {
                    _uiState.value = _uiState.value.copy(
                        isSaving = false,
                        errorMessage = failure.message,
                        fieldErrors = if (failure.code == "VALIDATION_FAILED") draft.serverValidationErrors(failure.message ?: "Kiểm tra lại thông tin đã nhập.") else emptyMap(),
                    )
                }
            } catch (failure: ApiFailure) {
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    errorMessage = failure.message,
                    fieldErrors = if (failure.code == "VALIDATION_FAILED") draft.serverValidationErrors(failure.message ?: "Kiểm tra lại thông tin đã nhập.") else emptyMap(),
                )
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
                baselineDraft = latest.toDraft(),
                fieldErrors = emptyMap(),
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

    private fun todayUtcDate(): LocalDate = serverTimeProvider.now().atZone(ZoneOffset.UTC).toLocalDate()
}

internal fun validateHealthProfileDraft(draft: HealthProfileDraft, today: LocalDate): Map<String, String> = buildMap {
    val birthDate = draft.birthDate.trim()
    if (birthDate.isNotEmpty()) {
        val parsed = ContractFormats.parseLocalDateOrNull(birthDate)
        when {
            parsed == null -> put("birthDate", "Chọn ngày hợp lệ theo định dạng YYYY-MM-DD.")
            parsed.isAfter(today) -> put("birthDate", "Ngày sinh không thể nằm trong tương lai.")
        }
    }
    if (draft.bloodTypeChanged && draft.bloodType.isNotBlank() && draft.bloodType !in HEALTH_PROFILE_BLOOD_TYPES) {
        put("bloodType", "Chọn một nhóm máu trong danh sách hoặc để trống nếu chưa rõ.")
    }
    if (draft.notes.codePointCount(0, draft.notes.length) > MAX_PROFILE_NOTE_CODE_POINTS) {
        put("notes", "Ghi chú không được vượt quá 1.000 ký tự.")
    }
    validateNamedDrafts("allergies", draft.allergies, this)
    validateNamedDrafts("medicalHistory", draft.medicalHistory, this)
    draft.currentMedications.forEach { medication ->
        val key = "medication:${medication.key}"
        val name = medication.name.trim()
        val notes = medication.notes.trim()
        val startText = medication.startDate.trim()
        val endText = medication.endDate.trim()
        if (name.isEmpty() && notes.isEmpty() && startText.isEmpty() && endText.isEmpty()) return@forEach
        if (name.isEmpty()) put("$key.name", "Nhập tên thuốc hoặc xóa dòng trống.")
        else if (name.codePointCount(0, name.length) > MAX_PROFILE_NAME_CODE_POINTS) put("$key.name", "Tên thuốc tối đa 150 ký tự.")
        if (notes.codePointCount(0, notes.length) > MAX_PROFILE_NOTE_CODE_POINTS) put("$key.notes", "Ghi chú tối đa 1.000 ký tự.")
        val start = startText.takeIf(String::isNotEmpty)?.let(ContractFormats::parseLocalDateOrNull)
        val end = endText.takeIf(String::isNotEmpty)?.let(ContractFormats::parseLocalDateOrNull)
        if (startText.isNotEmpty() && start == null) put("$key.startDate", "Chọn ngày hợp lệ.")
        if (endText.isNotEmpty() && end == null) put("$key.endDate", "Chọn ngày hợp lệ.")
        if (start != null && end != null && end.isBefore(start)) put("$key.endDate", "Ngày kết thúc phải từ ngày bắt đầu trở đi.")
    }
}

internal val HEALTH_PROFILE_BLOOD_TYPES = listOf("A+", "A-", "B+", "B-", "AB+", "AB-", "O+", "O-")
private const val MAX_PROFILE_NAME_CODE_POINTS = 150
private const val MAX_PROFILE_NOTE_CODE_POINTS = 1_000

private fun validateNamedDrafts(
    field: String,
    entries: List<HealthProfileEntryDraft>,
    errors: MutableMap<String, String>,
) {
    entries.forEach { entry ->
        val name = entry.name.trim()
        val notes = entry.notes.trim()
        if (name.isEmpty() && notes.isEmpty()) return@forEach
        val key = "$field:${entry.key}"
        if (name.isEmpty()) errors["$key.name"] = "Nhập tên mục hoặc xóa dòng trống."
        else if (name.codePointCount(0, name.length) > MAX_PROFILE_NAME_CODE_POINTS) errors["$key.name"] = "Tên mục tối đa 150 ký tự."
        if (notes.codePointCount(0, notes.length) > MAX_PROFILE_NOTE_CODE_POINTS) errors["$key.notes"] = "Ghi chú tối đa 1.000 ký tự."
    }
}

private fun HealthProfileDraft.withoutEmptyEntries(): HealthProfileDraft = copy(
    allergies = allergies.filter { it.name.isNotBlank() || it.notes.isNotBlank() },
    medicalHistory = medicalHistory.filter { it.name.isNotBlank() || it.notes.isNotBlank() },
    currentMedications = currentMedications.filter {
        it.name.isNotBlank() || it.notes.isNotBlank() || it.startDate.isNotBlank() || it.endDate.isNotBlank()
    },
)

private fun HealthProfileDraft.hasSameContent(other: HealthProfileDraft): Boolean =
    birthDate == other.birthDate && sexWireValue == other.sexWireValue && bloodType == other.bloodType &&
        notes == other.notes && allergies.map { it.name to it.notes } == other.allergies.map { it.name to it.notes } &&
        medicalHistory.map { it.name to it.notes } == other.medicalHistory.map { it.name to it.notes } &&
        currentMedications.map { listOf(it.name, it.notes, it.startDate, it.endDate) } ==
        other.currentMedications.map { listOf(it.name, it.notes, it.startDate, it.endDate) }

private fun HealthProfileDraft.serverValidationErrors(message: String): Map<String, String> = buildMap {
    put("birthDate", message)
    put("bloodType", message)
    put("notes", message)
    allergies.forEach { put("allergies:${it.key}.name", message) }
    medicalHistory.forEach { put("medicalHistory:${it.key}.name", message) }
    currentMedications.forEach {
        put("medication:${it.key}.name", message)
        put("medication:${it.key}.notes", message)
        put("medication:${it.key}.startDate", message)
        put("medication:${it.key}.endDate", message)
    }
}
