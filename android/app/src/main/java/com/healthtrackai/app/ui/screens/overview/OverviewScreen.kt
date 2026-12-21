@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.healthtrackai.app.ui.screens.overview

import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.Spacer

import com.healthtrackai.app.feature.analytics.analyticsUnit

import com.healthtrackai.app.core.presentation.formatHealthNumber
import com.healthtrackai.app.core.presentation.formatHealthOneDecimal
import com.healthtrackai.app.core.presentation.formatHealthPercent

import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Sync

import androidx.compose.foundation.layout.width

import androidx.compose.foundation.layout.navigationBarsPadding

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.platform.LocalWindowInfo
import com.healthtrackai.app.ui.components.HealthSkeletonCard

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.healthtrackai.app.R
import com.healthtrackai.app.core.presentation.FoundationFeature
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
import com.healthtrackai.app.feature.dashboard.OverviewSummaryStatus
import com.healthtrackai.app.feature.dashboard.cardValue
import com.healthtrackai.app.feature.dashboard.cardSubtitle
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
    var sleepSourceDialogVisible by remember { mutableStateOf(false) }
    var weightDialogVisible by remember { mutableStateOf(false) }
    var heightInput by remember { mutableStateOf("") }
    var weightInput by remember { mutableStateOf("") }
    var weightInputError by remember { mutableStateOf(false) }
    var celebrationActive by remember { mutableStateOf(false) }
    var previousServerWaterTotal by remember { mutableStateOf<Long?>(null) }
    val waterGoalCelebration = stringResource(R.string.ui_overview_water_goal_celebration)
    val snackbarHostState = remember { SnackbarHostState() }
    val hapticFeedback = LocalHapticFeedback.current
    val largeText = LocalDensity.current.fontScale >= 1.3f
    val windowSize = LocalWindowInfo.current.containerSize
    val singleColumnMetrics = largeText || with(LocalDensity.current) { windowSize.width.toDp() < 360.dp }
    LaunchedEffect(reminderState?.waterSummary?.totalAmountMl, reminderState?.waterSummary?.targetAmountMl) {
        val total = reminderState?.waterSummary?.totalAmountMl
        val target = reminderState?.waterSummary?.targetAmountMl
        val previous = previousServerWaterTotal
        if (previous != null && target != null && previous < target && total != null && total >= target) {
            celebrationActive = true
            snackbarHostState.showSnackbar(waterGoalCelebration)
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
        QuickAction(stringResource(R.string.ui_overview_quick_reminders), Icons.Rounded.Alarm, Teal) {
            hapticFeedback.performHapticFeedback(HapticFeedbackType.KeyboardTap)
            onNavigate(FoundationFeature.Reminders)
        },
        if (onReminderEvent != null) {
            QuickAction(stringResource(R.string.ui_overview_quick_water), Icons.Rounded.WaterDrop, com.healthtrackai.app.ui.theme.HealthPalette.NutritionAccent) {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.KeyboardTap)
                onReminderEvent(RemindersUiEvent.AddWater(250, LocalDate.now()))
            }
        } else {
            null
        },
        QuickAction(stringResource(R.string.ui_overview_quick_weight), Icons.Rounded.MonitorWeight, Teal) {
            heightInput = bodyMeasurementInput(state.latestBodyMetric?.heightCm)
            weightInput = bodyMeasurementInput(state.latestBodyMetric?.weightKg)
            weightInputError = false
            weightDialogVisible = true
        },
        QuickAction(stringResource(R.string.ui_overview_quick_food), Icons.Rounded.Restaurant, com.healthtrackai.app.ui.theme.HealthPalette.NutritionAccent) {
            onNavigate(FoundationFeature.Nutrition)
        },
        QuickAction(stringResource(R.string.ui_overview_quick_mood), Icons.Rounded.Mood, com.healthtrackai.app.ui.theme.HealthPalette.MoodAccent) {
            onNavigate(FoundationFeature.Mood)
        },
    )

    Box(modifier.fillMaxSize()) {
        PullToRefreshBox(isRefreshing = state.backendStatus == BackendStatus.CHECKING || state.activityOverview.status == OverviewSummaryStatus.LOADING || state.sleepOverview.status == OverviewSummaryStatus.LOADING, onRefresh = { onEvent(DashboardUiEvent.Retry); onReminderEvent?.invoke(RemindersUiEvent.Refresh(LocalDate.now())) }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Header(
                    backendStatus = state.backendStatus,
                    accountName = state.accountName,
                    isAuthenticated = state.isAuthenticated != false,
                    onQuickAdd = { quickAddVisible = true },
                    onRetry = { onEvent(DashboardUiEvent.Retry) },
                )
            }
            val dailyBriefItems = buildDailyActionBrief(state, reminderState)
            if (dailyBriefItems.isNotEmpty()) {
                item(key = "daily-action-brief") {
                    DailyActionBriefCard(
                        items = dailyBriefItems,
                        isWaterSaving = reminderState?.isSaving == true,
                        onAddWater = onReminderEvent?.let { sendReminder ->
                            {
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.KeyboardTap)
                                sendReminder(RemindersUiEvent.AddWater(250, LocalDate.now()))
                            }
                        },
                        onNavigate = onNavigate,
                    )
                }
            }
            item {
                LatestMeasurementsSummary(
                    state = healthState,
                    bodyMetric = state.latestBodyMetric,
                    bodyLoading = state.isLoadingBodyMetric,
                    bodyError = state.bodyMetricError,
                    latestVital = state.latestVitalSign,
                    onOpenBody = { onNavigate(FoundationFeature.BodyMetrics) },
                )
            }
            item {
                com.healthtrackai.app.feature.aiassistant.HealthBriefingCard(briefingState, onBriefing, onOpenBriefing)
            }
            item {
                if (state.activityOverview.status == OverviewSummaryStatus.LOADING && state.sleepOverview.status == OverviewSummaryStatus.LOADING && state.foodSummary == null && state.todayMood == null) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { HealthSkeletonCard(); HealthSkeletonCard() }
                } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val moodValue = when {
                        state.isAuthenticated == false -> stringResource(R.string.overview_sign_in)
                        state.todayMood != null -> {
                            if (state.todayMood.entryCount > 0) {
                                state.todayMood.latestMood?.let(::moodTypeLabel) ?: stringResource(R.string.ui_overview_unknown)
                            } else {
                                stringResource(R.string.ui_overview_not_logged)
                            }
                        }
                        state.isLoadingMood -> stringResource(R.string.overview_loading)
                        state.moodError != null -> stringResource(R.string.overview_load_failed)
                        else -> stringResource(R.string.ui_overview_not_logged)
                    }
                    val moodSubtitle = when {
                        state.isAuthenticated == false -> stringResource(R.string.ui_overview_mood_sign_in)
                        state.todayMood != null && state.todayMood.entryCount > 0 ->
                            pluralStringResource(R.plurals.ui_overview_mood_entries, state.todayMood.entryCount, state.todayMood.entryCount)
                        state.todayMood != null -> stringResource(R.string.ui_overview_mood_log)
                        else -> state.moodError
                    }
                    val waterSummary = reminderState?.waterSummary
                    val waterProgress = waterSummary?.let { summary ->
                        val goal = summary.targetAmountMl
                        if (goal != null && goal > 0) (summary.totalAmountMl.toFloat() / goal).coerceIn(0f, 1f) else null
                    }
                    val waterSubtitle = waterSummary?.let { summary ->
                        val goal = summary.targetAmountMl
                        if (goal != null) {
                            stringResource(R.string.ui_overview_water_goal, formatVietnameseInteger(summary.totalAmountMl.toInt()), formatVietnameseInteger(goal))
                        } else {
                            stringResource(R.string.ui_overview_water_total, formatVietnameseInteger(summary.totalAmountMl.toInt()))
                        }
                    }
                    val nutritionValue = when {
                        state.isAuthenticated == false -> stringResource(R.string.overview_sign_in)
                        state.foodSummary != null -> "${formatHealthNumber(state.foodSummary.totalCaloriesKcal)} kcal"
                        state.isLoadingFoodSummary -> stringResource(R.string.overview_loading)
                        state.foodSummaryError != null -> stringResource(R.string.overview_load_failed)
                        else -> stringResource(R.string.analysis_no_data)
                    }
                    val mealPart = state.foodSummary?.let { pluralStringResource(R.plurals.ui_overview_meals, it.entryCount, it.entryCount) }
                    val nutritionSubtitle = listOfNotNull(mealPart, waterSubtitle)
                        .joinToString(" · ")
                        .ifBlank { state.foodSummaryError }

                    val activityCard: @Composable (Modifier) -> Unit = { cardMod ->
                        MetricCard(
                            title = stringResource(R.string.ui_overview_activity),
                            value = state.activityOverview.cardValue(),
                            subtitle = state.activityOverview.cardSubtitle(),
                            icon = Icons.AutoMirrored.Rounded.DirectionsRun,
                            background = metricCardColor(com.healthtrackai.app.ui.theme.HealthPalette.ActivityBackground, com.healthtrackai.app.ui.theme.HealthPalette.ActivityBackground),
                            accent = metricAccentColor(com.healthtrackai.app.ui.theme.HealthPalette.ActivityAccent, com.healthtrackai.app.ui.theme.HealthPalette.ActivityAccent),
                            progress = state.activityOverview.goalProgress?.fraction,
                            badge = state.activityOverview.goalProgress?.let { stringResource(R.string.polish_goal_badge, analyticsUnit(it.unit), formatHealthPercent(it.percent)) },
                            modifier = cardMod,
                        ) { onNavigate(FoundationFeature.Activity) }
                    }
                    val moodCard: @Composable (Modifier) -> Unit = { cardMod ->
                        MetricCard(
                            title = stringResource(R.string.analysis_mood),
                            value = moodValue,
                            subtitle = moodSubtitle,
                            icon = Icons.Rounded.Mood,
                            background = metricCardColor(
                                com.healthtrackai.app.ui.theme.HealthPalette.MoodBackground,
                                com.healthtrackai.app.ui.theme.HealthPalette.MoodBackground
                            ),
                            accent = metricAccentColor(com.healthtrackai.app.ui.theme.HealthPalette.MoodAccent, com.healthtrackai.app.ui.theme.HealthPalette.MoodAccent),
                            progress = null,
                            modifier = cardMod,
                        ) { onNavigate(FoundationFeature.Mood) }
                    }
                    val nutritionCard: @Composable (Modifier) -> Unit = { cardMod ->
                        MetricCard(
                            title = stringResource(R.string.analysis_nutrition),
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
                            modifier = cardMod,
                        ) { onNavigate(FoundationFeature.Nutrition) }
                    }
                    val sleepCard: @Composable (Modifier) -> Unit = { cardMod ->
                        MetricCard(
                            title = stringResource(R.string.analysis_sleep),
                            value = state.sleepOverview.cardValue(),
                            subtitle = state.sleepOverview.cardSubtitle(state.selectedSleepSource),
                            icon = Icons.Rounded.Bedtime,
                            background = metricCardColor(
                                com.healthtrackai.app.ui.theme.HealthPalette.SleepBackground,
                                com.healthtrackai.app.ui.theme.HealthPalette.SleepBackground
                            ),
                            accent = metricAccentColor(com.healthtrackai.app.ui.theme.HealthPalette.SleepAccent, com.healthtrackai.app.ui.theme.HealthPalette.SleepAccent),
                            progress = null,
                            modifier = cardMod,
                            onChooseSource = if (state.sleepSources.isNotEmpty()) ({ sleepSourceDialogVisible = true }) else null,
                        ) {
                            when (state.sleepOverview.status) {
                                OverviewSummaryStatus.SIGN_IN_REQUIRED -> onNavigate(FoundationFeature.Auth)
                                OverviewSummaryStatus.NOT_SYNCED -> onNavigate(FoundationFeature.HealthConnect)
                                OverviewSummaryStatus.CHOOSE_SOURCE -> sleepSourceDialogVisible = true
                                else -> onNavigate(FoundationFeature.Sleep)
                            }
                        }
                    }

                    if (singleColumnMetrics) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            activityCard(Modifier.fillMaxWidth())
                            moodCard(Modifier.fillMaxWidth())
                            nutritionCard(Modifier.fillMaxWidth())
                            sleepCard(Modifier.fillMaxWidth())
                        }
                    } else {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            activityCard(Modifier.weight(1f))
                            moodCard(Modifier.weight(1f))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            nutritionCard(Modifier.weight(1f))
                            sleepCard(Modifier.weight(1f))
                        }
                    }
                }
                }
            }
            item {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        stringResource(R.string.ui_overview_quick_access),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Ink,
                    )
                    TextButton(onClick = { onNavigate(FoundationFeature.Analytics) }) {
                        Text(stringResource(R.string.ui_overview_analytics))
                        Icon(Icons.Rounded.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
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
                val bodyMetricSubtitle = state.latestBodyMetric?.let { metric ->
                    val weight = metric.weightKg?.let { "${formatHealthOneDecimal(it)} kg" }
                    val bmi = metric.bmi?.let { "BMI ${formatHealthOneDecimal(it)}" }
                    listOfNotNull(weight, bmi).joinToString(" · ").ifBlank { "Đã cập nhật" }
                } ?: if (state.isLoadingBodyMetric) {
                    "Đang tải…"
                } else {
                    "Chưa có số đo"
                }
                val bentoItems = listOf(
                    BentoItem(
                        title = "Cơ thể",
                        subtitle = bodyMetricSubtitle,
                        icon = Icons.Rounded.Straighten,
                        accent = com.healthtrackai.app.ui.theme.HealthPalette.NutritionAccent,
                        pastel = com.healthtrackai.app.ui.theme.HealthPalette.NutritionBackground,
                        onClick = { onNavigate(FoundationFeature.BodyMetrics) },
                    ),
                    BentoItem(
                        title = "Sinh tồn",
                        subtitle = "Huyết áp, SpO₂",
                        icon = Icons.Rounded.FavoriteBorder,
                        accent = com.healthtrackai.app.ui.theme.HealthPalette.ActivityAccent,
                        pastel = com.healthtrackai.app.ui.theme.HealthPalette.ActivityBackground,
                        onClick = { onNavigate(FoundationFeature.Vitals) },
                    ),
                    BentoItem(
                        title = "Hồ sơ y tế",
                        subtitle = "Tài liệu khám",
                        icon = Icons.Rounded.MedicalInformation,
                        accent = com.healthtrackai.app.ui.theme.HealthPalette.Primary,
                        pastel = MaterialTheme.colorScheme.primaryContainer,
                        onClick = { onNavigate(FoundationFeature.MedicalRecords) },
                    ),
                    BentoItem(
                        title = "Health Connect",
                        subtitle = "Thiết bị đeo",
                        icon = Icons.Rounded.HealthAndSafety,
                        accent = com.healthtrackai.app.ui.theme.HealthPalette.MoodAccent,
                        pastel = com.healthtrackai.app.ui.theme.HealthPalette.MoodBackground,
                        onClick = { onNavigate(FoundationFeature.HealthConnect) },
                    ),
                )
                if (singleColumnMetrics) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        bentoItems.forEach { item ->
                            BentoAccessCard(item = item, modifier = Modifier.fillMaxWidth())
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        bentoItems.chunked(2).forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                rowItems.forEach { item ->
                                    BentoAccessCard(item = item, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
        }
        if (celebrationActive) {
            ConfettiCelebration(active = true, onFinished = { celebrationActive = false })
        }
        SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp))
    }

    if (sleepSourceDialogVisible) {
        AlertDialog(
            onDismissRequest = { sleepSourceDialogVisible = false },
            title = { Text(stringResource(R.string.overview_sleep_sources)) },
            text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.overview_sleep_range))
                state.sleepSources.forEach { source ->
                    TextButton(onClick = {
                        onEvent(DashboardUiEvent.SelectSleepSource(source))
                        sleepSourceDialogVisible = false
                    }, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth()) {
                            Text(source.sourceApp)
                            Text(stringResource(if (source.connectionStatus == "ACTIVE") R.string.overview_sleep_source_connected else R.string.overview_sleep_source_history), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            } },
            confirmButton = { TextButton(onClick = { sleepSourceDialogVisible = false }) { Text(stringResource(R.string.close)) } },
        )
    }
    if (quickAddVisible) {
        ModalBottomSheet(onDismissRequest = { quickAddVisible = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.ui_overview_quick_add), fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Ink)
                if (onReminderEvent != null) {
                    Button(
                        onClick = {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.KeyboardTap)
                            onReminderEvent(RemindersUiEvent.AddWater(250, LocalDate.now()))
                            quickAddVisible = false
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Teal,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Icon(Icons.Rounded.WaterDrop, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.ui_overview_add_water))
                    }
                }
                OutlinedButton(
                    onClick = {
                        quickAddVisible = false
                        heightInput = bodyMeasurementInput(state.latestBodyMetric?.heightCm)
                        weightInput = bodyMeasurementInput(state.latestBodyMetric?.weightKg)
                        weightInputError = false
                        weightDialogVisible = true
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.MonitorWeight, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.ui_overview_log_weight))
                }
                listOf(
                    Triple("Ghi bữa ăn", Icons.Rounded.Restaurant, FoundationFeature.Nutrition),
                    Triple("Ghi tâm trạng", Icons.Rounded.Mood, FoundationFeature.Mood),
                    Triple("Ghi dấu hiệu sinh tồn", Icons.Rounded.FavoriteBorder, FoundationFeature.Vitals),
                    Triple("Hoạt động & mục tiêu", Icons.AutoMirrored.Rounded.DirectionsRun, FoundationFeature.Activity),
                    Triple("Cảnh báo theo dõi", Icons.Rounded.NotificationsActive, FoundationFeature.SmartAlerts),
                ).forEach { (label, icon, feature) ->
                    OutlinedButton(onClick = { quickAddVisible = false; onNavigate(feature) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Icon(icon, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(label)
                    }
                }
            }
        }
    }

    if (weightDialogVisible) {
        AlertDialog(
            onDismissRequest = { weightDialogVisible = false },
            title = { Text(stringResource(R.string.ui_overview_log_weight)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.ui_overview_weight_description), color = Muted)
                    OutlinedTextField(
                        value = heightInput,
                        onValueChange = {
                            heightInput = it
                            weightInputError = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(stringResource(R.string.analysis_height)) },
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
                        label = { Text(stringResource(R.string.analysis_weight)) },
                        suffix = { Text("kg") },
                        isError = weightInputError,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    if (weightInputError) Text(stringResource(R.string.ui_overview_weight_invalid), color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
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
                ) { Text(if (state.isSavingBodyMetric) stringResource(R.string.ui_overview_saving) else stringResource(R.string.ui_overview_save)) }
            },
            dismissButton = { TextButton(onClick = { weightDialogVisible = false }) { Text(stringResource(R.string.smart_alerts_cancel)) } },
        )
    }

}

