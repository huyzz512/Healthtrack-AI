package com.healthtrackai.app.ui.screens.today

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.healthtrackai.app.model.MockTimelineEntry
import com.healthtrackai.app.model.mockTimelineEntries
import com.healthtrackai.app.ui.components.HealthScreenHeader
import com.healthtrackai.app.ui.components.ConfettiCelebration
import com.healthtrackai.app.feature.reminders.RemindersUiEvent
import com.healthtrackai.app.feature.reminders.RemindersUiState
import java.time.Instant
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import com.healthtrackai.app.core.presentation.AnimatedCounter
import com.healthtrackai.app.core.presentation.animateFromZeroFloatAsState

private val Teal: Color
    @Composable get() = MaterialTheme.colorScheme.primary
private val Ink: Color
    @Composable get() = MaterialTheme.colorScheme.onSurface
private val Muted: Color
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

@Composable
fun TodayScreen(
    reminderState: RemindersUiState,
    onReminderEvent: (RemindersUiEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val today = remember { LocalDate.now() }
    var selectedDate by remember { mutableStateOf(today) }
    var celebrationActive by remember { mutableStateOf(false) }
    var previousWaterTotal by remember { mutableStateOf<Long?>(null) }
    var previousWaterDate by remember { mutableStateOf<LocalDate?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    val entries = remember { mutableStateListOf<MockTimelineEntry>().apply { addAll(mockTimelineEntries.filterNot { it.iconKey == "water" }) } }
    val snackbarHostState = remember { SnackbarHostState() }
    val dayValue = selectedDate.dayOfMonth
    val dailySteps = if (selectedDate == today) 6_420 else 4_200 + (dayValue * 173 % 3_800)
    val dailyCalories = if (selectedDate == today) 1_450 else 1_000 + (dayValue * 47 % 900)
    val hapticFeedback = LocalHapticFeedback.current
    val waterTotal = reminderState.waterSummary?.totalAmountMl
    val waterGoal = reminderState.waterSummary?.targetAmountMl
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
            snackbarHostState.showSnackbar("Chúc mừng! Bạn đã đạt mục tiêu nước đã thiết lập.")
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
    val animatedCaloriesProgress by animateFromZeroFloatAsState(
        targetValue = (dailyCalories / 2_000f).coerceIn(0f, 1f),
        animationKey = selectedDate,
        label = "today-calories-progress",
    )
    Box(modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, top = 20.dp, end = 18.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                HealthScreenHeader("Hôm nay", "Nhật ký và tiến độ trong ngày")
            }
            item {
                WeekCalendarStrip(today = today, selectedDate = selectedDate, onSelect = {
                    selectedDate = it
                    onReminderEvent(RemindersUiEvent.Refresh(it))
                })
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        selectedDate.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.forLanguageTag("vi"))).replaceFirstChar { it.uppercase() },
                        Modifier.weight(1f),
                        fontWeight = FontWeight.SemiBold,
                        color = Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                        Text("BƯỚC/CALO MẪU", Modifier.padding(horizontal = 10.dp, vertical = 5.dp), color = Teal, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            item {
                Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), elevation = CardDefaults.cardElevation(1.dp)) {
                    Column(
                        Modifier.fillMaxWidth().padding(PaddingValues(start = 18.dp, top = 18.dp, end = 18.dp, bottom = 28.dp)),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text("Mục tiêu hôm nay", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Ink)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Box(contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(
                                    progress = { animatedCaloriesProgress },
                                    modifier = Modifier.size(72.dp),
                                    color = Color(0xFF2563EB),
                                    trackColor = Color(0xFFDBEAFE),
                                    strokeWidth = 7.dp,
                                )
                                AnimatedCounter(
                                    value = dailyCalories * 100 / 2_000,
                                    suffix = "%",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF2563EB),
                                    ),
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text("Năng lượng", fontWeight = FontWeight.SemiBold, color = Ink)
                                AnimatedCounter(
                                    value = dailyCalories,
                                    suffix = " / 2.000 kcal",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, color = Muted),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    animationKey = selectedDate,
                                )
                            }
                        }
                        GoalProgressRow(
                            title = "Số bước",
                            currentValue = dailySteps,
                            suffix = " / 8.000 bước",
                            progress = (dailySteps / 8_000f).coerceIn(0f, 1f),
                            color = Color(0xFFE11D48),
                            animationKey = selectedDate,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Rounded.WaterDrop, null, tint = Color(0xFF2563EB), modifier = Modifier.size(22.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Nước uống", fontWeight = FontWeight.SemiBold, color = Ink)
                                if (waterTotal != null) {
                                    AnimatedCounter(
                                        value = waterTotal.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                                        suffix = if (waterGoal == null) " ml · máy chủ" else " / ${java.text.NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(waterGoal)} ml",
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, color = Muted),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                } else {
                                    Text(
                                        when {
                                            reminderState.isOffline -> "Ngoại tuyến · chưa xác nhận tổng"
                                            reminderState.isLoading -> "Đang tải từ máy chủ..."
                                            else -> "Chưa tải tổng từ máy chủ"
                                        },
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, color = Muted),
                                    )
                                }
                            }
                            TextButton(
                                onClick = {
                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.KeyboardTap)
                                    onReminderEvent(RemindersUiEvent.AddWater(250))
                                },
                                enabled = !reminderState.isSaving,
                            ) { Text("+250ml") }
                        }
                        if (waterTotal != null && waterGoal != null && waterGoal > 0) {
                            val actualProgress by animateFromZeroFloatAsState(
                                targetValue = (waterTotal.toFloat() / waterGoal).coerceIn(0f, 1f),
                                label = "today-server-water-progress",
                            )
                            LinearProgressIndicator(progress = { actualProgress }, modifier = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape), color = Color(0xFF2563EB), trackColor = Color(0xFFDBEAFE))
                        }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Dòng thời gian", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Ink)
                    Text("${entries.size + reminderState.waterIntakes.size} hoạt động", fontSize = 12.sp, color = Muted)
                }
            }
            items(entries, key = { it.id }) { entry -> TimelineRow(entry) }
            items(reminderState.waterIntakes, key = { "water-${it.id}" }) { intake ->
                TimelineRow(
                    MockTimelineEntry(
                        id = intake.id.hashCode().toLong(),
                        time = Instant.parse(intake.consumedAt).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")),
                        title = "Uống nước",
                        detail = "${java.text.NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(intake.amountMl)} ml · Đã ghi nhận",
                        iconKey = "water",
                    ),
                )
            }
            item { Text("Bước chân, calo và hoạt động là dữ liệu mẫu; nhật ký nước được đồng bộ từ máy chủ.", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(vertical = 4.dp)) }
        }
        ExtendedFloatingActionButton(
            onClick = { showAddDialog = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = 18.dp),
            containerColor = Teal,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
            text = { Text("Ghi nhận", maxLines = 1, fontWeight = FontWeight.SemiBold) },
        )
        if (celebrationActive) {
            ConfettiCelebration(active = true, onFinished = { celebrationActive = false })
        }
        SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp))
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Thêm vào nhật ký") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Chọn một bản ghi mẫu để thêm vào hôm nay.", color = Muted)
                    AddRecordButton("Chạy bộ · 20 phút", Icons.AutoMirrored.Rounded.DirectionsRun) {
                        entries.add(MockTimelineEntry(System.currentTimeMillis(), "${java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))}", "Chạy bộ", "20 phút · Bản ghi vừa thêm", "activity"))
                        showAddDialog = false
                    }
                    AddRecordButton("Bữa phụ · 180 kcal", Icons.Rounded.Restaurant) {
                        entries.add(MockTimelineEntry(System.currentTimeMillis(), "${java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))}", "Bữa phụ", "180 kcal · Bản ghi vừa thêm", "nutrition"))
                        showAddDialog = false
                    }
                    AddRecordButton("Uống nước · 250 ml", Icons.Rounded.WaterDrop) {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.KeyboardTap)
                        onReminderEvent(RemindersUiEvent.AddWater(250))
                        showAddDialog = false
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAddDialog = false }) { Text("Đóng") } },
        )
    }
}

