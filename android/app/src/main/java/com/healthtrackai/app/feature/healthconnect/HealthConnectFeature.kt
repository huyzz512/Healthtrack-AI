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
    var selectedTypes by rememberSaveable(
        stateSaver = listSaver(
            save = { it.toList() },
            restore = { it.toSet() },
        ),
    ) { mutableStateOf(setOf("WEIGHT", "HEIGHT", "STEPS")) }
    val availableTypes = HealthSyncRepository.TYPES_BY_PERMISSION.filterValues { it in state.permissions }.keys
    val busy = state.loading || state.syncing
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Health Connect") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Quay lại") } },
                actions = { IconButton(enabled = !busy, onClick = refresh) { Icon(Icons.Rounded.Refresh, "Làm mới") } }
            )
        }
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    "Đồng bộ một chiều theo yêu cầu của bạn. Quyền đọc trên thiết bị và đồng ý tải lên máy chủ là hai lựa chọn riêng.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            item {
                ConnectCard(icon = { Icon(Icons.Rounded.HealthAndSafety, null) }, title = "Thiết bị") {
                    Text(state.providerMessage)
                    Text("Quyền đã cấp: ${availableTypes.joinToString { healthTypeLabel(it) }.ifBlank { "chưa có" }}")
                    FilledTonalButton(
                        enabled = state.available && !busy,
                        onClick = requestPermissions,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Rounded.FavoriteBorder, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Chọn quyền đọc")
                    }
                    Text(
                        "Health Connect cần có dữ liệu từ ứng dụng nguồn. Cấp quyền đọc không tự tạo nhịp tim, cân nặng hoặc dữ liệu khác.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (state.loading || state.syncing) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            state.error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
            state.message?.let { item { Text(it, color = MaterialTheme.colorScheme.primary) } }
            val active = state.connections.firstOrNull { it.str("status") == "ACTIVE" }
            val historical = state.connections.firstOrNull { it.str("status") == "DISCONNECTED" && it.str("installationId") == state.installationId }
            val localActive = active?.str("installationId") == state.installationId
            item {
                ConnectCard(icon = { Icon(Icons.Rounded.CloudSync, null) }, title = "Đồng ý tải dữ liệu") {
                    if (!state.available && active == null) {
                        Text(
                            "Cài đặt hoặc cập nhật Health Connect và cấp quyền đọc ở bước trên để chọn loại dữ liệu cần đồng bộ.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        if (active == null) {
                            Text("Chọn loại dữ liệu bạn muốn tải lên. Chỉ loại đang có quyền đọc mới được kết nối.")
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
                            Text("Tôi đồng ý tải các loại đã chọn lên tài khoản hiện tại.")
                        }
                        when {
                            active != null -> {
                                val allowed = active["allowedDataTypes"]?.jsonArray.orEmpty().map { it.jsonPrimitive.content }
                                Text("Đã kết nối: ${allowed.joinToString { healthTypeLabel(it) }}")
                                if (!localActive) Text("Kết nối này thuộc lần cài đặt khác. Ngắt kết nối cũ trước khi tạo kết nối trên điện thoại này.")
                                if (allowed.any { it !in availableTypes }) Text("Một số loại dữ liệu chưa có quyền đọc; lượt đồng bộ chỉ thực hiện phần được cấp quyền.")
                                Button(
                                    enabled = !busy && state.available && localActive && consentChecked && allowed.any { it in availableTypes },
                                    onClick = { sync(active) }
                                ) { Text("Đồng bộ ngay") }
                                TextButton(enabled = !busy, onClick = { disconnect(active) }) { Text("Ngắt kết nối") }
                            }
                            historical != null -> Button(
                                enabled = !busy && state.available && consentChecked && selectedTypes.any { it in availableTypes },
                                onClick = { reconnect(historical, consentChecked, selectedTypes) }
                            ) { Text("Kết nối lại theo đồng ý mới") }
                            else -> Button(
                                enabled = !busy && state.available && consentChecked && selectedTypes.any { it in availableTypes },
                                onClick = { connect(consentChecked, selectedTypes) }
                            ) { Text("Bắt đầu kết nối") }
                        }
                    }
                }
            }
            if (state.connections.isNotEmpty()) {
                item {
                    Text("Dữ liệu đã nhập", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                if (active == null) item { Text("Kết nối đã ngắt — dữ liệu nhập trước đây được giữ để xem lại.") }
                item {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        HealthSyncRepository.TYPES_BY_PERMISSION.keys.forEach {
                            FilterChip(selected = state.selectedType == it, onClick = { selectType(it) }, label = { Text(healthTypeLabel(it)) })
                        }
                    }
                }
                if (state.recordsLoading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                if (state.records.isEmpty() && !state.loading && !state.recordsLoading) item {
                    Text(
                        "Chưa có bản ghi ${healthTypeLabel(state.selectedType).lowercase()} đã nhập. Nếu vừa kết nối, hãy bấm Đồng bộ ngay.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                items(state.records, key = { it.str("id") ?: it.hashCode().toString() }) { record ->
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "${healthTypeLabel(record.str("recordType").orEmpty())} · ${record.str("sourceApp").orEmpty()}",
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "${record.str("time") ?: record.str("startTime").orEmpty()} · HEALTH_CONNECT",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(importedRecordValue(record))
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
                        Text("${state.recordPage} / ${maxOf(1, (state.recordTotal + 49) / 50)} · ${state.recordTotal} bản ghi")
                        TextButton(enabled = !state.recordsLoading && state.recordPage * 50 < state.recordTotal, onClick = { page(state.recordPage + 1) }) { Text("Trang sau") }
                    }
                }
            }
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                ) {
                    Text(
                        "Dữ liệu từ Health Connect được lưu tách biệt với số đo bạn tự nhập và không làm thay đổi dữ liệu gốc trên thiết bị.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ConnectCard(icon: @Composable () -> Unit, title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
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
