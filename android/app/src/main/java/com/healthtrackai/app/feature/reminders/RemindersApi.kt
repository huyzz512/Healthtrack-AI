package com.healthtrackai.app.feature.reminders

import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import kotlinx.serialization.Serializable
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.HTTP
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

@Serializable
data class ReminderCreateRequest(
    val type: String,
    val title: String,
    val timezone: String,
    val schedule: JsonElement,
    val notes: String? = null,
    val status: String? = null,
    val startDate: String? = null,
    val endDate: String? = null,
    val targetAmountMl: Int? = null,
    val medication: MedicationInput? = null,
    val appointment: AppointmentInput? = null,
)

@Serializable
data class ReminderPatchRequest(
    val expectedVersion: Int,
    val title: String? = null,
    val timezone: String? = null,
    val schedule: JsonElement? = null,
    val notes: String? = null,
    val status: String? = null,
    val startDate: String? = null,
    val endDate: String? = null,
    val targetAmountMl: Int? = null,
    val medication: MedicationInput? = null,
    val appointment: AppointmentInput? = null,
)

@Serializable
data class MedicationInput(
    val medicationName: String,
    val dosage: String? = null,
    val instructions: String? = null,
)

@Serializable
data class AppointmentInput(
    val scheduledAt: String,
    val healthcareProvider: String? = null,
    val location: String? = null,
)

@Serializable
data class WaterScheduleDto(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS)
    val kind: String = "WATER_INTERVAL",
    val weekdays: List<Int>,
    val startTime: String,
    val endTime: String,
    val intervalMinutes: Int,
)

@Serializable
data class SleepScheduleDto(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS)
    val kind: String = "SLEEP_DAILY",
    val weekdays: List<Int>,
    val bedtime: String,
    val wakeTime: String,
    val remindBeforeMinutes: Int,
)

@Serializable
data class MedicationScheduleDto(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS)
    val kind: String = "MEDICATION_TIMES",
    val weekdays: List<Int>,
    val times: List<String>,
)

@Serializable
data class AppointmentScheduleDto(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS)
    val kind: String = "APPOINTMENT_ONCE",
    val remindBeforeMinutes: Int,
)

@Serializable
data class ReminderDto(
    val id: String,
    val type: String,
    val title: String,
    val notes: String? = null,
    val timezone: String,
    val schedule: JsonElement? = null,
    val startDate: String? = null,
    val endDate: String? = null,
    val targetAmountMl: Int? = null,
    val status: String,
    val medication: MedicationInput? = null,
    val appointment: AppointmentInput? = null,
    val version: Int,
    val requiresReview: Boolean,
    val createdAt: String,
    val updatedAt: String,
)

@Serializable
data class OccurrenceReportRequest(
    val reminderVersion: Int,
    val scheduledAt: String,
    val status: String,
    val actedAt: String,
)

@Serializable
data class ReminderOccurrenceDto(
    val id: String,
    val reminderId: String,
    val reminderVersion: Int? = null,
    val scheduledAt: String,
    val status: String,
    val actedAt: String? = null,
    val completedAt: String? = null,
    val createdAt: String,
)

@Serializable
data class WaterIntakeCreateRequest(
    val amountMl: Int,
    val consumedAt: String,
)

@Serializable
data class WaterIntakePatchRequest(
    val expectedVersion: Int,
    val amountMl: Int? = null,
    val consumedAt: String? = null,
)

@Serializable
data class WaterIntakeDto(
    val id: String,
    val amountMl: Int,
    val consumedAt: String,
    val version: Int,
    val createdAt: String,
    val updatedAt: String,
)

@Serializable
data class WaterSummaryDto(
    val date: String,
    val timezone: String,
    val totalAmountMl: Long,
    val entryCount: Long,
    val reminderId: String? = null,
    val targetAmountMl: Int? = null,
    val targetVersion: Int? = null,
)

