package com.healthtrackai.app.feature.nutrition

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.healthtrackai.app.core.network.contract.MealType
import com.healthtrackai.app.core.presentation.formatVietnameseInteger
import com.healthtrackai.app.feature.bodymetrics.BodyMetricDto
import com.healthtrackai.app.feature.healthprofile.HealthProfileDto
import java.math.BigDecimal
import java.time.LocalDate
import java.time.Period
import kotlin.math.roundToInt

data class DynamicCalorieBudget(
    val baseReferenceKcal: Int,
    val activityBonusKcal: Int,
    val totalBudgetKcal: Int,
    val consumedKcal: Int,
    val remainingKcal: Int,
    val isEstimatedFromBody: Boolean,
)

data class VietnameseMealSuggestion(
    val name: String,
    val caloriesKcal: Int,
    val proteinNote: String,
    val mealType: MealType,
    val tag: String,
)

data class SmartSwapAdvice(
    val originalFoodName: String,
    val originalKcal: Int,
    val swapSuggestion: String,
    val swapKcal: Int,
    val savedKcal: Int,
)

data class ParsedVoiceMeal(
    val foodName: String,
    val portion: String,
    val portionUnit: String,
    val caloriesKcal: String,
    val mealType: MealType,
)

/**
 * Estimates a reference daily calorie budget using Mifflin-St Jeor when height/weight exist,
 * plus an activity bonus from today's active minutes. Always marked as reference-only.
 */
fun calculateDynamicCalorieBudget(
    bodyMetric: BodyMetricDto?,
    healthProfile: HealthProfileDto?,
    consumedKcal: BigDecimal?,
    activeMinutesToday: BigDecimal? = null,
    today: LocalDate = LocalDate.now(),
): DynamicCalorieBudget? {
    val consumed = consumedKcal?.toDouble()?.roundToInt() ?: return null
    val weightKg = bodyMetric?.weightKg
    val heightCm = bodyMetric?.heightCm
    val ageYears = healthProfile?.birthDate
        ?.let { runCatching { Period.between(LocalDate.parse(it), today).years }.getOrNull() }
        ?.takeIf { it in 14..100 }
        ?: 28
    val sexOffset = when (healthProfile?.sex?.uppercase()) {
        "MALE" -> 5.0
        "FEMALE" -> -161.0
        else -> -78.0
    }
    val hasBody = weightKg != null && heightCm != null && weightKg in 25.0..250.0 && heightCm in 100.0..240.0
    val base = if (weightKg != null && heightCm != null && weightKg in 25.0..250.0 && heightCm in 100.0..240.0) {
        val bmr = 10.0 * weightKg + 6.25 * heightCm - 5.0 * ageYears + sexOffset
        (bmr * 1.375).roundToInt().coerceIn(1200, 3400)
    } else {
        1850
    }
    val bonus = ((activeMinutesToday?.toDouble() ?: 0.0) * 5.0).roundToInt().coerceIn(0, 1200)
    val total = base + bonus
    return DynamicCalorieBudget(
        baseReferenceKcal = base,
        activityBonusKcal = bonus,
        totalBudgetKcal = total,
        consumedKcal = consumed,
        remainingKcal = total - consumed,
        isEstimatedFromBody = hasBody,
    )
}

private val vietnameseMealCatalog = listOf(
    VietnameseMealSuggestion("Sữa chua không đường & 1 quả chuối", 180, "Nhẹ bụng · giàu kali", MealType.SNACK, "Bữa phụ nhẹ"),
    VietnameseMealSuggestion("Gỏi cuốn tôm thịt (3 cuốn, chấm tương vừa)", 260, "Giàu đạm · nhiều rau sống", MealType.DINNER, "Ít dầu mỡ"),
    VietnameseMealSuggestion("Salad ức gà luộc & 1 quả trứng", 290, "Đạm cao · dễ chuẩn bị", MealType.DINNER, "Giàu đạm"),
    VietnameseMealSuggestion("Phở gà ta (ít bánh phở, nhiều rau thơm)", 340, "Ấm bụng · cân bằng", MealType.BREAKFAST, "Món Việt quen"),
    VietnameseMealSuggestion("Bánh cuốn nhân thịt nấm (không chả mỡ)", 360, "Nhẹ năng lượng · dễ tiêu", MealType.BREAKFAST, "Bữa sáng gọn"),
    VietnameseMealSuggestion("Cơm gạo lứt cá hồi áp chảo & bông cải", 460, "Omega-3 · no lâu", MealType.LUNCH, "Cân bằng macro"),
    VietnameseMealSuggestion("Bún chả Hà Nội (ít bún, tăng rau sống)", 480, "Ngon miệng · kiểm soát tinh bột", MealType.LUNCH, "Món Việt quen"),
    VietnameseMealSuggestion("Cơm gà xé phay (ức gà, canh cải xanh)", 520, "Đủ đạm sau vận động", MealType.LUNCH, "Phục hồi cơ"),
)

