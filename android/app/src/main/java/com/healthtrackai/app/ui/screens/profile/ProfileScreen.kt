package com.healthtrackai.app.ui.screens.profile

import com.healthtrackai.app.core.presentation.formatHealthDate

import androidx.compose.material.icons.rounded.ManageAccounts

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.MedicalInformation
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.res.pluralStringResource
import com.healthtrackai.app.feature.dashboard.OverviewSummaryStatus
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import com.healthtrackai.app.R
import com.healthtrackai.app.core.presentation.FoundationFeature
import com.healthtrackai.app.core.designsystem.ThemeMode
import com.healthtrackai.app.core.presentation.availability
import com.healthtrackai.app.feature.bodymetrics.BodyMetricDto
import com.healthtrackai.app.feature.bodymetrics.bodyMeasurementNumber
import com.healthtrackai.app.feature.bodymetrics.bodyMeasurementTime
import com.healthtrackai.app.feature.healthprofile.HealthProfileDto
import com.healthtrackai.app.feature.healthprofile.HealthSex
import com.healthtrackai.app.ui.components.FeatureAvailabilityCard
import com.healthtrackai.app.ui.components.HealthScreenHeader
import com.healthtrackai.app.ui.components.MedicalIdCard
import java.util.Locale

private val Teal: Color
    @Composable get() = MaterialTheme.colorScheme.primary
private val Ink: Color
    @Composable get() = MaterialTheme.colorScheme.onSurface
private val Muted: Color
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

