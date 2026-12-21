package com.healthtrackai.app.feature.smartalerts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import com.healthtrackai.app.ui.components.HealthEmptyState
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.healthtrackai.app.R
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import com.healthtrackai.app.feature.healthdata.*
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.Locale

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun SmartAlertsScreen(
    state: SmartAlertsUiState,
    focusedAlertId: String? = null,
    notificationsGranted: Boolean,
    onBack: () -> Unit,
    onEvent: (SmartAlertsEvent) -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestDelete: (String) -> Unit,
) {
    val listState = rememberLazyListState()
    var showAlertsInfo by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(state.alerts, state.rules.size, focusedAlertId) {
        val index = focusedAlertId?.let { target -> state.alerts.indexOfFirst { it.id == target } } ?: -1
        if (index >= 0) listState.animateScrollToItem((if (state.rules.isEmpty()) 4 else 3 + state.rules.size) + index)
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                expandedHeight = if (LocalDensity.current.fontScale >= 1.5f) 96.dp else 64.dp,
                title = {
                    Text(
                        stringResource(if (focusedAlertId == null) R.string.smart_alerts_title else R.string.smart_alert_detail_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    IconButton(onClick = { showAlertsInfo = true }) {
                        Icon(
                            Icons.Outlined.Info,
                            contentDescription = "Thông tin cảnh báo",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(onClick = { onEvent(SmartAlertsEvent.Refresh) }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.refresh))
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!notificationsGranted) {
                item {
                    NotificationPermissionCard(
                        granted = false,
                        onRequest = onRequestNotificationPermission,
                    )
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.smart_alerts_rules),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { onEvent(SmartAlertsEvent.OpenCreate) },
                        enabled = !state.isSaving && state.options != null && state.rules.size < state.options.maxRules,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(stringResource(R.string.smart_alerts_add_rule), modifier = Modifier.padding(start = 4.dp))
                    }
                }
            }
            if (state.isLoading && state.rules.isEmpty()) {
                item { com.healthtrackai.app.ui.components.HealthSkeletonCard() }
            } else if (state.rules.isEmpty()) {
                item { HealthEmptyState(Icons.Rounded.NotificationsNone, stringResource(R.string.smart_alerts_no_rules), stringResource(R.string.health_empty_alerts_hint)) }
            } else {
                items(state.rules, key = SmartAlertRuleDto::id) { rule ->
                    RuleCard(
                        rule = rule,
                        isSaving = state.isSaving,
                        onToggle = { enabled -> onEvent(SmartAlertsEvent.ToggleRule(rule.id, enabled)) },
                        onToggleNotifications = { enabled -> onEvent(SmartAlertsEvent.ToggleNotifications(rule.id, enabled)) },
                        onEdit = { onEvent(SmartAlertsEvent.EditRule(rule.id)) },
                        onDelete = { onRequestDelete(rule.id) },
                    )
                }
            }
            item {
                Text(
                    stringResource(R.string.smart_alerts_history),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            if (state.alerts.isEmpty() && !state.isLoading) {
                item { HealthEmptyState(Icons.Rounded.NotificationsNone, stringResource(R.string.smart_alerts_no_alerts), stringResource(R.string.health_empty_alerts_hint)) }
            } else {
                items(state.alerts, key = SmartAlertDto::id) { alert ->
                    AlertCard(alert, state.isSaving, alert.id == focusedAlertId) { status -> onEvent(SmartAlertsEvent.SetAlertStatus(alert.id, status)) }
                }
            }
            state.errorMessage?.let { error ->
                item {
                    Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
            }
            state.message?.let { message ->
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(message, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                        TextButton(onClick = { onEvent(SmartAlertsEvent.DismissMessage) }) { Text(stringResource(R.string.close)) }
                    }
                }
            }
        }
    }

    if (showAlertsInfo) {
        AlertDialog(
            onDismissRequest = { showAlertsInfo = false },
            title = { Text("Cảnh báo ngưỡng cá nhân") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.smart_alerts_intro), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        state.options?.disclosure?.takeIf(String::isNotBlank)
                            ?: stringResource(R.string.smart_alerts_reference_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showAlertsInfo = false }) { Text("Đã hiểu") } },
        )
    }

    if (state.isEditorOpen) {
        RuleEditorSheet(state, onEvent)
    }
    state.deletingRule?.let { rule ->
        AlertDialog(
            onDismissRequest = { onEvent(SmartAlertsEvent.CancelDelete) },
            title = { Text(stringResource(R.string.smart_alerts_delete_confirm_title)) },
            text = { Text(stringResource(R.string.smart_alerts_delete_confirm_body)) },
            confirmButton = {
                TextButton(onClick = { onEvent(SmartAlertsEvent.ConfirmDelete) }, enabled = !state.isSaving) {
                    Text(stringResource(R.string.smart_alerts_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { onEvent(SmartAlertsEvent.CancelDelete) }) { Text(stringResource(R.string.smart_alerts_cancel)) }
            },
        )
    }
}

@Composable
private fun NotificationPermissionCard(granted: Boolean, onRequest: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(R.string.smart_alerts_notification_system),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    stringResource(if (granted) R.string.smart_alerts_permission_granted else R.string.smart_alerts_permission_denied),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!granted) OutlinedButton(onClick = onRequest) { Text(stringResource(R.string.smart_alerts_grant_permission)) }
        }
    }
}

