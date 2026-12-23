package com.healthtrackai.app.feature.nutrition

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.rounded.Mic
import com.healthtrackai.app.R
import com.healthtrackai.app.core.presentation.formatHealthNumber

import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.layout.width

import androidx.compose.foundation.horizontalScroll

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Button
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.healthtrackai.app.core.network.contract.MealType
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val mealChoices = listOf(
    MealType.BREAKFAST,
    MealType.LUNCH,
    MealType.DINNER,
    MealType.SNACK,
)

private val unitChoices = listOf(
    "G" to "g",
    "ML" to "ml",
    "SERVING" to "khẩu phần",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NutritionScreen(
    state: NutritionUiState,
    onEvent: (NutritionUiEvent) -> Unit,
    onBack: () -> Unit,
    onPhoto: () -> Unit = {},
) {
    val snackbarHost = remember { SnackbarHostState() }
    val voiceLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                val parsed = parseVoiceMealInput(spoken, java.time.LocalTime.now().hour)
                onEvent(
                    NutritionUiEvent.NewPrefilledEntry(
                        foodName = parsed.foodName,
                        portion = parsed.portion,
                        portionUnit = parsed.portionUnit,
                        caloriesKcal = parsed.caloriesKcal,
                        mealType = parsed.mealType.wireValue,
                    ),
                )
            }
        }
    }
    LaunchedEffect(state.statusMessage) { state.statusMessage?.let { snackbarHost.showSnackbar(it) } }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHost) },
        topBar = {
            TopAppBar(
                expandedHeight = if (androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.5f) 128.dp else 64.dp,
                title = { Text(stringResource(R.string.analysis_nutrition), style = MaterialTheme.typography.titleMedium) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { onEvent(NutritionUiEvent.Refresh()) },
                        enabled = !state.isLoading,
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Tải lại nhật ký dinh dưỡng")
                    }
                },
            )
        },
        bottomBar = {
            Surface(shadowElevation = 3.dp) {
                Button(
                    onClick = { onEvent(NutritionUiEvent.NewEntry) },
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).heightIn(min = 56.dp),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.polish_food_add))
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 18.dp, top = 14.dp, end = 18.dp, bottom = 128.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    "Nhật ký bữa ăn",
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    "Năng lượng và khẩu phần do bạn nhập; không tự quy đổi.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                NutritionWeekStrip(
                    today = state.today,
                    selectedDate = state.selectedDate,
                    onSelect = { onEvent(NutritionUiEvent.Refresh(it)) },
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onPhoto, enabled = !state.isSaving) { Text("Thêm bằng ảnh AI") }
                    TextButton(
                        onClick = {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "vi-VN")
                                putExtra(RecognizerIntent.EXTRA_PROMPT, "Đọc món ăn (vd: 1 tô phở bò 450 calo)")
                            }
                            runCatching { voiceLauncher.launch(intent) }
                        },
                        enabled = !state.isSaving,
                    ) {
                        Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Ghi bằng giọng nói")
                    }
                }
            }
            item { FoodSummaryCard(state) }
            item(key = "smart-nutrition-advisor") {
                SmartNutritionAdvisorCard(
                    consumedKcal = state.summary?.totalCaloriesKcal,
                    entries = state.entries,
                    isSaving = state.isSaving,
                    onQuickAddSuggestion = { suggestion ->
                        onEvent(
                            NutritionUiEvent.NewPrefilledEntry(
                                foodName = suggestion.name,
                                portion = "1",
                                portionUnit = "SERVING",
                                caloriesKcal = suggestion.caloriesKcal.toString(),
                                mealType = suggestion.mealType.wireValue,
                            ),
                        )
                    },
                )
            }
            if (state.pendingCreates > 0) {
                item {
                    PendingSyncCard(
                        count = state.pendingCreates,
                        onRetry = { onEvent(NutritionUiEvent.RetryPending) },
                    )
                }
            }
            state.errorMessage?.let { message ->
                item { MessageCard(message, isError = true) }
            }
            state.statusMessage?.let { message ->
                item { MessageCard(message, isError = false) }
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = state.selectedMealFilter == null,
                            onClick = { onEvent(NutritionUiEvent.SelectMealFilter(null)) },
                            label = { Text("Tất cả") },
                        )
                    }
                    items(mealChoices, key = MealType::wireValue) { meal ->
                        FilterChip(
                            selected = state.selectedMealFilter == meal,
                            onClick = { onEvent(NutritionUiEvent.SelectMealFilter(meal)) },
                            label = { Text(mealTypeLabel(meal.wireValue)) },
                        )
                    }
                }
            }
            item {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Bữa ăn đã ghi", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "${state.entries.size} / ${state.total}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (state.entries.isEmpty()) {
                item {
                    EmptyNutritionCard(
                        text = when {
                            state.isLoading -> "Đang tải dữ liệu từ máy chủ…"
                            state.isOffline -> "Ngoại tuyến; chưa thể xác nhận dữ liệu trong ngày."
                            else -> "Chưa có bữa ăn nào được ghi cho ngày này."
                        },
                    )
                }
            } else {
                items(state.entries, key = FoodEntryDto::id) { entry ->
                    FoodEntryCard(
                        entry = entry,
                        onEdit = { onEvent(NutritionUiEvent.EditEntry(entry.id)) },
                        onDelete = { onEvent(NutritionUiEvent.RequestDelete(entry.id)) },
                    )
                }
            }
            if (state.canLoadMore) {
                item {
                    TextButton(
                        onClick = { onEvent(NutritionUiEvent.LoadMore) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.isLoadingMore,
                    ) {
                        Text(if (state.isLoadingMore) "Đang tải…" else "Tải thêm")
                    }
                }
            }
        }
    }

    state.draft?.let { draft ->
        FoodEntryDialog(
            draft = draft,
            editing = state.editingEntry != null,
            saving = state.isSaving,
            portionChangedNeedsCalorieReview = state.portionChangedNeedsCalorieReview,
            validationMessage = state.validationMessage ?: state.errorMessage,
            fieldErrorMessage = state.errorMessage,
            onChange = { onEvent(NutritionUiEvent.ChangeDraft(it)) },
            onDismiss = { onEvent(NutritionUiEvent.CloseEditor) },
            onSave = { onEvent(NutritionUiEvent.Save) },
        )
    }

    state.deleteTarget?.let {
        AlertDialog(
            onDismissRequest = { onEvent(NutritionUiEvent.CancelDelete) },
            title = { Text("Xóa nhật ký bữa ăn?") },
            text = { Text("Bản ghi sẽ được xóa mềm trên máy chủ.") },
            confirmButton = {
                TextButton(
                    enabled = !state.isSaving,
                    onClick = { onEvent(NutritionUiEvent.ConfirmDelete) },
                ) { Text(if (state.isSaving) "Đang xóa…" else "Xóa") }
            },
            dismissButton = {
                TextButton(onClick = { onEvent(NutritionUiEvent.CancelDelete) }) { Text("Hủy") }
            },
        )
    }
}

