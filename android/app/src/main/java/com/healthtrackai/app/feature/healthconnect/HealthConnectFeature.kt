package com.healthtrackai.app.feature.healthconnect

import com.healthtrackai.app.core.presentation.UiStrings
import com.healthtrackai.app.core.presentation.AndroidUiStrings
import androidx.compose.ui.res.stringResource
import com.healthtrackai.app.R
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.health.connect.client.PermissionController
import com.healthtrackai.app.core.di.healthTrackEntryPoint
import com.healthtrackai.app.core.healthconnect.data.HealthConnectAvailabilityMapper
import com.healthtrackai.app.core.healthconnect.domain.HealthConnectAvailability
import com.healthtrackai.app.core.network.contract.ApiFailure
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

class HealthConnectViewModel(private val repository: HealthSyncRepository) : ViewModel() {
    private val mutable = MutableStateFlow(HealthSyncState())
    val state = mutable.asStateFlow()
    private var operationJob: Job? = null
    private var refreshJob: Job? = null
    private var recordsJob: Job? = null
    private var recordGeneration = 0
    init { refresh() }

    fun refresh(clearError: Boolean = false) {
        if (mutable.value.syncing) return
        refreshJob?.cancel()
        if (clearError) mutable.value = mutable.value.copy(error = null, message = null)
        refreshJob = viewModelScope.launch { refreshState() }
    }