@Composable
private fun Header(
    backendStatus: BackendStatus,
    accountName: String?,
    isAuthenticated: Boolean,
    onQuickAdd: () -> Unit,
    onRetry: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Person, null, tint = Teal) }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    if (accountName.isNullOrBlank()) stringResource(R.string.ui_overview_greeting)
                    else stringResource(R.string.polish_greeting_name, accountName),
                    style = MaterialTheme.typography.titleSmall,
                    color = Ink,
                )
                Text(LocalDate.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.forLanguageTag("vi"))), style = MaterialTheme.typography.labelSmall, color = Muted)
            }
            if (isAuthenticated) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(48.dp).bouncyClick(onClick = onQuickAdd),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.Add,
                            stringResource(R.string.ui_overview_quick_add_action),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }
        }
        Text(stringResource(R.string.ui_overview_title), style = MaterialTheme.typography.headlineSmall, color = Ink)
        if (backendStatus == BackendStatus.UNAVAILABLE) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = com.healthtrackai.app.ui.theme.HealthPalette.WarningContainer,
                modifier = Modifier.fillMaxWidth().clickable(onClick = onRetry),
            ) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.CloudOff, null, tint = com.healthtrackai.app.ui.theme.HealthPalette.Warning, modifier = Modifier.size(18.dp))
                    Text(
                        "Đang ngoại tuyến · Chạm để thử kết nối lại",
                        style = MaterialTheme.typography.labelMedium,
                        color = com.healthtrackai.app.ui.theme.HealthPalette.Warning,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        } else if (backendStatus == BackendStatus.CHECKING) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.Sync, null, tint = Muted, modifier = Modifier.size(16.dp))
                Text(stringResource(R.string.ui_overview_server_checking), style = MaterialTheme.typography.labelMedium, color = Muted)
            }
        }
    }
}

