package com.healthtrackai.app.feature.auth

import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.security.SessionStorageException
import com.healthtrackai.app.core.security.SessionStore
import com.healthtrackai.app.core.security.StoredSession
import java.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import retrofit2.Response

class AuthRepositorySessionTest {
    @Test
    fun `authorized request refreshes once and retries with the persisted session`() = runTest {
        val store = FakeSessionStore(validSession("old-access"))
        val api = FakeAuthApi().apply {
            refreshedSession = sessionDto("new-access")
        }
        val repository = repository(api, store)
        var requestCount = 0

        val response = repository.authorizedRequest {
            requestCount += 1
            if (requestCount == 1) unauthorized() else Response.success("ok")
        }

        assertEquals(200, response.code())
        assertEquals(2, requestCount)
        assertEquals(1, api.refreshCount)
        assertEquals("new-access", store.session?.accessToken)
    }

    @Test
    fun `second unauthorized response clears the session and requests sign in`() = runTest {
        val store = FakeSessionStore(validSession("expired-access"))
        val api = FakeAuthApi().apply {
            refreshedSession = sessionDto("still-rejected")
        }
        val eventBus = AuthSessionEventBus()
        val repository = repository(api, store, eventBus)
        var requestCount = 0

        try {
            repository.authorizedRequest {
                requestCount += 1
                unauthorized()
            }
            fail("Expected the second 401 to require sign-in")
        } catch (failure: AuthFailure) {
            assertEquals("AUTH_REQUIRED", failure.code)
            assertEquals(401, failure.httpStatus)
        }

        assertEquals(2, requestCount)
        assertNull(store.session)
        assertEquals(AuthSessionEvent.NeedsSignIn, eventBus.latestEvent.value)
    }

    @Test
    fun `current user and sign out clear unreadable sessions and require sign in`() = runTest {
        val store = FakeSessionStore(null).apply { failReads = true }
        val eventBus = AuthSessionEventBus()
        val repository = repository(FakeAuthApi(), store, eventBus)

        assertNull(repository.currentUser())
        assertEquals(1, store.clearCount)
        assertEquals(AuthSessionEvent.NeedsSignIn, eventBus.latestEvent.value)

        repository.signOut()
        assertEquals(2, store.clearCount)
        assertEquals(AuthSessionEvent.NeedsSignIn, eventBus.latestEvent.value)
    }

    private fun repository(
        api: AuthApi,
        store: FakeSessionStore,
        eventBus: AuthSessionEventBus = AuthSessionEventBus(),
    ) = DefaultAuthRepository(api, store, Json, ServerTimeProvider(), eventBus)
}

private class FakeSessionStore(initialSession: StoredSession?) : SessionStore {
    var session: StoredSession? = initialSession
    var failReads = false
    var clearCount = 0

    override suspend fun read(): StoredSession? {
        if (failReads) throw SessionStorageException()
        return session
    }

    override suspend fun write(session: StoredSession) {
        this.session = session
    }

    override suspend fun readAccountId(): String? = null

    override suspend fun writeAccountId(accountId: String) = Unit

    override suspend fun clear() {
        clearCount += 1
        session = null
    }
}

private class FakeAuthApi : AuthApi {
    var refreshCount = 0
    var refreshedSession = sessionDto("refreshed")

    override suspend fun register(request: RegisterRequest): Response<ApiDataEnvelope<RegistrationResultDto>> =
        unusedResponse()

    override suspend fun requestContactVerification(request: JsonObject): Response<ApiDataEnvelope<AuthChallengeDto>> =
        unusedResponse()

    override suspend fun resendContactVerification(request: ChallengeIdRequest): Response<ApiDataEnvelope<AuthChallengeDto>> =
        unusedResponse()

    override suspend fun confirmContactVerification(request: VerifyOtpRequest): Response<ApiDataEnvelope<VerificationDto>> =
        unusedResponse()

    override suspend fun verifyOtp(request: VerifyOtpRequest): Response<ApiDataEnvelope<VerificationDto>> =
        unusedResponse()

    override suspend fun resendOtp(request: ChallengeIdRequest): Response<ApiDataEnvelope<AuthChallengeDto>> =
        unusedResponse()

    override suspend fun login(request: LoginRequest): Response<ApiDataEnvelope<AuthSessionDto>> =
        unusedResponse()

    override suspend fun refresh(request: RefreshRequest): Response<ApiDataEnvelope<AuthSessionDto>> {
        refreshCount += 1
        return Response.success(ApiDataEnvelope(refreshedSession))
    }

    override suspend fun logout(request: LogoutRequest): Response<Unit> = unusedResponse()

    override suspend fun forgotPassword(request: IdentityRequest): Response<ApiDataEnvelope<AuthChallengeDto>> =
        unusedResponse()

    override suspend fun resetPassword(request: ResetPasswordRequest): Response<Unit> = unusedResponse()

    override suspend fun getMe(): Response<ApiDataEnvelope<AuthUserDto>> = unusedResponse()

    override suspend fun updateMe(request: UpdateMeRequest): Response<ApiDataEnvelope<AuthUserDto>> =
        unusedResponse()
}

private fun validSession(accessToken: String) = StoredSession(
    accessToken = accessToken,
    refreshToken = "refresh-token",
    accessTokenExpiresAt = Instant.now().plusSeconds(3_600).toString(),
    refreshTokenExpiresAt = Instant.now().plusSeconds(7_200).toString(),
)

private fun sessionDto(accessToken: String) = AuthSessionDto(
    accessToken = accessToken,
    refreshToken = "refresh-token-2",
    tokenType = "Bearer",
    accessTokenExpiresAt = Instant.now().plusSeconds(3_600).toString(),
    refreshTokenExpiresAt = Instant.now().plusSeconds(7_200).toString(),
)

private fun unauthorized(): Response<String> =
    Response.error(401, "Unauthorized".toResponseBody())

private fun <T> unusedResponse(): Response<T> =
    Response.error(501, "Unused fake API method".toResponseBody())