fun suggestVietnameseMeals(remainingKcal: Int, limit: Int = 3): List<VietnameseMealSuggestion> {
    val target = remainingKcal.coerceIn(180, 650)
    val withinBudget = vietnameseMealCatalog.filter { it.caloriesKcal <= target + 40 }
    val source = if (withinBudget.size >= limit) withinBudget else vietnameseMealCatalog
    return source
        .sortedBy { kotlin.math.abs(it.caloriesKcal - target.coerceAtMost(460)) }
        .take(limit)
}

fun findSmartSwap(entries: List<FoodEntryDto>): SmartSwapAdvice? {
    val highCal = entries
        .filter { it.caloriesKcal.toDouble() >= 420.0 }
        .maxByOrNull { it.caloriesKcal }
        ?: return null
    val lower = highCal.foodName.lowercase()
    val kcal = highCal.caloriesKcal.toDouble().roundToInt()
    val (swapName, ratio) = when {
        "trà sữa" in lower || "tra sua" in lower -> "Trà ô long ít đường + trân châu trắng (hoặc không topping)" to 0.55
        "mì gói" in lower || "mi goi" in lower || "mì tôm" in lower -> "Phở gà ít bánh hoặc miến gà nhiều rau" to 0.65
        "gà rán" in lower || "ga ran" in lower || "chiên" in lower -> "Ức gà áp chảo / nướng mật ong + salad" to 0.62
        "cơm tấm" in lower || "com tam" in lower -> "Cơm tấm sườn nướng (bỏ mỡ hành/bì, thêm dưa leo)" to 0.70
        "bánh mì" in lower || "banh mi" in lower -> "Bánh mì trứng ốp la ít sốt + nhiều rau dưa" to 0.72
        kcal >= 600 -> "Giảm 1/3 khẩu phần tinh bột và tăng thêm rau xanh + đạm nạc" to 0.68
        else -> return null
    }
    val swapKcal = (kcal * ratio).roundToInt()
    val saved = (kcal - swapKcal).coerceAtLeast(80)
    return SmartSwapAdvice(
        originalFoodName = highCal.foodName,
        originalKcal = kcal,
        swapSuggestion = swapName,
        swapKcal = swapKcal,
        savedKcal = saved,
    )
}

/**
 * Parses natural Vietnamese voice input into a draft meal form for mandatory user review.
 * Example: "1 tô phở bò 450 calo" -> foodName="Phở bò", portion="1", unit="SERVING", calories="450".
 */
