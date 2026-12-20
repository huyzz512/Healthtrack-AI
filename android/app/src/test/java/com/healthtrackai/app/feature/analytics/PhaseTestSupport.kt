package com.healthtrackai.app.feature.analytics

import com.healthtrackai.app.feature.auth.AuthRepository
import com.healthtrackai.app.core.network.contract.*
import kotlinx.serialization.json.*
import retrofit2.Response
import java.lang.reflect.Proxy

inline fun <reified T> phaseProxy(crossinline handler: (String, Array<out Any?>) -> Any?): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, arguments ->
        handler(method.name, arguments.orEmpty())
    } as T

fun phaseTestAuth(): AuthRepository = object : AuthRepository by phaseProxy<AuthRepository>({ method, _ -> error("Unexpected auth call: $method") }) {
    override suspend fun <T> authorizedRequest(request: suspend () -> Response<T>): Response<T> = request()
    override suspend fun currentAccountId(): String = "account-a"
}

fun phaseTestApi(handler: (String, Array<out Any?>) -> Any?): PhaseApi = phaseProxy { method, args ->
    when (method) {
        "analyticsOptions" -> Response.success(ApiDataEnvelope(buildJsonObject { put("sources", JsonArray(emptyList())) }))
        "goals", "reports" -> Response.success(ApiPageEnvelope(emptyList<JsonObject>(), ApiPageMeta(1, 50, 0)))
        else -> handler(method, args)
    }
}
