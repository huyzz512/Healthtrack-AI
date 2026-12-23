package com.healthtrackai.app.feature.activity

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.temporal.ChronoUnit

enum class EnergyLevel(val label: String) {
    LOW("Hơi mệt"),
    MEDIUM("Bình thường"),
    HIGH("Sung sức"),
}

data class GuidedWorkoutStep(
    val name: String,
    val cue: String,
    val durationSeconds: Int,
)

data class GuidedWorkoutPlan(
    val id: String,
    val title: String,
    val activityType: String,
    val durationMinutes: Int,
    val estimatedKcal: Double,
    val energy: EnergyLevel,
    val summary: String,
    val steps: List<GuidedWorkoutStep>,
)

val guidedWorkoutCatalog: List<GuidedWorkoutPlan> = listOf(
    GuidedWorkoutPlan(
        id = "office-neck-5m",
        title = "Giãn cổ vai gáy văn phòng (5 phút)",
        activityType = "YOGA",
        durationMinutes = 5,
        estimatedKcal = 18.0,
        energy = EnergyLevel.LOW,
        summary = "Không cần dụng cụ · giảm cứng cổ sau khi ngồi máy tính lâu.",
        steps = listOf(
            GuidedWorkoutStep("Xoay vai mở ngực", "Thả lỏng vai, xoay chậm 10 vòng ra sau và hít thở đều.", 90),
            GuidedWorkoutStep("Nghiêng cổ giãn cơ thang", "Nghiêng đầu nhẹ sang trái 45s rồi đổi sang phải 45s.", 90),
            GuidedWorkoutStep("Vươn tay duỗi cột sống", "Đan tay đẩy lên trần nhà, giữ lưng thẳng và thở chậm.", 120),
        ),
    ),
    GuidedWorkoutPlan(
        id = "after-meal-walk-10m",
        title = "Đi bộ nhẹ sau bữa ăn (10 phút)",
        activityType = "WALKING",
        durationMinutes = 10,
        estimatedKcal = 45.0,
        energy = EnergyLevel.MEDIUM,
        summary = "Hỗ trợ tiêu hóa và ổn định đường huyết sau ăn tinh bột.",
        steps = listOf(
            GuidedWorkoutStep("Khởi động nhịp bước chậm", "Đi bộ thoải mái, đánh tay tự nhiên, thả lỏng vai.", 180),
            GuidedWorkoutStep("Đi bộ đều nhịp", "Tăng nhịp vừa phải nhưng vẫn có thể trò chuyện thoải mái.", 300),
            GuidedWorkoutStep("Hạ nhịp & thở sâu", "Giảm tốc độ dần trong 2 phút cuối và hít thở bằng bụng.", 120),
        ),
    ),
    GuidedWorkoutPlan(
        id = "sleep-breath-10m",
        title = "Thở phục hồi 4-7-8 & giãn cơ (10 phút)",
        activityType = "YOGA",
        durationMinutes = 10,
        estimatedKcal = 25.0,
        energy = EnergyLevel.LOW,
        summary = "Phù hợp khi ngủ ít hoặc căng thẳng — giúp thư giãn hệ thần kinh.",
        steps = listOf(
            GuidedWorkoutStep("Hít thở 4-7-8", "Hít mũi 4 giây, giữ nhẹ 7 giây, thở ra chậm 8 giây.", 240),
            GuidedWorkoutStep("Tư thế em bé / giãn lưng", "Thả lỏng thắt lưng và cổ, tập trung vào nhịp thở.", 240),
            GuidedWorkoutStep("Thả lỏng toàn thân", "Nhắm mắt, thả lỏng từ vai xuống bàn chân.", 120),
        ),
    ),
    GuidedWorkoutPlan(
        id = "home-cardio-15m",
        title = "Vận động toàn thân tại chỗ (15 phút)",
        activityType = "STRENGTH_TRAINING",
        durationMinutes = 15,
        estimatedKcal = 95.0,
        energy = EnergyLevel.HIGH,
        summary = "Không cần dụng cụ · đốt năng lượng hiệu quả ngay tại nhà.",
        steps = listOf(
            GuidedWorkoutStep("Khởi động khớp & bước tại chỗ", "Xoay khớp cổ tay, cổ chân, nâng gối nhẹ.", 180),
            GuidedWorkoutStep("Squat + Đẩy tường / Chống đẩy", "Thực hiện chậm đúng tư thế, nghỉ 20s giữa hiệp.", 360),
            GuidedWorkoutStep("Nâng gối & Plank giữ thăng bằng", "Giữ siết cơ bụng, thở đều, không nín thở.", 240),
            GuidedWorkoutStep("Giãn cơ hạ nhiệt", "Giãn đùi trước, bắp chân và hít thở sâu.", 120),
        ),
    ),
)

