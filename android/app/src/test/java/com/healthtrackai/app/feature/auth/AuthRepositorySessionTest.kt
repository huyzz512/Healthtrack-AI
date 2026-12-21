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
import org.junit.Assert.assertTrue
import org.junit.Assert.assertSame
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.IOException
import retrofit2.Response

class AuthRepositorySessionTest {
    @Test
    fun cancelledNetworkRequestDoesNotBecomeAnAuthErrorOrClearTheSession() = runTest {
        val store = FakeSessionStore(validSession("test-access"))
        val eventBus = AuthSessionEventBus()
        val repository = repository(FakeAuthApi(), store, eventBus)
        var observed: Exception? = null
        val request = launch {
            try {
                repository.authorizedRequest<String> {
                    currentCoroutineContext().cancel()
                    throw IOException("socket closed by cancellation")
                }
            } catch (failure: Exception) { observed = failure }
        }
        request.join()
        assertTrue(observed is CancellationException)
        assertEquals(0, store.clearCount)
        assertEquals("test-access", store.session?.accessToken)
        assertNull(eventBus.latestEvent.value)
    }

    @Test
    fun activeNetworkFailureKeepsTheExistingErrorContract() = runTest {
        val store = FakeSessionStore(validSession("test-access"))
        val repository = repository(FakeAuthApi(), store)
        val io = IOException("offline")
        try {
            repository.authorizedRequest<String> { throw io }
            fail("Expected network error")
        } catch (failure: AuthFailure) {
            assertEquals("NETWORK_UNAVAILABLE", failure.code)
            assertSame(io, failure.cause)
        }
        assertEquals(0, store.clearCount)
    }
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

    @Test
    fun `sign in clears stale cached account id so account switch cannot leak previous user`() = runTest {
        val store = FakeSessionStore(validSession("user-a-access")).apply {
            accountId = "user-a-id"
        }
        val api = FakeAuthApi().apply {
            loginSession = sessionDto("user-b-access")
            meUser = AuthUserDto(
                id = "user-b-id",
                fullName = "User B",
                email = "userb@example.test",
                phone = null,
                emailVerifiedAt = null,
                phoneVerifiedAt = null,
                createdAt = "2026-12-20T00:00:00Z",
                updatedAt = "2026-12-20T00:00:00Z",
            )
        }
        val repository = repository(api, store)

        repository.signIn("userb@example.test", "Secret123!")

        assertNull(store.accountId)
        assertNull(repository.cachedAccountId())
        assertEquals("user-b-id", repository.currentAccountId())
        assertEquals("user-b-id", repository.cachedAccountId())
    }

    @Test
    fun `cachedAccountId reads locally without network and returns null when signed out`() = runTest {
        val store = FakeSessionStore(validSession("access-1")).apply {
            accountId = "cached-user-id"
        }
        val api = FakeAuthApi()
        val repository = repository(api, store)

        assertEquals("cached-user-id", repository.cachedAccountId())
        assertEquals(0, api.getMeCount)

        store.clear()
        assertNull(repository.cachedAccountId())
    }

    @Test
    fun `event bus delivers consecutive identical events without conflation`() = runTest {
        val eventBus = AuthSessionEventBus()
        val collected = mutableListOf<AuthSessionEvent>()
        val collector = launch {
            eventBus.events.collect { collected += it }
        }
        kotlinx.coroutines.yield()

        eventBus.publish(AuthSessionEvent.NeedsSignIn)
        eventBus.publish(AuthSessionEvent.NeedsSignIn)
        kotlinx.coroutines.yield()
        collector.cancel()

        assertEquals(
            listOf(AuthSessionEvent.NeedsSignIn, AuthSessionEvent.NeedsSignIn),
            collected,
        )
    }

    private fun repository(
        api: AuthApi,
        store: FakeSessionStore,
        eventBus: AuthSessionEventBus = AuthSessionEventBus(),
    ) = DefaultAuthRepository(api, store, Json, ServerTimeProvider(), eventBus)
}

private class FakeSessionStore(initialSession: StoredSession?) : SessionStore {
    var session: StoredSession? = initialSession
    var accountId: String? = null
    var failReads = false
    var clearCount = 0

    override suspend fun read(): StoredSession? {
        if (failReads) throw SessionStorageException()
        return session
    }

    override suspend fun write(session: StoredSession) {
        this.session = session
    }

    override suspend fun readAccountId(): String? = accountId

    override suspend fun writeAccountId(accountId: String) {
        this.accountId = accountId
    }

    override suspend fun clearAccountId() {
        accountId = null
    }

    override suspend fun clear() {
        clearCount += 1
        session = null
        accountId = null
    }
}

private class FakeAuthApi : AuthApi {
    var refreshCount = 0
    var getMeCount = 0
    var refreshedSession = sessionDto("refreshed")
    var loginSession = sessionDto("logged-in")
    var meUser: AuthUserDto? = null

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
        Response.success(ApiDataEnvelope(loginSession))

    override suspend fun refresh(request: RefreshRequest): Response<ApiDataEnvelope<AuthSessionDto>> {
        refreshCount += 1
        return Response.success(ApiDataEnvelope(refreshedSession))
    }

    override suspend fun logout(request: LogoutRequest): Response<Unit> = unusedResponse()

    override suspend fun forgotPassword(request: IdentityRequest): Response<ApiDataEnvelope<AuthChallengeDto>> =
        unusedResponse()

    override suspend fun resetPassword(request: ResetPasswordRequest): Response<Unit> = unusedResponse()

    override suspend fun getMe(): Response<ApiDataEnvelope<AuthUserDto>> {
        getMeCount += 1
        return meUser?.let { Response.success(ApiDataEnvelope(it)) } ?: unusedResponse()
    }

    override suspend fun updateMe(request: UpdateMeRequest): Response<ApiDataEnvelope<AuthUserDto>> =
        unusedResponse()

    override suspend fun exportMe(): Response<ApiDataEnvelope<JsonObject>> = unusedResponse()

    override suspend fun deleteMe(request: DeleteMeRequest): Response<Unit> = unusedResponse()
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
