package com.healthtrackai.app.feature.aiassistant

import com.healthtrackai.app.TestUiStrings
import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.feature.analytics.phaseTestApi
import com.healthtrackai.app.feature.analytics.phaseTestAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import retrofit2.Response
import java.io.IOException
import com.healthtrackai.app.R
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody

@OptIn(ExperimentalCoroutinesApi::class)
class AiConversationScopeTest {
    private fun api(created: MutableList<String>, turns: MutableList<JsonObject>, failConversationRead: () -> Boolean = { false }): com.healthtrackai.app.core.network.contract.PhaseApi {
        val versions = mutableMapOf<String, Int>()
        return phaseTestApi { method, args ->
        when (method) {
            "aiOptions" -> Response.success(ApiDataEnvelope(Json.parseToJsonElement("""
                {"policies":{"provider":{"version":"provider-v1"},"history":{"version":"history-v1"}}}
            """).jsonObject))
            "aiConsents" -> Response.success(ApiDataEnvelope(emptyList<JsonObject>()))
            "createConversation" -> {
                created += (args[1] as JsonObject).getValue("mode").jsonPrimitive.content
                versions["conversation-${created.size}"] = 1
                Response.success(ApiDataEnvelope(buildJsonObject {
                    put("id", "conversation-${created.size}"); put("version", 1)
                }))
            }
            "sendAiTurn" -> {
                turns += args[1] as JsonObject
                val id = turns.last().getValue("conversationId").jsonPrimitive.content
                assertEquals(versions.getValue(id), turns.last().getValue("expectedConversationVersion").jsonPrimitive.int)
                // The real server revises a conversation at acceptance and finalization.
                versions[id] = versions.getValue(id) + 2
                Response.success(ApiDataEnvelope(buildJsonObject {
                    put("turnId", "turn-${turns.size}"); put("status", "SUCCEEDED")
                    put("answer", "Phản hồi đã được xác nhận từ máy chủ.")
                }))
            }
            "conversation" -> {
                if (failConversationRead()) throw IOException("Conversation revision temporarily unavailable")
                Response.success(ApiDataEnvelope(buildJsonObject {
                    put("id", args[0] as String); put("version", versions.getValue(args[0] as String))
                }))
            }
            else -> error("Unexpected phase call: $method")
        }
        }
    }

