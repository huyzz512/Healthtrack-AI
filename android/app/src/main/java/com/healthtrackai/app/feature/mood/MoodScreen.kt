package com.healthtrackai.app.feature.mood

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.healthtrackai.app.core.network.contract.MoodType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private data class MoodOption(
    val type: MoodType,
    val label: String,
    val emoji: String,
)

private val moodOptions = listOf(
    MoodOption(MoodType.HAPPY, "Vui vẻ", "😊"),
    MoodOption(MoodType.NORMAL, "Bình thường", "😌"),
    MoodOption(MoodType.SAD, "Buồn bã", "😔"),
    MoodOption(MoodType.STRESSED, "Căng thẳng", "😣"),
    MoodOption(MoodType.ANXIOUS, "Lo lắng", "😟"),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoodScreen(
    state: MoodUiState,
    onEvent: (MoodUiEvent) -> Unit,
    onBack: () -> Unit = {},
) {
    val snackbarHost = remember { SnackbarHostState() }
    LaunchedEffect(state.statusMessage) { state.statusMessage?.let { snackbarHost.showSnackbar(it) } }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHost) },
        topBar = {
            TopAppBar(
                title = { Text("Tâm trạng", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { onEvent(MoodUiEvent.Refresh) },
                        enabled = !state.isLoading && !state.isLoadingTrends,
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Tải lại nhật ký tâm trạng")
                    }
                },
            )
        },
        bottomBar = {
            MoodBottomBar(state = state, onEvent = onEvent)
        },
    ) { contentPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(contentPadding),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                MoodHeader(page = state.page, editing = state.editingEntry != null)
            }
            item {
                MoodTabs(
                    page = state.page,
                    onSelect = { onEvent(MoodUiEvent.SelectPage(it)) },
                )
            }
            if (state.pendingCreates > 0) {
                item {
                    MoodPendingCard(
                        count = state.pendingCreates,
                        onRetry = { onEvent(MoodUiEvent.RetryPending) },
                    )
                }
            }
            state.errorMessage?.let { message ->
                item { MoodMessageCard(message = message, isError = true) }
            }
            state.statusMessage?.let { message ->
                item { MoodMessageCard(message = message, isError = false) }
            }
            when (state.page) {
                MoodPage.ENTRY -> {
                    item { MoodEntryContent(state = state, onEvent = onEvent) }
                }
                MoodPage.HISTORY -> {
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                FilterChip(
                                    selected = state.selectedFilter == null,
                                    onClick = { onEvent(MoodUiEvent.SelectFilter(null)) },
                                    label = { Text("Tất cả") },
                                )
                            }
                            items(moodOptions, key = { it.type.wireValue }) { option ->
                                FilterChip(
                                    selected = state.selectedFilter == option.type,
                                    onClick = { onEvent(MoodUiEvent.SelectFilter(option.type)) },
                                    label = { Text("${option.emoji} ${option.label}") },
                                )
                            }
                        }
                    }
                    item {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Bản ghi đã lưu", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                "${state.entries.size} / ${state.total}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (state.entries.isEmpty()) {
                        item {
                            MoodEmptyCard(
                                text = when {
                                    state.isLoading -> "Đang tải nhật ký từ máy chủ…"
                                    state.isOffline -> "Ngoại tuyến; chưa thể tải lịch sử từ máy chủ."
                                    else -> "Chưa có bản ghi tâm trạng nào."
                                },
                                actionLabel = if (!state.isLoading) "Ghi nhận cảm xúc" else null,
                                onAction = { onEvent(MoodUiEvent.SelectPage(MoodPage.ENTRY)) },
                            )
                        }
                    } else {
                        items(state.entries, key = MoodEntryDto::id) { entry ->
                            MoodHistoryCard(
                                entry = entry,
                                onEdit = { onEvent(MoodUiEvent.EditEntry(entry.id)) },
                                onDelete = { onEvent(MoodUiEvent.RequestDelete(entry.id)) },
                            )
                        }
                    }
                    if (state.canLoadMore) {
                        item {
                            TextButton(
                                onClick = { onEvent(MoodUiEvent.LoadMore) },
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !state.isLoadingMore,
                            ) {
                                Text(if (state.isLoadingMore) "Đang tải…" else "Tải thêm")
                            }
                        }
                    }
                }
                MoodPage.TRENDS -> {
                    item {
                        MoodTrendsSection(
                            state = state,
                            onSelectRange = { onEvent(MoodUiEvent.SelectTrendRange(it)) },
                        )
                    }
                }
            }
        }
    }

    state.deleteTarget?.let {
        AlertDialog(
            onDismissRequest = { onEvent(MoodUiEvent.CancelDelete) },
            title = { Text("Xóa bản ghi tâm trạng?") },
            text = { Text("Bản ghi sẽ được xóa mềm trên máy chủ.") },
            confirmButton = {
                TextButton(
                    enabled = !state.isSaving,
                    onClick = { onEvent(MoodUiEvent.ConfirmDelete) },
                ) { Text(if (state.isSaving) "Đang xóa…" else "Xóa") }
            },
            dismissButton = {
                TextButton(onClick = { onEvent(MoodUiEvent.CancelDelete) }) { Text("Hủy") }
            },
        )
    }
}