fun recommendGuidedWorkout(energy: EnergyLevel, maxMinutes: Int): GuidedWorkoutPlan {
    val matchingEnergy = guidedWorkoutCatalog.filter { it.energy == energy && it.durationMinutes <= maxMinutes }
    if (matchingEnergy.isNotEmpty()) return matchingEnergy.maxBy { it.durationMinutes }
    val withinTime = guidedWorkoutCatalog.filter { it.durationMinutes <= maxMinutes }
    if (withinTime.isNotEmpty()) return withinTime.first()
    return guidedWorkoutCatalog.first()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GuidedWorkoutLauncherCard(
    saving: Boolean,
    onCompletedWorkout: (type: String, startedAt: String, durationMinutes: Int, note: String, kcal: Double) -> Unit,
    modifier: Modifier = Modifier,
    defaultExpanded: Boolean = false,
) {
    var selectedEnergy by remember { mutableStateOf(EnergyLevel.MEDIUM) }
    var selectedMinutes by remember { mutableIntStateOf(10) }
    var expanded by remember { mutableStateOf(defaultExpanded) }
    var activePlan by remember { mutableStateOf<GuidedWorkoutPlan?>(null) }

    val recommended = remember(selectedEnergy, selectedMinutes) {
        recommendGuidedWorkout(selectedEnergy, selectedMinutes)
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    if (selectedEnergy == EnergyLevel.LOW) Icons.Rounded.SelfImprovement else Icons.Rounded.FitnessCenter,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Tập nhanh theo sức hôm nay", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (!expanded) {
                        Text(
                            "${recommended.title} · ~${recommended.estimatedKcal.toInt()} kcal",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Thu gọn tập nhanh" else "Mở rộng tập nhanh",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (expanded) {
                Text("Chọn thời gian và thể trạng để bắt đầu.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(5, 10, 15).forEach { mins ->
                        FilterChip(
                            selected = selectedMinutes == mins,
                            onClick = { selectedMinutes = mins },
                            label = { Text("$mins phút") },
                        )
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    EnergyLevel.entries.forEach { level ->
                        FilterChip(
                            selected = selectedEnergy == level,
                            onClick = { selectedEnergy = level },
                            label = { Text(level.label, maxLines = 1) },
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(recommended.title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge)
                    Text("${recommended.summary} (~${recommended.estimatedKcal.toInt()} kcal)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Button(
                    onClick = { activePlan = recommended },
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Text("Bắt đầu tập", modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }

    activePlan?.let { plan ->
        GuidedWorkoutTimerDialog(
            plan = plan,
            onDismiss = { activePlan = null },
            onFinishAndLog = { elapsedMinutes ->
                val duration = elapsedMinutes.coerceAtLeast(1)
                val startedAt = Instant.now().minusSeconds(duration.toLong() * 60).truncatedTo(ChronoUnit.SECONDS).toString()
                val ratio = duration.toDouble() / plan.durationMinutes.coerceAtLeast(1)
                val kcal = (plan.estimatedKcal * ratio).coerceAtLeast(5.0)
                activePlan = null
                onCompletedWorkout(
                    plan.activityType,
                    startedAt,
                    duration,
                    "Hoàn thành bài tập hướng dẫn: ${plan.title}",
                    kcal,
                )
            },
        )
    }
}

@Composable
private fun GuidedWorkoutTimerDialog(
    plan: GuidedWorkoutPlan,
    onDismiss: () -> Unit,
    onFinishAndLog: (Int) -> Unit,
) {
    var stepIndex by remember(plan) { mutableIntStateOf(0) }
    var remainingSeconds by remember(plan, stepIndex) { mutableIntStateOf(plan.steps[stepIndex].durationSeconds) }
    var running by remember(plan) { mutableStateOf(true) }
    var totalElapsedSeconds by remember(plan) { mutableIntStateOf(0) }

    LaunchedEffect(running, stepIndex, remainingSeconds) {
        if (!running) return@LaunchedEffect
        if (remainingSeconds > 0) {
            delay(1000L)
            remainingSeconds -= 1
            totalElapsedSeconds += 1
        } else if (stepIndex < plan.steps.lastIndex) {
            stepIndex += 1
        } else {
            running = false
        }
    }

    val currentStep = plan.steps[stepIndex]
    val completed = stepIndex == plan.steps.lastIndex && remainingSeconds == 0
    val totalPlanned = plan.steps.sumOf { it.durationSeconds }.coerceAtLeast(1)
    val progress = (totalElapsedSeconds.toFloat() / totalPlanned).coerceIn(0f, 1f)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(plan.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Bước ${stepIndex + 1}/${plan.steps.size}: ${currentStep.name}", fontWeight = FontWeight.SemiBold)
                Text(currentStep.cue, style = MaterialTheme.typography.bodyMedium)
                val mm = remainingSeconds / 60
                val ss = remainingSeconds % 60
                Text(
                    text = if (completed) "Hoàn thành! Nhớ bù 250 ml nước nhé." else "%02d:%02d".format(mm, ss),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                if (!completed) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { running = !running }, modifier = Modifier.weight(1f)) {
                            Icon(if (running) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = null)
                            Text(if (running) "Tạm dừng" else "Tiếp tục", modifier = Modifier.padding(start = 4.dp))
                        }
                        if (stepIndex < plan.steps.lastIndex) {
                            TextButton(onClick = { stepIndex += 1 }) { Text("Bước tiếp") }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val loggedMinutes = ((totalElapsedSeconds + 59) / 60).coerceAtLeast(if (completed) plan.durationMinutes else 1)
                    onFinishAndLog(loggedMinutes)
                },
            ) {
                Text(if (completed) "Lưu buổi tập" else "Kết thúc & Lưu")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Đóng") }
        },
    )
}