@Composable
private fun NutritionWeekStrip(
    today: LocalDate,
    selectedDate: LocalDate,
    onSelect: (LocalDate) -> Unit,
) {
    val weekScroll = androidx.compose.foundation.rememberScrollState()
    LaunchedEffect(today) { weekScroll.scrollTo(weekScroll.maxValue) }
    Row(Modifier.fillMaxWidth().horizontalScroll(weekScroll), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        (0L..6L).map { today.minusDays(6L - it) }.forEach { date ->
            val selected = date == selectedDate
            Surface(
                modifier = Modifier.width(if (androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.5f) 76.dp else 52.dp).heightIn(min = 64.dp).clickable { onSelect(date) },
                shape = RoundedCornerShape(16.dp),
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    Modifier.padding(vertical = 9.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.forLanguageTag("vi")),
                        fontSize = 10.sp,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        date.dayOfMonth.toString(),
                        fontWeight = FontWeight.Bold,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun FoodSummaryCard(state: NutritionUiState) {
    val largeText = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.5f
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (!largeText) Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(50.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.Restaurant,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(stringResource(R.string.polish_food_total), fontWeight = FontWeight.SemiBold)
                    Text(
                        state.summary?.let { stringResource(R.string.polish_food_energy, formatHealthNumber(it.totalCaloriesKcal)) }
                            ?: if (state.isLoading) "Đang tải từ máy chủ…" else "Chưa có tổng kết máy chủ",
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = if (largeText) Int.MAX_VALUE else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        state.summary?.let { "${it.entryCount} món đã ghi trong ngày" }
                            ?: "Chưa có tổng năng lượng trong ngày.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (largeText) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            state.summary?.let { summary ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    summary.meals.chunked(if (largeText) 1 else 2).forEach { row ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            row.forEach { meal ->
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                ) {
                                    Column(
                                        Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            mealTypeLabel(meal.mealType),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            stringResource(R.string.polish_food_meal_summary, formatHealthNumber(meal.caloriesKcal), meal.entryCount),
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = if (largeText) Int.MAX_VALUE else 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PendingSyncCard(count: Int, onRetry: () -> Unit) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Rounded.Sync, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(
                "$count bản ghi đang chờ đồng bộ",
                Modifier.weight(1f),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            TextButton(onClick = onRetry) { Text("Thử lại") }
        }
    }
}

@Composable
private fun FoodEntryCard(
    entry: FoodEntryDto,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val largeText = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.5f
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            if (largeText) {
                Text(entry.foodName, style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.polish_food_energy, formatHealthNumber(entry.caloriesKcal)),
                    style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.polish_food_when, mealTypeLabel(entry.mealType), formatFoodTime(entry.consumedAt)),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.Restaurant,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(entry.foodName, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        stringResource(R.string.polish_food_when, mealTypeLabel(entry.mealType), formatFoodTime(entry.consumedAt)),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    stringResource(R.string.polish_food_energy, formatHealthNumber(entry.caloriesKcal)),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
            }
            Text(
                stringResource(R.string.polish_food_portion, formatHealthNumber(entry.portion), unitLabel(entry.portionUnit)),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = onEdit) {
                    Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("Sửa")
                }
                TextButton(onClick = onDelete, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                    Icon(Icons.Rounded.DeleteOutline, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("Xóa")
                }
            }
        }
    }
}

@Composable
private fun EmptyNutritionCard(text: String) {
    com.healthtrackai.app.ui.components.HealthEmptyState(Icons.Rounded.Restaurant, stringResource(R.string.polish_food_empty), text)
}

@Composable
private fun MessageCard(message: String, isError: Boolean) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        ),
    ) {
        Text(
            message,
            Modifier.fillMaxWidth().padding(14.dp),
            color = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
            fontSize = 13.sp,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FoodEntryDialog(
    draft: FoodDraft,
    editing: Boolean,
    saving: Boolean,
    portionChangedNeedsCalorieReview: Boolean,
    validationMessage: String?,
    fieldErrorMessage: String?,
    onChange: (FoodDraft) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
) {
    var unitMenuOpen by remember { mutableStateOf(false) }
    val showValidation = validationMessage != null
    val nameError = showValidation && draft.foodName.trim().isEmpty()
    val portionVal = draft.portion.trim().replace(',', '.').toBigDecimalOrNull()
    val portionError = showValidation && (portionVal == null || portionVal <= BigDecimal.ZERO)
    val kcalVal = draft.caloriesKcal.trim().replace(',', '.').toBigDecimalOrNull()
    val kcalError = showValidation && (kcalVal == null || kcalVal < BigDecimal.ZERO)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    if (editing) "Sửa nhật ký bữa ăn" else "Ghi bữa ăn",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                OutlinedTextField(
                    value = draft.foodName,
                    onValueChange = { onChange(draft.copy(foodName = it)) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Tên món ăn") },
                    singleLine = true,
                    isError = nameError || fieldErrorMessage != null,
                    supportingText = if (nameError) {
                        { Text("Vui lòng nhập tên món ăn.") }
                    } else null,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                    OutlinedTextField(
                        value = draft.portion,
                        onValueChange = { onChange(draft.copy(portion = it)) },
                        modifier = Modifier.weight(1f),
                        label = { Text("Khẩu phần") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        isError = portionError || fieldErrorMessage != null,
                        supportingText = if (portionError) {
                            { Text("Nhập số lớn hơn 0.") }
                        } else null,
                    )
                    Box(Modifier.padding(top = 6.dp)) {
                        OutlinedButton(
                            onClick = { unitMenuOpen = true },
                            modifier = Modifier.heightIn(min = 52.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                        ) {
                            Text("${unitLabel(draft.portionUnit)} ▾")
                        }
                        DropdownMenu(expanded = unitMenuOpen, onDismissRequest = { unitMenuOpen = false }) {
                            unitChoices.forEach { (value, label) ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = {
                                        onChange(draft.copy(portionUnit = value))
                                        unitMenuOpen = false
                                    },
                                )
                            }
                        }
                    }
                }
                if (draft.portionUnit !in setOf("G", "ML", "SERVING")) {
                    Text(
                        "Vui lòng chọn lại đơn vị g, ml hoặc khẩu phần.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                OutlinedTextField(
                    value = draft.caloriesKcal,
                    onValueChange = { onChange(draft.copy(caloriesKcal = it)) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Tổng năng lượng của khẩu phần (kcal)") },
                    supportingText = {
                        Text(
                            when {
                                kcalError -> "Vui lòng nhập số kcal hợp lệ (≥ 0)."
                                portionChangedNeedsCalorieReview -> "Bạn vừa đổi khẩu phần; hãy kiểm tra lại tổng kcal."
                                else -> "Nhập tổng kcal của cả khẩu phần."
                            },
                        )
                    },
                    isError = kcalError || fieldErrorMessage != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                )
                Text("Bữa ăn", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    mealChoices.chunked(2).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { meal ->
                                FilterChip(
                                    selected = draft.mealType == meal.wireValue,
                                    onClick = { onChange(draft.copy(mealType = meal.wireValue)) },
                                    label = { Text(mealTypeLabel(meal.wireValue), maxLines = 1) },
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                )
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = draft.consumedAtLocal,
                    onValueChange = { onChange(draft.copy(consumedAtLocal = it)) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Thời điểm dùng") },
                    supportingText = { Text("Định dạng dd/MM/yyyy HH:mm") },
                    singleLine = true,
                    isError = fieldErrorMessage != null,
                )
                Spacer(Modifier.height(4.dp))
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                validationMessage?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        enabled = !saving,
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) { Text("Hủy") }
                    Button(
                        enabled = !saving,
                        onClick = onSave,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        Text(if (saving) "Đang lưu…" else "Lưu")
                    }
                }
            }
        }
    }
}

internal fun formatFoodDecimal(value: BigDecimal): String {
    val formatter = NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN")).apply {
        maximumFractionDigits = 2
        minimumFractionDigits = 0
        isGroupingUsed = true
    }
    return formatter.format(value)
}

private fun unitLabel(value: String): String =
    unitChoices.firstOrNull { it.first == value }?.second ?: value

private fun formatFoodTime(value: String): String = runCatching {
    Instant.parse(value)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("HH:mm · dd/MM", Locale.forLanguageTag("vi-VN")))
}.getOrDefault("Thời điểm chưa rõ")
