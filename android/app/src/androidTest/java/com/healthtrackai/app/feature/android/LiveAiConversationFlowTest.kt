package com.healthtrackai.app.feature.android

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.healthtrackai.app.core.di.healthTrackEntryPoint
import com.healthtrackai.app.core.presentation.UiStrings
import com.healthtrackai.app.feature.aiassistant.AiAssistantViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Three paid provider calls only with both explicit flags; never part of normal smoke runs. */
@RunWith(AndroidJUnit4::class)
class LiveAiConversationFlowTest {
    @Test fun savedContextTurnsAndModeChangeUseConfirmedServerState() = runBlocking {
        val arguments = InstrumentationRegistry.getArguments()
        assumeTrue("Paid calls require realAi=true explicitly.", arguments.getString("realAi") == "true")
        assertEquals("true", arguments.getString("liveQa"))
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val entry = healthTrackEntryPoint(context)
        val auth = entry.authRepository()
        val api = entry.phaseApi()
        assertEquals("Hồ sơ minh họa", auth.currentUser()?.fullName)
        val store = ViewModelStore()
        lateinit var vm: AiAssistantViewModel
        val strings = object : UiStrings {
            override fun get(id: Int, vararg args: Any): String = context.getString(id, *args)
            override fun quantity(id: Int, count: Int, vararg args: Any): String = context.resources.getQuantityString(id, count, *args)
        }
        instrumentation.runOnMainSync {
            val factory = viewModelFactory { initializer { AiAssistantViewModel(api, auth, strings) } }
            vm = ViewModelProvider(store, factory)[AiAssistantViewModel::class.java]
        }
        val receipts = mutableListOf<JsonObject>()
        suspend fun verifyTurn(label: String, expectedMessages: Int): String {
            vm.send().join()
            val state = vm.state.value
            assertNull(state.error)
            assertFalse(state.sending)
            assertTrue(!state.answer.isNullOrBlank())
            val id = requireNotNull(state.savedConversationId)
            val conversation = auth.authorizedRequest { api.conversation(id) }
            assertTrue(conversation.isSuccessful)
            val row = requireNotNull(conversation.body()).data
            assertEquals(row.getValue("version").jsonPrimitive.int, state.savedConversationVersion)
            assertEquals(state.mode, row.getValue("mode").jsonPrimitive.content)
            val response = auth.authorizedRequest { api.aiMessages(id) }
            assertTrue(response.isSuccessful)
            val messages = requireNotNull(response.body()).data
            assertEquals(expectedMessages, messages.size)
            val answer = messages.last { it["role"]?.jsonPrimitive?.content == "ASSISTANT" }
            assertEquals("openai", answer.getValue("provider").jsonPrimitive.content)
            assertFalse(answer.getValue("isMock").jsonPrimitive.boolean)
            assertTrue(answer.getValue("content").jsonPrimitive.content == state.answer)
            receipts += buildJsonObject {
                put("case", label); put("passed", true); put("mode", state.mode)
                put("messages", expectedMessages); put("conversationVersion", row.getValue("version"))
                put("provider", "openai"); put("isMock", false)
            }
            File(context.filesDir, "live-enabled-ai-receipt.json").writeText(buildJsonObject {
                put("maximumPaidTurns", 3); put("cases", JsonArray(receipts))
            }.toString())
            return id
        }
        try {
            withTimeout(120_000) {
                vm.state.first { !it.loading }
                assertNull(vm.state.value.error)
                assertTrue(requireNotNull(vm.state.value.options).getValue("capabilities").jsonObject.getValue("realProviderConfigured").jsonPrimitive.boolean)
                vm.setMode("HEALTH_CONTEXT")
                vm.setHistory(true)
                vm.grantContextConsent(listOf("NUTRITION", "MOOD")).join()
                vm.state.first { !it.loading && !it.sending }
                vm.previewContext().join()
                assertNotNull(vm.state.value.preview)
                vm.setPrompt("Tóm tắt dinh dưỡng và tâm trạng trong bảy ngày đã chọn, nêu rõ giới hạn dữ liệu.")
                val first = verifyTurn("ANDROID AI first saved context turn", 2)
                val confirmed = vm.state.value
                vm.setMode("HEALTH_CONTEXT")
                assertEquals(first, vm.state.value.savedConversationId)
                assertTrue(confirmed.answer == vm.state.value.answer)
                vm.setIncludeHistory(true)
                vm.setPrompt("Tóm tắt lại ngắn gọn những ngày đã ghi nhận và những ngày còn thiếu dữ liệu.")
                assertEquals(first, verifyTurn("ANDROID AI second turn shares prior messages", 4))
                vm.setMode("PERSONAL_SUMMARY")
                assertNull(vm.state.value.savedConversationId)
                assertNull(vm.state.value.savedConversationVersion)
                assertNull(vm.state.value.preview)
                assertFalse(vm.state.value.includePriorMessages)
                vm.previewContext().join()
                assertNotNull(vm.state.value.preview)
                vm.setPrompt("Viết bản tóm tắt sinh hoạt ngắn bằng tiếng Việt dựa trên phạm vi đã chọn.")
                assertNotEquals(first, verifyTurn("ANDROID AI mode change starts a separate saved summary", 2))
            }
        } finally {
            try {
                if (vm.state.value.consents.any { it["type"]?.jsonPrimitive?.content == "AI_HEALTH_CONTEXT" && it["status"]?.jsonPrimitive?.content == "GRANTED" }) {
                    vm.revokeContextConsent().join()
                }
            } finally { instrumentation.runOnMainSync { store.clear() } }
        }
    }
}
