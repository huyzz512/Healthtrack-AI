package com.healthtrackai.app.ui.components

import com.healthtrackai.app.feature.healthprofile.HealthProfileDto
import com.healthtrackai.app.feature.healthprofile.HealthProfileMedicationDto
import com.healthtrackai.app.feature.healthprofile.HealthProfileNamedEntryDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MedicalIdSummaryTest {
    @Test
    fun `empty profile lists and blank bloodType normalize to null and hasAnyCriticalInfo is false`() {
        val dto = HealthProfileDto(
            birthDate = null,
            sex = "UNSPECIFIED",
            bloodType = "  ",
            allergies = emptyList(),
            medicalHistory = emptyList(),
            currentMedications = emptyList(),
            notes = "Only note",
            version = 1,
            createdAt = null,
            updatedAt = null,
        )
        val summary = dto.toMedicalIdSummary()

        assertFalse(summary.hasAnyCriticalInfo)
        assertNull(summary.bloodType)
        assertNull(summary.allergies)
        assertNull(summary.currentMedications)
        assertNull(summary.medicalHistory)
    }

    @Test
    fun `populates trimmed medical id fields with notes when present`() {
        val dto = HealthProfileDto(
            birthDate = "2002-05-10",
            sex = "MALE",
            bloodType = " A+ ",
            allergies = listOf(HealthProfileNamedEntryDto(" Penicillin ", "Phát ban")),
            medicalHistory = listOf(HealthProfileNamedEntryDto("Hen nhẹ", null)),
            currentMedications = listOf(HealthProfileMedicationDto("Vitamin D", "1 viên/ngày", null, null)),
            notes = null,
            version = 2,
            createdAt = "2026-12-20T00:00:00Z",
            updatedAt = "2026-12-20T00:00:00Z",
        )
        val summary = dto.toMedicalIdSummary()

        assertTrue(summary.hasAnyCriticalInfo)
        assertEquals("A+", summary.bloodType)
        assertEquals("Penicillin (Phát ban)", summary.allergies)
        assertEquals("Hen nhẹ", summary.medicalHistory)
        assertEquals("Vitamin D (1 viên/ngày)", summary.currentMedications)
    }
}
