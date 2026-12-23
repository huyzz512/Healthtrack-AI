package com.healthtrackai.app.feature.analytics

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.dp
import com.healthtrackai.app.R
import com.healthtrackai.app.ui.components.DatePickerField
import kotlinx.serialization.json.JsonObject

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnalyticsFilters(
    selection: AnalyticsSelection,
    options: JsonObject?,
    goals: List<JsonObject>,
    enabled: Boolean,
    onChange: (AnalyticsSelection) -> Unit,
    sleepOnly: Boolean = false,
) {
    var customRange by rememberSaveable { mutableStateOf(listOf(7L, 30L).none { selection.range(it).let { range -> selection.startDate == range.startDate && selection.endDate == range.endDate } }) }
    var detailsExpanded by rememberSaveable { mutableStateOf(true) }
    val hasDetails = selection.sections.any { it in setOf("BODY_METRICS", "VITAL_SIGNS", "ACTIVITY", "SLEEP", "GOALS") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.analysis_range), style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(7L, 30L).forEach { days ->
                val range = selection.range(days)
                FilterChip(selected = !customRange && selection.startDate == range.startDate && selection.endDate == range.endDate,
                    enabled = enabled, onClick = { customRange = false; onChange(range) }, label = { Text(pluralStringResource(R.plurals.analysis_days, days.toInt(), days.toInt())) })
            }
            FilterChip(selected = customRange, enabled = enabled, onClick = { customRange = true }, label = { Text(stringResource(R.string.analysis_custom_range)) })
        }
        AnimatedVisibility(visible = customRange, enter = expandVertically(tween(250)) + fadeIn(tween(250)), exit = shrinkVertically(tween(200)) + fadeOut(tween(200))) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DatePickerField(selection.startDate, { onChange(selection.copy(startDate = it)) }, stringResource(R.string.analysis_start), allowClear = false, enabled = enabled)
                DatePickerField(selection.endDate, { onChange(selection.copy(endDate = it)) }, stringResource(R.string.analysis_end), allowClear = false, enabled = enabled)
            }
        }
        Text("Hỗ trợ khoảng thời gian tối đa 366 ngày.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!sleepOnly) {
            Text(stringResource(R.string.analysis_sections), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                analyticsSections.forEach { section -> FilterChip(selected = section in selection.sections,
                    enabled = enabled, onClick = { onChange(selection.toggle(section)) }, label = { Text(analyticsLabel(section)) }) }
            }
        }
        if (hasDetails) TextButton(onClick = { detailsExpanded = !detailsExpanded }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(if (detailsExpanded) R.string.analysis_hide_details else R.string.analysis_show_details))
        }
        AnimatedVisibility(visible = detailsExpanded && hasDetails, enter = expandVertically(tween(300)) + fadeIn(tween(250)), exit = shrinkVertically(tween(250)) + fadeOut(tween(200))) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            analyticsSections.filter { it in selection.sections && it in setOf("BODY_METRICS", "VITAL_SIGNS", "ACTIVITY", "SLEEP") }.forEach { section ->
                Text(stringResource(R.string.analysis_source_for, analyticsLabel(section)), style = MaterialTheme.typography.labelLarge)
                val sources = supportedSources(options, section)
                if (sources.isEmpty()) Text(stringResource(R.string.analysis_no_source), color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    sources.forEach { source ->
                        val label = listOfNotNull(analyticsLabel(source.text("sourceType").orEmpty()), source.text("sourceApp"), source.text("connectionStatus")?.let { analyticsLabel(it) }).joinToString(" · ")
                        FilterChip(selected = selection.sources[section] == source, enabled = enabled,
                            onClick = { onChange(selection.copy(sources = selection.sources + (section to source))) }, label = { Text(label) })
                    }
                }
            }
            if ("GOALS" in selection.sections) {
                if (goals.isEmpty()) Text(stringResource(R.string.analysis_no_goals))
                goals.forEach { goal ->
                    val id = goal.text("id") ?: return@forEach
                    FilterChip(selected = id in selection.goalIds, enabled = enabled && (selection.goalIds.size < 10 || id in selection.goalIds),
                        onClick = { onChange(selection.copy(goalIds = if (id in selection.goalIds) selection.goalIds - id else selection.goalIds + id)) },
                        label = { Text("${analyticsLabel(goal.text("type").orEmpty())} · ${goal.text("targetValue").orEmpty()} ${analyticsUnit(goal.text("unit").orEmpty())}") })
                }
            }
            }
        }
    }
}
