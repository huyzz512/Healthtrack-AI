package com.healthtrackai.app.feature.aiassistant

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.healthtrackai.app.feature.healthdata.HEALTH_SECTIONS
import com.healthtrackai.app.feature.healthdata.HealthSectionChoices
import com.healthtrackai.app.feature.healthdata.HealthSelectionPanel
import com.healthtrackai.app.feature.healthdata.SECTION_LABELS
import kotlinx.serialization.json.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter

internal fun aiTaskTitle(state: AiUiState): String = when (state.insight?.get("kind")?.jsonPrimitive?.content) {
    "BRIEFING" -> if (state.insightDays == 1) "Bản tin hôm nay" else "Bản tin 7 ngày gần nhất"
    "EXPLAIN" -> "Giải thích chỉ số"
    else -> when (state.mode) {
        "GENERAL" -> "Trò chuyện chung"
        "HEALTH_CONTEXT" -> "Hỏi về sức khỏe"
        else -> "Tóm tắt sức khỏe"
    }
}

internal fun aiPeriodLabel(state: AiUiState): String {
    val context = state.preview?.get("context")?.jsonObject
    val start = context?.get("startDate")?.jsonPrimitive?.content
    val end = context?.get("endDate")?.jsonPrimitive?.content
    fun date(value: String) = runCatching { LocalDate.parse(value).format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) }.getOrDefault(value)
    return if (start != null && end != null) "${date(start)} – ${date(end)}" else "Chưa xem trước dữ liệu"
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AiAssistantOptions(state: AiUiState, vm: AiAssistantViewModel, dataOnly: Boolean, onDismiss: () -> Unit) {
    var changeScope by remember { mutableStateOf(false) }
    var privacy by remember { mutableStateOf(false) }
    val consent = state.contextConsent
    val provider = state.options?.get("policies")?.jsonObject?.get("provider")?.jsonObject
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(
            Modifier.fillMaxWidth().heightIn(max = 620.dp),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (dataOnly) "Dữ liệu chia sẻ" else "Tùy chọn trợ lý",
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge
                    )
                    TextButton(onClick = onDismiss) { Text("Xong") }
                }
            }
            if (!dataOnly) item {
                Text("Chế độ trò chuyện", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("GENERAL" to "Trò chuyện", "HEALTH_CONTEXT" to "Hỏi sức khỏe", "PERSONAL_SUMMARY" to "Tóm tắt").forEach { (mode, label) ->
                        FilterChip(selected = state.mode == mode, onClick = { vm.setMode(mode) }, enabled = !state.sending, label = { Text(label) })
                    }
                }
            }
            if (state.mode != "GENERAL") {
                item {
                    Text(aiTaskTitle(state), style = MaterialTheme.typography.titleSmall)
                    TextButton(onClick = { changeScope = !changeScope }, enabled = !state.sending) { Text(if (changeScope) "Thu gọn phạm vi" else "Đổi nguồn và phạm vi") }
                    if (changeScope) {
                        HealthSelectionPanel(HEALTH_SECTIONS)
                        if (state.insight?.get("kind")?.jsonPrimitive?.content == "BRIEFING") Text("Khoảng ngày của bản tin luôn kết thúc hôm nay.", style = MaterialTheme.typography.bodySmall)
                        HealthSectionChoices(state.sections, vm::toggleSection, state.goals, state.goalIds, vm::toggleGoal)
                    }
                }
                item { AiDataControls(state, vm) }
            }
            if (!dataOnly) {
                item {
                    HorizontalDivider()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = state.useSavedHistory, onCheckedChange = vm::setHistory, enabled = !state.sending)
                        Text("Lưu cuộc trò chuyện", style = MaterialTheme.typography.bodyMedium)
                    }
                    if (state.useSavedHistory) {
                        Text(
                            state.options?.get("policies")?.jsonObject?.get("history")?.jsonObject?.get("description")?.jsonPrimitive?.content.orEmpty(),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = state.includePriorMessages, onCheckedChange = vm::setIncludeHistory, enabled = !state.sending)
                            Text("Chia sẻ tối đa 3 lượt trước cùng phạm vi", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                item {
                    TextButton(onClick = { privacy = !privacy }) { Text(if (privacy) "Thu gọn thông tin riêng tư" else "Quyền riêng tư và dịch vụ AI") }
                    if (privacy) {
                        Text(provider?.get("description")?.jsonPrimitive?.content.orEmpty(), style = MaterialTheme.typography.bodySmall)
                        Text("AI có thể sai và không thay thế tư vấn y tế.", style = MaterialTheme.typography.bodySmall)
                        if (consent?.get("effective")?.jsonPrimitive?.booleanOrNull == true) TextButton(onClick = { vm.revokeContextConsent() }, enabled = !state.sending) { Text("Thu hồi đồng ý dữ liệu sức khỏe") }
                        TextButton(onClick = { vm.refresh() }, enabled = !state.loading && !state.sending) { Text("Tải lại chính sách") }
                    }
                }
            }
            if (state.loading || state.sending) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            state.statusMessage?.let {
                item { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
            }
            state.error?.let {
                item { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}

@Composable
private fun AiDataControls(state: AiUiState, vm: AiAssistantViewModel) {
    val effective = state.hasContextConsent()
    var evidence by remember(state.preview) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Phạm vi: ${state.sections.joinToString { SECTION_LABELS[it] ?: it }.ifEmpty { "Chưa chọn nhóm dữ liệu" }}",
            style = MaterialTheme.typography.bodyMedium
        )
        if (state.insight != null && "BODY_METRICS" in state.sections) Row {
            Checkbox(
                checked = state.insight["includeCurrentBody"]?.jsonPrimitive?.booleanOrNull == true,
                onCheckedChange = vm::setIncludeCurrentBody,
                enabled = !state.sending
            )
            Text(
                "Dùng thêm số đo nhập tay gần nhất, kể cả ngoài khoảng ngày đang xem.",
                Modifier.weight(1f).padding(top = 10.dp),
                style = MaterialTheme.typography.bodySmall
            )
        }
        if (!effective) {
            Text(
                state.options?.get("policies")?.jsonObject?.get("provider")?.jsonObject?.get("description")?.jsonPrimitive?.content.orEmpty(),
                style = MaterialTheme.typography.bodySmall
            )
            Button(
                onClick = { vm.grantContextConsent(state.sections.toList()) },
                enabled = state.sections.isNotEmpty() && !state.loading && !state.sending && state.options != null
            ) { Text("Đồng ý chia sẻ các nhóm này") }
        } else {
            Text(aiPeriodLabel(state), style = MaterialTheme.typography.labelMedium)
            OutlinedButton(onClick = { vm.previewContext() }, enabled = !state.loading && !state.sending) { Text(if (state.preview == null) "Xem trước dữ liệu" else "Cập nhật bản xem trước") }
            state.preview?.let { preview ->
                TextButton(onClick = { evidence = !evidence }) { Text(if (evidence) "Thu gọn số liệu" else "Xem số liệu và nguồn") }
                if (evidence) InsightEvidence(preview)
                Text(
                    "Đã sẵn sàng. Đóng bảng này và bấm gửi trong chat.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
