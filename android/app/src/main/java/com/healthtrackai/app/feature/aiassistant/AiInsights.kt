package com.healthtrackai.app.feature.aiassistant

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.healthtrackai.app.feature.healthdata.SECTION_LABELS
import com.healthtrackai.app.feature.analytics.analysisMetricLabels
import com.healthtrackai.app.feature.analytics.analysisNumber
import com.healthtrackai.app.feature.analytics.analysisUnit
import com.healthtrackai.app.feature.analytics.analysisTime
import com.healthtrackai.app.feature.analytics.analysisMood
import kotlinx.serialization.json.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HealthBriefingCard(state: AiUiState, onCreate: (Int) -> Unit, onOpen: () -> Unit) {
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Bản tin sức khỏe AI", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(state.briefingText ?: "Tóm tắt điểm nổi bật từ dữ liệu của bạn.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
            state.briefingAsOf?.let { Text("Dữ liệu lúc: ${analysisTime(it)}", style = MaterialTheme.typography.labelSmall) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { onCreate(1) }, enabled = !state.sending) { Text("Hôm nay") }
                TextButton(onClick = { onCreate(7) }, enabled = !state.sending) { Text("7 ngày gần nhất") }
                if(state.briefingText != null) TextButton(onClick = onOpen) { Text("Xem và hỏi thêm") }
            }
        }
    }
}

@Composable
internal fun InsightEvidence(preview: JsonObject) {
    val facts = preview["facts"]?.jsonObject ?: return
    Text("Số liệu dùng để giải thích", fontWeight = FontWeight.SemiBold)
    facts["currentBody"]?.takeIf { it is JsonObject }?.jsonObject?.let { body ->
        Text("Số đo nhập tay hiện tại · ${body["measuredAt"]?.jsonPrimitive?.content?.let(::analysisTime)}", style = MaterialTheme.typography.bodySmall)
        listOf("heightCm" to "Chiều cao (cm)", "weightKg" to "Cân nặng (kg)", "bmi" to "BMI").forEach { (key, label) ->
            Text("$label: ${body[key]?.jsonPrimitive?.contentOrNull?.let(::analysisNumber) ?: "Chưa có"}", style = MaterialTheme.typography.bodySmall)
        }
    }
    facts["sections"]?.jsonArray?.forEach { element ->
        val section = element.jsonObject
        Text(SECTION_LABELS[section["section"]?.jsonPrimitive?.content] ?: "Nhóm dữ liệu", style = MaterialTheme.typography.labelLarge)
        section["series"]?.jsonArray?.forEach { value ->
            val series = value.jsonObject; val summary = series["summary"]?.jsonObject
            val metric = series["metric"]?.jsonPrimitive?.content.orEmpty()
            val available = summary?.get("state")?.jsonPrimitive?.content == "AVAILABLE"
            val caption=when(series["aggregation"]?.jsonPrimitive?.content){"MEAN"->"Trung bình trong kỳ";"SUM","UNION"->"Tổng trong kỳ";"COUNT"->"Số lần trong kỳ";else->"Trong kỳ"}
            Text(caption,style=MaterialTheme.typography.labelSmall)
            val number = if(available && metric=="mood") summary?.get("latestMood")?.jsonPrimitive?.contentOrNull?.let(::analysisMood)
                else if(available) summary?.get("value")?.jsonPrimitive?.contentOrNull?.let(::analysisNumber) else null
            Text("${analysisMetricLabels[metric] ?: metric}: ${number ?: "Chưa đủ dữ liệu"} ${if(number != null && metric!="mood") analysisUnit(series["unit"]?.jsonPrimitive?.content) else ""} · ${if(series["sourceType"]?.jsonPrimitive?.content == "USER_INPUT") "Bạn tự ghi" else "Health Connect"}", style = MaterialTheme.typography.bodySmall)
            summary?.get("latestAt")?.jsonPrimitive?.contentOrNull?.let { Text("Quan sát gần nhất: ${analysisTime(it)}", style = MaterialTheme.typography.labelSmall) }
        }
    }
    facts["comparison"]?.jsonObject?.let { comparison ->
        Text(if(comparison["state"]?.jsonPrimitive?.content == "AVAILABLE") "Có số liệu so sánh kỳ trước đã tính trên máy chủ." else "Chưa so sánh kỳ trước: kỳ hiện tại chưa hoàn tất hoặc chưa đủ dữ liệu tương ứng.", style = MaterialTheme.typography.bodySmall)
    }
    preview["asOf"]?.jsonPrimitive?.contentOrNull?.let { Text("Tổng hợp lúc: ${analysisTime(it)}", style = MaterialTheme.typography.labelSmall) }
}