fun parseVoiceMealInput(spokenText: String, currentHour: Int = 12): ParsedVoiceMeal {
    val raw = spokenText.trim()
    val kcalRegex = Regex("(\\d+(?:[.,]\\d+)?)\\s*(?:kcal|calo|cal)", RegexOption.IGNORE_CASE)
    val kcalMatch = kcalRegex.find(raw)
    val explicitKcal = kcalMatch?.groupValues?.getOrNull(1)?.replace(',', '.')

    val lower = raw.lowercase()
    val inferredKcal = explicitKcal ?: when {
        "phở" in lower || "pho" in lower -> "420"
        "cơm tấm" in lower || "com tam" in lower -> "620"
        "bún bò" in lower || "bun bo" in lower -> "490"
        "bún chả" in lower || "bun cha" in lower -> "510"
        "bánh mì" in lower || "banh mi" in lower -> "390"
        "cà phê sữa" in lower || "ca phe sua" in lower -> "160"
        "trà sữa" in lower || "tra sua" in lower -> "380"
        "trứng" in lower || "trung" in lower -> "140"
        "gỏi cuốn" in lower || "goi cuon" in lower -> "240"
        "cơm" in lower || "com" in lower -> "450"
        else -> ""
    }

    val gramMatch = Regex("(\\d+(?:[.,]\\d+)?)\\s*(g|gam|ml)\\b", RegexOption.IGNORE_CASE).find(raw)
    val (portion, unit) = if (gramMatch != null) {
        val qty = gramMatch.groupValues[1].replace(',', '.')
        val u = if (gramMatch.groupValues[2].equals("ml", ignoreCase = true)) "ML" else "G"
        qty to u
    } else {
        val leadingQty = Regex("^(\\d+(?:[.,]\\d+)?)\\s+").find(raw)?.groupValues?.getOrNull(1)?.replace(',', '.')
        (leadingQty ?: "1") to "SERVING"
    }

    val mealType = when {
        "sáng" in lower || "sang" in lower -> MealType.BREAKFAST
        "trưa" in lower || "trua" in lower -> MealType.LUNCH
        "tối" in lower || "toi" in lower -> MealType.DINNER
        "phụ" in lower || "xế" in lower || "trà" in lower || "cà phê" in lower -> MealType.SNACK
        currentHour < 10 -> MealType.BREAKFAST
        currentHour < 14 -> MealType.LUNCH
        currentHour < 20 -> MealType.DINNER
        else -> MealType.SNACK
    }

    val cleanedName = raw
        .replace(kcalRegex, "")
        .replace(Regex("^(?:(?:sáng nay|trưa nay|tối nay|ăn|uống)\\s+)+", RegexOption.IGNORE_CASE), "")
        .replace(Regex("\\s+"), " ")
        .trim()
        .replaceFirstChar { it.uppercase() }
        .ifBlank { raw.take(80) }

    return ParsedVoiceMeal(
        foodName = cleanedName.take(120),
        portion = portion,
        portionUnit = unit,
        caloriesKcal = inferredKcal,
        mealType = mealType,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SmartNutritionAdvisorCard(
    consumedKcal: BigDecimal?,
    entries: List<FoodEntryDto>,
    isSaving: Boolean,
    onQuickAddSuggestion: (VietnameseMealSuggestion) -> Unit,
    modifier: Modifier = Modifier,
) {
    val budget = calculateDynamicCalorieBudget(
        bodyMetric = null,
        healthProfile = null,
        consumedKcal = consumedKcal ?: BigDecimal.ZERO,
    ) ?: return
    val suggestions = suggestVietnameseMeals(budget.remainingKcal)
    val swap = findSmartSwap(entries)
    val progress = (budget.consumedKcal.toFloat() / budget.totalBudgetKcal.coerceAtLeast(1)).coerceIn(0f, 1f)

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Gợi ý món Việt & Mức calo tham khảo", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Text(
                if (budget.remainingKcal >= 0) {
                    "Còn khoảng ${formatVietnameseInteger(budget.remainingKcal)} kcal so với mức tham khảo ${formatVietnameseInteger(budget.totalBudgetKcal)} kcal/ngày."
                } else {
                    "Đã vượt mức tham khảo khoảng ${formatVietnameseInteger(-budget.remainingKcal)} kcal — ưu tiên bữa nhẹ hoặc đi bộ 15 phút."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(999.dp)),
                color = if (budget.remainingKcal < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
            if (swap != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.SwapHoriz, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                        Column(Modifier.weight(1f)) {
                            Text("Gợi ý đổi món nhẹ hơn (~giảm ${swap.savedKcal} kcal)", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
                            Text("Thay cho ${swap.originalFoodName} (${swap.originalKcal} kcal): thử ${swap.swapSuggestion} (~${swap.swapKcal} kcal).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                        }
                    }
                }
            }
            Text("Gợi ý nhanh khớp mức calo còn lại (chạm để điền sẵn):", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                suggestions.forEach { meal ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(meal.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                                Text("~${meal.caloriesKcal} kcal · ${meal.proteinNote}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            FilledTonalButton(
                                onClick = { onQuickAddSuggestion(meal) },
                                enabled = !isSaving,
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text("Ghi")
                            }
                        }
                    }
                }
            }
        }
    }
}
