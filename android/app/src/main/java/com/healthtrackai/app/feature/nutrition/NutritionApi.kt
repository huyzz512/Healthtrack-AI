package com.healthtrackai.app.feature.nutrition

import com.healthtrackai.app.core.network.RequiresAuthentication
import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import com.healthtrackai.app.feature.journals.ApiDecimalSerializer
import java.math.BigDecimal
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.HTTP
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

@Serializable
data class FoodEntryDto(
    val id: String,
    val version: Int,
    val createdAt: String,
    val updatedAt: String,
    val foodName: String,
    @Serializable(with = ApiDecimalSerializer::class)
    val portion: BigDecimal,
    val portionUnit: String,
    @Serializable(with = ApiDecimalSerializer::class)
    val caloriesKcal: BigDecimal,
    val mealType: String,
    val consumedAt: String,
)

@Serializable
data class FoodMealTotalDto(
    val mealType: String,
    @Serializable(with = ApiDecimalSerializer::class)
    val caloriesKcal: BigDecimal,
    val entryCount: Int,
)

@Serializable
data class FoodSummaryDto(
    val date: String,
    val timezone: String,
    @Serializable(with = ApiDecimalSerializer::class)
    val totalCaloriesKcal: BigDecimal,
    val entryCount: Int,
    val meals: List<FoodMealTotalDto>,
)

@Serializable
data class FoodEntryCreateRequest(
    val foodName: String,
    @Serializable(with = ApiDecimalSerializer::class)
    val portion: BigDecimal,
    val portionUnit: String,
    @Serializable(with = ApiDecimalSerializer::class)
    val caloriesKcal: BigDecimal,
    val mealType: String,
    val consumedAt: String,
)

@Serializable
data class FoodEntryPatchRequest(
    val expectedVersion: Int,
    val foodName: String,
    @Serializable(with = ApiDecimalSerializer::class)
    val portion: BigDecimal,
    val portionUnit: String,
    @Serializable(with = ApiDecimalSerializer::class)
    val caloriesKcal: BigDecimal,
    val mealType: String,
    val consumedAt: String,
)

interface NutritionApi {
    @GET("food-entries")
    @RequiresAuthentication
    suspend fun list(
        @Query("page") page: Int,
        @Query("pageSize") pageSize: Int,
        @Query("date") date: String? = null,
        @Query("timezone") timezone: String? = null,
        @Query("from") from: String? = null,
        @Query("to") to: String? = null,
        @Query("mealType") mealType: String? = null,
    ): Response<ApiPageEnvelope<FoodEntryDto>>

    @POST("food-entries")
    @RequiresAuthentication
    suspend fun create(
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: FoodEntryCreateRequest,
    ): Response<ApiDataEnvelope<FoodEntryDto>>

    @GET("food-entries/summary")
    @RequiresAuthentication
    suspend fun summary(
        @Query("date") date: String,
        @Query("timezone") timezone: String,
    ): Response<ApiDataEnvelope<FoodSummaryDto>>

    @GET("food-entries/{id}")
    @RequiresAuthentication
    suspend fun get(@Path("id") id: String): Response<ApiDataEnvelope<FoodEntryDto>>

    @PATCH("food-entries/{id}")
    @RequiresAuthentication
    suspend fun update(
        @Path("id") id: String,
        @Body request: FoodEntryPatchRequest,
    ): Response<ApiDataEnvelope<FoodEntryDto>>

    @HTTP(method = "DELETE", path = "food-entries/{id}", hasBody = true)
    @RequiresAuthentication
    suspend fun delete(
        @Path("id") id: String,
        @Body expectedVersion: FoodEntryVersionRequest,
    ): Response<Unit>
}

@Serializable
data class FoodEntryVersionRequest(val expectedVersion: Int)
