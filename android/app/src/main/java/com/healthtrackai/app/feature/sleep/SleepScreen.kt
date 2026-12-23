package com.healthtrackai.app.feature.sleep

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.healthtrackai.app.core.di.healthTrackEntryPoint
import com.healthtrackai.app.core.network.contract.ApiFailure
import com.healthtrackai.app.core.network.contract.PhaseApi
import com.healthtrackai.app.core.network.contract.apiFailureMessage
import com.healthtrackai.app.feature.analytics.analyticsData
import com.healthtrackai.app.feature.analytics.text
import com.healthtrackai.app.feature.auth.AuthRepository
import com.healthtrackai.app.feature.healthdata.HealthSelectionPanel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID

data class SleepSessionItem(
    val id: String,
    val startedAt: Instant,
    val endedAt: Instant,
    val durationMinutes: Int,
    val quality: String?,
    val note: String?,
    val version: Int,
)

data class SleepUiState(
    val loading: Boolean = true,
    val saving: Boolean = false,
    val items: List<SleepSessionItem> = emptyList(),
    val error: String? = null,
    val message: String? = null,
) {
    val latest: SleepSessionItem? get() = items.firstOrNull()
    val averageLast7DaysMinutes: Int?
        get() {
            val cutoff = Instant.now().minus(7, ChronoUnit.DAYS)
            val recent = items.filter { !it.endedAt.isBefore(cutoff) }
            if (recent.isEmpty()) return null
            return recent.sumOf { it.durationMinutes } / recent.size
        }
}

private val SLEEP_QUALITY_OPTIONS = listOf(
    "EXCELLENT" to "Rất tốt",
    "GOOD" to "Tốt",
    "FAIR" to "Bình thường",
    "POOR" to "Chưa ngon",
)

fun sleepQualityLabel(code: String?): String? = SLEEP_QUALITY_OPTIONS.firstOrNull { it.first == code }?.second

fun formatSleepDuration(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h > 0 && m > 0 -> "${h}g ${m}p"
        h > 0 -> "${h}g"
        else -> "${m}p"
    }
}

fun formatSleepDurationLong(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h > 0 && m > 0 -> "$h giờ $m phút"
        h > 0 -> "$h giờ"
        else -> "$m phút"
    }
}

