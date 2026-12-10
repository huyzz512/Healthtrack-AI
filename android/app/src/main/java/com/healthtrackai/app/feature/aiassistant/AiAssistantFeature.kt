package com.healthtrackai.app.feature.aiassistant

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.healthtrackai.app.core.di.healthTrackEntryPoint

@Composable
fun aiAssistantViewModel(): AiAssistantViewModel {
    val context = LocalContext.current.applicationContext
    val entry = remember(context) { healthTrackEntryPoint(context) }
    val factory = remember(entry) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                AiAssistantViewModel(
                    entry.phaseApi(),
                    entry.authRepository(),
                    entry.healthDataRepository(),
                ) as T
        }
    }
    return viewModel(key = "ai-assistant", factory = factory)
}

@Composable
fun AiAssistantRoute(
    onBack: (() -> Unit)? = null,
    vm: AiAssistantViewModel = aiAssistantViewModel(),
    onMinimize: (() -> Unit)? = null,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    Surface(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        AiAssistantWorkspace(state, vm, onBack = onBack, onMinimize = onMinimize)
    }
}