@Composable
fun ProfileScreen(
    onNavigate: (FoundationFeature) -> Unit,
    modifier: Modifier = Modifier,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onThemeModeChange: (ThemeMode) -> Unit = {},
    accountName: String? = null,
    bodyMetric: BodyMetricDto? = null,
    isLoadingBodyMetric: Boolean = false,
    bodyMetricError: String? = null,
    healthProfile: HealthProfileDto? = null,
    isLoadingHealthProfile: Boolean = false,
    healthProfileError: String? = null,
    waterTargetMl: Int? = null,
    activeGoalCount: Int? = null,
    activityStatus: OverviewSummaryStatus = OverviewSummaryStatus.LOADING,
) {
    val largeText = LocalDensity.current.fontScale >= 1.3f
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 128.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            HealthScreenHeader(stringResource(R.string.ui_profile_title), stringResource(R.string.ui_profile_description))
        }
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (largeText) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                androidx.compose.material3.Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.size(52.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Rounded.Person, null, tint = Teal, modifier = Modifier.size(29.dp))
                                    }
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(accountName ?: stringResource(R.string.overview_sign_in), fontWeight = FontWeight.Bold, color = Ink)
                                    Text(
                                        when {
                                            bodyMetric != null -> "Số đo bạn nhập"
                                            isLoadingBodyMetric -> "Đang tải số đo"
                                            bodyMetricError != null -> "Không tải được"
                                            else -> "Chưa có số đo"
                                        },
                                        color = Teal,
                                    )
                                    Text(
                                        if (accountName == null) stringResource(R.string.ui_profile_sign_in_description) else stringResource(R.string.ui_profile_synced_description),
                                        color = Muted,
                                    )
                                }
                            }
                            Button(
                                onClick = { onNavigate(profileAccountDestination(accountName)) },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondaryContainer, contentColor = Teal),
                            ) {
                                Icon(Icons.Rounded.ManageAccounts, contentDescription = null, modifier = Modifier.size(20.dp))
                                Text(stringResource(if (accountName != null) R.string.profile_account_action else R.string.profile_sign_in_action), Modifier.padding(start = 8.dp))
                            }
                        }
                    } else Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        androidx.compose.material3.Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(52.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Person, null, tint = Teal, modifier = Modifier.size(29.dp))
                            }
                        }
                        Column(
                            Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                accountName ?: stringResource(R.string.overview_sign_in),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = Ink,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            androidx.compose.material3.Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.align(Alignment.Start),
                            ) {
                                Text(
                                    when {
                                        bodyMetric != null -> "Số đo bạn nhập"
                                        isLoadingBodyMetric -> "Đang tải số đo"
                                        bodyMetricError != null -> "Không tải được"
                                        else -> "Chưa có số đo"
                                    },
                                    Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    color = Teal,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                )
                            }
                            Text(
                                if (accountName == null) stringResource(R.string.ui_profile_sign_in_description)
                                else stringResource(R.string.ui_profile_synced_description),
                                fontSize = 11.sp,
                                color = Muted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Button(
                            onClick = { onNavigate(profileAccountDestination(accountName)) },
                            modifier = Modifier.width(104.dp).heightIn(min = 56.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 7.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = Teal,
                            ),
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Icon(Icons.Rounded.ManageAccounts, contentDescription = null, modifier = Modifier.size(17.dp))
                                Text(stringResource(if (accountName != null) R.string.profile_account_action else R.string.profile_sign_in_action), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
                            }
                        }
                    }
                    androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    if (largeText) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ProfileMetricColumn(bodyMetric?.heightCm?.let { "${formatBodyMetric(it)} cm" } ?: stringResource(R.string.ui_profile_metric_missing), stringResource(R.string.analysis_height), Modifier.fillMaxWidth())
                        androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        ProfileMetricColumn(bodyMetric?.weightKg?.let { "${formatBodyMetric(it)} kg" } ?: stringResource(R.string.ui_profile_metric_missing), stringResource(R.string.analysis_weight), Modifier.fillMaxWidth())
                        androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        ProfileMetricColumn(bodyMetric?.bmi?.let(::formatBodyMetric) ?: stringResource(R.string.ui_profile_metric_missing), "BMI", Modifier.fillMaxWidth())
                    } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        ProfileMetricColumn(
                            bodyMetric?.heightCm?.let { "${formatBodyMetric(it)} cm" } ?: stringResource(R.string.ui_profile_metric_missing),
                            stringResource(R.string.analysis_height),
                            Modifier.weight(1f),
                        )
                        Box(Modifier.width(1.dp).height(38.dp).background(MaterialTheme.colorScheme.outlineVariant))
                        ProfileMetricColumn(
                            bodyMetric?.weightKg?.let { "${formatBodyMetric(it)} kg" } ?: stringResource(R.string.ui_profile_metric_missing),
                            stringResource(R.string.analysis_weight),
                            Modifier.weight(1f),
                        )
                        Box(Modifier.width(1.dp).height(38.dp).background(MaterialTheme.colorScheme.outlineVariant))
                        ProfileMetricColumn(
                            bodyMetric?.bmi?.let(::formatBodyMetric) ?: stringResource(R.string.ui_profile_metric_missing),
                            "BMI",
                            Modifier.weight(1f),
                        )
                    }
                    val formattedMeasureTime = bodyMetric?.measuredAt?.let { raw ->
                        runCatching {
                            java.time.Instant.parse(raw)
                                .atZone(java.time.ZoneId.systemDefault())
                                .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm · dd/MM/yyyy"))
                        }.getOrDefault(bodyMeasurementTime(raw))
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            formattedMeasureTime?.let { "Cập nhật $it" } ?: "Bạn chưa nhập số đo cơ thể.",
                            style = MaterialTheme.typography.labelSmall,
                            color = Muted,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = { onNavigate(FoundationFeature.BodyMetrics) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        ) { Text("Nhập số đo") }
                    }
                    androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    if (largeText) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ProfileMetricColumn(formatHealthDate(healthProfile?.birthDate) ?: stringResource(R.string.ui_profile_metric_missing), stringResource(R.string.ui_profile_birthday), Modifier.fillMaxWidth())
                        androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        ProfileMetricColumn(healthProfile?.sex?.let { healthSexLabel(it) } ?: stringResource(R.string.ui_profile_metric_missing), stringResource(R.string.ui_profile_sex), Modifier.fillMaxWidth())
                        androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        ProfileMetricColumn(healthProfile?.bloodType ?: stringResource(R.string.ui_profile_metric_missing), stringResource(R.string.ui_profile_blood), Modifier.fillMaxWidth())
                    } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        ProfileMetricColumn(
                            formatHealthDate(healthProfile?.birthDate) ?: stringResource(R.string.ui_profile_metric_missing),
                            stringResource(R.string.ui_profile_birthday),
                            Modifier.weight(1f),
                        )
                        Box(Modifier.width(1.dp).height(38.dp).background(MaterialTheme.colorScheme.outlineVariant))
                        ProfileMetricColumn(
                            healthProfile?.sex?.let { healthSexLabel(it) } ?: stringResource(R.string.ui_profile_metric_missing),
                            stringResource(R.string.ui_profile_sex),
                            Modifier.weight(1f),
                        )
                        Box(Modifier.width(1.dp).height(38.dp).background(MaterialTheme.colorScheme.outlineVariant))
                        ProfileMetricColumn(
                            healthProfile?.bloodType ?: stringResource(R.string.ui_profile_metric_missing),
                            stringResource(R.string.ui_profile_blood),
                            Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        item(key = "medical-id-card") {
            MedicalIdCard(
                healthProfile = healthProfile,
                isSignedIn = accountName != null,
                onEditProfile = { onNavigate(FoundationFeature.HealthProfile) },
                onExportReport = { onNavigate(FoundationFeature.Reports) },
            )
        }
        item { SectionTitle(stringResource(R.string.ui_profile_management), stringResource(R.string.ui_profile_management_description)) }
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(Modifier.fillMaxWidth()) {
                    ProfileAccessRow(
                        stringResource(R.string.ui_overview_body_metrics),
                        when {
                            isLoadingBodyMetric -> "Đang tải…"
                            bodyMetricError != null -> "Chưa tải được số đo"
                            bodyMetric != null -> "Số đo bạn nhập gần nhất"
                            else -> "Bạn chưa nhập số đo"
                        },
                        Icons.Rounded.Straighten,
                    ) {
                        onNavigate(FoundationFeature.BodyMetrics)
                    }
                    InsetDivider()
                    ProfileAccessRow(
                        stringResource(R.string.ui_profile_health_profile),
                        when {
                            isLoadingHealthProfile -> "Đang tải hồ sơ…"
                            healthProfileError != null -> stringResource(R.string.ui_profile_health_profile_error)
                            healthProfile != null && healthProfile.version > 0 -> "Nhóm máu, dị ứng và tiền sử bệnh"
                            healthProfile != null -> stringResource(R.string.ui_profile_profile_empty)
                            else -> stringResource(R.string.ui_profile_profile_not_loaded)
                        },
                        Icons.Rounded.HealthAndSafety,
                    ) {
                        onNavigate(FoundationFeature.HealthProfile)
                    }
                    InsetDivider()
                    ProfileAccessRow(
                        stringResource(R.string.ui_overview_medical_records),
                        stringResource(R.string.overview_medical_subtitle),
                        Icons.Rounded.MedicalInformation,
                    ) {
                        onNavigate(FoundationFeature.MedicalRecords)
                    }
                    InsetDivider()
                    ProfileAccessRow(
                        stringResource(R.string.ui_overview_quick_reminders),
                        stringResource(R.string.ui_profile_reminders_description),
                        Icons.Rounded.Alarm,
                    ) {
                        onNavigate(FoundationFeature.Reminders)
                    }
                    InsetDivider()
                    ProfileAccessRow(
                        stringResource(R.string.smart_alerts_title),
                        stringResource(R.string.ui_profile_alerts_description),
                        Icons.Rounded.NotificationsActive,
                    ) {
                        onNavigate(FoundationFeature.SmartAlerts)
                    }
                    InsetDivider()
                    ProfileAccessRow(
                        stringResource(R.string.report_title),
                        stringResource(R.string.profile_reports_subtitle),
                        Icons.Rounded.Assessment,
                    ) {
                        onNavigate(FoundationFeature.Reports)
                    }
                }
            }
        }
        item { SectionTitle(stringResource(R.string.ui_profile_goals), stringResource(R.string.ui_profile_goals_description)) }
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.water_goal_title), fontWeight = FontWeight.SemiBold, color = Ink)
                    Text(
                        waterTargetMl?.let { stringResource(R.string.water_goal_server_value, java.text.NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(it)) }
                            ?: stringResource(R.string.water_goal_missing),
                        color = Muted,
                    )
                    val goalsText = when {
                        accountName == null -> stringResource(R.string.profile_goals_sign_in)
                        activeGoalCount == 0 -> stringResource(R.string.profile_no_active_goals)
                        activeGoalCount != null -> pluralStringResource(R.plurals.profile_active_goals, activeGoalCount, activeGoalCount)
                        activityStatus == OverviewSummaryStatus.LOADING -> stringResource(R.string.overview_loading)
                        else -> stringResource(R.string.profile_goals_not_loaded)
                    }
                    Text(goalsText, color = Muted, style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { onNavigate(FoundationFeature.Activity) }) { Text(stringResource(R.string.profile_activity_action)) }
                }
            }
        }
        FoundationFeature.Activity.availability()?.let { availability ->
            item { FeatureAvailabilityCard(availability) }
        }
        item { SectionTitle(stringResource(R.string.ui_profile_settings), stringResource(R.string.ui_profile_settings_description)) }
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                ThemeModeSettingRow(themeMode, onThemeModeChange)
            }
        }
    }
}

