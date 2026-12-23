package com.healthtrackai.app.feature.aiassistant

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AiAssistantWorkspace(state: AiUiState, vm: AiAssistantViewModel, onBack: (() -> Unit)? = null, onExpand: (() -> Unit)? = null, onMinimize: (() -> Unit)? = null) {
    var settings by remember { mutableStateOf(false) }
    var data by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    LaunchedEffect(state.messages.size, state.sending) {
        if (state.messages.isNotEmpty() && listState.layoutInfo.totalItemsCount > 0) listState.animateScrollToItem(listState.layoutInfo.totalItemsCount - 1)
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = if (onBack == null) 16.dp else 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            onBack?.let { IconButton(onClick = it) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Quay lại") } }
            Text("Trợ lý AI", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            IconButton(onClick = { settings = true }) { Icon(Icons.Rounded.Tune, "Tùy chọn trợ lý") }
            onExpand?.let { IconButton(onClick = it) { Icon(Icons.Rounded.OpenInFull, "Mở toàn màn hình") } }
            onMinimize?.let { IconButton(onClick = it) { Icon(Icons.Rounded.Remove, "Thu gọn chat AI") } }
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { if (state.mode == "GENERAL") settings = true else data = true }.padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(aiTaskTitle(state), style = MaterialTheme.typography.labelLarge)
                if (state.mode != "GENERAL" && state.preview != null) Text(aiPeriodLabel(state), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (state.mode != "GENERAL") Text("Dữ liệu", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        HorizontalDivider()
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState, contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (state.messages.isEmpty()) item {
                if (state.mode == "GENERAL") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Bạn muốn tìm hiểu điều gì hôm nay?",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "Chọn nhanh một câu hỏi gợi ý hoặc nhập câu hỏi của bạn bên dưới:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val starterPrompts = listOf(
                            "Tóm tắt sức khỏe 7 ngày gần đây của tôi",
                            "Gợi ý bữa tối nhẹ dưới 450 kcal",
                            "Làm sao để duy trì uống đủ nước mỗi ngày?",
                            "Gợi ý bài tập đi bộ nhẹ 20 phút tại nhà",
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            starterPrompts.forEach { suggestion ->
                                SuggestionChip(
                                    onClick = { vm.setPrompt(suggestion) },
                                    label = { Text(suggestion, style = MaterialTheme.typography.bodySmall) },
                                )
                            }
                        }
                    }
                } else if (state.preview == null) {
                    Text("Mở “Dữ liệu” để xem phạm vi trước khi gửi.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(state.messages, key = { it.id }) { AiChatMessageBubble(it) }
            if (state.loading || state.sending) item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text(if (state.sending) "Đang trả lời…" else "Đang kết nối…", style = MaterialTheme.typography.bodySmall)
                }
            }
            state.error?.let { error -> item { Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) } }
            if (!state.loading && state.options == null) item { TextButton(onClick = { vm.refresh() }) { Text("Kết nối lại") } }
        }
        HorizontalDivider()
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(value = state.prompt, onValueChange = vm::setPrompt, modifier = Modifier.weight(1f), enabled = !state.sending,
                    placeholder = { Text("Nhắn cho trợ lý…") }, maxLines = 2, shape = RoundedCornerShape(18.dp))
                FilledIconButton(onClick = { vm.send() }, enabled = state.canSend(), modifier = Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Rounded.Send, "Gửi tin nhắn AI") }
            }
            Text("AI có thể sai · Nội dung gửi tới dịch vụ AI", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (settings || data) AiAssistantOptions(state, vm, dataOnly = data, onDismiss = { settings = false; data = false })
}

@Composable
internal fun AiChatMessageBubble(message: AiChatMessage) {
    var expanded by remember(message.id) { mutableStateOf(false) }
    val collapsible = message.fromUser && message.text.length > 180
    Box(Modifier.fillMaxWidth(), contentAlignment = if (message.fromUser) Alignment.CenterEnd else Alignment.CenterStart) {
        Surface(modifier = Modifier.fillMaxWidth(if (message.fromUser) .9f else 1f), shape = RoundedCornerShape(16.dp),
            color = if (message.fromUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SelectionContainer { Text(message.text, maxLines = if (collapsible && !expanded) 3 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis) }
                if (collapsible) TextButton(onClick = { expanded = !expanded }, contentPadding = PaddingValues(horizontal = 0.dp)) { Text(if (expanded) "Thu gọn" else "Xem thêm") }
            }
        }
    }
}
