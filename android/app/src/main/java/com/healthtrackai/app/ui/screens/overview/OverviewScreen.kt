package com.healthtrackai.app.ui.screens.overview

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MedicalInformation
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.MonitorWeight
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.healthtrackai.app.core.presentation.FoundationFeature
import com.healthtrackai.app.core.presentation.availability
import com.healthtrackai.app.core.presentation.AnimatedCounter
import com.healthtrackai.app.core.presentation.animateFromZeroFloatAsState
import com.healthtrackai.app.core.presentation.bouncyClick
import com.healthtrackai.app.core.presentation.formatVietnameseInteger
import com.healthtrackai.app.ui.components.ConfettiCelebration
import com.healthtrackai.app.feature.healthdata.*
import kotlinx.serialization.json.*
import com.healthtrackai.app.feature.dashboard.DashboardUiEvent
import com.healthtrackai.app.feature.dashboard.DashboardUiState
import com.healthtrackai.app.feature.dashboard.BackendStatus
import com.healthtrackai.app.feature.bodymetrics.bodyMeasurementInput
import com.healthtrackai.app.feature.bodymetrics.bodyMeasurementNumber
import com.healthtrackai.app.feature.mood.moodTypeLabel
import com.healthtrackai.app.feature.nutrition.formatFoodDecimal
import com.healthtrackai.app.feature.reminders.RemindersUiEvent
import com.healthtrackai.app.feature.reminders.RemindersUiState
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch

private val Teal: Color
@Composable get() = MaterialTheme.colorScheme.primary
private val Ink: Color
@Composable get() = MaterialTheme.colorScheme.onSurface
private val Muted: Color
@Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

@Composable
private fun metricCardColor(light: Color, dark: Color): Color =
if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) dark else light

@Composable
private fun metricAccentColor(light: Color, dark: Color): Color =
if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) dark else light

