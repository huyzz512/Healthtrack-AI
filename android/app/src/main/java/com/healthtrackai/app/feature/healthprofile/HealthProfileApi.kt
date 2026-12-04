package com.healthtrackai.app.feature.healthprofile

import com.healthtrackai.app.core.network.RequiresAuthentication
import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PATCH

@Serializable
data class HealthProfileNamedEntryDto(
    val name: String,
    val notes: String?,
)

@Serializable
data class HealthProfileMedicationDto(
    val name: String,
    val notes: String?,
    val startDate: String?,
    val endDate: String?,
)

@Serializable
data class HealthProfileDto(
    val birthDate: String?,
    val sex: String,
    val bloodType: String?,
    val allergies: List<HealthProfileNamedEntryDto>,
    val medicalHistory: List<HealthProfileNamedEntryDto>,
    val currentMedications: List<HealthProfileMedicationDto>,
    val notes: String?,
    val version: Int,
    val createdAt: String?,
    val updatedAt: String?,
)

@Serializable
data class HealthProfileNamedEntryInput(
    val name: String,
    val notes: String? = null,
)

@Serializable
data class HealthProfileMedicationInput(
    val name: String,
    val notes: String? = null,
    val startDate: String? = null,
    val endDate: String? = null,
)

data class HealthProfilePatchRequest(
    val expectedVersion: Int,
    val birthDate: String?,
    val sex: String?,
    val bloodType: String?,
    val allergies: List<HealthProfileNamedEntryInput>,
    val medicalHistory: List<HealthProfileNamedEntryInput>,
    val currentMedications: List<HealthProfileMedicationInput>,
    val notes: String?,
)

enum class HealthSex(val wireValue: String?) {
    FEMALE("FEMALE"),
    MALE("MALE"),
    OTHER("OTHER"),
    UNSPECIFIED("UNSPECIFIED"),
    UNKNOWN(null),
    ;

    companion object {
        fun fromWire(value: String): HealthSex = entries.firstOrNull { it.wireValue == value } ?: UNKNOWN
    }
}

interface HealthProfileApi {
    @GET("health-profile")
    @RequiresAuthentication
    suspend fun get(): Response<ApiDataEnvelope<HealthProfileDto>>

    @PATCH("health-profile")
    @RequiresAuthentication
    suspend fun update(@Body request: JsonObject): Response<ApiDataEnvelope<HealthProfileDto>>
}