@Composable
private fun WeekCalendarStrip(today: LocalDate, selectedDate: LocalDate, onSelect: (LocalDate) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        (0L..6L).map { today.minusDays(6L - it) }.forEach { date ->
            val selected = date == selectedDate
            Surface(
                modifier = Modifier.weight(1f).clickable { onSelect(date) },
                shape = RoundedCornerShape(18.dp),
                color = if (selected) Teal else MaterialTheme.colorScheme.surface,
                border = if (selected) null else androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(Modifier.padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.forLanguageTag("vi")).take(2), fontSize = 10.sp, color = if (selected) Color.White.copy(.85f) else Muted)
                    Text(date.dayOfMonth.toString(), fontWeight = FontWeight.Bold, color = if (selected) Color.White else Ink)
                }
            }
        }
    }
}

@Composable
private fun GoalProgressRow(
    title: String,
    currentValue: Int,
    suffix: String,
    progress: Float,
    color: Color,
    animationKey: Any,
) {
    val animatedProgress by animateFromZeroFloatAsState(
        targetValue = progress,
        animationKey = animationKey,
        label = "today-steps-progress",
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, fontWeight = FontWeight.SemiBold, color = Ink)
            AnimatedCounter(
                value = currentValue,
                suffix = suffix,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, color = Muted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                animationKey = animationKey,
            )
        }
        LinearProgressIndicator(progress = { animatedProgress }, modifier = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape), color = color, trackColor = color.copy(alpha = .12f))
    }
}

@Composable
private fun TimelineRow(entry: MockTimelineEntry) {
    val (icon, tint, background) = when (entry.iconKey) {
        "activity" -> Triple(Icons.AutoMirrored.Rounded.DirectionsRun, Color(0xFFE11D48), Color(0xFFFFF1F2))
        "nutrition" -> Triple(Icons.Rounded.Restaurant, Color(0xFF2563EB), Color(0xFFEFF6FF))
        else -> Triple(Icons.Rounded.WaterDrop, Color(0xFF0F766E), Color(0xFFCCFBF1))
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(shape = CircleShape, color = background, modifier = Modifier.size(40.dp)) { Box(contentAlignment = Alignment.Center) { Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp)) } }
            Spacer(Modifier.height(34.dp).padding(top = 2.dp).background(MaterialTheme.colorScheme.outlineVariant).size(width = 1.dp, height = 34.dp))
        }
        Card(Modifier.weight(1f), shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(entry.title, fontWeight = FontWeight.SemiBold, color = Ink)
                    Text(entry.detail, fontSize = 12.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Text(entry.time, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Teal)
            }
        }
    }
}

@Composable
private fun AddRecordButton(label: String, icon: ImageVector, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp)) {
        Icon(icon, null, modifier = Modifier.size(18.dp))
        Text("  $label", maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
