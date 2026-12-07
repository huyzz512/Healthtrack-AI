package com.healthtrackai.app.feature.healthconnect

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.health.connect.client.PermissionController
import com.healthtrackai.app.core.di.healthTrackEntryPoint
import com.healthtrackai.app.core.healthconnect.data.HealthConnectAvailabilityMapper
import com.healthtrackai.app.core.healthconnect.domain.HealthConnectAvailability
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

class HealthConnectViewModel(private val repository: HealthSyncRepository) : ViewModel() {
    private val mutable = MutableStateFlow(HealthSyncState())
    val state = mutable.asStateFlow()
    init { refresh() }

    fun refresh() = viewModelScope.launch {
        val availability = HealthConnectAvailabilityMapper.fromSdkStatus(repository.sdkStatus())
        val available = availability == HealthConnectAvailability.Available
        val message = when (availability) {
            HealthConnectAvailability.Available -> "Health Connect khả dụng trên thiết bị."
            HealthConnectAvailability.ProviderUpdateRequired -> "Cần cập nhật nhà cung cấp Health Connect trên thiết bị."
            HealthConnectAvailability.Unavailable -> "Thiết bị chưa có nhà cung cấp Health Connect."
            is HealthConnectAvailability.Unknown -> "Không nhận diện được trạng thái nhà cung cấp (${availability.sdkStatus})."
        }
        mutable.value = mutable.value.copy(available = available, providerMessage = message, loading = true, error = null)
        try {
            val permissions = if (available) repository.permissions() else emptySet()
            val connections = repository.connections()
            mutable.value = mutable.value.copy(permissions = permissions, connections = connections, loading = false)
            val active = connections.firstOrNull { it.str("status") == "ACTIVE" }
            if (active != null) loadRecords(active.str("id") ?: return@launch, mutable.value.selectedType)
        } catch (failure: Throwable) { mutable.value = mutable.value.copy(loading = false, error = failure.message ?: "Không tải được trạng thái Health Connect.") }
    }

    fun permissionsChanged(granted: Set<String>) {
        mutable.value = mutable.value.copy(permissions = granted)
        refresh()
    }
    fun selectType(type: String) { mutable.value = mutable.value.copy(selectedType = type); state.value.connections.firstOrNull { it.str("status") == "ACTIVE" }?.str("id")?.let { loadRecords(it, type) } }
    fun connect(consentConfirmed: Boolean, selectedTypes: Set<String>) = viewModelScope.launch {
        if (!consentConfirmed) { mutable.value = mutable.value.copy(error = "Xác nhận riêng việc tải dữ liệu sức khỏe lên tài khoản trước khi tiếp tục."); return@launch }
        mutable.value = mutable.value.copy(syncing = true, error = null)
        try { repository.createConnection(mutable.value.permissions, selectedTypes); mutable.value = mutable.value.copy(syncing = false, message = "Đã ghi nhận đồng ý tải lên và tạo kết nối máy chủ."); refresh() }
        catch (failure: Throwable) { mutable.value = mutable.value.copy(syncing = false, error = failure.message ?: "Không tạo được kết nối.") }
    }
    fun reconnect(connection: JsonObject, consentConfirmed: Boolean, selectedTypes: Set<String>) = viewModelScope.launch {
        if (!consentConfirmed) { mutable.value = mutable.value.copy(error = "Xác nhận lại việc tải dữ liệu lên tài khoản này trước khi kết nối lại."); return@launch }
        mutable.value = mutable.value.copy(syncing = true, error = null)
        try { repository.reconnect(connection, mutable.value.permissions, selectedTypes); mutable.value = mutable.value.copy(syncing = false, message = "Đã kết nối lại theo phạm vi đồng ý mới."); refresh() }
        catch (failure: Throwable) { mutable.value = mutable.value.copy(syncing = false, error = failure.message ?: "Không kết nối lại được.") }
    }
    fun disconnect(connection: JsonObject) = viewModelScope.launch {
        mutable.value = mutable.value.copy(syncing = true, error = null)
        try { repository.disconnect(connection); mutable.value = mutable.value.copy(syncing = false, message = "Đã ngắt kết nối máy chủ; bản ghi đã nhập vẫn được giữ."); refresh() }
        catch (failure: Throwable) { mutable.value = mutable.value.copy(syncing = false, error = failure.message ?: "Không ngắt được kết nối.") }
    }
    fun sync(connection: JsonObject) = viewModelScope.launch {
        mutable.value = mutable.value.copy(syncing = true, error = null)
        try { val count = repository.sync(connection, mutable.value.permissions); mutable.value = mutable.value.copy(syncing = false, message = "Đã đồng bộ snapshot trong phạm vi đọc được. Số bản ghi mới/đổi: $count."); refresh() }
        catch (failure: Throwable) { mutable.value = mutable.value.copy(syncing = false, error = failure.message ?: "Đồng bộ chưa hoàn tất. Trạng thái đã lưu trên máy chủ được giữ để thử lại."); refresh() }
    }
    private fun loadRecords(id: String, type: String) = viewModelScope.launch {
        try { val records = repository.imported(id, type); mutable.value = mutable.value.copy(records = records) }
        catch (failure: Throwable) { mutable.value = mutable.value.copy(error = failure.message ?: "Không tải được bản ghi đã nhập.") }
    }
}

