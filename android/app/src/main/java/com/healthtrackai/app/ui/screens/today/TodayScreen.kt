@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.healthtrackai.app.ui.screens.today

import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.healthtrackai.app.core.presentation.FoundationFeature
import com.healthtrackai.app.core.presentation.availability
import com.healthtrackai.app.core.presentation.formatVietnameseInteger
import com.healthtrackai.app.core.presentation.bouncyClick
import com.healthtrackai.app.feature.nutrition.FoodEntryDto
import com.healthtrackai.app.feature.nutrition.NutritionUiEvent
import com.healthtrackai.app.feature.nutrition.NutritionUiState
import com.healthtrackai.app.feature.nutrition.formatFoodDecimal
import com.healthtrackai.app.feature.nutrition.mealTypeLabel
import com.healthtrackai.app.feature.reminders.RemindersUiEvent
import com.healthtrackai.app.feature.reminders.RemindersUiState
import com.healthtrackai.app.feature.reminders.WaterIntakeDto
import com.healthtrackai.app.ui.components.ConfettiCelebration
import com.healthtrackai.app.ui.components.FeatureAvailabilityCard
import com.healthtrackai.app.ui.components.HealthScreenHeader
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.delay

private val Teal: Color
    @Composable get() = MaterialTheme.colorScheme.primary

private sealed interface TodayTimelineItem {
    val key: String
    val consumedAt: String

    data class Water(val intake: WaterIntakeDto) : TodayTimelineItem {
        override val key: String = "water:${intake.id}"
        override val consumedAt: String = intake.consumedAt
    }

    data class Food(val entry: FoodEntryDto) : TodayTimelineItem {
        override val key: String = "food:${entry.id}"
        override val consumedAt: String = entry.consumedAt
    }
}