internal fun profileAccountDestination(accountName: String?): FoundationFeature =
    if (accountName != null) FoundationFeature.Account else FoundationFeature.Auth

private fun formatBodyMetric(value: Double): String =
    java.text.NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN")).apply {
        minimumFractionDigits = 0
        maximumFractionDigits = 1
        isGroupingUsed = true
    }.format(value)

@Composable
private fun healthSexLabel(value: String): String = when (HealthSex.fromWire(value)) {
    HealthSex.FEMALE -> stringResource(R.string.ui_profile_sex_female)
    HealthSex.MALE -> stringResource(R.string.ui_profile_sex_male)
    HealthSex.OTHER -> stringResource(R.string.activity_other)
    HealthSex.UNSPECIFIED -> stringResource(R.string.ui_profile_sex_unspecified)
    HealthSex.UNKNOWN -> stringResource(R.string.ui_profile_sex_unknown)
}

@Composable
private fun ProfileMetricColumn(value: String, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier.padding(horizontal = 5.dp, vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            value,
            fontSize = if (value.length > 8) 10.sp else 15.sp,
            color = Teal,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(label, fontSize = 10.sp, color = Muted, maxLines = 2)
    }
}

@Composable
private fun ProfileAccessRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    val largeText = LocalDensity.current.fontScale >= 1.5f
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.material3.Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.size(38.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = Teal, modifier = Modifier.size(20.dp))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, color = Ink, maxLines = if (largeText) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
            Text(subtitle, fontSize = 11.sp, color = Muted, maxLines = if (largeText) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
        }
        if (!largeText) {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = Muted,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun SectionTitle(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Ink)
        Text(subtitle, fontSize = 12.sp, color = Muted)
    }
}

