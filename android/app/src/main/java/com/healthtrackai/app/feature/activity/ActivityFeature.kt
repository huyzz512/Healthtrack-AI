package com.healthtrackai.app.feature.activity

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.healthtrackai.app.core.domain.LocalHealthEntryRepository
import com.healthtrackai.app.core.presentation.FoundationFeature
import com.healthtrackai.app.core.presentation.FoundationFeatureRoute
import com.healthtrackai.app.core.presentation.FoundationFeatureViewModel
import com.healthtrackai.app.core.presentation.FoundationUiEffect
import com.healthtrackai.app.core.presentation.FoundationUiEvent
import com.healthtrackai.app.core.presentation.FoundationUiState
import com.healthtrackai.app.core.presentation.foundationFeatureViewModel

typealias ActivityUiState = FoundationUiState
typealias ActivityUiEvent = FoundationUiEvent
typealias ActivityUiEffect = FoundationUiEffect

class ActivityViewModel(repository: LocalHealthEntryRepository) :
    FoundationFeatureViewModel(FoundationFeature.Activity, repository)

@Composable
fun ActivityRoute(
    onBack: () -> Unit,
    viewModel: ActivityViewModel = foundationFeatureViewModel("activity", ActivityViewModel::class) { ActivityViewModel(it) },
) {
    FoundationFeatureRoute(viewModel) { state, onEvent -> ActivityScreen(state, onEvent, onBack) }
}

@Suppress("UNUSED_PARAMETER")
@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun ActivityScreen(state: ActivityUiState, onEvent: (ActivityUiEvent) -> Unit, onBack: () -> Unit) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { androidx.compose.material3.Text("Hoạt động") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại") }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(start = 18.dp, top = 20.dp, end = 18.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("VẬN ĐỘNG", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    Text("Hoạt động & mục tiêu", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Theo dõi workout và tiến độ mục tiêu theo ngày hoặc tuần.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = true, onClick = {}, label = { Text("Tuần này") })
                    FilterChip(selected = false, onClick = {}, label = { Text("Tháng này") })
                }
            }
            item {
                ActivitySectionCard(
                    icon = { Icon(Icons.Rounded.Timeline, contentDescription = null) },
                    title = "Tiến độ hoạt động",
                    subtitle = "Số liệu được tổng hợp từ một nguồn đã chọn, không cộng lẫn nguồn nhập tay và Health Connect.",
                ) {
                    Text("Chưa có dữ liệu hoạt động cho khoảng thời gian này.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item {
                ActivitySectionCard(
                    icon = { Icon(Icons.Rounded.Flag, contentDescription = null) },
                    title = "Mục tiêu của bạn",
                    subtitle = "Mục tiêu ngày hoặc tuần · bước chân, phút vận động, buổi tập, quãng đường hoặc kcal.",
                ) {
                    Text("Mục tiêu đã lưu sẽ hiển thị tại đây cùng tiến độ và trạng thái dữ liệu.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item {
                ActivitySectionCard(
                    icon = { Icon(Icons.Rounded.FitnessCenter, contentDescription = null) },
                    title = "Nhật ký workout",
                    subtitle = "Nguồn nhập tay và Health Connect được phân biệt rõ ràng.",
                ) {
                    Text("Chưa có workout để hiển thị.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(18.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(Icons.Rounded.Lightbulb, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Gợi ý vận động · MOCK", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onTertiaryContainer, fontWeight = FontWeight.Bold)
                            Text(
                                "Gợi ý là nội dung tham khảo, không phải lời khuyên y tế. Khi backend trả về gợi ý, nhãn và trạng thái của gợi ý sẽ được hiển thị tại đây.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        }
                    }
                }
            }
            item {
                Text(
                    "Kết nối dữ liệu hoạt động với tài khoản đang được hoàn thiện. Màn hình hiện không hiển thị số liệu mẫu.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ActivitySectionCard(
    icon: @Composable () -> Unit,
    title: String,
    subtitle: String,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                icon()
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            content()
        }
    }
}
