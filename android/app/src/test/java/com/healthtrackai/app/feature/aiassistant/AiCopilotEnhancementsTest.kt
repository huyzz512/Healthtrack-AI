package com.healthtrackai.app.feature.aiassistant

import com.healthtrackai.app.TestUiStrings
import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageMeta
import com.healthtrackai.app.feature.analytics.phaseTestApi
import com.healthtrackai.app.feature.analytics.phaseTestAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class AiCopilotEnhancementsTest {
    @Test
    fun `short AI answers are kept in answer and threadMessages while consent stays in statusMessage`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            var previewPayload: JsonObject? = null
            var deletedId: String? = null
            val api = phaseTestApi { method, args ->
                when (method) {
                    "aiOptions" -> Response.success(
                        ApiDataEnvelope(
                            Json.parseToJsonElement(
                                """{"capabilities":{"provider":"mock"},"policies":{"provider":{"version":"p-1"},"context":{"version":"c-1"},"history":{"version":"h-1"}}}""",
                            ).jsonObject,
                        ),
                    )
                    "aiConsents" -> Response.success(ApiDataEnvelope(emptyList<JsonObject>()))
                    "previewAiContext" -> {
                        previewPayload = args[0] as JsonObject
                        Response.success(
                            ApiDataEnvelope(
                                buildJsonObject {
                                    put("previewToken", "tok-1")
                                    put("expiresAt", "2026-12-20T14:00:00Z")
                                    put("context", (args[0] as JsonObject).getValue("context"))
                                },
                            ),
                        )
                    }
                    "sendAiTurn" -> Response.success(
                        ApiDataEnvelope(
                            buildJsonObject {
                                put("turnId", "turn-short")
                                put("status", "SUCCEEDED")
                                put("answer", "Uống đủ nước mỗi ngày nhé!")
                            },
                        ),
                    )
                    "conversations" -> Response.success(
                        ApiPageEnvelope(
                            listOf(
                                buildJsonObject {
                                    put("id", "conv-1")
                                    put("title", "Cuộc hội thoại AI")
                                    put("mode", "GENERAL")
                                    put("version", 3)
                                },
                            ),
                            ApiPageMeta(1, 20, 1),
                        ),
                    )
                    "aiMessages" -> Response.success(
                        ApiPageEnvelope(
                            listOf(
                                buildJsonObject { put("id", "m1"); put("role", "USER"); put("content", "Xin chào") },
                                buildJsonObject { put("id", "m2"); put("role", "ASSISTANT"); put("content", "Chào bạn!") },
                            ),
                            ApiPageMeta(1, 50, 2),
                        ),
                    )
                    "deleteConversation" -> {
                        deletedId = args[0] as String
                        Response.success(Unit)
                    }
                    else -> error("Unexpected call: $method")
                }
            }

            val vm = AiAssistantViewModel(api, phaseTestAuth(), TestUiStrings)
            advanceUntilIdle()

            // Verify short AI answer is preserved (<= 100 chars) and added to thread
            vm.setPrompt("Nhắc ngắn")
            vm.send()
            advanceUntilIdle()
            assertEquals("Uống đủ nước mỗi ngày nhé!", vm.state.value.answer)
            assertEquals(2, vm.state.value.threadMessages.size)

            // Verify flexible context selection includes explicit USER_INPUT sources
            vm.setMode("HEALTH_CONTEXT")
            vm.toggleSection("VITAL_SIGNS")
            vm.setContextDays(14L)
            vm.previewContext()
            advanceUntilIdle()
            val ctx = previewPayload!!.getValue("context").jsonObject
            assertTrue(ctx.getValue("sections").jsonArray.any { it.jsonPrimitive.content == "VITAL_SIGNS" })
            assertEquals("USER_INPUT", ctx.getValue("vitalsSource").jsonObject.getValue("sourceType").jsonPrimitive.content)
            assertNull(vm.state.value.answer)
            assertTrue(!vm.state.value.statusMessage.isNullOrBlank())

            // Verify saved conversations load, open, and delete
            vm.loadConversations()
            advanceUntilIdle()
            assertEquals(1, vm.state.value.conversations.size)

            vm.openConversation(vm.state.value.conversations.first())
            advanceUntilIdle()
            assertEquals("conv-1", vm.state.value.savedConversationId)
            assertEquals(2, vm.state.value.threadMessages.size)

            vm.deleteConversation(vm.state.value.conversations.first())
            advanceUntilIdle()
            assertEquals("conv-1", deletedId)
            assertTrue(vm.state.value.conversations.isEmpty())
            assertNull(vm.state.value.savedConversationId)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