@Composable
private fun ThemeModeSettingRow(mode: ThemeMode, onModeChange: (ThemeMode) -> Unit) {
    val fontScale = LocalDensity.current.fontScale
    Row(
        Modifier.fillMaxWidth().padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(stringResource(R.string.theme_label), fontWeight = FontWeight.SemiBold, color = Ink)
            Text(stringResource(R.string.theme_description), fontSize = 12.sp, color = Muted)
            if (fontScale >= 1.5f) {
                Column(Modifier.fillMaxWidth().selectableGroup()) {
                    ThemeMode.entries.forEach { option ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                                selected = mode == option,
                                role = Role.RadioButton,
                                onClick = { onModeChange(option) },
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = mode == option, onClick = null)
                            Text(stringResource(when (option) {
                                ThemeMode.SYSTEM -> R.string.theme_system
                                ThemeMode.LIGHT -> R.string.theme_light
                                ThemeMode.DARK -> R.string.theme_dark
                            }))
                        }
                    }
                }
            } else {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    ThemeMode.entries.forEachIndexed { index, option ->
                        SegmentedButton(
                            selected = mode == option,
                            onClick = { onModeChange(option) },
                            shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(when (option) {
                                ThemeMode.SYSTEM -> R.string.theme_system
                                ThemeMode.LIGHT -> R.string.theme_light
                                ThemeMode.DARK -> R.string.theme_dark
                            }), maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InsetDivider() {
    androidx.compose.material3.HorizontalDivider(
        Modifier.padding(start = 62.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f),
    )
}