@Composable
fun TodayScreen(
    reminderState: RemindersUiState,
    onReminderEvent: (RemindersUiEvent) -> Unit,
    nutritionState: NutritionUiState = NutritionUiState(),
    onNutritionEvent: (NutritionUiEvent) -> Unit = {},
    onOpenNutrition: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val todayState = produceState(initialValue = LocalDate.now()) {
        while (true) {
            delay(30_000)
            value = LocalDate.now()
        }
    }
    val today = todayState.value
    var selectedDateText by rememberSaveable { mutableStateOf(today.toString()) }
    var followsToday by rememberSaveable { mutableStateOf(true) }
    val selectedDate = if (followsToday) today else {
        runCatching { LocalDate.parse(selectedDateText) }.getOrDefault(today)
    }
    var weekOffset by rememberSaveable { mutableIntStateOf(0) }
    var celebrationActive by remember { mutableStateOf(false) }
    var previousWaterTotal by remember { mutableStateOf<Long?>(null) }
    var previousWaterDate by remember { mutableStateOf<LocalDate?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val hapticFeedback = LocalHapticFeedback.current
    val largeText = LocalDensity.current.fontScale >= 1.5f
    val waterTotal = reminderState.waterSummary?.totalAmountMl
    val waterGoal = reminderState.waterSummary?.targetAmountMl
    val timelineItems = remember(reminderState.waterIntakes, nutritionState.entries) {
        (reminderState.waterIntakes.map(TodayTimelineItem::Water) +
            nutritionState.entries.map(TodayTimelineItem::Food))
            .sortedByDescending { parseInstantOrEpoch(it.consumedAt) }
    }

    LaunchedEffect(selectedDate) {
        onReminderEvent(RemindersUiEvent.Refresh(selectedDate))
        onNutritionEvent(NutritionUiEvent.Refresh(selectedDate))
    }

    LaunchedEffect(selectedDate, waterTotal, waterGoal) {
        val previous = previousWaterTotal
        if (
            selectedDate == today &&
            previousWaterDate == selectedDate &&
            previous != null &&
            waterGoal != null &&
            previous < waterGoal &&
            waterTotal != null &&
            waterTotal >= waterGoal
        ) {
            celebrationActive = true
            snackbarHostState.showSnackbar("Đã đạt mục tiêu nước đã thiết lập.")
        }
        previousWaterTotal = waterTotal
        previousWaterDate = selectedDate
    }
    LaunchedEffect(reminderState.statusMessage, reminderState.errorMessage) {
        val message = reminderState.statusMessage ?: reminderState.errorMessage
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message)
            onReminderEvent(RemindersUiEvent.ClearMessage)
        }
    }

    Box(modifier.fillMaxSize()) {
        PullToRefreshBox(isRefreshing = reminderState.isLoading || nutritionState.isLoading, onRefresh = { onReminderEvent(RemindersUiEvent.Refresh(selectedDate)); onNutritionEvent(NutritionUiEvent.Refresh(selectedDate)) }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, top = 20.dp, end = 18.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                HealthScreenHeader("Hôm nay", "Nhật ký được đồng bộ từ máy chủ")
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    androidx.compose.material3.TextButton(
                        onClick = {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.KeyboardTap)
                            weekOffset -= 1
                        },
                        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Tuần trước" },
                    ) { Text(if (largeText) "‹" else "Tuần trước") }
                    androidx.compose.material3.TextButton(
                        onClick = {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.KeyboardTap)
                            weekOffset += 1
                        },
                        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Tuần sau" },
                    ) { Text(if (largeText) "›" else "Tuần sau") }
                }
                WeekCalendarStrip(
                    today = today,
                    weekOffset = weekOffset,
                    selectedDate = selectedDate,
                    onSelect = {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.KeyboardTap)
                        selectedDateText = it.toString()
                        followsToday = it == today
                    },
                )
            }
            item {
                Text(
                    selectedDate.format(
                        DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.forLanguageTag("vi")),
                    ).replaceFirstChar { it.uppercase() },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            item {
                NutritionAndWaterSummaryCard(
                    reminderState = reminderState,
                    nutritionState = nutritionState,
                    waterTotal = waterTotal,
                    waterGoal = waterGoal,
                    canAddWater = !selectedDate.isAfter(today),
                    onAddWater = {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.KeyboardTap)
                        onReminderEvent(RemindersUiEvent.AddWater(250, selectedDate))
                    },
                    onOpenNutrition = onOpenNutrition,
                )
            }
            FoundationFeature.Activity.availability()?.let { activityAvailability ->
                item { FeatureAvailabilityCard(activityAvailability) }
            }
            item {
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        "Dòng thời gian",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        "${timelineItems.size} bản ghi",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (timelineItems.isEmpty()) {
                item {
                    when {
                        reminderState.isLoading || nutritionState.isLoading ->
                            com.healthtrackai.app.ui.components.HealthSkeletonCard()
                        reminderState.isOffline || nutritionState.isOffline ->
                            com.healthtrackai.app.ui.components.HealthEmptyState(
                                title = "Chế độ ngoại tuyến",
                                description = "Chưa thể xác nhận nhật ký của ngày này. Các thao tác mới sẽ được xếp hàng đồng bộ khi có mạng.",
                                icon = Icons.Rounded.WaterDrop,
                            )
                        else ->
                            com.healthtrackai.app.ui.components.HealthEmptyState(
                                title = "Chưa có nhật ký trong ngày này",
                                description = "Thêm ly nước hoặc bữa ăn để bắt đầu theo dõi dòng thời gian hôm nay.",
                                icon = Icons.Rounded.Restaurant,
                                actionLabel = "Ghi bữa ăn",
                                onAction = onOpenNutrition,
                            )
                    }
                }
            } else {
                items(
                    items = timelineItems,
                    key = TodayTimelineItem::key,
                ) { timelineItem ->
                    when (timelineItem) {
                        is TodayTimelineItem.Water -> TimelineRow(
                            title = "Uống nước",
                            detail = "${formatWaterVolume(timelineItem.intake.amountMl.toLong())} ml · Đã ghi nhận",
                            time = formatIntakeTime(timelineItem.intake.consumedAt),
                            icon = Icons.Rounded.WaterDrop,
                            tint = Teal,
                        )
                        is TodayTimelineItem.Food -> TimelineRow(
                            title = timelineItem.entry.foodName,
                            detail = "${mealTypeLabel(timelineItem.entry.mealType)} · ${formatFoodDecimal(timelineItem.entry.caloriesKcal)} kcal",
                            time = formatIntakeTime(timelineItem.entry.consumedAt),
                            icon = Icons.Rounded.Restaurant,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            item {
                Text(
                    "Chỉ số không có dữ liệu máy chủ sẽ không được ước tính hoặc hiển thị dưới dạng số liệu thật.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 4.dp),
                    lineHeight = 18.sp,
                )
            }
        }
        }
        if (celebrationActive) {
            ConfettiCelebration(active = true, onFinished = { celebrationActive = false })
        }
        SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp))
    }
}

