package com.healthtrackai.app.ui.screens.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Assessment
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
) {
    val largeText = LocalDensity.current.fontScale >= 1.5f
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, top = 20.dp, end = 18.dp, bottom = 80.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            HealthScreenHeader("Hồ sơ", "Thông tin cá nhân và cài đặt")
        }
        item {
            Card(
                shape = RoundedCornerShape(24.dp),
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
                                    Text(accountName ?: "Chưa đăng nhập", fontWeight = FontWeight.Bold, color = Ink)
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
                                        if (accountName == null) "Đăng nhập để đồng bộ hồ sơ" else "Tài khoản được đồng bộ từ máy chủ",
                                        color = Muted,
                                    )
                                }
                            }
                            Button(
                                onClick = { onNavigate(FoundationFeature.Auth) },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondaryContainer, contentColor = Teal),
                            ) {
                                Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(20.dp))
                                Text("Đăng nhập", Modifier.padding(start = 8.dp))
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
                                accountName ?: "Chưa đăng nhập",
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
                                if (accountName == null) "Đăng nhập để đồng bộ hồ sơ"
                                else "Tài khoản được đồng bộ từ máy chủ",
                                fontSize = 11.sp,
                                color = Muted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Button(
                            onClick = { onNavigate(FoundationFeature.Auth) },
                            modifier = Modifier.width(92.dp),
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
                                Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(17.dp))
                                Text("Đăng nhập", fontSize = 9.sp, lineHeight = 11.sp, textAlign = TextAlign.Center)
                            }
                        }
                    }
                    androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    if (largeText) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ProfileMetricColumn(bodyMetric?.heightCm?.let { "${formatBodyMetric(it)} cm" } ?: "Chưa ghi nhận", "Chiều cao", Modifier.fillMaxWidth())
                        androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        ProfileMetricColumn(bodyMetric?.weightKg?.let { "${formatBodyMetric(it)} kg" } ?: "Chưa ghi nhận", "Cân nặng", Modifier.fillMaxWidth())
                        androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        ProfileMetricColumn(bodyMetric?.bmi?.let(::formatBodyMetric) ?: "Chưa ghi nhận", "BMI", Modifier.fillMaxWidth())
                    } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        ProfileMetricColumn(
                            bodyMetric?.heightCm?.let { "${formatBodyMetric(it)} cm" } ?: "Chưa ghi nhận",
                            "Chiều cao",
                            Modifier.weight(1f),
                        )
                        Box(Modifier.width(1.dp).height(38.dp).background(MaterialTheme.colorScheme.outlineVariant))
                        ProfileMetricColumn(
                            bodyMetric?.weightKg?.let { "${formatBodyMetric(it)} kg" } ?: "Chưa ghi nhận",
                            "Cân nặng",
                            Modifier.weight(1f),
                        )
                        Box(Modifier.width(1.dp).height(38.dp).background(MaterialTheme.colorScheme.outlineVariant))
                        ProfileMetricColumn(
                            bodyMetric?.bmi?.let(::formatBodyMetric) ?: "Chưa ghi nhận",
                            "BMI",
                            Modifier.weight(1f),
                        )
                    }
                    Text(bodyMetric?.let { "Bạn tự nhập · Lần đo gần nhất: ${bodyMeasurementTime(it.measuredAt)}" } ?: "Bạn chưa nhập số đo cơ thể.", style = MaterialTheme.typography.bodySmall, color = Muted)
                    androidx.compose.material3.TextButton(onClick = { onNavigate(FoundationFeature.BodyMetrics) }) { Text("Nhập số đo") }
                    androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    if (largeText) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ProfileMetricColumn(healthProfile?.birthDate ?: "Chưa ghi nhận", "Ngày sinh", Modifier.fillMaxWidth())
                        androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        ProfileMetricColumn(healthProfile?.sex?.let(::healthSexLabel) ?: "Chưa ghi nhận", "Giới tính", Modifier.fillMaxWidth())
                        androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        ProfileMetricColumn(healthProfile?.bloodType ?: "Chưa ghi nhận", "Nhóm máu", Modifier.fillMaxWidth())
                    } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        ProfileMetricColumn(
                            healthProfile?.birthDate ?: "Chưa ghi nhận",
                            "Ngày sinh",
                            Modifier.weight(1f),
                        )
                        Box(Modifier.width(1.dp).height(38.dp).background(MaterialTheme.colorScheme.outlineVariant))
                        ProfileMetricColumn(
                            healthProfile?.sex?.let(::healthSexLabel) ?: "Chưa ghi nhận",
                            "Giới tính",
                            Modifier.weight(1f),
                        )
                        Box(Modifier.width(1.dp).height(38.dp).background(MaterialTheme.colorScheme.outlineVariant))
                        ProfileMetricColumn(
                            healthProfile?.bloodType ?: "Chưa ghi nhận",
                            "Nhóm máu",
                            Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        item { SectionTitle("Quản lý sức khỏe", "Mở màn hình để xem trạng thái từng chức năng") }
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(Modifier.fillMaxWidth()) {
                    ProfileAccessRow(
                        "Chỉ số cơ thể",
                        when {
                            isLoadingBodyMetric -> "Đang tải từ máy chủ…"
                            bodyMetricError != null -> "Không tải được số đo máy chủ"
                            bodyMetric != null -> "Số đo bạn nhập gần nhất"
                            else -> "Bạn chưa nhập số đo"
                        },
                        Icons.Rounded.Straighten,
                    ) {
                        onNavigate(FoundationFeature.BodyMetrics)
                    }
                    InsetDivider()
                    ProfileAccessRow(
                        "Hồ sơ sức khỏe",
                        when {
                            isLoadingHealthProfile -> "Đang tải từ máy chủ…"
                            healthProfileError != null -> "Không tải được hồ sơ sức khỏe"
                            healthProfile != null && healthProfile.version > 0 -> "Đã đồng bộ, phiên bản ${healthProfile.version}"
                            healthProfile != null -> "Chưa có thông tin khai báo"
                            else -> "Chưa tải được hồ sơ sức khỏe"
                        },
                        Icons.Rounded.HealthAndSafety,
                    ) {
                        onNavigate(FoundationFeature.HealthProfile)
                    }
                    InsetDivider()
                    ProfileAccessRow(
                        "Hồ sơ y tế",
                        FoundationFeature.MedicalRecords.availability()?.status?.label.orEmpty(),
                        Icons.Rounded.MedicalInformation,
                    ) {
                        onNavigate(FoundationFeature.MedicalRecords)
                    }
                    InsetDivider()
                    ProfileAccessRow(
                        "Nhắc lịch",
                        "Nhắc nước được đồng bộ với máy chủ",
                        Icons.Rounded.NotificationsActive,
                    ) {
                        onNavigate(FoundationFeature.Reminders)
                    }
                    InsetDivider()
                    ProfileAccessRow(
                        "Cảnh báo theo dõi",
                        "Ngưỡng do bạn tự cấu hình · thông tin tham khảo",
                        Icons.Rounded.NotificationsActive,
                    ) {
                        onNavigate(FoundationFeature.SmartAlerts)
                    }
                    InsetDivider()
                    ProfileAccessRow(
                        "Báo cáo sức khỏe",
                        FoundationFeature.Reports.availability()?.status?.label.orEmpty(),
                        Icons.Rounded.Assessment,
                    ) {
                        onNavigate(FoundationFeature.Reports)
                    }
                }
            }
        }
        item { SectionTitle("Mục tiêu cá nhân", "Mục tiêu nước lấy từ nhắc uống nước trên máy chủ") }
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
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
                    Text(stringResource(R.string.steps_goal_unavailable), color = Muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        FoundationFeature.Activity.availability()?.let { availability ->
            item { FeatureAvailabilityCard(availability) }
        }
        item { SectionTitle("Cài đặt ứng dụng", "Tùy chọn được áp dụng trực tiếp trên giao diện") }
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                ThemeModeSettingRow(themeMode, onThemeModeChange)
            }
        }
        item {
            Text(
                "Chiều cao, cân nặng và BMI chỉ hiển thị khi có số đo trên máy chủ.",
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                fontSize = 12.sp,
                color = Muted,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private fun formatBodyMetric(value: Double): String =
    bodyMeasurementNumber(value)

private fun healthSexLabel(value: String): String = when (HealthSex.fromWire(value)) {
    HealthSex.FEMALE -> "Nữ"
    HealthSex.MALE -> "Nam"
    HealthSex.OTHER -> "Khác"
    HealthSex.UNSPECIFIED -> "Chưa xác định"
    HealthSex.UNKNOWN -> "Không rõ"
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
        if (!largeText) androidx.compose.material3.Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
            Text("Xem", Modifier.padding(horizontal = 13.dp, vertical = 8.dp), color = Teal, fontSize = 11.sp, fontWeight = FontWeight.Bold)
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
                Column(Modifier.fillMaxWidth()) {
                    ThemeMode.entries.forEach { option ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onModeChange(option) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = mode == option, onClick = { onModeChange(option) })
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
