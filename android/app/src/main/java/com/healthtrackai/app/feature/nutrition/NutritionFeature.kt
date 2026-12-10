package com.healthtrackai.app.feature.nutrition

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.healthtrackai.app.core.di.healthTrackEntryPoint

@Composable
fun nutritionViewModel(key: String = "nutrition"): NutritionViewModel {
    val context = LocalContext.current.applicationContext
    val entryPoint = remember(context) { healthTrackEntryPoint(context) }
    val repository = entryPoint.nutritionRepository()
    val serverTimeProvider = entryPoint.serverTimeProvider()
    val factory = remember(repository, serverTimeProvider) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                NutritionViewModel(repository, serverTimeProvider) as T
        }
    }
    return viewModel(key = key, factory = factory)
}

@Composable
fun NutritionRoute(
    onBack: () -> Unit,
    onDataChanged: () -> Unit = {},
    viewModel: NutritionViewModel = nutritionViewModel("nutrition-detail"),
    initialDate: java.time.LocalDate? = null,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(initialDate) { initialDate?.let { viewModel.onEvent(NutritionUiEvent.Refresh(it)) } }
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                NutritionUiEffect.DataChanged -> onDataChanged()
            }
        }
    }
    var photoOpen by remember { mutableStateOf(false) }
    var photoDate by remember { mutableStateOf(state.selectedDate) }
    NutritionScreen(state = state, onEvent = viewModel::onEvent, onBack = onBack, onPhoto = { photoDate = state.selectedDate; photoOpen = true })
    if(photoOpen) MealPhotoRoute(photoDate, onDismiss = { photoOpen = false }, onChanged = { viewModel.onEvent(NutritionUiEvent.Refresh(photoDate)); onDataChanged() })
}