@Composable
private fun NutritionAndWaterSummaryCard(
    reminderState: RemindersUiState,
    nutritionState: NutritionUiState,
    waterTotal: Long?,
    waterGoal: Int?,
    canAddWater: Boolean,
    onAddWater: () -> Unit,
    onOpenNutrition: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Dinh dưỡng & Nước uống", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            TodaySummaryRow(
                icon = Icons.Rounded.WaterDrop,
                tint = com.healthtrackai.app.ui.theme.HealthPalette.NutritionAccent,
                title = "Nước uống",
                description = when {
                    waterTotal != null && waterGoal != null ->
                        "${formatWaterVolume(waterTotal)} / ${formatVietnameseInteger(waterGoal)} ml"
                    waterTotal != null -> "${formatWaterVolume(waterTotal)} ml · máy chủ"
                    reminderState.isLoading -> "Đang tải từ máy chủ…"
                    reminderState.isOffline -> "Ngoại tuyến · chưa xác nhận tổng"
                    else -> "Chưa tải tổng từ máy chủ"
                },
                actionLabel = if (canAddWater) "+250 ml" else "Không ghi ngày tương lai",
                onAction = onAddWater,
                enabled = !reminderState.isSaving && canAddWater,
            )
            if (waterTotal != null && waterGoal != null && waterGoal > 0) {
                val progress by androidx.compose.animation.core.animateFloatAsState(
                    targetValue = (waterTotal.toFloat() / waterGoal).coerceIn(0f, 1f),
                    animationSpec = androidx.compose.animation.core.tween(
                        durationMillis = 900,
                        easing = androidx.compose.animation.core.FastOutSlowInEasing,
                    ),
                    label = "today-water-progress",
                )
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape),
                    color = com.healthtrackai.app.ui.theme.HealthPalette.NutritionAccent,
                    trackColor = com.healthtrackai.app.ui.theme.HealthPalette.NutritionTrack,
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            TodaySummaryRow(
                icon = Icons.Rounded.Restaurant,
                tint = MaterialTheme.colorScheme.primary,
                title = "Năng lượng đã ghi",
                description = when {
                    nutritionState.summary != null ->
                        "${formatFoodDecimal(nutritionState.summary.totalCaloriesKcal)} kcal · ${nutritionState.summary.entryCount} bữa"
                    nutritionState.isLoading -> "Đang tải từ máy chủ…"
                    nutritionState.isOffline -> "Ngoại tuyến · chưa xác nhận tổng"
                    nutritionState.errorMessage != null -> nutritionState.errorMessage
                    else -> "Chưa tải tổng từ máy chủ"
                },
                descriptionColor = if (nutritionState.errorMessage != null && nutritionState.summary == null) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                actionLabel = "Ghi bữa ăn",
                onAction = onOpenNutrition,
            )
            Text(
                "Tổng nước và năng lượng hiển thị đúng theo dữ liệu đã ghi trên máy chủ cho ngày đang chọn.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 18.sp,
            )
        }
    }
}

@Composable
private fun TodaySummaryRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    title: String,
    description: String,
    actionLabel: String,
    onAction: () -> Unit,
    enabled: Boolean = true,
    descriptionColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val largeText = LocalDensity.current.fontScale >= 1.5f
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(description, style = MaterialTheme.typography.bodySmall, color = descriptionColor)
            }
            if (!largeText) {
                androidx.compose.material3.TextButton(onClick = onAction, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(actionLabel)
                }
            }
        }
        if (largeText) {
            androidx.compose.material3.TextButton(onClick = onAction, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun WeekCalendarStrip(
    today: LocalDate,
    weekOffset: Int,
    selectedDate: LocalDate,
    onSelect: (LocalDate) -> Unit,
) {
    val scrollState = rememberScrollState()
    val firstDate = today.minusDays(6L).plusDays(weekOffset * 7L)
    LaunchedEffect(selectedDate, firstDate, scrollState.maxValue) {
        val selectedIndex = java.time.temporal.ChronoUnit.DAYS.between(firstDate, selectedDate)
        if (selectedIndex in 0L..6L) {
            scrollState.scrollTo((scrollState.maxValue * selectedIndex / 6L).toInt())
        }
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(scrollState), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        (0L..6L).map { today.minusDays(6L).plusDays(weekOffset * 7L + it) }.forEach { date ->
            val selected = date == selectedDate
            androidx.compose.material3.Surface(
                modifier = Modifier.widthIn(min = 56.dp).heightIn(min = 48.dp).selectable(selected = selected, role = Role.Button, onClick = { onSelect(date) }),
                shape = RoundedCornerShape(18.dp),
                color = if (selected) Teal else MaterialTheme.colorScheme.surface,
                border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.forLanguageTag("vi")),
                        fontSize = 10.sp,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary.copy(.85f) else MaterialTheme.colorScheme.onSurfaceVariant,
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
private fun TimelineRow(
    title: String,
    detail: String,
    time: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        androidx.compose.material3.Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.size(38.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(time, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

    }
}

private fun parseInstantOrEpoch(value: String): Instant =
    runCatching { Instant.parse(value) }.getOrDefault(Instant.EPOCH)

private fun formatIntakeTime(consumedAt: String): String = try {
    Instant.parse(consumedAt)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("HH:mm"))
} catch (_: DateTimeParseException) {
    "—"
}

private fun formatWaterVolume(value: Long): String =
    java.text.NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(value)
