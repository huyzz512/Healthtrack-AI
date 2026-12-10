package com.healthtrackai.app.feature.bodymetrics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.healthtrackai.app.core.di.healthTrackEntryPoint

@Composable
fun BodyMetricsRoute(
    onBack: () -> Unit,
    onDataChanged: () -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val entryPoint = remember(context) { healthTrackEntryPoint(context) }
    val repository = entryPoint.bodyMetricsRepository()
    val serverTimeProvider = entryPoint.serverTimeProvider()
    val factory = remember(repository, serverTimeProvider) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                BodyMetricsViewModel(repository, serverTimeProvider) as T
        }
    }
    val viewModel: BodyMetricsViewModel = viewModel(factory = factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var historyRefresh by remember {mutableIntStateOf(0)}

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                BodyMetricsUiEffect.DataChanged -> onDataChanged()
            }
        }
    }

    BodyMetricsScreen(
        federatedHistory = { com.healthtrackai.app.feature.healthdata.HealthSelectionPanel(listOf("BODY_METRICS"), "body-metrics", "BODY_METRICS", viewModel::openResource, state.statusMessage to historyRefresh) },
        state = state,
        onBack = onBack,
        onRefresh = {viewModel.refresh();historyRefresh++},
        onLoadMore = viewModel::loadMore,
        onOpenDetail = viewModel::openDetail,
        onCloseDetail = viewModel::closeDetail,
        onStartCreate = viewModel::startCreate,
        onStartEdit = viewModel::startEdit,
        onUpdateDraft = viewModel::updateDraft,
        onCancelEditor = viewModel::cancelEditor,
        onSave = viewModel::save,
        onRequestDelete = viewModel::requestDelete,
        onCancelDelete = viewModel::cancelDelete,
        onConfirmDelete = viewModel::confirmDelete,
    )
}
