package com.healthtrackai.app.feature.mood

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.healthtrackai.app.core.di.healthTrackEntryPoint

@Composable
fun moodViewModel(key: String = "mood"): MoodViewModel {
    val context = LocalContext.current.applicationContext
    val entryPoint = remember(context) { healthTrackEntryPoint(context) }
    val repository = entryPoint.moodRepository()
    val serverTimeProvider = entryPoint.serverTimeProvider()
    val factory = remember(repository, serverTimeProvider) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                MoodViewModel(repository, serverTimeProvider) as T
        }
    }
    return viewModel(key = key, factory = factory)
}

@Composable
fun MoodRoute(
    onBack: () -> Unit = {},
    onDataChanged: () -> Unit = {},
    viewModel: MoodViewModel = moodViewModel("mood-detail"),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                MoodUiEffect.DataChanged -> onDataChanged()
            }
        }
    }
    MoodScreen(
        state = state,
        onEvent = viewModel::onEvent,
        onBack = onBack,
    )
}