private fun overviewSeries(state: HealthOverviewState, section: String, metric: String): JsonObject? {
    val group = state.result?.array("sections")?.mapNotNull { it as? JsonObject }?.find { it.text("section") == section }
    return group?.array("series")?.mapNotNull { it as? JsonObject }?.find { it.text("metric") == metric }
}
private fun overviewMetric(state: HealthOverviewState, section: String, metric: String): String? {
    return healthMetricSnapshot(state.result, section, metric)?.summary?.text("value")
}
private fun overviewEmpty(state: HealthOverviewState, section: String, metric: String): String {
    if (state.loading)return "Đang tải"
    if (state.error != null)return "Chưa tải được"
    val group = state.result?.array("sections")?.mapNotNull { it as? JsonObject }?.find { it.text("section") == section } ?: return "Chọn nguồn"
    return when (overviewSeries(state, section, metric)?.text("state") ?: group.text("state")) {
        "PARTIAL" -> "Chưa đủ dữ liệu"
        "CONFLICTED" -> "Cần đối chiếu dữ liệu"
        "SOURCE_UNAVAILABLE" -> "Nguồn chưa sẵn sàng"
        "LEGACY_UNSUPPORTED" -> "Dữ liệu chưa hỗ trợ"
        "OUTSIDE_RANGE" -> "Ngoài khoảng thời gian"
        else -> "Chưa có dữ liệu"
    }
}
private fun overviewPeriod(state: HealthOverviewState, section: String, metric: String): String? = state.result?.let {
    val updated = healthMetricSnapshot(it, section, metric)?.updatedAt
    if (updated != null) "Lần cập nhật gần nhất: ${observationTime(updated).substringBeforeLast(':')}"
    else "${it.text("startDate")} – ${it.text("endDate")}"
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun OverviewScreen(
    state: DashboardUiState,
    onEvent: (DashboardUiEvent) -> Unit,
    onNavigate: (FoundationFeature) -> Unit,
    modifier: Modifier = Modifier,
    reminderState: RemindersUiState? = null,
    onReminderEvent: ((RemindersUiEvent) -> Unit)? = null,
    healthState: HealthOverviewState = HealthOverviewState(loading = false),
    briefingState: com.healthtrackai.app.feature.aiassistant.AiUiState = com.healthtrackai.app.feature.aiassistant.AiUiState(),
    onBriefing: (Int) -> Unit = { },
    onOpenBriefing: () -> Unit = { },
) {
    var quickAddVisible by remember { mutableStateOf(false) }
    var weightDialogVisible by remember { mutableStateOf(false) }
    var heightInput by remember { mutableStateOf("") }
    var weightInput by remember { mutableStateOf("") }
    var weightInputError by remember { mutableStateOf(false) }
    var celebrationActive by remember { mutableStateOf(false) }
    var previousServerWaterTotal by remember { mutableStateOf<Long?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val hapticFeedback = LocalHapticFeedback.current
    val largeText = LocalDensity.current.fontScale >= 1.5f
    LaunchedEffect(reminderState?.waterSummary?.totalAmountMl, reminderState?.waterSummary?.targetAmountMl) {
        val total = reminderState?.waterSummary?.totalAmountMl
        val target = reminderState?.waterSummary?.targetAmountMl
        val previous = previousServerWaterTotal
        if (previous != null && target != null && previous < target && total != null && total >= target) {
            celebrationActive = true
            snackbarHostState.showSnackbar("Chúc mừng! Bạn đã đạt mục tiêu nước đã thiết lập.")
        }
        previousServerWaterTotal = total
    }
    LaunchedEffect(reminderState?.statusMessage, reminderState?.errorMessage) {
        val message = reminderState?.statusMessage ?: reminderState?.errorMessage
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message)
            onReminderEvent?.invoke(RemindersUiEvent.ClearMessage)
        }
    }
    val quickActions = listOfNotNull(
        QuickAction("Nhắc lịch", Icons.Rounded.Alarm, Teal) {
            hapticFeedback.performHapticFeedback(HapticFeedbackType.KeyboardTap)
            onNavigate(FoundationFeature.Reminders)
        },
        if (onReminderEvent != null) {
            QuickAction("+ Uống nước", Icons.Rounded.WaterDrop, com.healthtrackai.app.ui.theme.HealthPalette.NutritionAccent) {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.KeyboardTap)
                onReminderEvent(RemindersUiEvent.AddWater(250, LocalDate.now()))
            }
        } else {
            null
        },
        QuickAction("+ Ghi cân nặng", Icons.Rounded.MonitorWeight, Teal) {
            heightInput = bodyMeasurementInput(state.latestBodyMetric?.heightCm)
            weightInput = bodyMeasurementInput(state.latestBodyMetric?.weightKg)
            weightInputError = false
            weightDialogVisible = true
        },
        QuickAction("+ Ghi bữa ăn", Icons.Rounded.Restaurant, com.healthtrackai.app.ui.theme.HealthPalette.NutritionAccent) {
            onNavigate(FoundationFeature.Nutrition)
        },
        QuickAction("+ Ghi tâm trạng", Icons.Rounded.Mood, com.healthtrackai.app.ui.theme.HealthPalette.MoodAccent) {
            onNavigate(FoundationFeature.Mood)
        },
    )

    Box(modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Header(
                    backendStatus = state.backendStatus,
                    onQuickAdd = { quickAddVisible = true },
                    onRetry = { onEvent(DashboardUiEvent.Retry) },
                )
            }
            item {
                LatestMeasurementsSummary(healthState, state.latestBodyMetric, state.isLoadingBodyMetric, state.bodyMetricError) { onNavigate(FoundationFeature.BodyMetrics) }
            }
            item {
                com.healthtrackai.app.feature.aiassistant.HealthBriefingCard(briefingState, onBriefing, onOpenBriefing)
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MetricCard(
                            title = "Hoạt động",
                            value = overviewMetric(healthState, "ACTIVITY", "steps")?.let { "$it bước" } ?: overviewEmpty(healthState, "ACTIVITY", "steps"),
                            subtitle = overviewPeriod(healthState, "ACTIVITY", "steps"),
                            icon = Icons.AutoMirrored.Rounded.DirectionsRun,
                            background = metricCardColor(
                                com.healthtrackai.app.ui.theme.HealthPalette.ActivityBackground,
                                com.healthtrackai.app.ui.theme.HealthPalette.ActivityBackground
                            ),
                            accent = metricAccentColor(
                                com.healthtrackai.app.ui.theme.HealthPalette.ActivityAccent,
                                com.healthtrackai.app.ui.theme.HealthPalette.ActivityAccent
                            ),
                            progress = null,
                            modifier = Modifier.weight(1f),
                        ) { onNavigate(FoundationFeature.Activity) }
                        val moodValue = when {
                            state.isAuthenticated == false -> "Chưa đăng nhập"
                            state.todayMood != null -> {
                                if (state.todayMood.entryCount > 0) {
                                    state.todayMood.latestMood?.let(::moodTypeLabel) ?: "Không xác định"
                                } else {
                                    "Chưa ghi"
                                }
                            }
                            state.isLoadingMood -> "Đang tải…"
                            state.moodError != null -> "Chưa tải được"
                            else -> "Chưa ghi"
                        }
                        val moodSubtitle = when {
                            state.isAuthenticated == false -> "Đăng nhập để ghi tâm trạng"
                            state.todayMood != null && state.todayMood.entryCount > 0 ->
                            "${state.todayMood.entryCount} lần hôm nay"
                            state.todayMood != null -> "Chạm để ghi nhận"
                            else -> state.moodError
                        }
                        MetricCard(
                            title = "Tâm trạng",
                            value = moodValue,
                            subtitle = moodSubtitle,
                            icon = Icons.Rounded.Mood,
                            background = metricCardColor(
                                com.healthtrackai.app.ui.theme.HealthPalette.MoodBackground,
                                com.healthtrackai.app.ui.theme.HealthPalette.MoodBackground
                            ),
                            accent = metricAccentColor(com.healthtrackai.app.ui.theme.HealthPalette.MoodAccent, com.healthtrackai.app.ui.theme.HealthPalette.MoodAccent),
                            progress = null,
                            modifier = Modifier.weight(1f),
                        ) { onNavigate(FoundationFeature.Mood) }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val waterSummary = reminderState?.waterSummary
                        val waterProgress = waterSummary?.let { summary ->
                            val goal = summary.targetAmountMl
                            if (goal != null && goal > 0) (summary.totalAmountMl.toFloat() / goal).coerceIn(0f, 1f) else null
                        }
                        val waterSubtitle = waterSummary?.let { summary ->
                            val goal = summary.targetAmountMl
                            if (goal != null) {
                                "Nước: ${formatVietnameseInteger(summary.totalAmountMl.toInt())}/${formatVietnameseInteger(goal)} ml"
                            } else {
                                "Nước: ${formatVietnameseInteger(summary.totalAmountMl.toInt())} ml"
                            }
                        }
                        val nutritionValue = when {
                            state.isAuthenticated == false -> "Chưa đăng nhập"
                            state.foodSummary != null -> "${formatFoodDecimal(state.foodSummary.totalCaloriesKcal)} kcal"
                            state.isLoadingFoodSummary -> "Đang tải…"
                            state.foodSummaryError != null -> "Chưa tải được"
                            else -> "Chưa có dữ liệu"
                        }
                        val mealPart = state.foodSummary?.let { "${it.entryCount} bữa" }
                        val nutritionSubtitle = listOfNotNull(mealPart, waterSubtitle)
                        .joinToString(" · ")
                        .ifBlank { state.foodSummaryError }
                        MetricCard(
                            title = "Dinh dưỡng",
                            value = nutritionValue,
                            subtitle = nutritionSubtitle,
                            icon = Icons.Rounded.Restaurant,
                            background = metricCardColor(
                                com.healthtrackai.app.ui.theme.HealthPalette.NutritionBackground,
                                com.healthtrackai.app.ui.theme.HealthPalette.NutritionBackground
                            ),
                            accent = metricAccentColor(
                                com.healthtrackai.app.ui.theme.HealthPalette.NutritionAccent,
                                com.healthtrackai.app.ui.theme.HealthPalette.NutritionAccent
                            ),
                            progress = waterProgress,
                            modifier = Modifier.weight(1f),
                        ) { onNavigate(FoundationFeature.Nutrition) }
                        MetricCard(
                            title = "Giấc ngủ",
                            value = overviewMetric(healthState, "SLEEP", "elapsedMinutes")?.toDoubleOrNull()?.let { "${java.math.BigDecimal.valueOf(it/60).stripTrailingZeros().toPlainString()} giờ" } ?: overviewEmpty(healthState, "SLEEP", "elapsedMinutes"),
                            subtitle = overviewPeriod(healthState, "SLEEP", "elapsedMinutes"),
                            icon = Icons.Rounded.Bedtime,
                            background = metricCardColor(
                                com.healthtrackai.app.ui.theme.HealthPalette.SleepBackground,
                                com.healthtrackai.app.ui.theme.HealthPalette.SleepBackground
                            ),
                            accent = metricAccentColor(com.healthtrackai.app.ui.theme.HealthPalette.SleepAccent, com.healthtrackai.app.ui.theme.HealthPalette.SleepAccent),
                            progress = null,
                            modifier = Modifier.weight(1f),
                        ) { onNavigate(FoundationFeature.Sleep) }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Truy cập nhanh", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Ink)
                        Text("Thao tác và danh mục sức khỏe", fontSize = 12.sp, color = Muted)
                    }
                    TextButton(onClick = { onNavigate(FoundationFeature.Analytics) }) { Text("Phân tích") }
                }
            }
            item {
                HealthSelectionPanel(HEALTH_SECTIONS)
                healthState.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(end = 16.dp, top = 2.dp, bottom = 2.dp),
                ) {
                    items(
                        quickActions,
                        key = { it.label },
                    ) { action ->
                        QuickActionPill(action)
                    }
                }
            }
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        val bodyMetricSubtitle = state.latestBodyMetric?.let { metric ->
                            val weight = metric.weightKg?.let { "${bodyMeasurementNumber(it)} kg" }
                            val bmi = metric.bmi?.let { "BMI ${bodyMeasurementNumber(it)}" }
                            listOfNotNull(weight, bmi).joinToString(" · ").ifBlank { "Số đo bạn nhập gần nhất" }
                        } ?: if (state.isLoadingBodyMetric) {
                            "Đang tải số đo từ máy chủ..."
                        } else if (state.bodyMetricError != null) {
                            "Không tải được số đo từ máy chủ"
                        } else {
                            "Bạn chưa nhập số đo"
                        }
                        QuickAccessRow(
                            "Chỉ số cơ thể",
                            bodyMetricSubtitle,
                            Icons.Rounded.Straighten,
                            com.healthtrackai.app.ui.theme.HealthPalette.NutritionAccent,
                            com.healthtrackai.app.ui.theme.HealthPalette.NutritionBackground,
                            "Xem"
                        ) { onNavigate(FoundationFeature.BodyMetrics) }
                        DividerInset()
                        QuickAccessRow(
                            "Dấu hiệu sinh tồn",
                            FoundationFeature.Vitals.availability()?.status?.label.orEmpty(),
                            Icons.Rounded.FavoriteBorder,
                            com.healthtrackai.app.ui.theme.HealthPalette.ActivityAccent,
                            com.healthtrackai.app.ui.theme.HealthPalette.ActivityBackground,
                            "Xem"
                        ) { onNavigate(FoundationFeature.Vitals) }
                        DividerInset()
                        QuickAccessRow(
                            "Hồ sơ y tế",
                            FoundationFeature.MedicalRecords.availability()?.status?.label.orEmpty(),
                            Icons.Rounded.MedicalInformation,
                            com.healthtrackai.app.ui.theme.HealthPalette.Primary,
                            com.healthtrackai.app.ui.theme.HealthPalette.ThemePrimaryContainerLight,
                            "Xem"
                        ) { onNavigate(FoundationFeature.MedicalRecords) }
                        DividerInset()
                        QuickAccessRow(
                            "Health Connect",
                            FoundationFeature.HealthConnect.availability()?.status?.label.orEmpty(),
                            Icons.Rounded.HealthAndSafety,
                            com.healthtrackai.app.ui.theme.HealthPalette.Primary,
                            com.healthtrackai.app.ui.theme.HealthPalette.MoodBackground,
                            "Xem"
                        ) { onNavigate(FoundationFeature.HealthConnect) }
                    }
                }
            }
            item {
                Text(
                    "Dinh dưỡng, tâm trạng, nước uống và số đo cơ thể được đồng bộ từ máy chủ. Các mục chưa có API hiển thị trạng thái chưa khả dụng.",
                    Modifier.fillMaxWidth().padding(bottom = 4.dp),
                    fontSize = 11.sp,
                    color = Muted,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (celebrationActive) {
            ConfettiCelebration(active = true, onFinished = { celebrationActive = false })
        }
        SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp))
    }

    if (quickAddVisible) {
        ModalBottomSheet(
            onDismissRequest = { quickAddVisible = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Ghi nhanh sức khỏe", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text("Các thao tác bên dưới lưu dữ liệu lên máy chủ.", color = Muted)
                if (onReminderEvent != null) {
                    Button(
                        onClick = {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.KeyboardTap)
                            onReminderEvent(RemindersUiEvent.AddWater(250, LocalDate.now()))
                            quickAddVisible = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Teal,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Text("+250 ml nước")
                    }
                }
                Button(
                    onClick = {
                        quickAddVisible = false
                        heightInput = bodyMeasurementInput(state.latestBodyMetric?.heightCm)
                        weightInput = bodyMeasurementInput(state.latestBodyMetric?.weightKg)
                        weightInputError = false
                        weightDialogVisible = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = Ink,
                    ),
                ) {
                    Text("Ghi cân nặng")
                }
            }
        }
    }

    if (weightDialogVisible) {
        AlertDialog(
            onDismissRequest = { weightDialogVisible = false },
            title = { Text("Ghi cân nặng") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Nhập chiều cao và cân nặng để lưu số đo lên máy chủ.", color = Muted)
                    OutlinedTextField(
                        value = heightInput,
                        onValueChange = {
                            heightInput = it
                            weightInputError = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Chiều cao") },
                        suffix = { Text("cm") },
                        isError = weightInputError,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    OutlinedTextField(
                        value = weightInput,
                        onValueChange = {
                            weightInput = it
                            weightInputError = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Cân nặng") },
                        suffix = { Text("kg") },
                        isError = weightInputError,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    if (weightInputError) Text("Nhập chiều cao 80–250 cm và cân nặng 5–300 kg.", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !state.isSavingBodyMetric,
                    onClick = {
                        val parsedHeight = heightInput.replace(',', '.').toDoubleOrNull()
                        val parsedWeight = weightInput.replace(',', '.').toDoubleOrNull()
                        if (parsedHeight != null && parsedHeight in 80.0..250.0 &&
                            parsedWeight != null && parsedWeight in 5.0..300.0
                        ) {
                            onEvent(DashboardUiEvent.RecordBodyMetric(parsedHeight, parsedWeight))
                            weightDialogVisible = false
                        } else {
                            weightInputError = true
                        }
                    }
                ) { Text(if (state.isSavingBodyMetric) "Đang lưu…" else "Lưu") }
            },
            dismissButton = { TextButton(onClick = { weightDialogVisible = false }) { Text("Hủy") } },
        )
    }

}

@Composable
private fun Header(
    backendStatus: BackendStatus,
    onQuickAdd: () -> Unit,
    onRetry: () -> Unit,
) {
    val largeText = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.5f
    val connected = backendStatus == BackendStatus.CONNECTED
    val statusColor = if (connected) com.healthtrackai.app.ui.theme.HealthPalette.MoodAccent else com.healthtrackai.app.ui.theme.HealthPalette.Warning
    val statusLabel = when (backendStatus) {
        BackendStatus.CONNECTED -> "Máy chủ OK"
        BackendStatus.CHECKING -> "Đang kiểm tra"
        BackendStatus.UNAVAILABLE -> "Ngoại tuyến"
    }
    Column(verticalArrangement = Arrangement.spacedBy(if (largeText) 8.dp else 3.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            if (!largeText) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = androidx.compose.foundation.BorderStroke(1.5.dp, Teal),
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Person, null, tint = Teal, modifier = Modifier.size(20.dp)) }
                }
                Text("Chào bạn,", Modifier.weight(1f), fontSize = 12.sp, color = Muted, maxLines = 1)
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Rounded.CalendarToday, null, tint = Teal, modifier = Modifier.size(15.dp))
                    Text(
                        LocalDate.now().format(DateTimeFormatter.ofPattern("d 'thg' M", Locale.forLanguageTag("vi"))),
                        fontSize = 11.sp,
                        color = Ink,
                        maxLines = 1
                    )
                }
            }
            Surface(shape = CircleShape, color = Teal, modifier = Modifier.size(48.dp).bouncyClick(onClick = onQuickAdd)) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Add, "Ghi nhanh", tint = MaterialTheme.colorScheme.onPrimary) }
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "Sức khỏe mỗi ngày",
                Modifier.weight(1f),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = Ink,
                maxLines = if (largeText) 3 else 1,
                overflow = if (largeText) TextOverflow.Clip else TextOverflow.Ellipsis,
            )
            if (!largeText) Surface(
                modifier = Modifier
                .clickable(onClick = onRetry)
                .semantics {
                    role = Role.Button
                    contentDescription = statusLabel
                },
                shape = CircleShape,
                color = if (connected) com.healthtrackai.app.ui.theme.HealthPalette.MoodBackground else com.healthtrackai.app.ui.theme.HealthPalette.WarningContainer,
            ) {
                Row(
                    Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(statusColor))
                    Text(
                        statusLabel,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = statusColor,
                        maxLines = 1,
                    )
                }
            }
        }
        if (largeText) {
            Text(statusLabel, color = statusColor, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun AiInsightCard(largeText: Boolean, onAskAi: () -> Unit) {
    if (largeText) {
        Column(
            Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.surfaceVariant)))
            .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface.copy(.85f),
                    modifier = Modifier.size(48.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) { PulsingIcon(Icons.Rounded.AutoAwesome, Teal) }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Trợ lý HealthTrack AI",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        "Đã kết nối API",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Teal,
                    )
                }
            }
            Text(
                "Trợ lý AI trả lời theo chính sách và consent bạn chọn. Câu trả lời có thể chưa sẵn sàng khi dịch vụ AI bị giới hạn.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
            TextButton(onClick = onAskAi, modifier = Modifier.align(Alignment.End)) {
                Text("Chi tiết")
            }
        }
        return
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.surfaceVariant))).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface.copy(.85f),
                    modifier = Modifier.size(34.dp)
                ) { Box(contentAlignment = Alignment.Center) { PulsingIcon(Icons.Rounded.AutoAwesome, Teal) } }
                Text(
                    "Trợ lý HealthTrack AI",
                    Modifier.weight(1f),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface.copy(.85f)) {
                Text(
                    "Đã kết nối API",
                    Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    color = Teal,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Trợ lý AI trả lời theo chính sách và consent bạn chọn. Câu trả lời có thể chưa sẵn sàng khi dịch vụ AI bị giới hạn.",
                Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            TextButton(onClick = onAskAi) { Text("Chi tiết", maxLines = 1) }
        }
    }
}

