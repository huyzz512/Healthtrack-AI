package com.healthtrackai.app.feature.smartalerts

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.healthtrackai.app.core.di.healthTrackEntryPoint

@Composable
fun SmartAlertsRoute(onBack: () -> Unit, initialAlertId: String? = null) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val entryPoint = remember(appContext) { healthTrackEntryPoint(appContext) }
    val repository = entryPoint.smartAlertsRepository()
    val authRepository = entryPoint.authRepository()
    val factory = remember(repository) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = SmartAlertsViewModel(repository,entryPoint.healthDataContext()) as T
        }
    }
    val model: SmartAlertsViewModel = viewModel(key = "smart-alerts", factory = factory)
    val state by model.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(initialAlertId, model) { model.focusAlert(initialAlertId) }
    var notificationsGranted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
        )
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationsGranted = it
    }

    LaunchedEffect(state.alerts) {
        val accountId = runCatching { authRepository.currentAccountId() }.getOrNull() ?: return@LaunchedEffect
        state.alerts.forEach { alert -> postEligibleSmartAlertNotification(appContext, accountId, alert) }
    }

    SmartAlertsScreen(
        state = state,
        focusedAlertId = state.focusedAlertId,
        notificationsGranted = notificationsGranted,
        onBack = onBack,
        onEvent = model::onEvent,
        onRequestNotificationPermission = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationsGranted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        },
        onRequestDelete = model::requestDelete,
    )
}
