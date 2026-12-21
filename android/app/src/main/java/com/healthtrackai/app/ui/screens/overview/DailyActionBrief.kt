package com.healthtrackai.app.ui.screens.overview

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.MedicalInformation
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.healthtrackai.app.core.presentation.FoundationFeature
import com.healthtrackai.app.core.presentation.formatHealthNumber
import com.healthtrackai.app.core.presentation.formatVietnameseInteger
import com.healthtrackai.app.feature.dashboard.DashboardUiState
import com.healthtrackai.app.feature.dashboard.OverviewSummaryStatus
import com.healthtrackai.app.feature.reminders.RemindersUiState
import java.math.BigDecimal

enum class DailyActionKind {
    ADD_WATER_250,
    OPEN_ACTIVITY,
    OPEN_HEALTH_PROFILE,
    OPEN_MOOD,
    OPEN_NUTRITION,
    OPEN_REMINDERS,
    OPEN_AI_ASSISTANT,
}

data class DailyActionItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val ctaLabel: String,
    val kind: DailyActionKind,
    val isCompleteHighlight: Boolean = false,
)

/**
 * Synthesizes honest, real-time daily next actions strictly from server-loaded observations.
 * Never fabricates missing values or estimates when signed out or still loading.
 */
fun buildDailyActionBrief(
    state: DashboardUiState,
    reminderState: RemindersUiState?,
): List<DailyActionItem> {
    if (state.isAuthenticated != true) return emptyList()
    val items = mutableListOf<DailyActionItem>()

    val waterSummary = reminderState?.waterSummary
    val waterTarget = waterSummary?.targetAmountMl
    if (waterSummary != null && waterTarget != null && waterTarget > 0) {
        val remaining = waterTarget - waterSummary.totalAmountMl
        if (remaining > 0) {
            items += DailyActionItem(
                id = "water-gap",
                title = "Còn thiếu ${formatVietnameseInteger(remaining.toInt())} ml nước hôm nay",
                subtitle = "Đã uống ${formatVietnameseInteger(waterSummary.totalAmountMl.toInt())} / ${formatVietnameseInteger(waterTarget)} ml mục tiêu ngày",
                ctaLabel = "+250 ml",
                kind = DailyActionKind.ADD_WATER_250,
            )
        }
    }

    val goalProgress = state.activityOverview.goalProgress
    if (goalProgress != null && goalProgress.percent < BigDecimal("100")) {
        val roundedPct = goalProgress.percent.setScale(0, java.math.RoundingMode.HALF_UP).toInt()
        items += DailyActionItem(
            id = "activity-goal-gap",
            title = "Mục tiêu vận động đạt $roundedPct%",
            subtitle = "Ghi thêm buổi tập hoặc kiểm tra tiến độ hôm nay",
            ctaLabel = "Vận động",
            kind = DailyActionKind.OPEN_ACTIVITY,
        )
    } else if (state.activeGoalCount == 0 && state.activityOverview.status != OverviewSummaryStatus.LOADING) {
        items += DailyActionItem(
            id = "activity-goal-setup",
            title = "Chưa có mục tiêu vận động đang bật",
            subtitle = "Tạo mục tiêu ngày/tuần để theo dõi tiến độ thực tế",
            ctaLabel = "Tạo mục tiêu",
            kind = DailyActionKind.OPEN_ACTIVITY,
        )
    }

    val profile = state.healthProfile
    if (profile != null &&
        profile.bloodType.isNullOrBlank() &&
        profile.allergies.isEmpty() &&
        profile.currentMedications.isEmpty()
    ) {
        items += DailyActionItem(
            id = "medical-id-setup",
            title = "Hoàn thiện Thẻ Y tế Khẩn cấp",
            subtitle = "Lưu nhóm máu, dị ứng và thuốc đang dùng để sẵn sàng khi đi khám",
            ctaLabel = "Cập nhật",
            kind = DailyActionKind.OPEN_HEALTH_PROFILE,
        )
    }

    if (state.todayMood != null && state.todayMood.entryCount == 0) {
        items += DailyActionItem(
            id = "mood-checkin",
            title = "Chưa ghi tâm trạng hôm nay",
            subtitle = "Ghi nhận 1 chạm để theo dõi xu hướng cảm xúc theo tuần",
            ctaLabel = "Ghi ngay",
            kind = DailyActionKind.OPEN_MOOD,
        )
    }

    if (state.foodSummary != null && state.foodSummary.entryCount == 0) {
        items += DailyActionItem(
            id = "nutrition-checkin",
            title = "Chưa có bữa ăn nào hôm nay",
            subtitle = "Lưu bữa ăn giúp theo dõi tổng năng lượng chính xác",
            ctaLabel = "Ghi bữa ăn",
            kind = DailyActionKind.OPEN_NUTRITION,
        )
    } else if (state.foodSummary != null && state.foodSummary.entryCount > 0) {
        val calorieBudget = com.healthtrackai.app.feature.nutrition.calculateDynamicCalorieBudget(
            bodyMetric = state.latestBodyMetric,
            healthProfile = state.healthProfile,
            consumedKcal = state.foodSummary.totalCaloriesKcal,
            activeMinutesToday = state.activityOverview.minutes,
        )
        if (calorieBudget != null && calorieBudget.remainingKcal <= -200) {
            val over = -calorieBudget.remainingKcal
            items += DailyActionItem(
                id = "calorie-balance-loop",
                title = "Đã vượt ~${formatVietnameseInteger(over)} kcal mức tham khảo",
                subtitle = "Đi bộ nhẹ 10–15 phút hoặc chọn bữa tối nhẹ để cân bằng năng lượng",
                ctaLabel = "Tập nhẹ",
                kind = DailyActionKind.OPEN_ACTIVITY,
            )
        }
    }

    val activeReminders = reminderState?.reminders?.count { it.status == "ACTIVE" && !it.requiresReview } ?: 0
    if (items.isEmpty() && (waterSummary != null || state.foodSummary != null || state.todayMood != null)) {
        val summaryNote = if (activeReminders > 0) {
            "$activeReminders nhắc lịch đang hoạt động · Bạn có thể nhờ AI tổng kết tuần này"
        } else {
            "Dữ liệu hôm nay đã được cập nhật · Mở Trợ lý AI để xem góc nhìn tổng hợp"
        }
        items += DailyActionItem(
            id = "all-good",
            title = "Hôm nay bạn đang duy trì rất tốt!",
            subtitle = summaryNote,
            ctaLabel = "Hỏi AI",
            kind = DailyActionKind.OPEN_AI_ASSISTANT,
            isCompleteHighlight = true,
        )
    }

    return items.take(3)
}