    private suspend fun refreshState() {
        mutable.value = mutable.value.copy(loading = true)
        try {
            val availability = HealthConnectAvailabilityMapper.fromSdkStatus(repository.sdkStatus())
            val available = availability == HealthConnectAvailability.Available
            val message = when (availability) {
                HealthConnectAvailability.Available -> "Health Connect khả dụng trên thiết bị."
                HealthConnectAvailability.ProviderUpdateRequired -> "Cần cài đặt hoặc cập nhật Health Connect trên thiết bị."
                HealthConnectAvailability.Unavailable -> "Thiết bị chưa hỗ trợ Health Connect."
                is HealthConnectAvailability.Unknown -> "Không nhận diện được trạng thái Health Connect."
            }
            val permissions = if (available) repository.permissions() else emptySet()
            mutable.value = mutable.value.copy(
                available = available,
                providerMessage = message,
                permissions = permissions,
                installationId = repository.installationId()
            )
            val connections = repository.connections()
            mutable.value = mutable.value.copy(connections = connections)
            val display = connections.firstOrNull { it.str("status") == "ACTIVE" } ?: connections.firstOrNull()
            if (display == null) mutable.value = mutable.value.copy(records = emptyList(), recordTotal = 0)
            else display.str("id")?.let { loadRecords(it, mutable.value.selectedType) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            mutable.value = mutable.value.copy(error = mutable.value.error ?: healthSyncError(failure))
        } finally {
            mutable.value = mutable.value.copy(loading = false)
        }
    }

    fun permissionsChanged(granted: Set<String>) {
        mutable.value = mutable.value.copy(permissions = granted)
        refresh(clearError = true)
    }
    fun selectType(type: String) {
        if (type !in HealthSyncRepository.TYPES_BY_PERMISSION) return
        mutable.value = mutable.value.copy(selectedType = type)
        page(1)
    }
    fun page(number: Int) {
        if (number < 1) return
        val connection = state.value.connections.firstOrNull { it.str("status") == "ACTIVE" } ?: state.value.connections.firstOrNull()
        connection?.str("id")?.let { loadRecords(it, state.value.selectedType, number) }
    }
    fun connect(consentConfirmed: Boolean, selectedTypes: Set<String>) = perform {
        require(consentConfirmed) { "Xác nhận việc tải dữ liệu lên tài khoản trước khi tiếp tục." }
        repository.createConnection(mutable.value.permissions, selectedTypes)
        "Đã tạo kết nối. Bấm Đồng bộ ngay để nhập dữ liệu."
    }
    fun reconnect(connection: JsonObject, consentConfirmed: Boolean, selectedTypes: Set<String>) = perform {
        require(consentConfirmed) { "Xác nhận lại việc tải dữ liệu lên tài khoản này trước khi kết nối lại." }
        repository.reconnect(connection, mutable.value.permissions, selectedTypes)
        "Đã kết nối lại theo phạm vi đồng ý mới."
    }
    fun disconnect(connection: JsonObject) = perform {
        repository.disconnect(connection)
        "Đã ngắt kết nối. Dữ liệu đã nhập vẫn được giữ; quyền đọc trên điện thoại không bị thay đổi."
    }
    fun sync(connection: JsonObject) = perform {
        val result = repository.sync(connection, mutable.value.permissions)
        val counts = "Mới/cập nhật: ${result.applied}; không đổi: ${result.unchanged}; bị từ chối: ${result.rejected}; mẫu cũ: ${result.stale}."
        if (result.partial) "Đồng bộ một phần. $counts Quyền thiếu hoặc yêu cầu cũ chưa gửi: ${result.deferred}. Kiểm tra quyền và thử lại."
        else "Đã đồng bộ trong phạm vi đọc được. $counts"
    }
    private fun perform(action: suspend () -> String) {
        if (mutable.value.syncing || mutable.value.loading) return
        refreshJob?.cancel()
        mutable.value = mutable.value.copy(syncing = true, error = null, message = null)
        operationJob = viewModelScope.launch {
            try {
                mutable.value = mutable.value.copy(message = action())
                refreshState()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                mutable.value = mutable.value.copy(error = healthSyncError(failure))
                refreshState()
            } finally {
                mutable.value = mutable.value.copy(syncing = false)
            }
        }
    }
    fun stop() {
        operationJob?.cancel()
        refreshJob?.cancel()
        recordsJob?.cancel()
        recordGeneration++
        mutable.value = mutable.value.copy(
            syncing = false,
            loading = false,
            recordsLoading = false,
            message = if (mutable.value.syncing) "Đã tạm dừng đồng bộ khi rời màn hình. Bấm Đồng bộ ngay để tiếp tục." else mutable.value.message,
        )
    }
    private fun loadRecords(id: String, type: String, number: Int = 1) {
        recordsJob?.cancel()
        val generation = ++recordGeneration
        mutable.value = mutable.value.copy(records = emptyList(), recordsLoading = true, recordPage = number, recordTotal = 0)
        recordsJob = viewModelScope.launch {
            try {
                val page = repository.imported(id, type, number)
                if (generation == recordGeneration) mutable.value = mutable.value.copy(records = page.data, recordPage = page.meta.page, recordTotal = page.meta.total)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (generation == recordGeneration) mutable.value = mutable.value.copy(error = healthSyncError(failure))
            } finally {
                if (generation == recordGeneration) mutable.value = mutable.value.copy(recordsLoading = false)
            }
        }
    }
}

private fun healthSyncError(failure: Exception): String = when (failure) {
    is ApiFailure -> when (failure.code) {
        "HEALTH_SYNC_REJECTED" -> "Máy chủ chưa chấp nhận đầy đủ dữ liệu. Lượt đồng bộ chưa hoàn tất."
        "HEALTH_SYNC_RATE_LIMITED" -> "Đã chạm giới hạn đồng bộ. Vui lòng đợi ${failure.retryAfterSeconds ?: 60} giây rồi thử lại."
        "HEALTH_CONNECT_CONSENT_REQUIRED" -> "Kết nối hoặc phạm vi đồng ý đã thay đổi. Tải lại và xác nhận trước khi đồng bộ."
        else -> failure.message.orEmpty()
    }
    is IOException -> "Không thể kết nối máy chủ. Dữ liệu chờ gửi được giữ để bạn thử lại."
    is SecurityException -> "Quyền đọc Health Connect đã bị thu hồi. Cấp lại quyền rồi thử lại."
    is IllegalArgumentException, is IllegalStateException -> failure.message ?: "Lượt đồng bộ chưa hoàn tất."
    else -> "Không đọc được Health Connect. Kiểm tra quyền và thử lại."
}

@Composable
fun HealthConnectRoute(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val entry = remember(context) { healthTrackEntryPoint(context) }
    val factory = remember(entry) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST") override fun <T : ViewModel> create(modelClass: Class<T>): T = HealthConnectViewModel(entry.healthSyncRepository()) as T
        }
    }
    val model: HealthConnectViewModel = viewModel(key = "health-connect", factory = factory)
    val state by model.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, model) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> model.refresh()
                Lifecycle.Event.ON_STOP -> model.stop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            model.stop()
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { model.permissionsChanged(it) }
    HealthConnectScreen(
        state,
        onBack,
        { model.refresh(clearError = true) },
        { permissionLauncher.launch(HealthSyncRepository.TYPES_BY_PERMISSION.values.toSet()) },
        model::selectType,
        model::page,
        model::connect,
        model::reconnect,
        model::disconnect,
        model::sync
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun HealthConnectScreen(
    state: HealthSyncState,
    onBack: () -> Unit,
    refresh: () -> Unit,
    requestPermissions: () -> Unit,
    selectType: (String) -> Unit,
    page: (Int) -> Unit,
    connect: (Boolean, Set<String>) -> Unit,
    reconnect: (JsonObject, Boolean, Set<String>) -> Unit,
    disconnect: (JsonObject) -> Unit,
    sync: (JsonObject) -> Unit,
) {
    val uiStrings = AndroidUiStrings(LocalContext.current)
    var consentChecked by rememberSaveable { mutableStateOf(false) }
    var showHcInfo by remember { mutableStateOf(false) }
    var selectedTypes by rememberSaveable(
        stateSaver = listSaver(
            save = { it.toList() },
            restore = { it.toSet() },
        ),
    ) { mutableStateOf(setOf("WEIGHT", "HEIGHT", "STEPS")) }
    val availableTypes = HealthSyncRepository.TYPES_BY_PERMISSION.filterValues { it in state.permissions }.keys
    val busy = state.loading || state.syncing
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Health Connect", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Quay lại") } },
                actions = {
                    IconButton(onClick = { showHcInfo = true }) {
                        Icon(
                            Icons.Outlined.Info,
                            contentDescription = "Thông tin Health Connect",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(enabled = !busy, onClick = refresh) { Icon(Icons.Rounded.Refresh, "Làm mới") }
                },
            )
        }
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                ConnectCard(icon = { Icon(Icons.Rounded.HealthAndSafety, null, tint = MaterialTheme.colorScheme.primary) }, title = "Thiết bị") {
                    Text(state.providerMessage, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Quyền đã cấp: ${availableTypes.joinToString { healthTypeLabel(it) }.ifBlank { "Chưa có" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FilledTonalButton(
                        enabled = state.available && !busy,
                        onClick = requestPermissions,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Rounded.FavoriteBorder, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Chọn quyền đọc")
                    }
                }
            }
            if (state.loading || state.syncing) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            state.error?.let { item { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) } }
            state.message?.let { item { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) } }
            val active = state.connections.firstOrNull { it.str("status") == "ACTIVE" }
            val historical = state.connections.firstOrNull { it.str("status") == "DISCONNECTED" && it.str("installationId") == state.installationId }
            val localActive = active?.str("installationId") == state.installationId
            item {
                ConnectCard(icon = { Icon(Icons.Rounded.CloudSync, null, tint = MaterialTheme.colorScheme.primary) }, title = "Đồng ý tải dữ liệu") {
                    if (!state.available && active == null) {
                        Text(
                            "Cài đặt Health Connect và cấp quyền đọc ở trên trước.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        if (active == null) {
                            Text("Chọn loại dữ liệu muốn đồng bộ:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Column {
                                HealthSyncRepository.TYPES_BY_PERMISSION.keys.forEach { type ->
                                    val hasPerm = type in availableTypes
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(
                                            checked = hasPerm && type in selectedTypes,
                                            onCheckedChange = { selectedTypes = if (it) selectedTypes + type else selectedTypes - type },
                                            enabled = !busy && hasPerm,
                                        )
                                        Text(
                                            healthTypeLabel(type),
                                            color = if (hasPerm) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = consentChecked,
                                onCheckedChange = { consentChecked = it },
                                enabled = !busy && (state.available || active != null),
                            )
                            Text(
                                "Tôi đồng ý tải các loại dữ liệu đã chọn lên tài khoản.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        when {
                            active != null -> {
                                val allowed = active["allowedDataTypes"]?.jsonArray.orEmpty().map { it.jsonPrimitive.content }
                                Text("Đã kết nối: ${allowed.joinToString { healthTypeLabel(it) }}", style = MaterialTheme.typography.bodySmall)
                                if (!localActive) Text("Kết nối thuộc thiết bị khác. Hãy ngắt kết nối cũ trước.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                if (allowed.any { it !in availableTypes }) Text("Một số mục chưa có quyền đọc; chỉ đồng bộ phần đã cấp quyền.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Button(
                                    enabled = !busy && state.available && localActive && consentChecked && allowed.any { it in availableTypes },
                                    onClick = { sync(active) },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                ) { Text("Đồng bộ ngay") }
                                TextButton(enabled = !busy, onClick = { disconnect(active) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Ngắt kết nối") }
                            }
                            historical != null -> Button(
                                enabled = !busy && state.available && consentChecked && selectedTypes.any { it in availableTypes },
                                onClick = { reconnect(historical, consentChecked, selectedTypes) },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) { Text("Kết nối lại") }
                            else -> Button(
                                enabled = !busy && state.available && consentChecked && selectedTypes.any { it in availableTypes },
                                onClick = { connect(consentChecked, selectedTypes) },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) { Text("Bắt đầu kết nối") }
                        }
                    }
                }
            }
            if (state.connections.isNotEmpty()) {
                item {
                    Text("Dữ liệu đã nhập", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                if (active == null) item { Text("Kết nối đã ngắt · giữ lại dữ liệu đã nhập.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                item {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        HealthSyncRepository.TYPES_BY_PERMISSION.keys.forEach {
                            FilterChip(selected = state.selectedType == it, onClick = { selectType(it) }, label = { Text(healthTypeLabel(it)) })
                        }
                    }
                }
                if (state.recordsLoading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                if (state.records.isEmpty() && !state.loading && !state.recordsLoading) item {
                    Text(
                        "Chưa có bản ghi ${healthTypeLabel(state.selectedType).lowercase()} nào.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                items(state.records, key = { it.str("id") ?: it.hashCode().toString() }) { record ->
                    val rawTime = record.str("time") ?: record.str("startTime").orEmpty()
                    val displayTime = runCatching {
                        java.time.Instant.parse(rawTime)
                            .atZone(java.time.ZoneId.systemDefault())
                            .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm · dd/MM/yyyy"))
                    }.getOrDefault(rawTime)
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "${healthTypeLabel(record.str("recordType").orEmpty())} · ${record.str("sourceApp").orEmpty()}",
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "$displayTime · Health Connect",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(importedRecordValue(record), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                item {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(enabled = !state.recordsLoading && state.recordPage > 1, onClick = { page(state.recordPage - 1) }) { Text("Trang trước") }
                        Text("${state.recordPage} / ${maxOf(1, (state.recordTotal + 49) / 50)} · ${state.recordTotal} bản ghi", style = MaterialTheme.typography.labelMedium)
                        TextButton(enabled = !state.recordsLoading && state.recordPage * 50 < state.recordTotal, onClick = { page(state.recordPage + 1) }) { Text("Trang sau") }
                    }
                }
            }
        }
    }
    if (showHcInfo) {
        AlertDialog(
            onDismissRequest = { showHcInfo = false },
            title = { Text("Về Health Connect") },
            text = {
                Text(
                    "Ứng dụng chỉ đồng bộ một chiều khi bạn yêu cầu. Quyền đọc trên điện thoại và sự đồng ý tải lên tài khoản là hai bước độc lập. Dữ liệu từ Health Connect luôn được lưu tách biệt với số đo bạn tự nhập và không chỉnh sửa dữ liệu gốc trên thiết bị.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = { TextButton(onClick = { showHcInfo = false }) { Text("Đã hiểu") } },
        )
    }
}

@Composable
private fun ConnectCard(icon: @Composable () -> Unit, title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                icon()
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            content()
        }
    }
}

private fun JsonObject.str(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
internal fun healthTypeLabel(type: String): String = when (type) {
    "WEIGHT" -> "Cân nặng"
    "HEIGHT" -> "Chiều cao"
    "STEPS" -> "Bước chân"
    "HEART_RATE" -> "Nhịp tim"
    "SLEEP" -> "Giấc ngủ"
    "EXERCISE" -> "Vận động"
    else -> type
}

/** CCR-008 lists contain flattened summaries, not the detail-only payload object. */
internal fun importedRecordValue(record: JsonObject): String = listOfNotNull(
    record.str("weightKg")?.let { "$it kg" },
    record.str("heightCm")?.let { "$it cm" },
    record.str("count")?.let { "$it bước" },
    record.str("sampleCount")?.let { "$it mẫu nhịp tim" },
    record.str("stageCount")?.let { "$it giai đoạn giấc ngủ" },
    record.str("exerciseTypeCode")?.let { "Mã loại vận động: $it" },
).joinToString(" · ").ifBlank { "Bản ghi nhập chỉ đọc" }
