package com.healthtrackai.app.feature.medicalrecords

import com.healthtrackai.app.core.network.RequiresAuthentication
import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.PATCH
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming

@Serializable
data class MedicalDocumentDto(
    val id: String,
    val title: String,
    val type: String,
    val documentDate: String?,
    val originalName: String,
    val contentType: String,
    val sizeBytes: Long,
    val createdAt: String,
    val updatedAt: String,
)

enum class MedicalDocumentType(val wireValue: String?, val label: String) {
    PRESCRIPTION("PRESCRIPTION", "Đơn thuốc"),
    LAB_RESULT("LAB_RESULT", "Kết quả xét nghiệm"),
    MEDICAL_VISIT("MEDICAL_VISIT", "Lịch sử khám"),
    MEDICAL_IMAGE("MEDICAL_IMAGE", "Hình ảnh y tế"),
    OTHER("OTHER", "Khác"),
    UNKNOWN(null, "Loại chưa nhận diện"),
    ;

    companion object {
        fun fromWire(value: String): MedicalDocumentType =
            entries.firstOrNull { it.wireValue == value } ?: UNKNOWN
    }
}

interface MedicalRecordsApi {
    @GET("medical-records")
    @RequiresAuthentication
    suspend fun list(
        @Query("page") page: Int = 1,
        @Query("pageSize") pageSize: Int = 20,
        @Query("q") query: String? = null,
        @Query("type") type: String? = null,
        @Query("dateFrom") dateFrom: String? = null,
        @Query("dateTo") dateTo: String? = null,
    ): Response<ApiPageEnvelope<MedicalDocumentDto>>

    @Multipart
    @POST("medical-records")
    @RequiresAuthentication
    suspend fun upload(
        @Header("Idempotency-Key") idempotencyKey: String,
        @Part("title") title: RequestBody,
        @Part("type") type: RequestBody,
        @Part("documentDate") documentDate: RequestBody?,
        @Part file: MultipartBody.Part,
    ): Response<ApiDataEnvelope<MedicalDocumentDto>>

    @GET("medical-records/{id}")
    @RequiresAuthentication
    suspend fun get(@Path("id") id: String): Response<ApiDataEnvelope<MedicalDocumentDto>>

    @PATCH("medical-records/{id}")
    @RequiresAuthentication
    suspend fun update(
        @Path("id") id: String,
        @Body request: JsonObject,
    ): Response<ApiDataEnvelope<MedicalDocumentDto>>

    @DELETE("medical-records/{id}")
    @RequiresAuthentication
    suspend fun delete(@Path("id") id: String): Response<Unit>

    @Streaming
    @GET("medical-records/{id}/content")
    @RequiresAuthentication
    suspend fun content(@Path("id") id: String): Response<ResponseBody>
}