@Composable
private fun MoodHeader(page: MoodPage, editing: Boolean) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "NHẬT KÝ TÂM TRẠNG",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = when {
                    editing && page == MoodPage.ENTRY -> "Chỉnh sửa bản ghi tâm trạng"
                    page == MoodPage.ENTRY -> "Hôm nay bạn cảm thấy thế nào?"
                    page == MoodPage.HISTORY -> "Lịch sử tâm trạng"
                    else -> "Thống kê theo ngày"
                },
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Ghi chú mang tính riêng tư; không đưa vào thống kê và không dùng để chẩn đoán.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

@Composable
private fun MoodTabs(
    page: MoodPage,
    onSelect: (MoodPage) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            MoodTab("Ghi nhận", page == MoodPage.ENTRY, { onSelect(MoodPage.ENTRY) }, Modifier.weight(1f))
            MoodTab("Lịch sử", page == MoodPage.HISTORY, { onSelect(MoodPage.HISTORY) }, Modifier.weight(1f))
            MoodTab("Xu hướng", page == MoodPage.TRENDS, { onSelect(MoodPage.TRENDS) }, Modifier.weight(1f))
        }
    }
}

@Composable
private fun MoodTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TextButton(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 7.dp),
        colors = ButtonDefaults.textButtonColors(
            containerColor = if (selected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant,
            contentColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        ),
    ) {
        Text(label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun MoodEntryContent(
    state: MoodUiState,
    onEvent: (MoodUiEvent) -> Unit,
) {
    val editing = state.editingEntry
    val noteCodePoints = state.note.trim().let { if (it.isEmpty()) 0 else it.codePointCount(0, it.length) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (editing != null) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Đang sửa bản ghi phiên bản ${editing.version}", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text(
                            "Thời điểm ghi giữ nguyên: ${formatMoodTime(editing.recordedAt)}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                    TextButton(onClick = { onEvent(MoodUiEvent.CancelEdit) }) {
                        Text("Hủy sửa")
                    }
                }
            }
        }
        Text(
            text = "Chọn trạng thái tâm trạng",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        MoodOptions(
            selectedMood = state.selectedMood,
            onSelect = { onEvent(MoodUiEvent.SelectMood(it)) },
        )
        state.errorMessage?.let { message ->
            Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        state.validationMessage?.let { message ->
            Text(
                text = message,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
        }
        OutlinedTextField(
            value = state.note,
            onValueChange = { onEvent(MoodUiEvent.NoteChanged(it)) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Ghi chú (tùy chọn)") },
            placeholder = { Text("Bạn có thể để trống hoặc ghi ngắn gọn suy nghĩ lúc này") },
            minLines = 3,
            maxLines = 5,
            shape = RoundedCornerShape(18.dp),
            isError = state.errorMessage != null,
            supportingText = {
                Text(
                    state.errorMessage ?: "$noteCodePoints / 1000 ký tự · để trống sẽ xóa ghi chú khi cập nhật",
                    color = if (noteCodePoints > 1000) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
        )
        Text(
            text = if (editing == null) {
                "Thời điểm ghi nhận (capturedAt) được giữ nguyên khi lưu ngoại tuyến và đồng bộ lại."
            } else {
                "Thời điểm ghi nhận không thay đổi sau khi tạo."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MoodOptions(
    selectedMood: MoodType?,
    onSelect: (MoodType) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        moodOptions.chunked(2).forEach { rowOptions ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowOptions.forEach { option ->
                    val selected = selectedMood == option.type
                    Card(
                        onClick = { onSelect(option.type) },
                        modifier = Modifier.weight(1f).heightIn(min = 72.dp),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                        ),
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        ),
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(option.emoji, fontSize = 22.sp)
                                if (selected) {
                                    Text("✓", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                }
                            }
                            Text(
                                text = option.label,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
                if (rowOptions.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MoodHistoryCard(
    entry: MoodEntryDto,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val moodType = MoodType.fromWire(entry.mood)
    val option = moodOptions.firstOrNull { it.type == moodType }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(option?.emoji ?: "•", fontSize = 24.sp)
                Column(Modifier.weight(1f)) {
                    Text(moodTypeLabel(moodType), fontWeight = FontWeight.SemiBold)
                    Text(
                        formatMoodTime(entry.recordedAt),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!entry.note.isNullOrBlank()) {
                Text(entry.note, style = MaterialTheme.typography.bodyMedium)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = onEdit) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Sửa")
                }
                TextButton(
                    onClick = onDelete,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Xóa")
                }
            }
        }
    }
}

@Composable
private fun MoodTrendsSection(
    state: MoodUiState,
    onSelectRange: (MoodTrendRange) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(MoodTrendRange.entries, key = MoodTrendRange::days) { range ->
                FilterChip(
                    selected = state.trendRange == range,
                    onClick = { onSelectRange(range) },
                    label = { Text(range.label) },
                )
            }
        }
        if (state.isLoadingTrends && state.trends == null) {
            Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return
        }
        val trends = state.trends
        if (trends == null) {
            MoodEmptyCard(
                text = if (state.isOffline) "Ngoại tuyến; chưa thể tải thống kê tâm trạng." else "Chưa tải được thống kê từ máy chủ.",
            )
            return
        }

        val totalsByMood = mapOf(
            MoodType.HAPPY to trends.days.sumOf { it.counts.HAPPY },
            MoodType.NORMAL to trends.days.sumOf { it.counts.NORMAL },
            MoodType.SAD to trends.days.sumOf { it.counts.SAD },
            MoodType.STRESSED to trends.days.sumOf { it.counts.STRESSED },
            MoodType.ANXIOUS to trends.days.sumOf { it.counts.ANXIOUS },
        )
        val recordedDays = trends.days.count { it.entryCount > 0 }
        val maxDailyCount = (trends.days.maxOfOrNull { it.entryCount } ?: 0).coerceAtLeast(1)
        val chartDescription = buildString {
            append("Biểu đồ số lần ghi tâm trạng từ ${trends.startDate} đến ${trends.endDate}, ")
            append("tổng ${trends.entryCount} lần ghi trên $recordedDays/${trends.days.size} ngày. ")
            append("Ngày không có bản ghi được để trống, không suy ra bình thường.")
        }

        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(16.dp).semantics { contentDescription = chartDescription },
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "${trends.startDate} → ${trends.endDate} · ${trends.timezone}",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "${trends.entryCount} lần ghi · $recordedDays/${trends.days.size} ngày có dữ liệu",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().height(92.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    trends.days.forEach { day ->
                        val ratio = if (day.entryCount == 0) 0f else day.entryCount.toFloat() / maxDailyCount
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom,
                        ) {
                            if (day.entryCount == 0) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height((14f + ratio * 66f).dp)
                                        .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                        .background(MaterialTheme.colorScheme.primary),
                                )
                            }
                        }
                    }
                }
                Text(
                    "Vạch mảnh là ngày chưa ghi nhận (không tự suy ra Bình thường). Ghi chú cá nhân không nằm trong thống kê.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Số lần theo từng trạng thái", fontWeight = FontWeight.SemiBold)
                moodOptions.forEach { option ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${option.emoji} ${option.label}", fontSize = 14.sp)
                        Text(
                            "${totalsByMood[option.type] ?: 0} lần",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

        Text("Chi tiết từng ngày", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        trends.days.asReversed().forEach { day ->
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(formatTrendDate(day.date), fontWeight = FontWeight.SemiBold)
                        Text(
                            if (day.entryCount == 0) {
                                "Chưa có bản ghi"
                            } else {
                                "${day.entryCount} lần · Gần nhất: ${day.latestMood?.let(::moodTypeLabel) ?: "Không xác định"}"
                            },
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (day.entryCount > 0) {
                        val latestOption = day.latestMood?.let { MoodType.fromWire(it) }
                            ?.let { type -> moodOptions.firstOrNull { it.type == type } }
                        Text(latestOption?.emoji ?: "•", fontSize = 22.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun MoodPendingCard(count: Int, onRetry: () -> Unit) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Rounded.Sync, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(
                "$count bản ghi đang chờ đồng bộ",
                Modifier.weight(1f),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            TextButton(onClick = onRetry) { Text("Thử lại") }
        }
    }
}

@Composable
private fun MoodMessageCard(message: String, isError: Boolean) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        ),
    ) {
        Text(
            message,
            Modifier.fillMaxWidth().padding(14.dp),
            color = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
            fontSize = 13.sp,
        )
    }
}

@Composable
private fun MoodEmptyCard(
    text: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            if (actionLabel != null && onAction != null) {
                OutlinedButton(onClick = onAction) { Text(actionLabel) }
            }
        }
    }
}

@Composable
private fun MoodBottomBar(
    state: MoodUiState,
    onEvent: (MoodUiEvent) -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.background, shadowElevation = 4.dp) {
        Box(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
        ) {
            Button(
                onClick = {
                    if (state.page == MoodPage.ENTRY) {
                        onEvent(MoodUiEvent.Save)
                    } else {
                        onEvent(MoodUiEvent.SelectPage(MoodPage.ENTRY))
                    }
                },
                enabled = !state.isSaving,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(16.dp),
            ) {
                Text(
                    text = when {
                        state.page != MoodPage.ENTRY -> "Ghi nhận cảm xúc"
                        state.isSaving -> "Đang lưu…"
                        state.editingEntry != null -> "Cập nhật tâm trạng"
                        else -> "Lưu cảm xúc"
                    },
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

private fun formatMoodTime(value: String): String = runCatching {
    Instant.parse(value)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("HH:mm · dd/MM/yyyy", Locale.forLanguageTag("vi-VN")))
}.getOrDefault("Thời điểm chưa rõ")

private fun formatTrendDate(value: String): String = runCatching {
    LocalDate.parse(value)
        .format(DateTimeFormatter.ofPattern("EEEE, dd/MM", Locale.forLanguageTag("vi-VN")))
        .replaceFirstChar { it.uppercase() }
}.getOrDefault(value)
