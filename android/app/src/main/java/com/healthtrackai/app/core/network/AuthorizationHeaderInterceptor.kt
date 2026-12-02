package com.healthtrackai.app.core.network

import com.healthtrackai.app.core.security.SessionStorageException
import com.healthtrackai.app.core.security.SessionStore
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Response
import retrofit2.Invocation

class SessionStorageIOException(cause: Throwable) : IOException(
    "Could not read the encrypted session for an authenticated request.",
    cause,
)

class AuthorizationHeaderInterceptor @Inject constructor(
    private val sessionStore: SessionStore,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val invocation = request.tag(Invocation::class.java)
        if (invocation?.method()?.isAnnotationPresent(RequiresAuthentication::class.java) != true) {
            return chain.proceed(request)
        }

        val session = try {
            runBlocking { sessionStore.read() }
        } catch (failure: SessionStorageException) {
            throw SessionStorageIOException(failure)
        }
        val authenticatedRequest = session?.let {
            request.newBuilder()
                .header("Authorization", "Bearer ${it.accessToken}")
                .build()
        } ?: request
        return chain.proceed(authenticatedRequest)
    }
}