class SleepViewModel(
    private val api: PhaseApi,
    private val auth: AuthRepository,
) : ViewModel() {
    private val mutable = MutableStateFlow(SleepUiState())
    val state = mutable.asStateFlow()

    init {
        refresh()
    }

    fun refresh() = viewModelScope.launch {
        mutable.value = mutable.value.copy(loading = true, error = null)
        try {
            val response = auth.authorizedRequest { api.sleepSessions(page = 1, pageSize = 50) }
            if (!response.isSuccessful) error("Không tải được lịch sử giấc ngủ.")
            val rows = response.body()?.data.orEmpty().mapNotNull(::parseItem)
            mutable.value = mutable.value.copy(loading = false, items = rows, error = null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            mutable.value = mutable.value.copy(
                loading = false,
                error = (e as? ApiFailure)?.let { apiFailureMessage(it.code) } ?: e.message ?: "Không tải được dữ liệu giấc ngủ.",
            )
        }
    }

    fun create(startedAt: Instant, endedAt: Instant, quality: String?, note: String?, onDone: () -> Unit) = viewModelScope.launch {
        mutable.value = mutable.value.copy(saving = true, error = null, message = null)
        try {
            val body = buildJsonObject {
                put("startedAt", startedAt.truncatedTo(ChronoUnit.MILLIS).toString())
                put("endedAt", endedAt.truncatedTo(ChronoUnit.MILLIS).toString())
                if (!quality.isNullOrBlank()) put("quality", quality)
                val cleaned = note?.trim().orEmpty()
                if (cleaned.isNotEmpty()) put("note", cleaned)
            }
            auth.authorizedRequest { api.createSleepSession(UUID.randomUUID().toString(), body) }.analyticsData()
            mutable.value = mutable.value.copy(saving = false, message = "Đã lưu giấc ngủ.")
            onDone()
            refresh()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            mutable.value = mutable.value.copy(
                saving = false,
                error = (e as? ApiFailure)?.let { apiFailureMessage(it.code) } ?: e.message ?: "Không lưu được giấc ngủ.",
            )
        }
    }

    fun update(item: SleepSessionItem, startedAt: Instant, endedAt: Instant, quality: String?, note: String?, onDone: () -> Unit) = viewModelScope.launch {
        mutable.value = mutable.value.copy(saving = true, error = null, message = null)
        try {
            val body = buildJsonObject {
                put("expectedVersion", item.version)
                put("startedAt", startedAt.truncatedTo(ChronoUnit.MILLIS).toString())
                put("endedAt", endedAt.truncatedTo(ChronoUnit.MILLIS).toString())
                put("quality", quality?.let(::JsonPrimitive) ?: JsonNull)
                put("note", note?.trim()?.takeIf(String::isNotEmpty)?.let(::JsonPrimitive) ?: JsonNull)
            }
            auth.authorizedRequest { api.updateSleepSession(item.id, body) }.analyticsData()
            mutable.value = mutable.value.copy(saving = false, message = "Đã cập nhật giấc ngủ.")
            onDone()
            refresh()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            mutable.value = mutable.value.copy(
                saving = false,
                error = (e as? ApiFailure)?.let { apiFailureMessage(it.code) } ?: e.message ?: "Không cập nhật được giấc ngủ.",
            )
        }
    }

    fun delete(item: SleepSessionItem) = viewModelScope.launch {
        mutable.value = mutable.value.copy(saving = true, error = null, message = null)
        try {
            val res = auth.authorizedRequest {
                api.deleteSleepSession(item.id, buildJsonObject { put("expectedVersion", item.version) })
            }
            if (!res.isSuccessful) error("Không xóa được bản ghi giấc ngủ.")
            mutable.value = mutable.value.copy(saving = false, message = "Đã xóa bản ghi giấc ngủ.")
            refresh()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            mutable.value = mutable.value.copy(
                saving = false,
                error = (e as? ApiFailure)?.let { apiFailureMessage(it.code) } ?: e.message ?: "Không xóa được bản ghi giấc ngủ.",
            )
        }
    }

    fun clearMessage() {
        mutable.value = mutable.value.copy(message = null)
    }

    private fun parseItem(obj: JsonObject): SleepSessionItem? {
        val id = obj.text("id") ?: return null
        val start = obj.text("startedAt")?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return null
        val end = obj.text("endedAt")?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return null
        val mins = (obj["durationMinutes"] as? JsonPrimitive)?.intOrNull ?: return null
        val version = (obj["version"] as? JsonPrimitive)?.intOrNull ?: 1
        return SleepSessionItem(
            id = id,
            startedAt = start,
            endedAt = end,
            durationMinutes = mins,
            quality = obj.text("quality"),
            note = obj.text("note"),
            version = version,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepRoute(
    onBack: () -> Unit,
    onOpenHealthConnect: (() -> Unit)? = null,
) {
    val context = LocalContext.current.applicationContext
    val entry = remember(context) { healthTrackEntryPoint(context) }
    val factory = remember(entry) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                SleepViewModel(entry.phaseApi(), entry.authRepository()) as T
        }
    }
    val vm: SleepViewModel = viewModel(key = "sleep-feature", factory = factory)
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var showEditor by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<SleepSessionItem?>(null) }
    var deletingItem by remember { mutableStateOf<SleepSessionItem?>(null) }
    var showInfo by remember { mutableStateOf(false) }
    var showHealthConnect by remember { mutableStateOf(false) }

    LaunchedEffect(state.message) {
        val msg = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        vm.clearMessage()
    }

    val zone = remember { ZoneId.systemDefault() }
    val dateFmt = remember { DateTimeFormatter.ofPattern("dd/MM/yyyy") }
    val timeFmt = remember { DateTimeFormatter.ofPattern("HH:mm") }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Giấc ngủ", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
                    }
                },
                actions = {
                    IconButton(onClick = { showInfo = true }) {
                        Icon(
                            Icons.Outlined.Info,
                            contentDescription = "Thông tin giấc ngủ",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(onClick = vm::refresh, enabled = !state.loading) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Tải lại")
                    }
                    IconButton(
                        onClick = { editingItem = null; showEditor = true },
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Ghi giấc ngủ")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.error?.let { err ->
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    ) {
                        Text(
                            err,
                            modifier = Modifier.padding(14.dp),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }

            // Hero Summary Card
            item {
                val latest = state.latest
                val avg7 = state.averageLast7DaysMinutes
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.Bedtime, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text("Đêm gần nhất", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            }
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                            ) {
                                Text(
                                    "Bạn tự nhập",
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }

                        if (state.loading && latest == null) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        } else if (latest == null) {
                            Text(
                                "Chưa có giấc ngủ được ghi",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(
                                onClick = { editingItem = null; showEditor = true },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Ghi giấc ngủ đầu tiên")
                            }
                        } else {
                            val startLocal = latest.startedAt.atZone(zone)
                            val endLocal = latest.endedAt.atZone(zone)
                            Text(
                                formatSleepDurationLong(latest.durationMinutes),
                                style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                "${startLocal.format(timeFmt)} → ${endLocal.format(timeFmt)} · ${endLocal.format(dateFmt)}",
                                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                sleepQualityLabel(latest.quality)?.let { qLabel ->
                                    AssistChip(
                                        onClick = {},
                                        label = { Text(qLabel) },
                                        leadingIcon = { Icon(Icons.Rounded.Star, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                    )
                                }
                                if (avg7 != null) {
                                    Text(
                                        "TB 7 ngày: ${formatSleepDuration(avg7)}",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // History Section Header
            item {
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Nhật ký giấc ngủ", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${state.items.size} đêm",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            items(state.items, key = { it.id }) { item ->
                val startLocal = item.startedAt.atZone(zone)
                val endLocal = item.endedAt.atZone(zone)
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    formatSleepDuration(item.durationMinutes),
                                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                sleepQualityLabel(item.quality)?.let { qLabel ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                    ) {
                                        Text(
                                            qLabel,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        )
                                    }
                                }
                            }
                            Text(
                                "${endLocal.format(dateFmt)} · ${startLocal.format(timeFmt)} → ${endLocal.format(timeFmt)}",
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            item.note?.takeIf(String::isNotBlank)?.let { note ->
                                Text(
                                    note,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                        IconButton(onClick = { editingItem = item; showEditor = true }, enabled = !state.saving) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Sửa giấc ngủ", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = { deletingItem = item }, enabled = !state.saving) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Xóa giấc ngủ", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            // Separate Health Connect source panel (strictly separated from USER_INPUT!)
            item {
                Spacer(Modifier.height(4.dp))
                OutlinedButton(
                    onClick = { showHealthConnect = !showHealthConnect },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(if (showHealthConnect) "Ẩn nguồn Health Connect" else "Xem nguồn đồng bộ Health Connect")
                }
                if (onOpenHealthConnect != null) {
                    Spacer(Modifier.height(8.dp))
                    TextButton(
                        onClick = onOpenHealthConnect,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text("Quản lý kết nối Health Connect")
                    }
                }
                if (showHealthConnect) {
                    Spacer(Modifier.height(12.dp))
                    HealthSelectionPanel(listOf("SLEEP"), "sleep", "SLEEP")
                }
            }
        }
    }

    if (showEditor) {
        SleepEditorSheet(
            existing = editingItem,
            saving = state.saving,
            onDismiss = { showEditor = false; editingItem = null },
            onSave = { start, end, quality, note ->
                val cur = editingItem
                if (cur == null) {
                    vm.create(start, end, quality, note) { showEditor = false; editingItem = null }
                } else {
                    vm.update(cur, start, end, quality, note) { showEditor = false; editingItem = null }
                }
            },
        )
    }

    deletingItem?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingItem = null },
            title = { Text("Xóa bản ghi giấc ngủ?") },
            text = { Text("Bản ghi này sẽ bị xóa khỏi nhật ký giấc ngủ của bạn.") },
            confirmButton = {
                TextButton(onClick = { vm.delete(target); deletingItem = null }) {
                    Text("Xóa", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingItem = null }) { Text("Hủy") }
            },
        )
    }

    if (showInfo) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            title = { Text("Về nhật ký giấc ngủ") },
            text = { Text("Giấc ngủ bạn tự nhập và dữ liệu đồng bộ từ Health Connect luôn được lưu tách biệt, không gộp chung.") },
            confirmButton = { TextButton(onClick = { showInfo = false }) { Text("Đã hiểu") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SleepEditorSheet(
    existing: SleepSessionItem?,
    saving: Boolean,
    onDismiss: () -> Unit,
    onSave: (Instant, Instant, String?, String?) -> Unit,
) {
    val zone = remember { ZoneId.systemDefault() }
    val dateFmt = remember { DateTimeFormatter.ofPattern("dd/MM/yyyy") }
    val timeFmt = remember { DateTimeFormatter.ofPattern("HH:mm") }

    val initialEnd = remember(existing) { existing?.endedAt?.atZone(zone) ?: LocalDateTime.of(LocalDate.now(zone), LocalTime.of(6, 30)).atZone(zone) }
    val initialStart = remember(existing) { existing?.startedAt?.atZone(zone) ?: initialEnd.minusMinutes(450) }

    var wakeDateText by remember(existing) { mutableStateOf(initialEnd.toLocalDate().format(dateFmt)) }
    var bedTimeText by remember(existing) { mutableStateOf(initialStart.toLocalTime().format(timeFmt)) }
    var wakeTimeText by remember(existing) { mutableStateOf(initialEnd.toLocalTime().format(timeFmt)) }
    var quality by remember(existing) { mutableStateOf(existing?.quality ?: "GOOD") }
    var note by remember(existing) { mutableStateOf(existing?.note.orEmpty()) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val parsedPair = remember(wakeDateText, bedTimeText, wakeTimeText) {
        runCatching {
            val wakeDate = LocalDate.parse(wakeDateText.trim(), dateFmt)
            val bed = LocalTime.parse(bedTimeText.trim(), timeFmt)
            val wake = LocalTime.parse(wakeTimeText.trim(), timeFmt)
            val endZoned = LocalDateTime.of(wakeDate, wake).atZone(zone)
            val bedDate = if (!bed.isBefore(wake)) wakeDate.minusDays(1) else wakeDate
            val startZoned = LocalDateTime.of(bedDate, bed).atZone(zone)
            val mins = ChronoUnit.MINUTES.between(startZoned.toInstant(), endZoned.toInstant()).toInt()
            if (mins in 1..1440) Triple(startZoned.toInstant(), endZoned.toInstant(), mins) else null
        }.getOrNull()
    }

    ModalBottomSheet(
        onDismissRequest = { if (!saving) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                if (existing == null) "Ghi giấc ngủ" else "Sửa giấc ngủ",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )

            // Quick duration presets (sets bedtime relative to wake time)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(360 to "6g", 420 to "7g", 450 to "7g 30p", 480 to "8g").forEach { (mins, label) ->
                    FilterChip(
                        selected = parsedPair?.third == mins,
                        onClick = {
                            val wake = runCatching { LocalTime.parse(wakeTimeText.trim(), timeFmt) }.getOrDefault(LocalTime.of(6, 30))
                            bedTimeText = wake.minusMinutes(mins.toLong()).format(timeFmt)
                            validationError = null
                        },
                        label = { Text(label) },
                    )
                }
            }

            OutlinedTextField(
                value = wakeDateText,
                onValueChange = { wakeDateText = it; validationError = null },
                label = { Text("Ngày thức dậy (dd/MM/yyyy)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = bedTimeText,
                    onValueChange = { bedTimeText = it; validationError = null },
                    label = { Text("Giờ ngủ (HH:mm)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = wakeTimeText,
                    onValueChange = { wakeTimeText = it; validationError = null },
                    label = { Text("Giờ dậy (HH:mm)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    modifier = Modifier.weight(1f),
                )
            }

            if (parsedPair != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "Thời lượng ước tính: ${formatSleepDurationLong(parsedPair.third)}",
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }

            Text("Chất lượng giấc ngủ", style = MaterialTheme.typography.labelLarge)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SLEEP_QUALITY_OPTIONS.forEach { (code, label) ->
                    FilterChip(
                        selected = quality == code,
                        onClick = { quality = code },
                        label = { Text(label) },
                    )
                }
            }

            OutlinedTextField(
                value = note,
                onValueChange = { note = it.take(500) },
                label = { Text("Ghi chú (tùy chọn)") },
                maxLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )

            validationError?.let { err ->
                Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !saving,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                ) { Text("Hủy") }
                Button(
                    onClick = {
                        val p = parsedPair
                        if (p == null) {
                            validationError = "Nhập ngày dd/MM/yyyy và giờ HH:mm hợp lệ."
                        } else if (p.second.isAfter(Instant.now().plusSeconds(60))) {
                            validationError = "Giờ thức dậy không được ở tương lai."
                        } else {
                            onSave(p.first, p.second, quality, note)
                        }
                    },
                    enabled = !saving,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(if (saving) "Đang lưu..." else "Lưu giấc ngủ")
                }
            }
        }
    }
}
