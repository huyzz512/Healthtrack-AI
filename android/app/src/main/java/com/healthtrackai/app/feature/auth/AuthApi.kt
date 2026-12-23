package com.healthtrackai.app.feature.auth

import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.RequiresAuthentication
import kotlinx.serialization.Serializable
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.HTTP
import retrofit2.http.PATCH
import retrofit2.http.POST

@Serializable
data class IdentityRequest(
    val email: String? = null,
    val phone: String? = null,
)

@Serializable
data class LoginRequest(
    val email: String? = null,
    val phone: String? = null,
    val password: String,
)

@Serializable
data class RegisterRequest(
    val email: String? = null,
    val phone: String? = null,
    val password: String,
    val fullName: String,
    val confirmPassword: String,
)

@Serializable
data class ChallengeIdRequest(val challengeId: String)

@Serializable
data class VerifyOtpRequest(val challengeId: String, val code: String)

@Serializable
data class RefreshRequest(val refreshToken: String)

@Serializable
data class LogoutRequest(val scope: String)

@Serializable
data class ResetPasswordRequest(
    val challengeId: String,
    val code: String,
    val password: String,
    val confirmPassword: String,
)

@Serializable
data class UpdateMeRequest(val fullName: String)

@Serializable
data class DeleteMeRequest(val password: String)

@Serializable
data class AuthChallengeDto(
    val challengeId: String,
    val expiresAt: String,
    val resendAvailableAt: String,
    val resendsRemaining: Int,
)

@Serializable(with = RegistrationResultSerializer::class)
data class RegistrationResultDto(
    val verificationRequired: Boolean,
    val challenge: AuthChallengeDto?,
) {
    fun validated(): RegistrationResultDto {
        if (verificationRequired != (challenge != null)) throw AuthFailure("SERVER_RESPONSE_INVALID")
        return this
    }
}

@Serializable
private data class RegistrationPayload(val verificationRequired: Boolean, val challenge: AuthChallengeDto?)

// This response requires an explicit nullable challenge, even though other API
// responses use the application's explicitNulls=false JSON configuration.
object RegistrationResultSerializer : KSerializer<RegistrationResultDto> {
    override val descriptor = RegistrationPayload.serializer().descriptor
    override fun deserialize(decoder: Decoder): RegistrationResultDto {
        val jsonDecoder = decoder as? JsonDecoder ?: throw SerializationException("Expected JSON")
        val value = jsonDecoder.decodeJsonElement() as? JsonObject ?: throw SerializationException("Expected object")
        if ("verificationRequired" !in value || "challenge" !in value) throw SerializationException("Incomplete registration response")
        val payload = jsonDecoder.json.decodeFromJsonElement(RegistrationPayload.serializer(), value)
        if (payload.verificationRequired != (payload.challenge != null)) throw SerializationException("Invalid registration response")
        return RegistrationResultDto(payload.verificationRequired, payload.challenge)
    }
    override fun serialize(encoder: Encoder, value: RegistrationResultDto) {
        val jsonEncoder = encoder as? JsonEncoder ?: throw SerializationException("Expected JSON")
        val payload = jsonEncoder.json.encodeToJsonElement(RegistrationPayload.serializer(), RegistrationPayload(value.verificationRequired, value.challenge)) as JsonObject
        jsonEncoder.encodeJsonElement(if (value.challenge == null) JsonObject(payload + ("challenge" to JsonNull)) else payload)
    }
}

@Serializable
data class AuthSessionDto(
    val accessToken: String,
    val refreshToken: String,
    val tokenType: String,
    val accessTokenExpiresAt: String,
    val refreshTokenExpiresAt: String,
)

@Serializable
data class AuthUserDto(
    val id: String,
    val fullName: String,
    val email: String?,
    val phone: String?,
    val emailVerifiedAt: String?,
    val phoneVerifiedAt: String?,
    val createdAt: String,
    val updatedAt: String,
)

@Serializable
data class VerificationDto(val verified: Boolean)

interface AuthApi {
    @POST("auth/register")
    suspend fun register(@Body request: RegisterRequest): Response<ApiDataEnvelope<RegistrationResultDto>>

    @POST("auth/contact-verification/request")
    @RequiresAuthentication
    suspend fun requestContactVerification(
        @Body request: JsonObject,
    ): Response<ApiDataEnvelope<AuthChallengeDto>>

    @POST("auth/contact-verification/resend")
    @RequiresAuthentication
    suspend fun resendContactVerification(
        @Body request: ChallengeIdRequest,
    ): Response<ApiDataEnvelope<AuthChallengeDto>>

    @POST("auth/contact-verification/confirm")
    @RequiresAuthentication
    suspend fun confirmContactVerification(
        @Body request: VerifyOtpRequest,
    ): Response<ApiDataEnvelope<VerificationDto>>

    @POST("auth/verify-otp")
    suspend fun verifyOtp(@Body request: VerifyOtpRequest): Response<ApiDataEnvelope<VerificationDto>>

    @POST("auth/resend-otp")
    suspend fun resendOtp(@Body request: ChallengeIdRequest): Response<ApiDataEnvelope<AuthChallengeDto>>

    @POST("auth/login")
    suspend fun login(@Body request: LoginRequest): Response<ApiDataEnvelope<AuthSessionDto>>

    @POST("auth/refresh")
    suspend fun refresh(@Body request: RefreshRequest): Response<ApiDataEnvelope<AuthSessionDto>>

    @POST("auth/logout")
    @RequiresAuthentication
    suspend fun logout(
        @Body request: LogoutRequest,
    ): Response<Unit>

    @POST("auth/forgot-password")
    suspend fun forgotPassword(@Body request: IdentityRequest): Response<ApiDataEnvelope<AuthChallengeDto>>

    @POST("auth/reset-password")
    suspend fun resetPassword(@Body request: ResetPasswordRequest): Response<Unit>

    @GET("users/me")
    @RequiresAuthentication
    suspend fun getMe(): Response<ApiDataEnvelope<AuthUserDto>>

    @PATCH("users/me")
    @RequiresAuthentication
    suspend fun updateMe(
        @Body request: UpdateMeRequest,
    ): Response<ApiDataEnvelope<AuthUserDto>>

    @GET("users/me/export")
    @RequiresAuthentication
    suspend fun exportMe(): Response<ApiDataEnvelope<JsonObject>>

    @HTTP(method = "DELETE", path = "users/me", hasBody = true)
    @RequiresAuthentication
    suspend fun deleteMe(
        @Body request: DeleteMeRequest,
    ): Response<Unit>
}
