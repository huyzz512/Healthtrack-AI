package com.healthtrackai.app.feature.healthconnect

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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.healthtrackai.app.core.common.LoadableState
import com.healthtrackai.app.core.di.healthTrackEntryPoint
import com.healthtrackai.app.core.healthconnect.domain.HealthConnectAvailability
import com.healthtrackai.app.core.healthconnect.domain.HealthConnectGateway
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow

typealias HealthConnectUiState = LoadableState<HealthConnectAvailability>

sealed interface HealthConnectUiEvent {
    data object RefreshAvailability : HealthConnectUiEvent
}

sealed interface HealthConnectUiEffect {
    data class ShowMessage(val message: String) : HealthConnectUiEffect
}

class HealthConnectViewModel(private val gateway: HealthConnectGateway) : ViewModel() {
    private val _uiState = MutableStateFlow<HealthConnectUiState>(LoadableState.Loading)
    val uiState: StateFlow<HealthConnectUiState> = _uiState.asStateFlow()
    private val effectChannel = Channel<HealthConnectUiEffect>(Channel.BUFFERED)
    val effects = effectChannel.receiveAsFlow()

    init { refreshAvailability(showConfirmation = false) }

    fun onEvent(event: HealthConnectUiEvent) {
        when (event) {
            HealthConnectUiEvent.RefreshAvailability -> refreshAvailability(showConfirmation = true)
        }
    }

    private fun refreshAvailability(showConfirmation: Boolean) {
        _uiState.value = runCatching { LoadableState.Content(gateway.availability()) }
            .getOrElse { LoadableState.Error("Không kiểm tra được khả năng sử dụng Health Connect.") }
        if (showConfirmation) effectChannel.trySend(HealthConnectUiEffect.ShowMessage("Đã kiểm tra lại trạng thái Health Connect."))
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun HealthConnectRoute(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val gateway = remember(context) { healthTrackEntryPoint(context).healthConnectGateway() }
    val factory = remember(gateway) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = HealthConnectViewModel(gateway) as T
        }
    }
    val viewModel: HealthConnectViewModel = viewModel(factory = factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is HealthConnectUiEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
            }
        }
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Health Connect") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại") }
                },
                actions = {
                    IconButton(onClick = { viewModel.onEvent(HealthConnectUiEvent.RefreshAvailability) }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Kiểm tra lại")
                    }
                },
            )
        },
    ) { padding ->
        HealthConnectScreen(state, viewModel::onEvent, Modifier.padding(padding))
    }
}

@Composable
fun HealthConnectScreen(state: HealthConnectUiState, onEvent: (HealthConnectUiEvent) -> Unit, modifier: Modifier = Modifier) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, top = 18.dp, end = 18.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("ĐỒNG BỘ DỮ LIỆU", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                Text("Health Connect", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Chọn và đồng bộ dữ liệu sức khỏe từ thiết bị theo quyền bạn cấp.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            ConnectCard(
                icon = { Icon(Icons.Rounded.HealthAndSafety, contentDescription = null) },
                title = "Khả năng trên thiết bị",
            ) {
                when (state) {
                    LoadableState.Loading -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator()
                        Text("Đang kiểm tra thiết bị…")
                    }
                    LoadableState.Empty -> Text("Chưa có trạng thái thiết bị.")
                    is LoadableState.Error -> Text(state.message, color = MaterialTheme.colorScheme.error)
                    is LoadableState.Offline -> Text(state.message, color = MaterialTheme.colorScheme.error)
                    is LoadableState.Unavailable -> Text(state.reason, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    is LoadableState.Content -> AvailabilityContent(state.value)
                }
                OutlinedButton(onClick = { onEvent(HealthConnectUiEvent.RefreshAvailability) }) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null)
                    Text("Kiểm tra lại")
                }
            }
        }
        item {
            ConnectCard(
                icon = { Icon(Icons.Rounded.FavoriteBorder, contentDescription = null) },
                title = "Quyền truy cập",
            ) {
                Text(
                    "Chưa yêu cầu quyền đọc dữ liệu. Bạn sẽ chọn loại dữ liệu và cấp quyền riêng trước khi ứng dụng đọc Health Connect.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text("Bước chân · nhịp tim · giấc ngủ · vận động · cân nặng · chiều cao", style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            ConnectCard(
                icon = { Icon(Icons.Rounded.CloudSync, contentDescription = null) },
                title = "Đồng bộ với tài khoản",
            ) {
                Text(
                    "Chưa kết nối luồng đồng bộ với máy chủ. Quyền Health Connect trên thiết bị và sự đồng ý tải dữ liệu lên máy chủ là hai lựa chọn riêng.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "Khi được kết nối, trạng thái từng loại dữ liệu sẽ cho biết đang đồng bộ, đã xác nhận, còn thiếu dữ liệu hay cần đồng bộ lại.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Text(
                    "Dữ liệu nhập từ Health Connect được giữ riêng theo nguồn và không ghi đè bản ghi nhập tay.",
                    modifier = Modifier.padding(18.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun ConnectCard(icon: @Composable () -> Unit, title: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                icon()
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            content()
        }
    }
}

@Composable
private fun AvailabilityContent(availability: HealthConnectAvailability) {
    val message = when (availability) {
        HealthConnectAvailability.Available -> "Thiết bị hỗ trợ Health Connect."
        HealthConnectAvailability.ProviderUpdateRequired -> "Cần cập nhật nhà cung cấp Health Connect trên thiết bị."
        HealthConnectAvailability.Unavailable -> "Thiết bị hiện chưa hỗ trợ Health Connect."
        is HealthConnectAvailability.Unknown -> "Chưa nhận diện được trạng thái SDK (${availability.sdkStatus})."
    }
    Text(message, style = MaterialTheme.typography.bodyMedium)
}