@Composable
private fun RuleCard(
    rule: SmartAlertRuleDto,
    isSaving: Boolean,
    onToggle: (Boolean) -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(metricLabel(rule.metric), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(thresholdSummary(rule.lower, rule.upper, rule.unit), style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        "${rule.source?.sourceLabel() ?: "Bạn tự nhập"} · ${stringResource(if (rule.enabled) R.string.smart_alerts_enabled else R.string.smart_alerts_disabled)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (rule.enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = rule.enabled,
                    onCheckedChange = onToggle,
                    enabled = !isSaving,
                )
            }
            if (rule.enabled) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.smart_alerts_notification_preference),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = rule.notificationsEnabled,
                        onCheckedChange = onToggleNotifications,
                        enabled = !isSaving,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onEdit, enabled = !isSaving) { Text(stringResource(R.string.smart_alerts_edit)) }
                TextButton(onClick = onDelete, enabled = !isSaving) { Text(stringResource(R.string.smart_alerts_delete), color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

@Composable
private fun AlertCard(alert: SmartAlertDto, isSaving: Boolean, focused: Boolean, onStatus: (String) -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, if (focused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    alert.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    stringResource(statusLabel(alert.status)),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge
                )
            }
            Text(alert.message, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Thông tin tham khảo",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    "· ${stringResource(if (alert.validity == "VALID") R.string.smart_alerts_valid else R.string.smart_alerts_invalidated)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            alert.evidence?.let { evidence ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        stringResource(R.string.smart_alerts_evidence),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "${metricLabel(evidence.metric)}: ${formatNumber(evidence.value)} ${evidence.unit}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(thresholdSummary(evidence.lower, evidence.upper, evidence.unit), style = MaterialTheme.typography.bodyMedium)
                    val sourceName = when (evidence.sourceType) {
                        "USER_INPUT" -> "Bạn tự nhập"
                        "HEALTH_CONNECT" -> listOfNotNull("Health Connect", evidence.sourceApp?.takeIf(String::isNotBlank)).joinToString(" · ")
                        else -> evidence.sourceApp?.takeIf(String::isNotBlank) ?: "Nguồn khác"
                    }
                    Text(
                        "${stringResource(R.string.measured_at)} ${formatTime(evidence.measuredAt)} · $sourceName",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } ?: Text(
                stringResource(R.string.smart_alerts_deleted_source),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                "${stringResource(R.string.updated_at)} ${formatTime(alert.evaluatedAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (alert.invalidationReason != null) {
                Text(
                    stringResource(R.string.smart_alerts_invalidated) + ": " + alert.invalidationReason,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            if (alert.status != "DISMISSED") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (alert.status == "ACTIVE") OutlinedButton(onClick = { onStatus("ACKNOWLEDGED") }, enabled = !isSaving) { Text(stringResource(R.string.smart_alerts_acknowledge)) }
                    TextButton(onClick = { onStatus("DISMISSED") }, enabled = !isSaving) { Text(stringResource(R.string.smart_alerts_dismiss)) }
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
private fun RuleEditorSheet(state: SmartAlertsUiState, onEvent: (SmartAlertsEvent) -> Unit) {
    val options = state.options ?: return
    var expanded by remember { mutableStateOf(false) }
    val metricOptions = options.metrics.filter { it.sourceType == state.selectedSource.text("sourceType") }.distinctBy { it.metric }
    val metric = metricOptions.firstOrNull { it.metric == state.selectedMetric }
    ModalBottomSheet(
        onDismissRequest = { if (!state.isSaving) onEvent(SmartAlertsEvent.CloseEditor) },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(if (state.editingRule == null) R.string.smart_alerts_add_rule else R.string.smart_alerts_edit_rule),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text("Nguồn dữ liệu", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                val sources = listOf(buildJsonObject { put("sourceType", "USER_INPUT") }) + options.sources
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    sources.forEach { source ->
                        FilterChip(
                            selected = sameSource(source, state.selectedSource),
                            onClick = { onEvent(SmartAlertsEvent.SelectSource(source)) },
                            enabled = state.editingRule == null && !state.isSaving,
                            label = { Text(source.sourceLabel()) },
                            modifier = Modifier.heightIn(min = 44.dp),
                        )
                    }
                }
                androidx.compose.material3.ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                    OutlinedTextField(
                        value = metric?.let { metricLabel(it.metric) + " · " + it.unit }.orEmpty(),
                        onValueChange = { },
                        readOnly = true,
                        modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = state.editingRule == null).fillMaxWidth(),
                        label = { Text(stringResource(R.string.smart_alerts_metric)) },
                        trailingIcon = { androidx.compose.material3.ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                    )
                    DropdownMenu(expanded = expanded && state.editingRule == null, onDismissRequest = { expanded = false }) {
                        metricOptions.forEach { item ->
                            DropdownMenuItem(
                                text = { Text("${metricLabel(item.metric)} · ${item.unit}") },
                                onClick = {
                                    onEvent(SmartAlertsEvent.SelectMetric(item.metric))
                                    expanded = false
                                },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = state.lowerText,
                    onValueChange = { onEvent(SmartAlertsEvent.SetLower(it)) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.smart_alerts_lower) + metric?.let { " · ${it.unit}" }.orEmpty()) },
                    singleLine = true,
                    isError = state.fieldError != null,
                )
                OutlinedTextField(
                    value = state.upperText,
                    onValueChange = { onEvent(SmartAlertsEvent.SetUpper(it)) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.smart_alerts_upper) + metric?.let { " · ${it.unit}" }.orEmpty()) },
                    singleLine = true,
                    isError = state.fieldError != null,
                )
                state.fieldError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.smart_alerts_notification_preference),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Switch(
                        checked = state.notificationsEnabled,
                        onCheckedChange = { onEvent(SmartAlertsEvent.SetNotifications(it)) },
                        enabled = !state.isSaving
                    )
                }
                state.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = { onEvent(SmartAlertsEvent.CloseEditor) },
                    enabled = !state.isSaving,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.smart_alerts_cancel)) }
                Button(
                    onClick = { onEvent(SmartAlertsEvent.SaveRule) },
                    enabled = !state.isSaving,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    if (state.isSaving) CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp), color = MaterialTheme.colorScheme.onPrimary)
                    else Text(stringResource(R.string.smart_alerts_save))
                }
            }
        }
    }
}