@Composable
fun DailyActionBriefCard(
    items: List<DailyActionItem>,
    isWaterSaving: Boolean,
    onAddWater: (() -> Unit)?,
    onNavigate: (FoundationFeature) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val stackVertically = LocalDensity.current.fontScale >= 1.3f
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Hôm nay cần chú ý gì?",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Text(
                        text = "${items.size} gợi ý",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            items.forEachIndexed { index, item ->
                if (index > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                }
                val onAction: () -> Unit = {
                    when (item.kind) {
                        DailyActionKind.ADD_WATER_250 -> onAddWater?.invoke()
                        DailyActionKind.OPEN_ACTIVITY -> onNavigate(FoundationFeature.Activity)
                        DailyActionKind.OPEN_HEALTH_PROFILE -> onNavigate(FoundationFeature.HealthProfile)
                        DailyActionKind.OPEN_MOOD -> onNavigate(FoundationFeature.Mood)
                        DailyActionKind.OPEN_NUTRITION -> onNavigate(FoundationFeature.Nutrition)
                        DailyActionKind.OPEN_REMINDERS -> onNavigate(FoundationFeature.Reminders)
                        DailyActionKind.OPEN_AI_ASSISTANT -> onNavigate(FoundationFeature.AiAssistant)
                    }
                }
                val actionEnabled = item.kind != DailyActionKind.ADD_WATER_250 || (!isWaterSaving && onAddWater != null)
                val showChevron = item.kind != DailyActionKind.ADD_WATER_250
                if (stackVertically) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                imageVector = iconFor(item),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = item.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        FilledTonalButton(
                            onClick = onAction,
                            enabled = actionEnabled,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Text(
                                text = item.ctaLabel,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            if (showChevron) {
                                Icon(Icons.Rounded.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = iconFor(item),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = item.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        FilledTonalButton(
                            onClick = onAction,
                            enabled = actionEnabled,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(start = 12.dp, end = if (showChevron) 8.dp else 12.dp, top = 6.dp, bottom = 6.dp),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(
                                text = item.ctaLabel,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            if (showChevron) {
                                Icon(Icons.Rounded.ChevronRight, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun iconFor(item: DailyActionItem): ImageVector = when {
    item.isCompleteHighlight -> Icons.Rounded.CheckCircle
    item.kind == DailyActionKind.ADD_WATER_250 -> Icons.Rounded.WaterDrop
    item.kind == DailyActionKind.OPEN_ACTIVITY -> Icons.AutoMirrored.Rounded.DirectionsRun
    item.kind == DailyActionKind.OPEN_HEALTH_PROFILE -> Icons.Rounded.MedicalInformation
    item.kind == DailyActionKind.OPEN_MOOD -> Icons.Rounded.Mood
    item.kind == DailyActionKind.OPEN_NUTRITION -> Icons.Rounded.Restaurant
    item.kind == DailyActionKind.OPEN_REMINDERS -> Icons.Rounded.NotificationsActive
    else -> Icons.Rounded.AutoAwesome
}
