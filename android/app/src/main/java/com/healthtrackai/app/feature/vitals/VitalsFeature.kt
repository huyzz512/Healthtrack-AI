package com.healthtrackai.app.feature.vitals

import androidx.compose.runtime.Composable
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
fun VitalsRoute(
    onBack: () -> Unit,
    onOpenSmartAlerts: (() -> Unit)? = null,
) {
    val context = LocalContext.current.applicationContext
    val entryPoint = remember(context) { healthTrackEntryPoint(context) }
    val repository = entryPoint.vitalSignsRepository()
    val serverTimeProvider = entryPoint.serverTimeProvider()
    val smartAlertsRepository = entryPoint.smartAlertsRepository()
    val factory = remember(repository, serverTimeProvider, smartAlertsRepository) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                VitalSignsViewModel(
                    repository = repository,
                    serverTimeProvider = serverTimeProvider,
                    smartAlertsRepository = smartAlertsRepository,
                ) as T
        }
    }
    val viewModel: VitalSignsViewModel = viewModel(factory = factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var historyRefresh by remember {mutableIntStateOf(0)}

    VitalsScreen(
        federatedHistory = { com.healthtrackai.app.feature.healthdata.HealthSelectionPanel(listOf("VITAL_SIGNS"), "vital-signs", "VITAL_SIGNS", viewModel::openResource, state.statusMessage to historyRefresh) },
        state = state,
        onBack = onBack,
        onRefresh = {viewModel.refresh();historyRefresh++},
        onLoadMore = viewModel::loadMore,
        onSelectMetric = viewModel::selectMetric,
        onSelectSource = viewModel::selectSource,
        onSetFromDate = viewModel::setFromDate,
        onSetToDate = viewModel::setToDate,
        onClearDateRange = viewModel::clearDateRange,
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
        onOpenSmartAlerts = onOpenSmartAlerts,
        onDismissAlertBanner = viewModel::dismissAlertBanner,
    )
}
