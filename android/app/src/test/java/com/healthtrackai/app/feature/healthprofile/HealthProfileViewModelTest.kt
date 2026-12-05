package com.healthtrackai.app.feature.healthprofile

import com.healthtrackai.app.core.network.ServerTimeProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HealthProfileViewModelTest {
    @Test
    fun allStandardBloodTypesPassClientValidation() {
        HEALTH_PROFILE_BLOOD_TYPES.forEach { bloodType ->
            val errors = validateHealthProfileDraft(
                HealthProfileDraft(bloodType = bloodType, bloodTypeChanged = true),
                java.time.LocalDate.of(2026, 12, 4),
            )
            assertFalse("$bloodType should be accepted", errors.containsKey("bloodType"))
        }
    }

    @Test
    fun invalidBloodTypeDatesAndNotesAreBlockedBeforeRepositoryCall() = runHealthProfileTest {
        val repository = FakeHealthProfileRepository(listOf(profile(version = 1, sex = "FEMALE")))
        val viewModel = HealthProfileViewModel(repository, ServerTimeProvider())
        advanceUntilIdle()

        val original = requireNotNull(viewModel.uiState.value.draft)
        viewModel.updateDraft(
            original.copy(
                bloodType = "A",
                bloodTypeChanged = true,
                birthDate = "2024-02-30",
                notes = "x".repeat(1_001),
                currentMedications = listOf(
                    HealthProfileMedicationDraft(name = "Medicine", startDate = "2025-02-01", endDate = "2025-01-01"),
                ),
            ),
        )
        assertTrue(viewModel.uiState.value.isDirty)
        viewModel.save()
        advanceUntilIdle()

        assertEquals(setOf("bloodType", "birthDate", "notes", "medication:${viewModel.uiState.value.draft!!.currentMedications.single().key}.endDate"), viewModel.uiState.value.fieldErrors.keys)
        assertTrue(repository.updateRequests.isEmpty())
    }

    @Test
    fun standardBloodTypeAndEmptyRowsSaveWithoutSendingBlankEntries() = runHealthProfileTest {
        val repository = FakeHealthProfileRepository(listOf(profile(version = 4, sex = "FEMALE")))
        val viewModel = HealthProfileViewModel(repository, ServerTimeProvider())
        advanceUntilIdle()
        val emptyNamed = HealthProfileEntryDraft()
        val emptyMedication = HealthProfileMedicationDraft()
        viewModel.updateDraft(
            requireNotNull(viewModel.uiState.value.draft).copy(
                bloodType = "AB-",
                bloodTypeChanged = true,
                allergies = listOf(emptyNamed),
                medicalHistory = listOf(emptyNamed.copy(key = "history")),
                currentMedications = listOf(emptyMedication),
            ),
        )
        viewModel.save()
        advanceUntilIdle()

        val request = repository.updateRequests.single()
        assertEquals("AB-", request.bloodType)
        assertTrue(request.allergies.isEmpty())
        assertTrue(request.medicalHistory.isEmpty())
        assertTrue(request.currentMedications.isEmpty())
        assertFalse(viewModel.uiState.value.isDirty)
    }

    @Test
    fun legacyBloodValueCanBePreservedUntilUserSelectsAStandardOption() = runHealthProfileTest {
        val legacyProfile = profile(version = 1, sex = "FEMALE").copy(bloodType = "A")
        val repository = FakeHealthProfileRepository(listOf(legacyProfile))
        val viewModel = HealthProfileViewModel(repository, ServerTimeProvider())
        advanceUntilIdle()
        viewModel.updateDraft(requireNotNull(viewModel.uiState.value.draft).copy(notes = "Updated note"))
        viewModel.save()
        advanceUntilIdle()

        assertEquals("A", repository.updateRequests.single().bloodType)
        assertTrue(viewModel.uiState.value.fieldErrors.isEmpty())
    }

    @Test
    fun unknownSexIsSafeAndUnchangedUnknownEnumIsOmittedFromPatch() = runHealthProfileTest {
        val unknownProfile = profile(version = 3, sex = "FUTURE_SEX")
        val repository = FakeHealthProfileRepository(listOf(unknownProfile))
        val viewModel = HealthProfileViewModel(repository, ServerTimeProvider())
        advanceUntilIdle()

        assertEquals(HealthSex.UNKNOWN, HealthSex.fromWire(requireNotNull(viewModel.uiState.value.profile).sex))
        val draft = requireNotNull(viewModel.uiState.value.draft).copy(notes = "Thông tin người dùng")
        viewModel.updateDraft(draft)
        viewModel.save()
        advanceUntilIdle()

        assertEquals(3, repository.updateRequests.single().expectedVersion)
        assertNull(repository.updateRequests.single().sex)
        assertEquals("FUTURE_SEX", viewModel.uiState.value.profile?.sex)
    }

    @Test
    fun versionConflictReloadsProfileAndDoesNotRetryOrOverwrite() = runHealthProfileTest {
        val original = profile(version = 2, sex = "FEMALE", notes = "Giá trị cũ")
        val latest = profile(version = 3, sex = "MALE", notes = "Giá trị mới")
        val repository = FakeHealthProfileRepository(listOf(original, latest)).apply {
            failUpdateWithConflict = true
        }
        val viewModel = HealthProfileViewModel(repository, ServerTimeProvider())
        advanceUntilIdle()

        val draft = requireNotNull(viewModel.uiState.value.draft).copy(notes = "Chỉnh sửa cục bộ")
        viewModel.updateDraft(draft)
        viewModel.save()
        advanceUntilIdle()

        assertEquals(1, repository.updateRequests.size)
        assertEquals(2, repository.updateRequests.single().expectedVersion)
        assertEquals(3, viewModel.uiState.value.profile?.version)
        assertEquals("Giá trị mới", viewModel.uiState.value.draft?.notes)
        assertTrue(viewModel.uiState.value.errorMessage?.contains("chưa lưu đã được bỏ") == true)
    }

    private fun runHealthProfileTest(block: suspend TestScope.() -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            block()
        } finally {
            Dispatchers.resetMain()
        }
    }

    private class FakeHealthProfileRepository(
        private val responses: List<HealthProfileDto>,
    ) : HealthProfileRepository {
        private var getCalls = 0
        var failUpdateWithConflict = false
        val updateRequests = mutableListOf<HealthProfilePatchRequest>()

        override suspend fun get(): HealthProfileDto =
            responses[getCalls.coerceAtMost(responses.lastIndex)].also { getCalls += 1 }

        override suspend fun update(request: HealthProfilePatchRequest): HealthProfileDto {
            updateRequests += request
            if (failUpdateWithConflict) throw HealthProfileFailure("VERSION_CONFLICT", httpStatus = 409)
            return responses[0].copy(version = request.expectedVersion + 1)
        }
    }
}

private fun profile(
    version: Int,
    sex: String,
    notes: String? = null,
) = HealthProfileDto(
    birthDate = "1995-06-10",
    sex = sex,
    bloodType = "O+",
    allergies = emptyList(),
    medicalHistory = emptyList(),
    currentMedications = emptyList(),
    notes = notes,
    version = version,
    createdAt = null,
    updatedAt = null,
)
