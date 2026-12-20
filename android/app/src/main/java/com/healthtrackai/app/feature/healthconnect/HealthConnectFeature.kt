package com.healthtrackai.app.feature.healthconnect

import com.healthtrackai.app.core.presentation.UiStrings
import com.healthtrackai.app.core.presentation.AndroidUiStrings
import androidx.compose.ui.res.stringResource
import com.healthtrackai.app.R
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
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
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

class HealthConnectViewModel(private val repository: HealthSyncRepository, private val strings: UiStrings) : ViewModel() {
    private val mutable = MutableStateFlow(HealthSyncState())
    val state = mutable.asStateFlow()
    init { refresh() }

    fun refresh() = viewModelScope.launch {
        val availability = HealthConnectAvailabilityMapper.fromSdkStatus(repository.sdkStatus())
        val available = availability == HealthConnectAvailability.Available
        val message = when (availability) {
            HealthConnectAvailability.Available -> strings.get(R.string.ui_hc_available)
            HealthConnectAvailability.ProviderUpdateRequired -> strings.get(R.string.ui_hc_update_required)
            HealthConnectAvailability.Unavailable -> strings.get(R.string.ui_hc_unavailable)
            is HealthConnectAvailability.Unknown -> strings.get(R.string.ui_hc_provider_unknown, availability.sdkStatus)
        }
        mutable.value = mutable.value.copy(available = available, providerMessage = message, loading = true, error = null)
        try {
            val permissions = if (available) repository.permissions() else emptySet()
            val connections = repository.connections()
            mutable.value = mutable.value.copy(permissions = permissions, connections = connections, loading = false)
            val active = connections.firstOrNull { it.str("status") == "ACTIVE" }
            if (active != null) loadRecords(active.str("id") ?: return@launch, mutable.value.selectedType)
        } catch (failure: Throwable) { mutable.value = mutable.value.copy(loading = false, error = (failure as? com.healthtrackai.app.core.network.contract.ApiFailure)?.message ?: strings.get(R.string.ui_hc_status_error)) }
    }

    fun permissionsChanged(granted: Set<String>) {
        mutable.value = mutable.value.copy(permissions = granted)
        refresh()
    }
    fun selectType(type: String) { mutable.value = mutable.value.copy(selectedType = type); state.value.connections.firstOrNull { it.str("status") == "ACTIVE" }?.str("id")?.let { loadRecords(it, type) } }
    fun connect(consentConfirmed: Boolean, selectedTypes: Set<String>) = viewModelScope.launch {
        if (!consentConfirmed) { mutable.value = mutable.value.copy(error = strings.get(R.string.ui_hc_consent_required)); return@launch }
        mutable.value = mutable.value.copy(syncing = true, error = null)
        try { repository.createConnection(mutable.value.permissions, selectedTypes); mutable.value = mutable.value.copy(syncing = false, message = strings.get(R.string.ui_hc_connected)); refresh() }
        catch (failure: Throwable) { mutable.value = mutable.value.copy(syncing = false, error = (failure as? com.healthtrackai.app.core.network.contract.ApiFailure)?.message ?: strings.get(R.string.ui_hc_connect_error)) }
    }
    fun reconnect(connection: JsonObject, consentConfirmed: Boolean, selectedTypes: Set<String>) = viewModelScope.launch {
        if (!consentConfirmed) { mutable.value = mutable.value.copy(error = strings.get(R.string.ui_hc_consent_again)); return@launch }
        mutable.value = mutable.value.copy(syncing = true, error = null)
        try { repository.reconnect(connection, mutable.value.permissions, selectedTypes); mutable.value = mutable.value.copy(syncing = false, message = strings.get(R.string.ui_hc_reconnected)); refresh() }
        catch (failure: Throwable) { mutable.value = mutable.value.copy(syncing = false, error = (failure as? com.healthtrackai.app.core.network.contract.ApiFailure)?.message ?: strings.get(R.string.ui_hc_reconnect_error)) }
    }
    fun disconnect(connection: JsonObject) = viewModelScope.launch {
        mutable.value = mutable.value.copy(syncing = true, error = null)
        try { repository.disconnect(connection); mutable.value = mutable.value.copy(syncing = false, message = strings.get(R.string.ui_hc_disconnected)); refresh() }
        catch (failure: Throwable) { mutable.value = mutable.value.copy(syncing = false, error = (failure as? com.healthtrackai.app.core.network.contract.ApiFailure)?.message ?: strings.get(R.string.ui_hc_disconnect_error)) }
    }
    fun sync(connection: JsonObject) = viewModelScope.launch {
        mutable.value = mutable.value.copy(syncing = true, error = null)
        try { val count = repository.sync(connection, mutable.value.permissions); mutable.value = mutable.value.copy(syncing = false, message = strings.quantity(R.plurals.ui_hc_synced_records, count, count)); refresh() }
        catch (failure: Throwable) { mutable.value = mutable.value.copy(syncing = false, error = (failure as? com.healthtrackai.app.core.network.contract.ApiFailure)?.message ?: strings.get(R.string.ui_hc_sync_error)); refresh() }
    }
    private fun loadRecords(id: String, type: String) = viewModelScope.launch {
        try { val records = repository.imported(id, type); mutable.value = mutable.value.copy(records = records) }
        catch (failure: Throwable) { mutable.value = mutable.value.copy(error = (failure as? com.healthtrackai.app.core.network.contract.ApiFailure)?.message ?: strings.get(R.string.ui_hc_records_error)) }
    }
}