@Composable
private fun AiInsightCard(largeText: Boolean, onAskAi: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.surfaceVariant))).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { PulsingIcon(Icons.Rounded.AutoAwesome, Teal) }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.ui_overview_ai_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text(stringResource(R.string.ui_overview_ai_status), style = MaterialTheme.typography.labelMedium, color = Teal)
            }
        }
        Text(stringResource(R.string.ui_overview_ai_description), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = onAskAi, modifier = (if (largeText) Modifier.fillMaxWidth() else Modifier.align(Alignment.End)).heightIn(min = 48.dp)) {
            Text(stringResource(R.string.ui_overview_details))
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
    onChooseSource: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val largeText = LocalDensity.current.fontScale >= 1.5f
    Card(
        modifier = modifier.heightIn(min = 112.dp).bouncyClick(onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = background),
        border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = .18f)),
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Surface(shape = RoundedCornerShape(10.dp), color = accent.copy(alpha = .12f), modifier = Modifier.size(29.dp)) { Box(contentAlignment = Alignment.Center) { Icon(icon, null, tint = accent, modifier = Modifier.size(18.dp)) } }
                Text(title, Modifier.weight(1f), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Ink, maxLines = if (largeText) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis)
            }
            if (animatedValue != null) {
                AnimatedCounter(
                    value = animatedValue,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = if (value.length > 7) 18.sp else 21.sp,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                    ),
                    maxLines = if (largeText) Int.MAX_VALUE else 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Text(value, fontSize = if (value.length > 7) 18.sp else 21.sp, fontWeight = FontWeight.Bold, color = accent, maxLines = if (largeText) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis)
            }
            if (badge != null) {
                Surface(shape = CircleShape, color = accent.copy(alpha = .12f)) {
                    Text(badge, Modifier.padding(horizontal = 8.dp, vertical = 3.dp), fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = accent)
                }
            }
            if (subtitle != null) Text(subtitle, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = if (largeText) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
            if (onChooseSource != null) TextButton(onClick = onChooseSource, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.overview_sleep_sources), style = MaterialTheme.typography.labelSmall) }
            if (progress != null) {
                val animatedProgress by animateFromZeroFloatAsState(progress, label = "metric-progress-$title")
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                    color = accent,
                    trackColor = accent.copy(.14f),
                    drawStopIndicator = {},
                )
            }
        }
    }
}

private data class BentoItem(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color,
    val pastel: Color,
    val onClick: () -> Unit,
)

@Composable
private fun BentoAccessCard(item: BentoItem, modifier: Modifier = Modifier) {
    val largeText = LocalDensity.current.fontScale >= 1.3f
    Card(
        onClick = item.onClick,
        modifier = modifier.heightIn(min = if (largeText) 88.dp else 112.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(shape = RoundedCornerShape(12.dp), color = item.pastel, modifier = Modifier.size(38.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(item.icon, contentDescription = null, tint = item.accent, modifier = Modifier.size(20.dp))
                    }
                }
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = Muted,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Ink,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                    maxLines = if (largeText) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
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
        modifier = Modifier.heightIn(min = 48.dp).bouncyClick {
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
