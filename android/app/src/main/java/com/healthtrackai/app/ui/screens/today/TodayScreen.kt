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
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.healthtrackai.app.core.presentation.formatVietnameseInteger
import com.healthtrackai.app.feature.nutrition.FoodEntryDto
import com.healthtrackai.app.feature.nutrition.NutritionUiEvent
import com.healthtrackai.app.feature.nutrition.NutritionUiState
import com.healthtrackai.app.feature.nutrition.formatFoodDecimal
import com.healthtrackai.app.feature.nutrition.mealTypeLabel
import com.healthtrackai.app.feature.reminders.RemindersUiEvent
import com.healthtrackai.app.feature.reminders.RemindersUiState
import com.healthtrackai.app.feature.reminders.WaterIntakeDto
import com.healthtrackai.app.ui.components.ConfettiCelebration
import com.healthtrackai.app.ui.components.HealthScreenHeader
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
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
    modifier: Modifier = Modifier,
    nutritionState: NutritionUiState = NutritionUiState(),
    onNutritionEvent: (NutritionUiEvent) -> Unit = { },
    onOpenNutrition: (LocalDate) -> Unit = { },
    onOpenAnalytics: () -> Unit = { },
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
    var celebrationActive by remember { mutableStateOf(false) }
    var showTodayInfo by remember { mutableStateOf(false) }
    var previousWaterTotal by remember { mutableStateOf<Long?>(null) }
    var previousWaterDate by remember { mutableStateOf<LocalDate?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val hapticFeedback = LocalHapticFeedback.current
    val context = LocalContext.current
    val refresh = {
        onReminderEvent(RemindersUiEvent.Refresh(selectedDate))
        onNutritionEvent(NutritionUiEvent.Refresh(selectedDate))
    }
    val selectDate: (LocalDate) -> Unit = {
        selectedDateText = it.toString()
        followsToday = it == today
    }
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
        PullToRefreshBox(
            isRefreshing = (reminderState.isLoading || nutritionState.isLoading) && timelineItems.isNotEmpty(),
            onRefresh = { onReminderEvent(RemindersUiEvent.Refresh(selectedDate)); onNutritionEvent(NutritionUiEvent.Refresh(selectedDate)) },
            modifier = Modifier.fillMaxSize(),
        ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HealthScreenHeader(if (selectedDate == today) "Hôm nay" else "Nhật ký", "Nước uống và bữa ăn của bạn", Modifier.weight(1f))
                    IconButton(onClick = { showTodayInfo = true }) {
                        Icon(
                            Icons.Outlined.Info,
                            contentDescription = "Thông tin nhật ký",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(onClick = refresh, enabled = !reminderState.isLoading && !nutritionState.isLoading) { Icon(Icons.Rounded.Refresh, "Làm mới nhật ký") }
                }
            }
            item {
                OutlinedCard(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { selectDate(selectedDate.minusDays(1)) }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Ngày trước") }
                        TextButton(
                            onClick = {
                                android.app.DatePickerDialog(
                                    context,
                                    { _, year, month, day -> selectDate(LocalDate.of(year, month + 1, day)) },
                                    selectedDate.year,
                                    selectedDate.monthValue - 1,
                                    selectedDate.dayOfMonth
                                ).show()
                            },
                            modifier = Modifier.weight(1f).semantics { contentDescription = "Chọn ngày nhật ký" }
                        ) {
                            Icon(Icons.Rounded.CalendarMonth, null, Modifier.size(18.dp))
                            Text(
                                selectedDate.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")),
                                modifier = Modifier.padding(start = 8.dp),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        IconButton(onClick = { selectDate(selectedDate.plusDays(1)) }) { Icon(Icons.AutoMirrored.Rounded.ArrowForward, "Ngày sau") }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        selectedDate.format(
                            DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.forLanguageTag("vi")),
                        ).replaceFirstChar { it.uppercase() },
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    if (selectedDate != today) TextButton(onClick = { selectDate(today) }) { Text("Về hôm nay") }
                }
            }
            if (reminderState.isOffline || nutritionState.isOffline || reminderState.errorMessage != null || nutritionState.errorMessage != null) item {
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            if (reminderState.isOffline || nutritionState.isOffline) "Đang ngoại tuyến" else "Một số dữ liệu chưa cập nhật",
                            fontWeight = FontWeight.SemiBold
                        )
                        Text("Các bản ghi đang có vẫn được hiển thị. Kết nối lại để cập nhật nhật ký.", style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = refresh) { Text("Thử lại") }
                    }
                }
            }
            if (reminderState.pendingOperations + nutritionState.pendingCreates > 0) item {
                Text(
                    "Có bản ghi đang chờ đồng bộ. Tổng sẽ cập nhật khi máy chủ xác nhận.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (selectedDate.isAfter(today)) item {
                Text(
                    "Bạn đang xem ngày tương lai. Hãy chọn hôm nay hoặc một ngày trước đó để ghi nhật ký.",
                    style = MaterialTheme.typography.bodyMedium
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
                    onOpenNutrition = { onOpenNutrition(selectedDate) },
                    canAddFood = !selectedDate.isAfter(today),
                )
            }
            item {
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        "Nhật ký trong ngày",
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
                                actionLabel = if (!selectedDate.isAfter(today)) "Ghi bữa ăn" else null,
                                onAction = if (!selectedDate.isAfter(today)) ({ onOpenNutrition(selectedDate) }) else null,
                            )
                    }
                }
            } else {
                item(key = "today-timeline-card") {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(Modifier.fillMaxWidth()) {
                            timelineItems.forEachIndexed { index, timelineItem ->
                                if (index > 0) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 66.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                    )
                                }
                                Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
                                    when (timelineItem) {
                                        is TodayTimelineItem.Water -> TimelineRow(
                                            title = "Uống nước",
                                            detail = "${formatWaterVolume(timelineItem.intake.amountMl.toLong())} ml",
                                            time = formatIntakeTime(timelineItem.intake.consumedAt),
                                            icon = Icons.Rounded.WaterDrop,
                                            tint = com.healthtrackai.app.ui.theme.HealthPalette.NutritionAccent,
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
                        }
                    }
                }
            }
            item {
                OutlinedCard(
                    onClick = onOpenAnalytics,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Insights, null, tint = Teal)
                        Column(Modifier.weight(1f)) {
                            Text("Phân tích", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Xem biểu đồ và xu hướng theo khoảng ngày.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, "Mở phân tích")
                    }
                }
            }
        }
        }
        if (showTodayInfo) {
            AlertDialog(
                onDismissRequest = { showTodayInfo = false },
                title = { Text("Nhật ký hôm nay") },
                text = {
                    Text(
                        "Tổng năng lượng được tính từ những món bạn đã ghi nhận trong ngày, chưa bao gồm các bữa chưa nhập. Thao tác khi mất mạng sẽ tự đồng bộ khi có kết nối.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                confirmButton = { TextButton(onClick = { showTodayInfo = false }) { Text("Đã hiểu") } },
            )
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
    canAddFood: Boolean,
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Tổng quan trong ngày", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    Icons.Rounded.WaterDrop,
                    contentDescription = null,
                    tint = com.healthtrackai.app.ui.theme.HealthPalette.NutritionAccent,
                    modifier = Modifier.size(22.dp)
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Nước uống", fontWeight = FontWeight.SemiBold)
                    Text(
                        when {
                            waterTotal != null && waterGoal != null ->
                            "${formatWaterVolume(waterTotal)} / ${formatVietnameseInteger(waterGoal)} ml"
                            waterTotal != null -> "${formatWaterVolume(waterTotal)} ml"
                            reminderState.isLoading -> "Đang cập nhật…"
                            reminderState.isOffline -> "Chưa có tổng đã xác nhận"
                            else -> "Chưa có tổng nước uống"
                        },
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                androidx.compose.material3.TextButton(
                    onClick = onAddWater,
                    enabled = !reminderState.isSaving && canAddWater,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("+250 ml")
                }
            }
            if (waterTotal != null && waterGoal != null && waterGoal > 0) {
                val progress by androidx.compose.animation.core.animateFloatAsState(
                    targetValue = (waterTotal.toFloat() / waterGoal).coerceIn(0f, 1f),
                    animationSpec = androidx.compose.animation.core.tween(
                        durationMillis = 300,
                        easing = androidx.compose.animation.core.FastOutSlowInEasing,
                    ),
                    label = "today-water-progress",
                )
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape),
                    color = com.healthtrackai.app.ui.theme.HealthPalette.NutritionAccent,
                    trackColor = com.healthtrackai.app.ui.theme.HealthPalette.NutritionTrack,
                    drawStopIndicator = {},
                )
                val pct = ((waterTotal * 100L) / waterGoal).coerceIn(0L, 100L)
                Text(
                    if (waterTotal >= waterGoal) "Đã đạt mục tiêu nước (100%)" else "Đạt $pct% · Còn ${formatWaterVolume(waterGoal.toLong() - waterTotal)} ml",
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    Icons.Rounded.Restaurant,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Bữa ăn", fontWeight = FontWeight.SemiBold)
                    Text(
                        when {
                            nutritionState.summary != null ->
                            "${formatFoodDecimal(nutritionState.summary.totalCaloriesKcal)} kcal"
                            nutritionState.isLoading -> "Đang cập nhật…"
                            nutritionState.isOffline -> "Chưa có tổng đã xác nhận"
                            nutritionState.errorMessage != null -> nutritionState.errorMessage
                            else -> "Chưa ghi bữa ăn"
                        },
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = if (nutritionState.errorMessage != null && nutritionState.summary == null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    nutritionState.summary?.let {
                        Text(
                            "${it.entryCount} món đã ghi",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                androidx.compose.material3.TextButton(
                    onClick = onOpenNutrition,
                    enabled = canAddFood,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Ghi bữa ăn")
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