@Composable
private fun metricLabel(metric: String): String = stringResource(
    when (metric) {
        "heartRateBpm" -> R.string.smart_alert_metric_heart_rate
        "systolicMmHg" -> R.string.smart_alert_metric_systolic
        "diastolicMmHg" -> R.string.smart_alert_metric_diastolic
        "bodyTemperatureCelsius" -> R.string.smart_alert_metric_temperature
        "respiratoryRatePerMin" -> R.string.smart_alert_metric_respiratory
        "oxygenSaturationPercent" -> R.string.smart_alert_metric_oxygen
        else -> R.string.smart_alerts_metric
    },
)

@Composable
private fun statusLabel(status: String): Int = when (status) {
    "ACKNOWLEDGED" -> R.string.smart_alerts_status_acknowledged
    "DISMISSED" -> R.string.smart_alerts_status_dismissed
    else -> R.string.smart_alerts_status_active
}

private fun thresholdSummary(lower: Double?, upper: Double?, unit: String): String {
    val low = lower?.let { "${formatNumber(it)} $unit" } ?: "—"
    val high = upper?.let { "${formatNumber(it)} $unit" } ?: "—"
    return "$low  …  $high"
}

private fun formatNumber(value: Double): String = java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()

private fun formatTime(value: String): String = runCatching {
    DateTimeFormatter.ofPattern("HH:mm · dd/MM/yyyy", Locale.forLanguageTag("vi-VN"))
    .withZone(ZoneId.systemDefault()).format(Instant.parse(value))
}.getOrDefault(value)
