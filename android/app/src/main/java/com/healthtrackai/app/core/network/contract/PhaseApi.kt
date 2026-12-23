package com.healthtrackai.app.core.network.contract

import com.healthtrackai.app.core.network.RequiresAuthentication
import kotlinx.serialization.json.JsonObject
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.HTTP
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.QueryMap
import retrofit2.http.Streaming

/** Endpoints added by the approved Phase 6–10 contracts. */
interface PhaseApi {
    @GET("health-data/options") @RequiresAuthentication
    suspend fun healthDataOptions(): Response<ApiDataEnvelope<JsonObject>>
    @GET("health-data/{category}") @RequiresAuthentication
    suspend fun healthHistory(@Path("category") category: String, @QueryMap query: Map<String, String>): Response<ApiPageEnvelope<com.healthtrackai.app.feature.healthdata.HealthObservation>>
    @GET("health-sync/records/{id}") @RequiresAuthentication
    suspend fun importedRecord(@Path("id") id: String): Response<ApiDataEnvelope<JsonObject>>
    @GET("workouts") @RequiresAuthentication
    suspend fun workouts(@Query("page") page: Int = 1, @Query("pageSize") pageSize: Int = 50): Response<ApiPageEnvelope<JsonObject>>
    @POST("workouts") @RequiresAuthentication
    suspend fun createWorkout(@Header("Idempotency-Key") key: String, @Body body: JsonObject): Response<ApiDataEnvelope<JsonObject>>
    @PATCH("workouts/{id}") @RequiresAuthentication
    suspend fun updateWorkout(@Path("id") id: String, @Body body: JsonObject): Response<ApiDataEnvelope<JsonObject>>
    @HTTP(method = "DELETE", path = "workouts/{id}", hasBody = true) @RequiresAuthentication
    suspend fun deleteWorkout(@Path("id") id: String, @Body body: JsonObject): Response<Unit>
    @GET("activity-goals") @RequiresAuthentication
    suspend fun goals(@Query("page") page: Int = 1, @Query("pageSize") pageSize: Int = 50): Response<ApiPageEnvelope<JsonObject>>
    @POST("activity-goals") @RequiresAuthentication
    suspend fun createGoal(@Header("Idempotency-Key") key: String, @Body body: JsonObject): Response<ApiDataEnvelope<JsonObject>>
    @PATCH("activity-goals/{id}") @RequiresAuthentication
    suspend fun updateGoal(@Path("id") id: String, @Body body: JsonObject): Response<ApiDataEnvelope<JsonObject>>
    @GET("activity-goals/{id}/progress") @RequiresAuthentication
    suspend fun goalProgress(@Path("id") id: String, @Query("date") date: String): Response<ApiDataEnvelope<JsonObject>>
    @GET("activity-goals/{id}/revisions") @RequiresAuthentication
    suspend fun goalRevisions(@Path("id") id: String, @Query("page") page: Int = 1, @Query("pageSize") pageSize: Int = 50): Response<ApiPageEnvelope<JsonObject>>
    @GET("activity/history") @RequiresAuthentication
    suspend fun activityHistory(@Query("page") page: Int = 1, @Query("pageSize") pageSize: Int = 50, @Query("from") from: String? = null, @Query("to") to: String? = null): Response<ApiPageEnvelope<JsonObject>>
    @GET("activity/summary") @RequiresAuthentication
    suspend fun activitySummary(@Query("from") from: String, @Query("to") to: String, @Query("sourceType") sourceType: String? = null): Response<ApiDataEnvelope<JsonObject>>
    @GET("activity/sources") @RequiresAuthentication
    suspend fun activitySources(): Response<ApiDataEnvelope<JsonObject>>
    @GET("exercise-recommendations") @RequiresAuthentication
    suspend fun recommendations(@Query("page") page: Int = 1, @Query("pageSize") pageSize: Int = 50): Response<ApiPageEnvelope<JsonObject>>
    @POST("exercise-recommendations") @RequiresAuthentication
    suspend fun createRecommendation(@Header("Idempotency-Key") key: String, @Body body: JsonObject): Response<ApiDataEnvelope<JsonObject>>
    @PATCH("exercise-recommendations/{id}") @RequiresAuthentication
    suspend fun updateRecommendation(@Path("id") id: String, @Body body: JsonObject): Response<ApiDataEnvelope<JsonObject>>

