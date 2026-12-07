package com.healthtrackai.app.feature.aiassistant

import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.PhaseApi
import com.healthtrackai.app.feature.auth.FakeAuthRepository
import java.io.IOException
import java.lang.reflect.Proxy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class AiAssistantViewModelTest {
    private val auth = object : FakeAuthRepository() {
        override suspend fun <T> authorizedRequest(request: suspend () -> Response<T>): Response<T> = request()
    }
    private fun json(value: String) = Json.parseToJsonElement(value).jsonObject
    private class Server(var version: Int = 1) {
        val keys = mutableListOf<String>()
        val bodies = mutableListOf<JsonObject>()
        var failure: String? = null
        val api = Proxy.newProxyInstance(PhaseApi::class.java.classLoader, arrayOf(PhaseApi::class.java)) { _, method, args ->
            when (method.name) {
                "aiOptions" -> Response.success(ApiDataEnvelope(Json.parseToJsonElement("""{"policies":{"provider":{"version":"provider"},"history":{"version":"history"}}}""").jsonObject))
                "aiConsents" -> Response.success(ApiDataEnvelope(emptyList<JsonObject>()))
                "createConversation", "conversation" -> Response.success(ApiDataEnvelope(buildJsonObject { put("id", "conversation"); put("version", version) }))
                "sendAiTurn" -> {
                    keys += args[0] as String; val body = args[1] as JsonObject; bodies += body
                    val fail = failure; failure = null
                    if (fail == "network") { version++; throw IOException("synthetic lost response") }
                    if (fail == "provider") {
                        version++
                        Response.error<ApiDataEnvelope<JsonObject>>(503, """{"error":{"code":"AI_PROVIDER_UNAVAILABLE","message":"unavailable","traceId":"test"}}""".toResponseBody("application/json".toMediaType()))
                    } else {
                        version += 2
                        Response.success(ApiDataEnvelope(buildJsonObject { put("turnId", "turn"); put("status", "SUCCEEDED"); put("answer", "Synthetic answer") }))
                    }
                }
                else -> error("Unexpected API call ${method.name}")
            }
        } as PhaseApi
    }

    @Test fun savedSuccessUsesServerVersionForTheNextTurn() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val server = Server(); val vm = AiAssistantViewModel(server.api, auth); advanceUntilIdle()
            vm.setHistory(true); vm.setPrompt("First synthetic question"); vm.send(); advanceUntilIdle()
            assertEquals(3, vm.state.value.savedConversationVersion)
            vm.setPrompt("Second synthetic question"); vm.send(); advanceUntilIdle()
            assertEquals(3, server.bodies[1]["expectedConversationVersion"]?.jsonPrimitive?.int)
            assertEquals(5, vm.state.value.savedConversationVersion)
            assertNull(vm.state.value.error)
        } finally { Dispatchers.resetMain() }
    }

    @Test fun providerFailureIsSpecificAndExplicitResendRefreshesVersion() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val server = Server().apply { failure = "provider" }; val vm = AiAssistantViewModel(server.api, auth); advanceUntilIdle()
            vm.setHistory(true); vm.setPrompt("Synthetic question"); vm.send(); advanceUntilIdle()
            assertTrue(vm.state.value.error!!.contains("Nhà cung cấp AI")); assertEquals(1, server.keys.size)
            vm.send(); advanceUntilIdle()
            assertNotEquals(server.keys[0], server.keys[1])
            assertEquals(2, server.bodies[1]["expectedConversationVersion"]?.jsonPrimitive?.int)
            assertEquals("Synthetic answer", vm.state.value.answer)
        } finally { Dispatchers.resetMain() }
    }

    @Test fun uncertainNetworkResultReplaysIdenticalKeyAndBody() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val server = Server().apply { failure = "network" }; val vm = AiAssistantViewModel(server.api, auth); advanceUntilIdle()
            vm.setHistory(true); vm.setPrompt("Synthetic question"); vm.send(); advanceUntilIdle()
            vm.send(); advanceUntilIdle()
            assertEquals(server.keys[0], server.keys[1]); assertEquals(server.bodies[0], server.bodies[1])
        } finally { Dispatchers.resetMain() }
    }

    @Test fun changingModeStartsAConversationForTheNewMode() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val server = Server(); val vm = AiAssistantViewModel(server.api, auth); advanceUntilIdle()
            vm.setHistory(true); vm.setPrompt("Synthetic question"); vm.send(); advanceUntilIdle()
            vm.setMode("HEALTH_CONTEXT")
            assertNull(vm.state.value.savedConversationId); assertNull(vm.state.value.savedConversationVersion)
        } finally { Dispatchers.resetMain() }
    }
}
