package com.healthtrackai.app.ui.screens.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.unit.sp
import com.healthtrackai.app.core.common.LoadableState
import com.healthtrackai.app.core.presentation.FeatureAvailability
import com.healthtrackai.app.core.presentation.FeatureAvailabilityStatus
import com.healthtrackai.app.core.presentation.FoundationFeature
import com.healthtrackai.app.core.presentation.availability
import com.healthtrackai.app.feature.bodymetrics.BodyMetricDto
import com.healthtrackai.app.ui.components.FeatureAvailabilityCard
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
    val title = feature?.title ?: "Chi tiết sức khỏe"
    val (icon, accent, summary) = detailHeader(feature)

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
            contentPadding = PaddingValues(start = 18.dp, top = 10.dp, end = 18.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(18.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(28.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                            Text(
                                summary,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 19.sp,
                            )
                        }
                    }
                }
            }
            if (feature == FoundationFeature.BodyMetrics) {
                item {
                    Text("Số đo từ máy chủ", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                if (isLoadingBodyMetric) {
                    item {
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                            Text("Đang tải số đo từ máy chủ…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else if (bodyMetric == null) {
                    item {
                        Text(
                            bodyMetricError
                                ?: "Chưa có số đo trên máy chủ. Bạn có thể ghi cân nặng từ màn hình Tổng quan.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 20.sp,
                        )
                    }
                } else {
                    val metrics = listOf(
                        DetailMetric(
                            label = "Chiều cao",
                            value = bodyMetric.heightCm?.let { "${formatBodyMetric(it)} cm" } ?: "Chưa ghi nhận",
                            note = "Số đo mới nhất trên máy chủ.",
                        ),
                        DetailMetric(
                            label = "Cân nặng",
                            value = bodyMetric.weightKg?.let { "${formatBodyMetric(it)} kg" } ?: "Chưa ghi nhận",
                            note = "Số đo mới nhất trên máy chủ.",
                        ),
                        DetailMetric(
                            label = "Chỉ số BMI",
                            value = bodyMetric.bmi?.let(::formatBodyMetric) ?: "Chưa ghi nhận",
                            note = "Chỉ số tham khảo, không phải chẩn đoán.",
                        ),
                    )
                    items(metrics.size, key = { index -> metrics[index].label }) { index ->
                        DetailMetricCard(metrics[index], accent)
                    }
                }
                item {
                    Text(
                        "Lịch sử số đo chưa được hiển thị tại màn hình này.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                item {
                    FeatureAvailabilityCard(
                        feature?.availability() ?: FeatureAvailability(
                            status = FeatureAvailabilityStatus.UNAVAILABLE,
                            state = LoadableState.Unavailable(
                                "Không xác định được chức năng này. Không có dữ liệu để hiển thị.",
                            ),
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailMetricCard(metric: DetailMetric, accent: Color) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(metric.label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(metric.value, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = accent)
            Text(
                metric.note,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 17.sp,
            )
        }
    }
}

private data class DetailMetric(
    val label: String,
    val value: String,
    val note: String,
)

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
        FoundationFeature.HealthProfile,
        FoundationFeature.HealthConnect,
        -> Icons.Rounded.HealthAndSafety
        FoundationFeature.Sleep -> Icons.Rounded.Bedtime
        FoundationFeature.Analytics,
        FoundationFeature.Reports,
        -> Icons.Rounded.Assessment
        FoundationFeature.AiAssistant -> Icons.Rounded.AutoAwesome
        FoundationFeature.Auth,
        FoundationFeature.Account,
        FoundationFeature.Dashboard,
        null,
        -> Icons.Rounded.Person
    }
    val accent = if (feature == FoundationFeature.BodyMetrics) {
        com.healthtrackai.app.ui.theme.HealthPalette.NutritionAccent
    } else {
        MaterialTheme.colorScheme.primary
    }
    val summary = if (feature == FoundationFeature.BodyMetrics) {
        "Số đo cơ thể được truy vấn từ máy chủ."
    } else {
        "Trạng thái hiện tại của chức năng và dữ liệu khả dụng."
    }
    return Triple(icon, accent, summary)
}

private fun formatBodyMetric(value: Double): String =
    String.format(Locale.forLanguageTag("vi-VN"), "%.1f", value)