    @GET("analytics/options") @RequiresAuthentication
    suspend fun analyticsOptions(): Response<ApiDataEnvelope<JsonObject>>
    @POST("analytics/query") @RequiresAuthentication
    suspend fun analyticsQuery(@Body body: JsonObject): Response<ApiDataEnvelope<JsonObject>>
    @GET("dashboard") @RequiresAuthentication
    suspend fun dashboard(@Query("date") date: String, @Query("timezone") timezone: String): Response<ApiDataEnvelope<JsonObject>>
    @POST("reports") @RequiresAuthentication
    suspend fun createReport(@Header("Idempotency-Key") key: String, @Body body: JsonObject): Response<ApiDataEnvelope<JsonObject>>
    @GET("reports") @RequiresAuthentication
    suspend fun reports(@Query("page") page: Int = 1, @Query("pageSize") pageSize: Int = 50): Response<ApiPageEnvelope<JsonObject>>
    @GET("reports/{id}") @RequiresAuthentication
    suspend fun report(@Path("id") id: String): Response<ApiDataEnvelope<JsonObject>>
    @POST("reports/{id}/retry") @RequiresAuthentication
    suspend fun retryReport(@Path("id") id: String, @Header("Idempotency-Key") key: String, @Body body: JsonObject): Response<ApiDataEnvelope<JsonObject>>
    @Streaming @GET("reports/{id}/content") @RequiresAuthentication
    suspend fun reportContent(@Path("id") id: String): Response<ResponseBody>

    @GET("ai/options") @RequiresAuthentication
    suspend fun aiOptions(): Response<ApiDataEnvelope<JsonObject>>
    @GET("ai/consents") @RequiresAuthentication
    suspend fun aiConsents(): Response<ApiDataEnvelope<List<JsonObject>>>
    @PUT("ai/consents/{type}") @RequiresAuthentication
    suspend fun setAiConsent(@Path("type") type: String, @Header("Idempotency-Key") key: String, @Body body: JsonObject): Response<ApiDataEnvelope<JsonObject>>
    @POST("ai/context/preview") @RequiresAuthentication
    suspend fun previewAiContext(@Body body: JsonObject): Response<ApiDataEnvelope<JsonObject>>
    @POST("ai/conversations") @RequiresAuthentication
    suspend fun createConversation(@Header("Idempotency-Key") key: String, @Body body: JsonObject): Response<ApiDataEnvelope<JsonObject>>
    @POST("ai/turns") @RequiresAuthentication
    suspend fun sendAiTurn(@Header("Idempotency-Key") key: String, @Body body: JsonObject): Response<ApiDataEnvelope<JsonObject>>
    @POST("ai/food-reference/search") @RequiresAuthentication
    suspend fun foodReferenceSearch(@Body body: JsonObject): Response<ApiDataEnvelope<JsonObject>>
    @GET("ai/conversations") @RequiresAuthentication
    suspend fun conversations(@Query("page") page: Int = 1, @Query("pageSize") pageSize: Int = 50): Response<ApiPageEnvelope<JsonObject>>
    @GET("ai/conversations/{id}") @RequiresAuthentication
    suspend fun conversation(@Path("id") id: String): Response<ApiDataEnvelope<JsonObject>>
    @GET("ai/conversations/{id}/messages") @RequiresAuthentication
    suspend fun aiMessages(@Path("id") id: String, @Query("page") page: Int = 1, @Query("pageSize") pageSize: Int = 50): Response<ApiPageEnvelope<JsonObject>>
    @HTTP(method = "DELETE", path = "ai/conversations/{id}", hasBody = true) @RequiresAuthentication
    suspend fun deleteConversation(@Path("id") id: String, @Header("Idempotency-Key") key: String, @Body body: JsonObject): Response<Unit>
    @GET("ai/turns/{id}") @RequiresAuthentication
    suspend fun aiTurn(@Path("id") id: String): Response<ApiDataEnvelope<JsonObject>>