@Composable
fun HealthConnectRoute(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val entry = remember(context) { healthTrackEntryPoint(context) }
    val factory = remember(entry) { object : ViewModelProvider.Factory { @Suppress("UNCHECKED_CAST") override fun <T : ViewModel> create(modelClass: Class<T>): T = HealthConnectViewModel(entry.healthSyncRepository(), AndroidUiStrings(context)) as T } }
    val model: HealthConnectViewModel = viewModel(key = "health-connect", factory = factory)
    val state by model.state.collectAsStateWithLifecycle()
    val permissionLauncher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { model.permissionsChanged(it) }
    HealthConnectScreen(state, onBack, model::refresh, { permissionLauncher.launch(HealthSyncRepository.TYPES_BY_PERMISSION.values.toSet()) }, model::selectType, model::connect, model::reconnect, model::disconnect, model::sync)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun HealthConnectScreen(
    state: HealthSyncState, onBack: () -> Unit, refresh: () -> Unit, requestPermissions: () -> Unit,
    selectType: (String) -> Unit, connect: (Boolean, Set<String>) -> Unit,
    reconnect: (JsonObject, Boolean, Set<String>) -> Unit, disconnect: (JsonObject) -> Unit, sync: (JsonObject) -> Unit,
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
    Scaffold(topBar = { TopAppBar(title = { Text("Health Connect") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } }, actions = { IconButton(onClick = refresh) { Icon(Icons.Rounded.Refresh, stringResource(R.string.ui_hc_refresh)) } }) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text(stringResource(R.string.ui_hc_description), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            item { ConnectCard(icon = { Icon(Icons.Rounded.HealthAndSafety, null) }, title = stringResource(R.string.ui_hc_device)) { Text(state.providerMessage); Text(stringResource(R.string.ui_hc_permissions, availableTypes.joinToString { healthConnectTypeLabel(it, uiStrings) }.ifBlank { stringResource(R.string.ui_hc_no_permissions) })); OutlinedButton(enabled = state.available, onClick = requestPermissions) { Icon(Icons.Rounded.FavoriteBorder, null); Text(stringResource(R.string.ui_hc_read_permissions)) } } }
            if (state.loading || state.syncing) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            state.error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
            state.message?.let { item { Text(it, color = MaterialTheme.colorScheme.primary) } }
            val active = state.connections.firstOrNull { it.str("status") == "ACTIVE" }
            val historical = state.connections.firstOrNull { it.str("status") == "DISCONNECTED" }
            item { ConnectCard(icon = { Icon(Icons.Rounded.CloudSync, null) }, title = stringResource(R.string.ui_hc_consent_title)) {
                Text(stringResource(R.string.ui_hc_types_description))
                Column { HealthSyncRepository.TYPES_BY_PERMISSION.keys.forEach { type -> Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = type in selectedTypes, onCheckedChange = { selectedTypes = if (it) selectedTypes + type else selectedTypes - type }, enabled = type in availableTypes); Text(healthConnectTypeLabel(type, uiStrings)) } } }
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = consentChecked, onCheckedChange = { consentChecked = it }); Text(stringResource(R.string.ui_hc_consent_checkbox)) }
                when {
                    active != null -> { Text(stringResource(R.string.ui_hc_active_types, (active["allowedDataTypes"] as? JsonArray).orEmpty().mapNotNull { it.jsonPrimitive.contentOrNull }.joinToString { healthConnectTypeLabel(it, uiStrings) })); Button(enabled = !state.syncing, onClick = { sync(active) }) { Text(stringResource(R.string.ui_hc_sync)) }; TextButton(enabled = !state.syncing, onClick = { disconnect(active) }) { Text(stringResource(R.string.ui_hc_disconnect)) } }
                    historical != null -> Button(enabled = !state.syncing && consentChecked, onClick = { reconnect(historical, consentChecked, selectedTypes) }) { Text(stringResource(R.string.ui_hc_reconnect)) }
                    else -> Button(enabled = !state.syncing && consentChecked && availableTypes.isNotEmpty(), onClick = { connect(consentChecked, selectedTypes) }) { Text(stringResource(R.string.ui_hc_connect)) }
                }
            } }
            if (active != null) {
                item { Text(stringResource(R.string.ui_hc_records), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
                item { FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) { HealthSyncRepository.TYPES_BY_PERMISSION.keys.forEach { FilterChip(selected = state.selectedType == it, onClick = { selectType(it) }, label = { Text(healthConnectTypeLabel(it, uiStrings)) }) } } }
                if (state.records.isEmpty() && !state.loading) item { Text(stringResource(R.string.ui_hc_empty, healthConnectTypeLabel(state.selectedType, uiStrings)), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(state.records, key = { it.str("id") ?: it.hashCode().toString() }) { record ->
                    Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("${healthConnectTypeLabel(record.str("recordType").orEmpty(), uiStrings)} · ${record.str("sourceApp").orEmpty()}", fontWeight = FontWeight.Bold)
                            Text("${record.str("time") ?: record.str("startTime").orEmpty()} · Health Connect", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val payload = record["payload"]?.jsonObjectOrNull
                            Text(listOfNotNull(payload?.get("weightKg")?.let { "${it.jsonPrimitive.content} kg" }, payload?.get("heightCm")?.let { "${it.jsonPrimitive.content} cm" }, payload?.get("count")?.let { stringResource(R.string.ui_hc_steps, it.jsonPrimitive.content) }, payload?.get("sampleCount")?.let { stringResource(R.string.ui_hc_heart_samples, it) }, payload?.get("stageCount")?.let { stringResource(R.string.ui_hc_sleep_stages, it) }).joinToString(" · ").ifBlank { stringResource(R.string.ui_hc_readonly) })
                        }
                    }
                }
            }
            item { Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) { Text(stringResource(R.string.ui_hc_provenance), Modifier.padding(16.dp)) } }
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

private fun healthConnectTypeLabel(type: String, strings: UiStrings): String = strings.get(when (type) {
    "WEIGHT" -> R.string.analysis_weight
    "HEIGHT" -> R.string.analysis_height
    "STEPS" -> R.string.analysis_steps
    "HEART_RATE" -> R.string.smart_alert_metric_heart_rate
    "SLEEP" -> R.string.analysis_sleep
    "EXERCISE" -> R.string.analysis_activity
    else -> R.string.analysis_unknown
})
