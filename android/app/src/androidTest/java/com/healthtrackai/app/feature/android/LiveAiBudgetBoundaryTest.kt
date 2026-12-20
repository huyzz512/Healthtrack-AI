package com.healthtrackai.app.feature.android

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.healthtrackai.app.R
import com.healthtrackai.app.core.di.healthTrackEntryPoint
import com.healthtrackai.app.core.presentation.UiStrings
import com.healthtrackai.app.feature.aiassistant.AiAssistantViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Run only after a confirmed budget rejection in the current server budget window. */
@RunWith(AndroidJUnit4::class)
class LiveAiBudgetBoundaryTest {
    @Test fun actualBudgetRejectionShowsTheReasonAndKeepsTheQuestion() = runBlocking {
        val arguments = InstrumentationRegistry.getArguments()
        assumeTrue("Requires explicit exhausted-budget acceptance.", arguments.getString("budgetExhausted") == "true")
        assertEquals("true", arguments.getString("liveQa"))
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val entry = healthTrackEntryPoint(context)
        assertEquals("Hồ sơ minh họa", entry.authRepository().currentUser()?.fullName)
        val store = ViewModelStore()
        lateinit var vm: AiAssistantViewModel
        val strings = object : UiStrings {
            override fun get(id: Int, vararg args: Any): String = context.getString(id, *args)
            override fun quantity(id: Int, count: Int, vararg args: Any): String = context.resources.getQuantityString(id, count, *args)
        }
        instrumentation.runOnMainSync {
            val factory = viewModelFactory { initializer { AiAssistantViewModel(entry.phaseApi(), entry.authRepository(), strings) } }
            vm = ViewModelProvider(store, factory)[AiAssistantViewModel::class.java]
        }
        try {
            withTimeout(40_000) {
                vm.state.first { !it.loading }
                assertNull(vm.state.value.error)
                val prompt = "Giải thích cách ghi nhật ký sinh hoạt hằng ngày."
                vm.setPrompt(prompt)
                vm.send().join()
                assertEquals(context.getString(R.string.ui_ai_budget_exceeded), vm.state.value.error)
                assertEquals(prompt, vm.state.value.prompt)
                assertNull(vm.state.value.answer)
                assertFalse(vm.state.value.sending)
            }
        } finally { instrumentation.runOnMainSync { store.clear() } }
    }
}
