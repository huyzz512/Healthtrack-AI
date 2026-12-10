package com.healthtrackai.app.feature.healthprofile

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
fun HealthProfileRoute(
    onBack: () -> Unit,
    onDataChanged: () -> Unit,
    currentBody: com.healthtrackai.app.feature.bodymetrics.BodyMetricDto? = null,
    bodyLoading: Boolean = false,
    bodyError: String? = null,
    onOpenBody: () -> Unit = {},
) {
    val context = LocalContext.current.applicationContext
    val entryPoint = remember(context) { healthTrackEntryPoint(context) }
    val repository = entryPoint.healthProfileRepository()
    val serverTimeProvider = entryPoint.serverTimeProvider()
    val factory = remember(repository, serverTimeProvider) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                HealthProfileViewModel(repository, serverTimeProvider) as T
        }
    }
    val viewModel: HealthProfileViewModel = viewModel(factory = factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                HealthProfileUiEffect.DataChanged -> onDataChanged()
            }
        }
    }

    HealthProfileScreen(
        state = state,
        todayUtc = viewModel.todayUtc(),
        onBack = onBack,
        onRetry = viewModel::refresh,
        onDraftChange = viewModel::updateDraft,
        onSave = viewModel::save,
        currentBody = currentBody, bodyLoading = bodyLoading, bodyError = bodyError, onOpenBody = onOpenBody,
    )
}
