package com.healthtrackai.app.feature.auth

import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.SessionStorageIOException
import com.healthtrackai.app.core.network.contract.ApiFailure
import com.healthtrackai.app.core.network.contract.parseApiFailure
import com.healthtrackai.app.core.security.SessionStore
import com.healthtrackai.app.core.security.SessionStorageException
import com.healthtrackai.app.core.security.StoredSession
import java.io.IOException
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import retrofit2.Response
import kotlinx.serialization.json.JsonElement

class AuthFailure(
    code: String,
    httpStatus: Int? = null,
    traceId: String? = null,
    val challenge: AuthChallengeDto? = null,
    retryAfterSeconds: Long? = null,
    cause: Throwable? = null,
    details: JsonElement? = null,
) : ApiFailure(code, httpStatus, traceId, details, retryAfterSeconds, cause)

interface AuthRepository {
    suspend fun <T> authorizedRequest(request: suspend () -> Response<T>): Response<T> =
        throw AuthFailure("AUTH_REQUIRED")
    suspend fun currentAccountId(): String?
    suspend fun cachedAccountId(): String? = currentAccountId()
    suspend fun signIn(identifier: String, password: String)
    suspend fun register(fullName: String, identifier: String, password: String, confirmPassword: String): RegistrationResultDto
    suspend fun requestContactVerification(): AuthChallengeDto
    suspend fun resendContactVerification(challengeId: String): AuthChallengeDto
    suspend fun confirmContactVerification(challengeId: String, code: String): Boolean
    suspend fun verifyRegistrationOtp(challengeId: String, code: String): Boolean
    suspend fun resendOtp(challengeId: String): AuthChallengeDto
    suspend fun requestPasswordReset(identifier: String): AuthChallengeDto
    suspend fun resetPassword(challengeId: String, code: String, password: String, confirmPassword: String)
    suspend fun currentUser(): AuthUserDto?
    suspend fun updateFullName(fullName: String): AuthUserDto
    suspend fun signOut()
    suspend fun signOutAll() = signOut()
    suspend fun exportPersonalData(): JsonObject = throw AuthFailure("AUTH_REQUIRED")
    suspend fun deleteAccount(password: String): Unit = throw AuthFailure("AUTH_REQUIRED")
}

