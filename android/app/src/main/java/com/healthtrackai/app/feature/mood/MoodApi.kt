package com.healthtrackai.app.feature.mood

import com.healthtrackai.app.core.network.RequiresAuthentication
import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.HTTP
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

@Serializable
data class MoodEntryDto(
    val id: String,
    val version: Int,
    val createdAt: String,
    val updatedAt: String,
    val mood: String,
    val note: String?,
    val recordedAt: String,
)

@Serializable
data class MoodTrendCountsDto(
    val HAPPY: Int,
    val NORMAL: Int,
    val SAD: Int,
    val STRESSED: Int,
    val ANXIOUS: Int,
)

@Serializable
data class MoodTrendDayDto(
    val date: String,
    val entryCount: Int,
    val counts: MoodTrendCountsDto,
    val latestMood: String?,
    val latestRecordedAt: String?,
)

@Serializable
data class MoodTrendsDto(
    val startDate: String,
    val endDate: String,
    val timezone: String,
    val entryCount: Int,
    val days: List<MoodTrendDayDto>,
)

@Serializable
data class MoodEntryCreateRequest(
    val mood: String,
    val note: String? = null,
    val recordedAt: String,
)

@Serializable
data class MoodEntryPatchRequest(
    val expectedVersion: Int,
    val mood: String,
    val note: String?,
)

@Serializable
data class MoodEntryVersionRequest(val expectedVersion: Int)

interface MoodApi {
    @GET("mood-entries")
    @RequiresAuthentication
    suspend fun list(
        @Query("page") page: Int,
        @Query("pageSize") pageSize: Int,
        @Query("date") date: String? = null,
        @Query("timezone") timezone: String? = null,
        @Query("from") from: String? = null,
        @Query("to") to: String? = null,
        @Query("mood") mood: String? = null,
    ): Response<ApiPageEnvelope<MoodEntryDto>>

    @POST("mood-entries")
    @RequiresAuthentication
    suspend fun create(
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: MoodEntryCreateRequest,
    ): Response<ApiDataEnvelope<MoodEntryDto>>

    @GET("mood-entries/{id}")
    @RequiresAuthentication
    suspend fun get(@Path("id") id: String): Response<ApiDataEnvelope<MoodEntryDto>>

    @PATCH("mood-entries/{id}")
    @RequiresAuthentication
    suspend fun update(
        @Path("id") id: String,
        @Body request: JsonObject,
    ): Response<ApiDataEnvelope<MoodEntryDto>>

    @HTTP(method = "DELETE", path = "mood-entries/{id}", hasBody = true)
    @RequiresAuthentication
    suspend fun delete(
        @Path("id") id: String,
        @Body expectedVersion: MoodEntryVersionRequest,
    ): Response<Unit>

    @GET("mood-entries/trends")
    @RequiresAuthentication
    suspend fun trends(
        @Query("startDate") startDate: String,
        @Query("endDate") endDate: String,
        @Query("timezone") timezone: String,
    ): Response<ApiDataEnvelope<MoodTrendsDto>>
}