@Composable
fun HealthConnectRoute(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val entry = remember(context) { healthTrackEntryPoint(context) }
    val factory = remember(entry) { object : ViewModelProvider.Factory { @Suppress("UNCHECKED_CAST") override fun <T : ViewModel> create(modelClass: Class<T>): T = HealthConnectViewModel(entry.healthSyncRepository()) as T } }
    val model: HealthConnectViewModel = viewModel(key = "health-connect", factory = factory)
    val state by model.state.collectAsStateWithLifecycle()
    val permissionLauncher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { model.permissionsChanged(it) }
    HealthConnectScreen(state, onBack, model::refresh, { permissionLauncher.launch(HealthSyncRepository.TYPES_BY_PERMISSION.values.toSet()) }, model::selectType, model::connect, model::reconnect, model::disconnect, model::sync)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HealthConnectScreen(
    state: HealthSyncState, onBack: () -> Unit, refresh: () -> Unit, requestPermissions: () -> Unit,
    selectType: (String) -> Unit, connect: (Boolean, Set<String>) -> Unit,
    reconnect: (JsonObject, Boolean, Set<String>) -> Unit, disconnect: (JsonObject) -> Unit, sync: (JsonObject) -> Unit,
) {
    var consentChecked by remember { mutableStateOf(false) }
    var selectedTypes by remember { mutableStateOf(setOf("WEIGHT", "HEIGHT", "STEPS")) }
    val availableTypes = HealthSyncRepository.TYPES_BY_PERMISSION.filterValues { it in state.permissions }.keys
    Scaffold(topBar = { TopAppBar(title = { Text("Health Connect") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Quay lại") } }, actions = { IconButton(onClick = refresh) { Icon(Icons.Rounded.Refresh, "Làm mới") } }) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text("Đồng bộ một chiều theo yêu cầu của bạn. Quyền đọc trên thiết bị và đồng ý tải lên máy chủ là hai lựa chọn riêng.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            item { ConnectCard(icon = { Icon(Icons.Rounded.HealthAndSafety, null) }, title = "Thiết bị") { Text(state.providerMessage); Text("Quyền đã cấp: ${availableTypes.joinToString().ifBlank { "chưa có" }}"); OutlinedButton(enabled = state.available, onClick = requestPermissions) { Icon(Icons.Rounded.FavoriteBorder, null); Text("Chọn quyền đọc") } } }
            if (state.loading || state.syncing) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            state.error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
            state.message?.let { item { Text(it, color = MaterialTheme.colorScheme.primary) } }
            val active = state.connections.firstOrNull { it.str("status") == "ACTIVE" }
            val historical = state.connections.firstOrNull { it.str("status") == "DISCONNECTED" }
            item { ConnectCard(icon = { Icon(Icons.Rounded.CloudSync, null) }, title = "Đồng ý tải dữ liệu") {
                Text("Chọn đúng loại dữ liệu bạn muốn đồng bộ. Chỉ các quyền đang được cấp mới được đưa vào connection.")
                Column { HealthSyncRepository.TYPES_BY_PERMISSION.keys.forEach { type -> Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = type in selectedTypes, onCheckedChange = { selectedTypes = if (it) selectedTypes + type else selectedTypes - type }, enabled = type in availableTypes); Text(type.replace('_', ' ')) } } }
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = consentChecked, onCheckedChange = { consentChecked = it }); Text("Tôi đồng ý tải các loại đã chọn lên tài khoản hiện tại.") }
                when {
                    active != null -> { Text("Máy chủ: ACTIVE · ${active["allowedDataTypes"]}"); Button(enabled = !state.syncing && consentChecked, onClick = { sync(active) }) { Text("Đồng bộ ngay") }; TextButton(enabled = !state.syncing, onClick = { disconnect(active) }) { Text("Ngắt kết nối máy chủ") } }
                    historical != null -> Button(enabled = !state.syncing && consentChecked, onClick = { reconnect(historical, consentChecked, selectedTypes) }) { Text("Kết nối lại theo consent mới") }
                    else -> Button(enabled = !state.syncing && consentChecked && availableTypes.isNotEmpty(), onClick = { connect(consentChecked, selectedTypes) }) { Text("Kết nối tài khoản máy chủ") }
                }
            } }
            if (active != null) {
                item { Text("Dữ liệu đã nhập", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
                item { Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { HealthSyncRepository.TYPES_BY_PERMISSION.keys.forEach { FilterChip(selected = state.selectedType == it, onClick = { selectType(it) }, label = { Text(it) }) } } }
                if (state.records.isEmpty() && !state.loading) item { Text("Chưa có bản ghi ${state.selectedType} trong máy chủ.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(state.records, key = { it.str("id") ?: it.hashCode().toString() }) { record ->
                    Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("${record.str("recordType").orEmpty()} · ${record.str("sourceApp").orEmpty()}", fontWeight = FontWeight.Bold)
                            Text("${record.str("time") ?: record.str("startTime").orEmpty()} · HEALTH_CONNECT", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val payload = record["payload"]?.jsonObjectOrNull
                            Text(listOfNotNull(payload?.get("weightKg")?.let { "${it.jsonPrimitive.content} kg" }, payload?.get("heightCm")?.let { "${it.jsonPrimitive.content} cm" }, payload?.get("count")?.let { "${it.jsonPrimitive.content} bước" }, payload?.get("sampleCount")?.let { "$it nhịp tim" }, payload?.get("stageCount")?.let { "$it giai đoạn" }).joinToString(" · ").ifBlank { "Bản ghi nhập chỉ đọc" })
                        }
                    }
                }
            }
            item { Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) { Text("Bản ghi Health Connect được giữ riêng theo connection và provenance. Màn này không sửa bản ghi nguồn hoặc trộn chúng vào dữ liệu nhập tay.", Modifier.padding(16.dp)) } }
        }
    }
}

@Composable
private fun ConnectCard(icon: @Composable () -> Unit, title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { icon(); Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }; content() }
    }
}

private fun JsonObject.str(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
private val JsonElement.jsonObjectOrNull: JsonObject? get() = runCatching { jsonObject }.getOrNull()
