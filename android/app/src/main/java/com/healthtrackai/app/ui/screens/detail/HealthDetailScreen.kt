package com.healthtrackai.app.ui.screens.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.MedicalInformation
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.healthtrackai.app.core.common.LoadableState
import com.healthtrackai.app.core.presentation.FeatureAvailability
import com.healthtrackai.app.core.presentation.FeatureAvailabilityStatus
import com.healthtrackai.app.core.presentation.FoundationFeature
import com.healthtrackai.app.core.presentation.availability
import com.healthtrackai.app.feature.bodymetrics.BodyMetricDto
import com.healthtrackai.app.ui.components.FeatureAvailabilityCard
import com.healthtrackai.app.ui.theme.HealthPalette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HealthDetailScreen(
    feature: FoundationFeature?,
    onBack: () -> Unit,
    bodyMetric: BodyMetricDto? = null,
    isLoadingBodyMetric: Boolean = false,
    bodyMetricError: String? = null,
) {
    val title = feature?.detailTitle() ?: "Chi tiết sức khỏe"
    val (icon, accent, summary) = detailHeader(feature)
    val availability = feature?.availability()?.let { status ->
        status.copy(
            state = LoadableState.Unavailable(unavailableReason(feature)),
        )
    } ?: FeatureAvailability(
        status = FeatureAvailabilityStatus.UNAVAILABLE,
        state = LoadableState.Unavailable("Không xác định được chức năng này."),
    )

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                DetailHero(
                    title = title,
                    summary = summary,
                    icon = icon,
                    accent = accent,
                    eyebrow = if (feature == FoundationFeature.BodyMetrics) "DỮ LIỆU TÀI KHOẢN" else "HEALTHTRACK AI",
                )
            }

            if (feature == FoundationFeature.BodyMetrics) {
                item {
                    SectionHeading(
                        title = "Chỉ số cơ thể",
                        subtitle = "Bản ghi mới nhất đã đồng bộ từ máy chủ",
                    )
                }
                when {
                    isLoadingBodyMetric -> item { LoadingMetricCard() }
                    bodyMetricError != null -> item {
                        MessageCard(
                            title = "Chưa tải được dữ liệu",
                            message = bodyMetricError,
                            accent = MaterialTheme.colorScheme.error,
                        )
                    }
                    bodyMetric == null -> item {
                        MessageCard(
                            title = "Chưa có số đo",
                            message = "Khi bạn ghi nhận số đo, cân nặng, chiều cao và BMI mới nhất sẽ xuất hiện tại đây.",
                            accent = accent,
                        )
                    }
                    else -> {
                        val metricDate = formatMeasuredDate(bodyMetric.measuredAt)
                        item {
                            MetricOverviewCard(
                                date = metricDate,
                                height = bodyMetric.heightCm?.let { "${formatBodyMetric(it)} cm" } ?: "Chưa ghi nhận",
                                weight = bodyMetric.weightKg?.let { "${formatBodyMetric(it)} kg" } ?: "Chưa ghi nhận",
                                bmi = bodyMetric.bmi?.let(::formatBodyMetric) ?: "Chưa ghi nhận",
                                accent = accent,
                            )
                        }
                        item {
                            MessageCard(
                                title = "Cách đọc BMI",
                                message = "BMI là chỉ số tham khảo được cung cấp cùng bản ghi. Chỉ số này không thay thế đánh giá hoặc chẩn đoán của chuyên gia y tế.",
                                accent = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            } else {
                item { FeatureAvailabilityCard(availability) }
            }
        }
    }
}

@Composable
private fun DetailHero(
    title: String,
    summary: String,
    icon: ImageVector,
    accent: Color,
    eyebrow: String,
) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = CircleShape,
                    color = accent.copy(alpha = 0.12f),
                    modifier = Modifier.size(52.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(26.dp))
                    }
                }
                Spacer(Modifier.size(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        eyebrow,
                        style = MaterialTheme.typography.labelMedium,
                        color = accent,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
            }
            Text(
                summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SectionHeading(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun LoadingMetricCard() {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(20.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Đang tải số đo", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("Đang đồng bộ dữ liệu từ máy chủ.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun MetricOverviewCard(date: String, height: String, weight: String, bmi: String, accent: Color) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Số đo gần nhất", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.secondaryContainer) {
                    Text(
                        "Đã đồng bộ",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Text(date, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            MetricValueRow("Cân nặng", weight, accent)
            MetricValueRow("Chiều cao", height, accent)
            MetricValueRow("BMI", bmi, accent)
        }
    }
}

@Composable
private fun MetricValueRow(label: String, value: String, accent: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, color = accent, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun MessageCard(title: String, message: String, accent: Color) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(18.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Surface(shape = CircleShape, color = accent.copy(alpha = 0.12f), modifier = Modifier.size(10.dp)) {}
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun FoundationFeature.detailTitle(): String = when (this) {
    FoundationFeature.Auth -> "Đăng nhập"
    FoundationFeature.Dashboard -> "Tổng quan"
    FoundationFeature.MedicalRecords -> "Hồ sơ y tế"
    FoundationFeature.HealthProfile -> "Hồ sơ sức khỏe"
    FoundationFeature.BodyMetrics -> "Chỉ số cơ thể"
    FoundationFeature.Vitals -> "Dấu hiệu sinh tồn"
    FoundationFeature.Reminders -> "Nhắc lịch"
    FoundationFeature.Nutrition -> "Dinh dưỡng"
    FoundationFeature.Mood -> "Tâm trạng"
    FoundationFeature.HealthConnect -> "Health Connect"
    FoundationFeature.AiAssistant -> "Trợ lý AI"
    FoundationFeature.Activity -> "Hoạt động"
    FoundationFeature.Analytics -> "Phân tích"
    FoundationFeature.Reports -> "Báo cáo sức khỏe"
    FoundationFeature.SmartAlerts -> "Cảnh báo theo dõi"
    FoundationFeature.Sleep -> "Giấc ngủ"
    FoundationFeature.Account -> "Tài khoản"
}

private fun unavailableReason(feature: FoundationFeature): String = when (feature) {
    FoundationFeature.Activity -> "Dữ liệu hoạt động chưa được tích hợp đầy đủ trên Android."
    FoundationFeature.Analytics -> "Chưa có dữ liệu phân tích để hiển thị trên màn hình này."
    FoundationFeature.Reports -> "Dịch vụ báo cáo chưa được kết nối."
    FoundationFeature.AiAssistant -> "Trợ lý AI chưa khả dụng trong phiên bản hiện tại."
    FoundationFeature.HealthConnect -> "Kết nối Health Connect chưa khả dụng trong phiên bản hiện tại."
    FoundationFeature.Sleep -> "Theo dõi giấc ngủ chưa khả dụng trong phiên bản hiện tại."
    else -> "Chức năng này hiện chưa có dữ liệu để hiển thị."
}

@Composable
private fun detailHeader(feature: FoundationFeature?): Triple<ImageVector, Color, String> {
    val icon = when (feature) {
        FoundationFeature.Activity -> Icons.AutoMirrored.Rounded.DirectionsRun
        FoundationFeature.Mood -> Icons.Rounded.Mood
        FoundationFeature.Nutrition -> Icons.Rounded.Restaurant
        FoundationFeature.Reminders -> Icons.Rounded.NotificationsActive
        FoundationFeature.BodyMetrics -> Icons.Rounded.Straighten
        FoundationFeature.Vitals -> Icons.Rounded.FavoriteBorder
        FoundationFeature.MedicalRecords -> Icons.Rounded.MedicalInformation
        FoundationFeature.HealthProfile, FoundationFeature.HealthConnect -> Icons.Rounded.HealthAndSafety
        FoundationFeature.Sleep -> Icons.Rounded.Bedtime
        FoundationFeature.Analytics, FoundationFeature.Reports -> Icons.Rounded.Assessment
        FoundationFeature.AiAssistant -> Icons.Rounded.AutoAwesome
        FoundationFeature.SmartAlerts -> Icons.Rounded.NotificationsActive
        FoundationFeature.Auth, FoundationFeature.Account, FoundationFeature.Dashboard, null -> Icons.Rounded.Person
    }
    val accent = if (feature == FoundationFeature.BodyMetrics) HealthPalette.NutritionAccent else MaterialTheme.colorScheme.primary
    val summary = if (feature == FoundationFeature.BodyMetrics) {
        "Theo dõi các số đo cơ thể được lưu trong tài khoản của bạn."
    } else {
        feature?.let(::localizedSummary) ?: "Thông tin sức khỏe của bạn được trình bày tại đây."
    }
    return Triple(icon, accent, summary)
}

private fun localizedSummary(feature: FoundationFeature): String = when (feature) {
    FoundationFeature.Auth -> "Đăng nhập và quản lý phiên người dùng."
    FoundationFeature.Dashboard -> "Tổng quan sức khỏe và lối tắt chức năng."
    FoundationFeature.HealthProfile -> "Thông tin hồ sơ sức khỏe cá nhân."
    FoundationFeature.MedicalRecords -> "Tài liệu và hồ sơ sức khỏe cá nhân."
    FoundationFeature.Vitals -> "Theo dõi các dấu hiệu sinh tồn."
    FoundationFeature.Reminders -> "Quản lý lịch nhắc và thông báo trên thiết bị."
    FoundationFeature.Nutrition -> "Theo dõi dinh dưỡng và lượng nước."
    FoundationFeature.Mood -> "Ghi nhận tâm trạng theo thời gian."
    FoundationFeature.Activity -> "Theo dõi hoạt động thể chất."
    FoundationFeature.Analytics, FoundationFeature.Reports -> "Xem thông tin sức khỏe và trạng thái dữ liệu hiện có."
    FoundationFeature.HealthConnect -> "Kết nối quyền truy cập dữ liệu sức khỏe."
    FoundationFeature.AiAssistant -> "Trợ lý thông tin sức khỏe theo quyền đồng ý đã cấp."
    FoundationFeature.Sleep -> "Theo dõi thời lượng và chất lượng giấc ngủ."
    FoundationFeature.BodyMetrics -> "Theo dõi các chỉ số cơ thể."
    FoundationFeature.Account -> "Đăng nhập và quản lý thông tin tài khoản."
    FoundationFeature.SmartAlerts -> "Theo dõi ngưỡng cá nhân do bạn cấu hình."
}

private fun formatMeasuredDate(value: String): String = runCatching {
    val date = LocalDate.parse(value.take(10))
    "Ngày đo: ${date.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("vi-VN")))}"
}.getOrElse { "Ngày đo: $value" }

private fun formatBodyMetric(value: Double): String =
    String.format(Locale.forLanguageTag("vi-VN"), "%.1f", value)