    @GET("smart-alerts/options") @RequiresAuthentication
    suspend fun alertsOptions(): Response<ApiDataEnvelope<JsonObject>>
    @GET("smart-alerts") @RequiresAuthentication
    suspend fun smartAlerts(@Query("page") page: Int = 1, @Query("pageSize") pageSize: Int = 50): Response<ApiPageEnvelope<JsonObject>>

    @GET("health-sync/connections") @RequiresAuthentication
    suspend fun syncConnections(@Query("page") page: Int = 1, @Query("pageSize") pageSize: Int = 50): Response<ApiPageEnvelope<JsonObject>>
    @POST("health-sync/connections") @RequiresAuthentication
    suspend fun createSyncConnection(@Header("Idempotency-Key") key: String, @Body body: JsonObject): Response<ApiDataEnvelope<JsonObject>>
    @PATCH("health-sync/connections/{id}") @RequiresAuthentication
    suspend fun updateSyncConnection(@Path("id") id: String, @Header("Idempotency-Key") key: String, @Body body: JsonObject): Response<ApiDataEnvelope<JsonObject>>
    @GET("health-sync/connections/{id}/status") @RequiresAuthentication
    suspend fun syncStatus(@Path("id") id: String): Response<ApiDataEnvelope<JsonObject>>
    @POST("health-sync/connections/{id}/batches") @RequiresAuthentication
    suspend fun uploadSyncBatch(@Path("id") id: String, @Header("Idempotency-Key") key: String, @Body body: JsonObject): Response<ApiDataEnvelope<JsonObject>>
    @POST("health-sync/connections/{id}/reconciliations") @RequiresAuthentication
    suspend fun startSyncSnapshot(@Path("id") id: String, @Header("Idempotency-Key") key: String, @Body body: JsonObject): Response<ApiDataEnvelope<JsonObject>>
    @POST("health-sync/connections/{id}/reconciliations/{snapshotId}/complete") @RequiresAuthentication
    suspend fun finishSyncSnapshot(@Path("id") id: String, @Path("snapshotId") snapshotId: String, @Header("Idempotency-Key") key: String, @Body body: JsonObject): Response<ApiDataEnvelope<JsonObject>>
    @GET("health-sync/records") @RequiresAuthentication
    suspend fun importedRecords(@Query("connectionId") connectionId: String, @Query("recordType") recordType: String, @Query("page") page: Int = 1, @Query("pageSize") pageSize: Int = 20): Response<ApiPageEnvelope<JsonObject>>

    @GET("sleep-sessions") @RequiresAuthentication
    suspend fun sleepSessions(@Query("page") page: Int = 1, @Query("pageSize") pageSize: Int = 50, @Query("from") from: String? = null, @Query("to") to: String? = null): Response<ApiPageEnvelope<JsonObject>>
    @POST("sleep-sessions") @RequiresAuthentication
    suspend fun createSleepSession(@Header("Idempotency-Key") key: String, @Body body: JsonObject): Response<ApiDataEnvelope<JsonObject>>
    @PATCH("sleep-sessions/{id}") @RequiresAuthentication
    suspend fun updateSleepSession(@Path("id") id: String, @Body body: JsonObject): Response<ApiDataEnvelope<JsonObject>>
    @HTTP(method = "DELETE", path = "sleep-sessions/{id}", hasBody = true) @RequiresAuthentication
    suspend fun deleteSleepSession(@Path("id") id: String, @Body body: JsonObject): Response<Unit>
}