@Singleton
class DefaultAuthRepository @Inject constructor(
    private val api: AuthApi,
    private val sessionStore: SessionStore,
    private val json: Json,
    private val serverTimeProvider: ServerTimeProvider,
    private val authSessionEventBus: AuthSessionEventBus,
    private val healthDataChanges: com.healthtrackai.app.feature.healthdata.HealthDataChangeBus = com.healthtrackai.app.feature.healthdata.HealthDataChangeBus(),
) : AuthRepository {
    private val refreshMutex = Mutex()

    override suspend fun <T> authorizedRequest(request: suspend () -> Response<T>): Response<T> {
        val ownerBefore = readAccountId()
        val session = usableSession(readStoredSession() ?: throw AuthFailure("AUTH_REQUIRED"))
        val response = execute { request() }
        if (response.code() != 401) { recordHealthMutation(response, ownerBefore); return response }
        response.errorBody()?.close()
        refreshSession(session)
        val retried = execute { request() }
        if (retried.code() == 401) {
            retried.errorBody()?.close()
            try {
                clearStoredSession()
            } finally {
                authSessionEventBus.publish(AuthSessionEvent.NeedsSignIn)
            }
            throw AuthFailure("AUTH_REQUIRED", httpStatus = 401)
        }
        recordHealthMutation(retried, ownerBefore)
        return retried
    }
    private suspend fun recordHealthMutation(response: Response<*>, owner: String?) {
        if (!response.isSuccessful || owner == null || readAccountId() != owner) return
        val request = response.raw().request
        if (request.method in setOf("GET", "HEAD", "OPTIONS")) return
        val path = request.url.encodedPath.removePrefix("/api/v1/").substringBefore('/')
        if (path in setOf("body-metrics", "vital-signs", "workouts", "activity-goals", "health-sync", "health-profile", "food-entries", "mood-entries", "water-intakes")) healthDataChanges.changed(owner)
    }

    override suspend fun signIn(identifier: String, password: String) {
        val identity = identityRequest(identifier)
        val session = requestData {
            api.login(
                LoginRequest(
                    email = identity.email,
                    phone = identity.phone,
                    password = password,
                ),
            )
        }
        clearAccountId()
        saveSession(session)
        authSessionEventBus.publish(AuthSessionEvent.SignedIn)
    }

    override suspend fun register(
        fullName: String,
        identifier: String,
        password: String,
        confirmPassword: String,
    ): RegistrationResultDto {
        val identity = identityRequest(identifier)
        return requestData {
            api.register(
                RegisterRequest(
                    email = identity.email,
                    phone = identity.phone,
                    password = password,
                    fullName = fullName,
                    confirmPassword = confirmPassword,
                ),
            )
        }.validated()
    }

    override suspend fun requestContactVerification(): AuthChallengeDto = authenticatedData {
        api.requestContactVerification(JsonObject(emptyMap()))
    }

    override suspend fun resendContactVerification(challengeId: String): AuthChallengeDto = authenticatedData {
        api.resendContactVerification(ChallengeIdRequest(challengeId))
    }

    override suspend fun confirmContactVerification(challengeId: String, code: String): Boolean = authenticatedData {
        api.confirmContactVerification(VerifyOtpRequest(challengeId, code))
    }.verified

    private suspend fun <T> authenticatedData(
        request: suspend () -> Response<com.healthtrackai.app.core.network.contract.ApiDataEnvelope<T>>,
    ): T {
        val response = authorizedRequest(request)
        return responseData(response)
    }

    override suspend fun verifyRegistrationOtp(challengeId: String, code: String): Boolean =
        requestData { api.verifyOtp(VerifyOtpRequest(challengeId, code)) }.verified

    override suspend fun resendOtp(challengeId: String): AuthChallengeDto =
        requestData { api.resendOtp(ChallengeIdRequest(challengeId)) }

    override suspend fun requestPasswordReset(identifier: String): AuthChallengeDto =
        requestData { api.forgotPassword(identityRequest(identifier)) }

    override suspend fun resetPassword(
        challengeId: String,
        code: String,
        password: String,
        confirmPassword: String,
    ) {
        requestUnit {
            api.resetPassword(
                ResetPasswordRequest(
                    challengeId = challengeId,
                    code = code,
                    password = password,
                    confirmPassword = confirmPassword,
                ),
            )
        }
    }

    override suspend fun currentUser(): AuthUserDto? {
        val storedSession = try {
            readStoredSession()
        } catch (failure: AuthFailure) {
            if (failure.code != "SESSION_STORAGE_ERROR") throw failure
            clearInvalidSession()
            return null
        }
        if (storedSession == null) return null
        val user = try {
            authenticatedData { api.getMe() }
        } catch (failure: AuthFailure) {
            if (failure.code != "SESSION_STORAGE_ERROR") throw failure
            clearInvalidSession()
            return null
        }
        writeAccountId(user.id)
        return user
    }

    override suspend fun currentAccountId(): String? {
        val session = readStoredSession() ?: return null
        val existingId = readAccountId()
        if (existingId != null) return existingId
        val user = authenticatedData { api.getMe() }
        writeAccountId(user.id)
        return user.id
    }

    override suspend fun cachedAccountId(): String? {
        readStoredSession() ?: return null
        return readAccountId()
    }

    override suspend fun updateFullName(fullName: String): AuthUserDto {
        return authenticatedData { api.updateMe(UpdateMeRequest(fullName)) }
    }

    override suspend fun signOut() = signOutWithScope("CURRENT")

    override suspend fun signOutAll() = signOutWithScope("ALL")

    override suspend fun exportPersonalData(): JsonObject = authenticatedData { api.exportMe() }

    override suspend fun deleteAccount(password: String) {
        authenticatedUnit { api.deleteMe(DeleteMeRequest(password)) }
        try {
            clearStoredSession()
        } finally {
            authSessionEventBus.publish(AuthSessionEvent.SignedOut)
        }
    }

    private suspend fun signOutWithScope(scope: String) {
        val storedSession = try {
            readStoredSession()
        } catch (failure: AuthFailure) {
            if (failure.code != "SESSION_STORAGE_ERROR") throw failure
            clearInvalidSession()
            return
        }
        if (storedSession == null) {
            authSessionEventBus.publish(AuthSessionEvent.SignedOut)
            return
        }
        var apiFailure: AuthFailure? = null
        try {
            authenticatedUnit { api.logout(LogoutRequest(scope)) }
        } catch (failure: AuthFailure) {
            apiFailure = failure
        } finally {
            try {
                clearStoredSession()
            } finally {
                authSessionEventBus.publish(AuthSessionEvent.SignedOut)
            }
        }
        apiFailure?.let { throw it }
    }

    private suspend fun usableSession(session: StoredSession): StoredSession {
        val accessExpiry = parseExpiry(session.accessTokenExpiresAt)
        return if (accessExpiry.isAfter(serverTimeProvider.now().plusSeconds(30))) {
            session
        } else {
            refreshSession(session)
        }
    }

    private suspend fun refreshSession(previous: StoredSession): StoredSession =
        refreshMutex.withLock {
            val latest = readStoredSession() ?: throw AuthFailure("AUTH_REQUIRED")
            if (latest.accessToken != previous.accessToken &&
                parseExpiry(latest.accessTokenExpiresAt).isAfter(serverTimeProvider.now().plusSeconds(30))
            ) {
                return@withLock latest
            }
            if (!parseExpiry(latest.refreshTokenExpiresAt).isAfter(serverTimeProvider.now())) {
                clearStoredSession()
                authSessionEventBus.publish(AuthSessionEvent.NeedsSignIn)
                throw AuthFailure("AUTH_REFRESH_INVALID", httpStatus = 401)
            }

            val refreshed = try {
                requestData { api.refresh(RefreshRequest(latest.refreshToken)) }
            } catch (failure: AuthFailure) {
                if (failure.httpStatus == 401 || failure.code == "AUTH_REFRESH_INVALID") {
                    clearStoredSession()
                    authSessionEventBus.publish(AuthSessionEvent.NeedsSignIn)
                }
                throw failure
            }
            saveSession(refreshed)
            readStoredSession() ?: throw AuthFailure("SESSION_STORAGE_ERROR")
        }

    private suspend fun saveSession(session: AuthSessionDto) {
        if (session.tokenType != "Bearer") throw AuthFailure("SERVER_RESPONSE_INVALID")
        try {
            sessionStore.write(
                StoredSession(
                    accessToken = session.accessToken,
                    refreshToken = session.refreshToken,
                    accessTokenExpiresAt = session.accessTokenExpiresAt,
                    refreshTokenExpiresAt = session.refreshTokenExpiresAt,
                ),
            )
        } catch (failure: SessionStorageException) {
            currentCoroutineContext().ensureActive()
            throw AuthFailure("SESSION_STORAGE_ERROR", cause = failure)
        }
    }

    private suspend fun readStoredSession(): StoredSession? = try {
        sessionStore.read()
    } catch (failure: SessionStorageException) {
        currentCoroutineContext().ensureActive()
        throw AuthFailure("SESSION_STORAGE_ERROR", cause = failure)
    }

    private suspend fun clearStoredSession() {
        try {
            sessionStore.clear()
        } catch (failure: SessionStorageException) {
            currentCoroutineContext().ensureActive()
            throw AuthFailure("SESSION_STORAGE_ERROR", cause = failure)
        }
    }

    private suspend fun readAccountId(): String? = try {
        sessionStore.readAccountId()
    } catch (failure: SessionStorageException) {
        currentCoroutineContext().ensureActive()
        throw AuthFailure("SESSION_STORAGE_ERROR", cause = failure)
    }

    private suspend fun writeAccountId(accountId: String) {
        try {
            sessionStore.writeAccountId(accountId)
        } catch (failure: SessionStorageException) {
            currentCoroutineContext().ensureActive()
            throw AuthFailure("SESSION_STORAGE_ERROR", cause = failure)
        }
    }

    private suspend fun clearAccountId() {
        try {
            sessionStore.clearAccountId()
        } catch (failure: SessionStorageException) {
            currentCoroutineContext().ensureActive()
            throw AuthFailure("SESSION_STORAGE_ERROR", cause = failure)
        }
    }

    private fun parseExpiry(value: String): Instant = try {
        Instant.parse(value)
    } catch (failure: Exception) {
        throw AuthFailure("SERVER_RESPONSE_INVALID", cause = failure)
    }

    private fun identityRequest(identifier: String): IdentityRequest {
        val value = identifier.trim()
        if (value.isBlank()) throw AuthFailure("VALIDATION_FAILED")
        return if (value.contains('@')) {
            IdentityRequest(email = value.lowercase())
        } else {
            IdentityRequest(phone = value)
        }
    }

    private suspend fun <T> requestData(
        request: suspend () -> Response<com.healthtrackai.app.core.network.contract.ApiDataEnvelope<T>>,
    ): T = execute { responseData(request()) }

    private suspend fun requestUnit(request: suspend () -> Response<Unit>) {
        execute { responseUnit(request()) }
    }

    private suspend fun authenticatedUnit(request: suspend () -> Response<Unit>) {
        responseUnit(authorizedRequest(request))
    }

    private suspend fun <T> execute(action: suspend () -> T): T = try {
        action()
    } catch (failure: SessionStorageIOException) {
        currentCoroutineContext().ensureActive()
        throw AuthFailure("SESSION_STORAGE_ERROR", cause = failure)
    } catch (failure: IOException) {
        currentCoroutineContext().ensureActive()
        throw AuthFailure("NETWORK_UNAVAILABLE", cause = failure)
    } catch (failure: SerializationException) {
        currentCoroutineContext().ensureActive()
        throw AuthFailure("SERVER_RESPONSE_INVALID", cause = failure)
    }

    private fun <T> responseData(response: Response<com.healthtrackai.app.core.network.contract.ApiDataEnvelope<T>>): T {
        if (!response.isSuccessful) {
            throw parseFailure(response.code(), response.errorBody()?.string(), response.headers()["Retry-After"])
        }
        return response.body()?.data ?: throw AuthFailure("SERVER_RESPONSE_INVALID", httpStatus = response.code())
    }

    private fun responseUnit(response: Response<Unit>) {
        if (!response.isSuccessful) {
            throw parseFailure(response.code(), response.errorBody()?.string(), response.headers()["Retry-After"])
        }
    }

    private fun parseFailure(status: Int, body: String?, retryAfterHeader: String?): AuthFailure {
        val failure = parseApiFailure(status, body, json, retryAfterHeader)
        val details = failure.details as? JsonObject
        val challenge = if (failure.code == "AUTH_ACCOUNT_UNVERIFIED" && details != null) {
            try {
                json.decodeFromJsonElement<AuthChallengeDto>(details)
            } catch (_: SerializationException) {
                null
            }
        } else {
            null
        }
        return AuthFailure(
            code = failure.code,
            httpStatus = failure.httpStatus,
            traceId = failure.traceId,
            challenge = challenge,
            retryAfterSeconds = failure.retryAfterSeconds,
            details = failure.details,
        )
    }

    private suspend fun clearInvalidSession() {
        try {
            clearStoredSession()
        } finally {
            authSessionEventBus.publish(AuthSessionEvent.NeedsSignIn)
        }
    }
}
