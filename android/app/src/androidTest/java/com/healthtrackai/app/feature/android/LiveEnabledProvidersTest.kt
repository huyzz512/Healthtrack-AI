package com.healthtrackai.app.feature.android

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.healthtrackai.app.core.di.healthTrackEntryPoint
import com.healthtrackai.app.feature.reports.ReportsViewModel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Opt-in read-only checks after the real provider flows created synthetic results. */
@RunWith(AndroidJUnit4::class)
class LiveEnabledProvidersTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val entry get() = healthTrackEntryPoint(instrumentation.targetContext)

    @Before fun requireDemonstrationProfile() = runBlocking {
        assertEquals("true", InstrumentationRegistry.getArguments().getString("liveQa"))
        assertEquals("Hồ sơ minh họa", entry.authRepository().currentUser()?.fullName)
    }

    @Test fun readyReportDownloadsThroughTheActualAndroidViewModel() = runBlocking {
        val auth = entry.authRepository()
        val api = entry.phaseApi()
        val options = auth.authorizedRequest { api.analyticsOptions() }
        assertTrue(options.isSuccessful)
        assertTrue(requireNotNull(options.body()).data.getValue("capabilities").jsonObject.getValue("realPdfEnabled").jsonPrimitive.boolean)
        val reports = auth.authorizedRequest { api.reports() }
        assertTrue(reports.isSuccessful)
        val report = requireNotNull(reports.body()).data.first { it["status"]?.jsonPrimitive?.content == "READY" }
        val store = ViewModelStore()
        lateinit var vm: ReportsViewModel
        instrumentation.runOnMainSync {
            val factory = viewModelFactory { initializer { ReportsViewModel(api, auth, entry.medicalRecordsFileCache()) } }
            vm = ViewModelProvider(store, factory)[ReportsViewModel::class.java]
        }
        try {
            val cached = vm.download(report.getValue("id").jsonPrimitive.content)
            assertTrue(cached.file.exists())
            assertTrue(cached.file.length() > 500)
            val header = ByteArray(5)
            cached.file.inputStream().use { assertEquals(5, it.read(header)) }
            assertEquals("%PDF-", String(header, Charsets.US_ASCII))
            assertEquals(cached.file, vm.fileForSave().file)
            assertFalse(vm.state.value.downloading)
        } finally {
            vm.clearPendingSave()
            instrumentation.runOnMainSync { store.clear() }
        }
    }

    @Test fun savedAiHistoryContainsTheRealAnswerSentFromAndroid() = runBlocking {
        val auth = entry.authRepository()
        val api = entry.phaseApi()
        val options = auth.authorizedRequest { api.aiOptions() }
        assertTrue(options.isSuccessful)
        val capability = requireNotNull(options.body()).data.getValue("capabilities").jsonObject
        assertTrue(capability.getValue("realProviderConfigured").jsonPrimitive.boolean)
        val conversations = auth.authorizedRequest { api.conversations() }
        assertTrue(conversations.isSuccessful)
        val saved = requireNotNull(conversations.body()).data.first { it["mode"]?.jsonPrimitive?.content == "HEALTH_CONTEXT" }
        val messages = auth.authorizedRequest { api.aiMessages(saved.getValue("id").jsonPrimitive.content) }
        assertTrue(messages.isSuccessful)
        val rows = requireNotNull(messages.body()).data
        assertTrue(rows.any { it["role"]?.jsonPrimitive?.content == "USER" })
        val answer = rows.last { it["role"]?.jsonPrimitive?.content == "ASSISTANT" }
        assertEquals("openai", answer.getValue("provider").jsonPrimitive.content)
        assertFalse(answer.getValue("isMock").jsonPrimitive.boolean)
        assertTrue(answer.getValue("content").jsonPrimitive.content.isNotBlank())
        val model = answer.getValue("model").jsonPrimitive.content
        val configured = capability.getValue("model").jsonPrimitive.content
        assertTrue(model == configured || model.startsWith("$configured-"))
    }
}
