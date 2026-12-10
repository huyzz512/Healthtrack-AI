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
        val previews = mutableListOf<JsonObject>()
        val keys = mutableListOf<String>()
        val bodies = mutableListOf<JsonObject>()
        var delayPreview = false
        var releasePreview: (() -> Unit)? = null
        var answerText: String = "Synthetic answer"
        var failure: String? = null
        val api = Proxy.newProxyInstance(PhaseApi::class.java.classLoader, arrayOf(PhaseApi::class.java)) { _, method, args ->
            when (method.name) {
                "aiOptions" -> Response.success(ApiDataEnvelope(Json.parseToJsonElement("""{"policies":{"provider":{"version":"provider"},"history":{"version":"history"}}}""").jsonObject))
                "aiConsents" -> Response.success(ApiDataEnvelope(emptyList<JsonObject>()))
                "previewAiContext" -> {
                    val body=args[0] as JsonObject;previews+=body
                    val response=Response.success(ApiDataEnvelope(buildJsonObject {put("context",body["context"]!!);body["insight"]?.let{put("insight",it)};put("previewToken","signed-preview");put("asOf","2026-12-08T12:00:00Z");put("facts",buildJsonObject{})}))
                    if(delayPreview){
                        @Suppress("UNCHECKED_CAST") val continuation=args.last() as kotlin.coroutines.Continuation<Any?>
                        releasePreview={continuation.resumeWith(Result.success(response))}
                        kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED
                    } else response
                }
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
                        Response.success(ApiDataEnvelope(buildJsonObject { put("turnId", "turn"); put("status", "SUCCEEDED"); put("answer", answerText) }))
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
            assertEquals(4, vm.state.value.messages.size)
            assertEquals("", vm.state.value.prompt)
            assertEquals(listOf(true,false,true,false),vm.state.value.messages.map {it.fromUser})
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
            assertEquals(2,vm.state.value.messages.size)
            assertEquals(1,vm.state.value.messages.count {it.fromUser})
        } finally { Dispatchers.resetMain() }
    }

    @Test fun changingModeStartsAConversationForTheNewMode() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val server = Server(); val vm = AiAssistantViewModel(server.api, auth); advanceUntilIdle()
            vm.setHistory(true); vm.setPrompt("Synthetic question"); vm.send(); advanceUntilIdle()
            vm.setMode("HEALTH_CONTEXT")
            assertNull(vm.state.value.savedConversationId); assertNull(vm.state.value.savedConversationVersion)
            assertTrue(vm.state.value.messages.isEmpty())
        } finally { Dispatchers.resetMain() }
    }

    @Test fun compactChatRequiresTheSameConsentAndPreviewAsFullScreen() {
        val options=buildJsonObject {put("policies",buildJsonObject {})}
        val general=AiUiState(loading=false,options=options,prompt="Synthetic question")
        assertTrue(general.canSend())
        assertFalse(general.copy(sending=true).canSend())
        assertFalse(general.copy(options=null).canSend())
        val health=general.copy(mode="HEALTH_CONTEXT",sections=setOf("ACTIVITY"))
        val consent=json("""{"type":"AI_HEALTH_CONTEXT","effective":true,"allowedSections":["ACTIVITY"]}""")
        assertFalse(health.canSend())
        assertFalse(health.copy(preview=buildJsonObject {}).canSend())
        assertFalse(health.copy(consents=listOf(consent)).canSend())
        assertTrue(health.copy(consents=listOf(consent),preview=buildJsonObject {}).canSend())
        assertFalse(health.copy(consents=listOf(consent),preview=buildJsonObject {},sections=setOf("SLEEP")).canSend())
    }

    @Test fun temporaryChatRemainsInMemoryWithoutImplicitServerHistoryOrPriorContext()=runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val server=Server();val vm=AiAssistantViewModel(server.api,auth);advanceUntilIdle()
            repeat(12){index->vm.setPrompt("Synthetic message $index");vm.send();advanceUntilIdle()}
            assertEquals(20,vm.state.value.messages.size)
            assertEquals(12,server.keys.size)
            assertTrue(server.bodies.all {it["saveHistory"]==JsonPrimitive(false)&&it["includeHistory"]==JsonPrimitive(false)&&it["conversationId"]==JsonNull})
        }finally{Dispatchers.resetMain()}
    }
    @Test fun insightEntryDoesNotAutomaticallyDispatchAndSignedSelectionSurvivesSend()=runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val server=Server();val vm=AiAssistantViewModel(server.api,auth);advanceUntilIdle()
            vm.startInsight("EXPLAIN","NUTRITION","caloriesKcal");advanceUntilIdle()
            assertTrue(server.keys.isEmpty());assertTrue(server.previews.isEmpty());assertFalse(vm.state.value.canSend())
            assertEquals(setOf("NUTRITION"),vm.state.value.sections)
            vm.previewContext();advanceUntilIdle();assertEquals("caloriesKcal",server.previews.single()["insight"]!!.jsonObject["metric"]!!.jsonPrimitive.content)
            vm.send();advanceUntilIdle();assertEquals(server.previews.single()["insight"],server.bodies.single()["insight"])
            assertEquals(JsonPrimitive(false),server.bodies.single()["saveHistory"])
            vm.setMode("GENERAL");assertNull(vm.state.value.insight);assertNull(vm.state.value.preview)
            vm.startInsight("EXPLAIN","BODY_METRICS")
            assertNull(vm.state.value.insight?.get("includeCurrentBody"))
            vm.setIncludeCurrentBody(true);assertEquals(JsonPrimitive(true),vm.state.value.insight?.get("includeCurrentBody"));assertNull(vm.state.value.preview)
            vm.toggleSection("BODY_METRICS");assertNull(vm.state.value.insight?.get("includeCurrentBody"))
            server.delayPreview=true;vm.startInsight("EXPLAIN","NUTRITION","caloriesKcal");vm.previewContext();runCurrent()
            assertNotNull(server.releasePreview)
            vm.startInsight("EXPLAIN","MOOD","mood");server.releasePreview!!.invoke();advanceUntilIdle()
            assertEquals(setOf("MOOD"),vm.state.value.sections);assertNull(vm.state.value.preview);assertFalse(vm.state.value.canSend())
        } finally { Dispatchers.resetMain() }
    }
    @Test fun dailyBriefingUsesTodayAndKeepsConfirmedBriefingInMemory()=runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val server=Server();val vm=AiAssistantViewModel(server.api,auth);advanceUntilIdle()
            vm.startInsight("BRIEFING",days=1);vm.previewContext();advanceUntilIdle()
            val context=server.previews.single()["context"]!!.jsonObject
            assertEquals(java.time.LocalDate.now().toString(),context["startDate"]!!.jsonPrimitive.content)
            assertEquals(context["startDate"],context["endDate"])
            vm.send();advanceUntilIdle();assertEquals("Synthetic answer",vm.state.value.briefingText);assertNotNull(vm.state.value.briefingAsOf)
            server.answerText="Follow-up answer";vm.setPrompt("Giải thích thêm");vm.send();advanceUntilIdle()
            assertEquals("Follow-up answer",vm.state.value.answer);assertEquals("Synthetic answer",vm.state.value.briefingText)
            vm.setMode("GENERAL");assertNull(vm.state.value.briefingText);assertNull(vm.state.value.briefingAsOf)
            vm.startInsight("BRIEFING",days=7);assertNull(vm.state.value.briefingText);assertNull(vm.state.value.preview)
        } finally { Dispatchers.resetMain() }
    }

}
