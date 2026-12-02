package com.healthtrackai.app.feature.healthprofile

import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiFailure
import com.healthtrackai.app.core.network.contract.ContractFormats
import com.healthtrackai.app.core.network.contract.parseApiFailure
import com.healthtrackai.app.feature.auth.AuthRepository
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import retrofit2.Response

class HealthProfileFailure(
    code: String,
    httpStatus: Int? = null,
    cause: Throwable? = null,
    traceId: String? = null,
    details: kotlinx.serialization.json.JsonElement? = null,
    retryAfterSeconds: Long? = null,
) : ApiFailure(code, httpStatus, traceId, details, retryAfterSeconds, cause)

interface HealthProfileRepository {
    suspend fun get(): HealthProfileDto
    suspend fun update(request: HealthProfilePatchRequest): HealthProfileDto
}

@Singleton
class DefaultHealthProfileRepository @Inject constructor(
    private val api: HealthProfileApi,
    private val authRepository: AuthRepository,
    private val json: Json,
    private val serverTimeProvider: ServerTimeProvider,
) : HealthProfileRepository {
    override suspend fun get(): HealthProfileDto {
        val response = authorizedRequest { api.get() }
        return data(response)
    }

    override suspend fun update(request: HealthProfilePatchRequest): HealthProfileDto {
        validatePatch(request)
        val body = request.toJsonObject()
        if (body.toString().toByteArray(Charsets.UTF_8).size > MAX_BODY_BYTES) {
            throw HealthProfileFailure("REQUEST_TOO_LARGE")
        }
        val response = authorizedRequest { api.update(body) }
        return data(response)
    }

    private fun HealthProfilePatchRequest.toJsonObject(): JsonObject = buildJsonObject {
        put("expectedVersion", expectedVersion)
        put("birthDate", birthDate?.let(::JsonPrimitive) ?: JsonNull)
        if (sex != null) put("sex", sex)
        put("bloodType", bloodType?.let(::JsonPrimitive) ?: JsonNull)
        put("allergies", buildJsonArray {
            allergies.forEach { entry ->
                add(buildJsonObject {
                    put("name", entry.name)
                    entry.notes?.let { put("notes", it) }
                })
            }
        })
        put("medicalHistory", buildJsonArray {
            medicalHistory.forEach { entry ->
                add(buildJsonObject {
                    put("name", entry.name)
                    entry.notes?.let { put("notes", it) }
                })
            }
        })
        put("currentMedications", buildJsonArray {
            currentMedications.forEach { medication ->
                add(buildJsonObject {
                    put("name", medication.name)
                    medication.notes?.let { put("notes", it) }
                    medication.startDate?.let { put("startDate", it) }
                    medication.endDate?.let { put("endDate", it) }
                })
            }
        })
        put("notes", notes?.let(::JsonPrimitive) ?: JsonNull)
    }

    private suspend fun authorizedRequest(
        request: suspend () -> Response<ApiDataEnvelope<HealthProfileDto>>,
    ): Response<ApiDataEnvelope<HealthProfileDto>> = try {
        authRepository.authorizedRequest(request)
    } catch (failure: SerializationException) {
        throw HealthProfileFailure("SERVER_RESPONSE_INVALID", cause = failure)
    }

    private fun data(response: Response<ApiDataEnvelope<HealthProfileDto>>): HealthProfileDto {
        if (!response.isSuccessful) {
            val failure = parseApiFailure(
                httpStatus = response.code(),
                responseBody = response.errorBody()?.string(),
                json = json,
                retryAfterHeader = response.headers()["Retry-After"],
            )
            throw HealthProfileFailure(
                code = failure.code,
                httpStatus = failure.httpStatus,
                cause = failure,
                traceId = failure.traceId,
                details = failure.details,
                retryAfterSeconds = failure.retryAfterSeconds,
            )
        }
        val profile = response.body()?.data ?: throw HealthProfileFailure("SERVER_RESPONSE_INVALID", response.code())
        validateResponse(profile)
        return profile
    }

    private fun validatePatch(request: HealthProfilePatchRequest) {
        if (request.expectedVersion !in 0..MAX_VERSION ||
            (request.sex != null && HealthSex.fromWire(request.sex) == HealthSex.UNKNOWN) ||
            (request.birthDate != null && parseDate(request.birthDate) == null) ||
            (request.birthDate != null && parseDate(request.birthDate)?.isAfter(currentUtcDate()) == true) ||
            !isValidNotes(request.notes) ||
            !isValidNamedEntries(request.allergies) ||
            !isValidNamedEntries(request.medicalHistory) ||
            !isValidMedications(request.currentMedications)
        ) {
            throw HealthProfileFailure("VALIDATION_FAILED")
        }
    }

    private fun validateResponse(profile: HealthProfileDto) {
        if (profile.version !in 0..MAX_VERSION ||
            (profile.birthDate != null &&
                (parseDate(profile.birthDate) == null ||
                    parseDate(profile.birthDate)?.isAfter(currentUtcDate()) == true)) ||
            !isValidNotes(profile.notes) ||
            !isValidNamedEntries(profile.allergies.map { HealthProfileNamedEntryInput(it.name, it.notes) }) ||
            !isValidNamedEntries(profile.medicalHistory.map { HealthProfileNamedEntryInput(it.name, it.notes) }) ||
            !isValidMedications(
                profile.currentMedications.map {
                    HealthProfileMedicationInput(it.name, it.notes, it.startDate, it.endDate)
                },
            ) ||
            !isValidNullableInstant(profile.createdAt) ||
            !isValidNullableInstant(profile.updatedAt)
        ) {
            throw HealthProfileFailure("SERVER_RESPONSE_INVALID")
        }
    }

    private fun isValidNamedEntries(entries: List<HealthProfileNamedEntryInput>): Boolean =
        entries.size <= MAX_ENTRIES && entries.all { entry ->
            isValidName(entry.name) && isValidNotes(entry.notes)
        }

    private fun isValidMedications(entries: List<HealthProfileMedicationInput>): Boolean =
        entries.size <= MAX_ENTRIES && entries.all { entry ->
            val start = entry.startDate?.let(::parseDate)
            val end = entry.endDate?.let(::parseDate)
            isValidName(entry.name) &&
                isValidNotes(entry.notes) &&
                (entry.startDate == null || start != null) &&
                (entry.endDate == null || end != null) &&
                (start == null || end == null || !start.isAfter(end))
        }

    private fun isValidName(value: String): Boolean {
        val length = value.codePointCount(0, value.length)
        return value == value.trim() && length in 1..MAX_NAME_CODE_POINTS
    }

    private fun isValidNotes(value: String?): Boolean =
        value == null || value.codePointCount(0, value.length) <= MAX_NOTE_CODE_POINTS

    private fun parseDate(value: String): LocalDate? = ContractFormats.parseLocalDateOrNull(value)

    private fun currentUtcDate(): LocalDate = serverTimeProvider.now().atZone(ZoneOffset.UTC).toLocalDate()

    private fun isValidNullableInstant(value: String?): Boolean =
        value == null || runCatching { Instant.parse(value) }.isSuccess

    private companion object {
        const val MAX_VERSION = Int.MAX_VALUE - 1
        const val MAX_ENTRIES = 50
        const val MAX_NAME_CODE_POINTS = 150
        const val MAX_NOTE_CODE_POINTS = 1_000
        const val MAX_BODY_BYTES = 256 * 1024
    }
}