    @Test fun changingModeStartsANewConversationAndRequiresANewPreview() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val created = mutableListOf<String>(); val turns = mutableListOf<JsonObject>()
            val vm = AiAssistantViewModel(api(created, turns), phaseTestAuth(), TestUiStrings)
            advanceUntilIdle()
            vm.setHistory(true); vm.setPrompt("Giải thích cách ghi nhật ký sinh hoạt.")
            vm.send(); advanceUntilIdle()
            assertEquals("conversation-1", vm.state.value.savedConversationId)
            assertEquals(3, vm.state.value.savedConversationVersion)
            vm.setIncludeHistory(true)
            vm.setMode("PERSONAL_SUMMARY")
            assertEquals("PERSONAL_SUMMARY", vm.state.value.mode)
            assertNull(vm.state.value.savedConversationId)
            assertNull(vm.state.value.savedConversationVersion)
            assertNull(vm.state.value.preview)
            assertNull(vm.state.value.answer)
            assertFalse(vm.state.value.includePriorMessages)
            assertTrue(vm.state.value.useSavedHistory)
            vm.setMode("GENERAL")
            vm.send(); advanceUntilIdle()
            assertEquals(listOf("GENERAL", "GENERAL"), created)
            assertEquals("conversation-2", turns.last().getValue("conversationId").jsonPrimitive.content)
            assertNull(vm.state.value.error)
        } finally { Dispatchers.resetMain() }
    }

    @Test fun tappingTheSelectedModeKeepsTheCurrentConversationAndAnswer() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val created = mutableListOf<String>(); val turns = mutableListOf<JsonObject>()
            val vm = AiAssistantViewModel(api(created, turns), phaseTestAuth(), TestUiStrings)
            advanceUntilIdle()
            vm.setHistory(true); vm.setPrompt("Giải thích cách ghi nhật ký sinh hoạt.")
            vm.send(); advanceUntilIdle()
            val confirmed = vm.state.value
            vm.setMode("GENERAL")
            assertEquals(confirmed, vm.state.value)
        } finally { Dispatchers.resetMain() }
    }

    @Test fun consecutiveSavedTurnsUseTheServerConfirmedConversationVersion() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val created = mutableListOf<String>(); val turns = mutableListOf<JsonObject>()
            val vm = AiAssistantViewModel(api(created, turns), phaseTestAuth(), TestUiStrings)
            advanceUntilIdle()
            vm.setHistory(true); vm.setPrompt("Giải thích cách ghi nhật ký sinh hoạt.")
            vm.send(); advanceUntilIdle()
            assertEquals(3, vm.state.value.savedConversationVersion)
            vm.setPrompt("Tóm tắt lại ngắn gọn.")
            vm.send(); advanceUntilIdle()
            assertEquals(1, created.size)
            assertEquals(listOf(1, 3), turns.map { it.getValue("expectedConversationVersion").jsonPrimitive.int })
            assertEquals(5, vm.state.value.savedConversationVersion)
            assertNull(vm.state.value.error)
        } finally { Dispatchers.resetMain() }
    }

    @Test fun completedAnswerSurvivesRevisionReadFailureAndNextSendRecovers() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val created = mutableListOf<String>(); val turns = mutableListOf<JsonObject>()
            var failOnce = true
            val vm = AiAssistantViewModel(api(created, turns) { failOnce.also { failOnce = false } }, phaseTestAuth(), TestUiStrings)
            advanceUntilIdle()
            vm.setHistory(true); vm.setPrompt("Giải thích cách ghi nhật ký sinh hoạt.")
            vm.send(); advanceUntilIdle()
            assertNotNull(vm.state.value.answer)
            assertNull(vm.state.value.savedConversationVersion)
            assertNotNull(vm.state.value.error)
            assertFalse(vm.state.value.sending)
            vm.setPrompt("Tóm tắt lại ngắn gọn.")
            vm.send(); advanceUntilIdle()
            assertEquals(2, turns.size)
            assertEquals(3, turns.last().getValue("expectedConversationVersion").jsonPrimitive.int)
            assertEquals(5, vm.state.value.savedConversationVersion)
            assertNull(vm.state.value.error)
        } finally { Dispatchers.resetMain() }
    }

    @Test fun budgetRateAndCapacityLimitsHaveSpecificMessagesAndPreserveThePrompt() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            for ((code, resource) in listOf(
                "AI_BUDGET_EXCEEDED" to R.string.ui_ai_budget_exceeded,
                "AI_RATE_LIMITED" to R.string.ui_ai_rate_limited,
                "AI_CAPACITY_UNAVAILABLE" to R.string.ui_ai_capacity_unavailable,
            )) {
                val api = phaseTestApi { method, _ ->
                    when (method) {
                        "aiOptions" -> Response.success(ApiDataEnvelope(Json.parseToJsonElement("""{"policies":{"provider":{"version":"provider-v1"}}}""").jsonObject))
                        "aiConsents" -> Response.success(ApiDataEnvelope(emptyList<JsonObject>()))
                        "sendAiTurn" -> Response.error<ApiDataEnvelope<JsonObject>>(429,
                            """{"error":{"code":"$code","message":"Raw server message","details":{"retryAfterSeconds":60},"traceId":"trace-limit"}}""".toResponseBody("application/json".toMediaType()))
                        else -> error("Unexpected phase call: $method")
                    }
                }
                val vm = AiAssistantViewModel(api, phaseTestAuth(), TestUiStrings)
                advanceUntilIdle()
                vm.setPrompt("Giải thích cách ghi nhật ký sinh hoạt.")
                vm.send(); advanceUntilIdle()
                assertEquals(TestUiStrings.get(resource), vm.state.value.error)
                assertEquals("Giải thích cách ghi nhật ký sinh hoạt.", vm.state.value.prompt)
                assertNull(vm.state.value.answer)
                assertFalse(vm.state.value.sending)
            }
        } finally { Dispatchers.resetMain() }
    }
}