@Composable
private fun MetricCard(
    title: String,
    value: String,
    subtitle: String?,
    icon: ImageVector,
    background: Color,
    accent: Color,
    progress: Float?,
    modifier: Modifier,
    badge: String? = null,
    animatedValue: Int? = null,
    onClick: () -> Unit,
) {
    Card(
        modifier = modifier.heightIn(min = 138.dp).bouncyClick(onClick),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = background),
        border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = .16f))
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Surface(shape = RoundedCornerShape(10.dp), color = accent.copy(alpha = .12f), modifier = Modifier.size(29.dp)) {
                    Box(contentAlignment = Alignment.Center) { Icon(icon, null, tint = accent, modifier = Modifier.size(18.dp)) }
                }
                Text(
                    title,
                    Modifier.weight(1f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Ink,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (animatedValue != null) {
                AnimatedCounter(
                    value = animatedValue,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = if (value.length > 7) 18.sp else 21.sp,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Text(
                    value,
                    fontSize = if (value.length > 7) 18.sp else 21.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (badge != null) {
                Surface(shape = CircleShape, color = accent.copy(alpha = .12f)) {
                    Text(
                        badge,
                        Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accent,
                        maxLines = 1
                    )
                }
            }
            if (subtitle != null) Text(
                subtitle,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (progress != null) {
                val animatedProgress by animateFromZeroFloatAsState(progress, label = "metric-progress-$title")
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                    color = accent,
                    trackColor = accent.copy(.14f)
                )
            }
        }
    }
}

@Composable
private fun QuickAccessRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    pastel: Color,
    actionLabel: String,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(shape = CircleShape, color = pastel, modifier = Modifier.size(38.dp)) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, null, tint = accent, modifier = Modifier.size(21.dp)) }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(subtitle, fontSize = 11.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.heightIn(min = 48.dp).clickable(onClick = onClick),
        ) {
            Text(
                actionLabel,
                Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                color = Teal,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun DividerInset() {
    HorizontalDivider(Modifier.padding(start = 62.dp), color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp)
}

private data class QuickAction(
    val label: String,
    val icon: ImageVector,
    val accent: Color,
    val onClick: () -> Unit,
)

@Composable
private fun QuickActionPill(action: QuickAction) {
    val hapticFeedback = LocalHapticFeedback.current
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.bouncyClick {
            hapticFeedback.performHapticFeedback(HapticFeedbackType.KeyboardTap)
            action.onClick()
        },
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(action.icon, contentDescription = null, tint = action.accent, modifier = Modifier.size(17.dp))
            Text(action.label, color = Ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
private fun PulsingIcon(icon: ImageVector, tint: Color) {
    val transition = rememberInfiniteTransition(label = "health-icon-pulse")
    val scale by transition.animateFloat(
        initialValue = 1f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "health-icon-pulse-scale",
    )
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(20.dp).graphicsLayer {
            scaleX = scale
            scaleY = scale
        },
    )
}