interface RemindersApi {
    @GET("reminders")
    suspend fun listReminders(
        @Header("Authorization") authorization: String,
        @Query("type") type: String? = null,
        @Query("status") status: String? = null,
        @Query("page") page: Int = 1,
        @Query("pageSize") pageSize: Int = 100,
    ): Response<ApiPageEnvelope<ReminderDto>>

    @POST("reminders")
    suspend fun createReminder(
        @Header("Authorization") authorization: String,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: ReminderCreateRequest,
    ): Response<ApiDataEnvelope<ReminderDto>>

    @GET("reminders/{id}")
    suspend fun getReminder(
        @Header("Authorization") authorization: String,
        @Path("id") id: String,
    ): Response<ApiDataEnvelope<ReminderDto>>

    @PATCH("reminders/{id}")
    suspend fun updateReminder(
        @Header("Authorization") authorization: String,
        @Path("id") id: String,
        @Body request: JsonObject,
    ): Response<ApiDataEnvelope<ReminderDto>>

    @HTTP(method = "DELETE", path = "reminders/{id}", hasBody = true)
    suspend fun deleteReminder(
        @Header("Authorization") authorization: String,
        @Path("id") id: String,
        @Body request: ExpectedVersionRequest,
    ): Response<Unit>

    @POST("reminders/{id}/occurrences")
    suspend fun reportOccurrence(
        @Header("Authorization") authorization: String,
        @Path("id") id: String,
        @Body request: OccurrenceReportRequest,
    ): Response<ApiDataEnvelope<ReminderOccurrenceDto>>

    @GET("reminder-occurrences")
    suspend fun listOccurrences(
        @Header("Authorization") authorization: String,
        @Query("reminderId") reminderId: String? = null,
        @Query("type") type: String? = null,
        @Query("status") status: String? = null,
        @Query("from") from: String? = null,
        @Query("to") to: String? = null,
        @Query("page") page: Int = 1,
        @Query("pageSize") pageSize: Int = 100,
    ): Response<ApiPageEnvelope<ReminderOccurrenceDto>>

    @GET("water-intakes")
    suspend fun listWaterIntakes(
        @Header("Authorization") authorization: String,
        @Query("from") from: String? = null,
        @Query("to") to: String? = null,
        @Query("page") page: Int = 1,
        @Query("pageSize") pageSize: Int = 100,
    ): Response<ApiPageEnvelope<WaterIntakeDto>>

    @POST("water-intakes")
    suspend fun createWaterIntake(
        @Header("Authorization") authorization: String,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: WaterIntakeCreateRequest,
    ): Response<ApiDataEnvelope<WaterIntakeDto>>

    @GET("water-intakes/{id}")
    suspend fun getWaterIntake(
        @Header("Authorization") authorization: String,
        @Path("id") id: String,
    ): Response<ApiDataEnvelope<WaterIntakeDto>>

    @PATCH("water-intakes/{id}")
    suspend fun updateWaterIntake(
        @Header("Authorization") authorization: String,
        @Path("id") id: String,
        @Body request: WaterIntakePatchRequest,
    ): Response<ApiDataEnvelope<WaterIntakeDto>>

    @HTTP(method = "DELETE", path = "water-intakes/{id}", hasBody = true)
    suspend fun deleteWaterIntake(
        @Header("Authorization") authorization: String,
        @Path("id") id: String,
        @Body request: ExpectedVersionRequest,
    ): Response<Unit>

    @GET("water-intakes/summary")
    suspend fun waterSummary(
        @Header("Authorization") authorization: String,
        @Query("date") date: String,
        @Query("timezone") timezone: String,
        @Query("reminderId") reminderId: String? = null,
    ): Response<ApiDataEnvelope<WaterSummaryDto>>
}

@Serializable
data class ExpectedVersionRequest(val expectedVersion: Int)

@Serializable
data class PendingReminderCall(
    val operationId: String,
    val kind: String,
    val reminderId: String? = null,
    val idempotencyKey: String? = null,
    val request: JsonElement,
)
