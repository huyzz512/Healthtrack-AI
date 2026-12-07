package com.healthtrackai.app.feature.reports

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.healthtrackai.app.core.di.healthTrackEntryPoint
import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.ApiFailure
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import com.healthtrackai.app.core.network.contract.PhaseApi
import com.healthtrackai.app.feature.auth.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import okhttp3.ResponseBody
import retrofit2.Response
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

data class ReportsUiState(val loading: Boolean = true, val saving: Boolean = false, val reports: List<JsonObject> = emptyList(), val error: String? = null, val message: String? = null)

class ReportsViewModel(private val api: PhaseApi, private val auth: AuthRepository) : ViewModel() {
    private val mutable = MutableStateFlow(ReportsUiState())
    val state = mutable.asStateFlow()
    init { refresh() }
    fun refresh() = viewModelScope.launch {
        mutable.value = mutable.value.copy(loading = true, error = null)
        try { val r = auth.authorizedRequest { api.reports() }; check(r.isSuccessful) { "Không tải được báo cáo (${r.code()})." }; mutable.value = mutable.value.copy(loading = false, reports = r.body()?.data.orEmpty()) }
        catch (t: Throwable) { mutable.value = mutable.value.copy(loading = false, error = t.message ?: "Không tải được báo cáo.") }
    }
    fun create() = viewModelScope.launch {
        mutable.value = mutable.value.copy(saving = true, error = null)
        try {
            val today = LocalDate.now(ZoneId.systemDefault())
            val body = buildJsonObject { put("startDate", today.minusDays(6).toString()); put("endDate", today.toString()); put("timezone", ZoneId.systemDefault().id); put("sections", buildJsonArray { add("NUTRITION"); add("MOOD") }); put("includeAiSummary", false) }
            val response = auth.authorizedRequest { api.createReport(UUID.randomUUID().toString(), body) }
            if (!response.isSuccessful) throw ApiFailure("HTTP_${response.code()}", response.code())
            mutable.value = mutable.value.copy(saving = false, message = "Đã gửi yêu cầu. Báo cáo sẽ hiện khi máy chủ xử lý xong.")
            refresh()
        } catch (t: Throwable) { mutable.value = mutable.value.copy(saving = false, error = t.message ?: "Không tạo được báo cáo.") }
    }
    fun retry(report: JsonObject) = viewModelScope.launch {
        val id = report.str("id") ?: return@launch
        val version = report.int("version") ?: return@launch
        mutable.value = mutable.value.copy(saving = true, error = null)
        try { val response = auth.authorizedRequest { api.retryReport(id, UUID.randomUUID().toString(), buildJsonObject { put("expectedVersion", version) }) }; if (!response.isSuccessful) throw ApiFailure("HTTP_${response.code()}", response.code()); mutable.value = mutable.value.copy(saving = false, message = "Đã gửi yêu cầu thử lại."); refresh() }
        catch (t: Throwable) { mutable.value = mutable.value.copy(saving = false, error = t.message ?: "Không thử lại được.") }
    }
    suspend fun content(id: String): ByteArray {
        val response = auth.authorizedRequest { api.reportContent(id) }
        if (!response.isSuccessful) throw ApiFailure("HTTP_${response.code()}", response.code())
        return response.body()?.bytes() ?: error("Tệp báo cáo rỗng.")
    }
}

@Composable
fun ReportsRoute(onBack: (() -> Unit)? = null) {
    val context = LocalContext.current.applicationContext; val entry = remember(context) { healthTrackEntryPoint(context) }
    val factory = remember(entry) { object : ViewModelProvider.Factory { @Suppress("UNCHECKED_CAST") override fun <T : ViewModel> create(modelClass: Class<T>): T = ReportsViewModel(entry.phaseApi(), entry.authRepository()) as T } }
    val vm: ReportsViewModel = viewModel(key = "reports", factory = factory); val state by vm.state.collectAsStateWithLifecycle()
    var pendingBytes by remember { mutableStateOf<ByteArray?>(null) }
    val createDocument = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val bytes = pendingBytes; if (uri != null && bytes != null) runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } }.onSuccess { }
        pendingBytes = null
    }
    val scope = rememberCoroutineScope()
    var downloadError by remember { mutableStateOf<String?>(null) }
    ReportsScreen(state, onBack, vm::refresh, vm::create, vm::retry, onDownload = { id ->
        scope.launch {
            try { pendingBytes = vm.content(id); createDocument.launch("healthtrack-report-$id.pdf"); downloadError = null }
            catch (failure: Throwable) { downloadError = failure.message ?: "Không tải được tệp báo cáo." }
        }
    }, downloadError = downloadError)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReportsScreen(state: ReportsUiState, onBack: (() -> Unit)?, refresh: () -> Unit, create: () -> Unit, retry: (JsonObject) -> Unit, onDownload: (String) -> Unit, downloadError: String?) {
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.message) { state.message?.let { snackbar.showSnackbar(it) } }
    Scaffold(snackbarHost = { SnackbarHost(snackbar) }, topBar = { TopAppBar(title = { Text("Báo cáo sức khỏe") }, navigationIcon = { if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Quay lại") } }, actions = { IconButton(onClick = refresh) { Icon(Icons.Rounded.Refresh, "Tải lại") } }) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 30.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text("Báo cáo dùng các nguồn và khoảng ngày đã chọn. Tóm tắt AI hiện không khả dụng trong hợp đồng báo cáo.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            item { Button(onClick = create, enabled = !state.saving, modifier = Modifier.fillMaxWidth()) { Text("Tạo báo cáo 7 ngày") } }
            if (state.loading || state.saving) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            state.error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
            downloadError?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
            if (state.reports.isEmpty() && !state.loading) item { Text("Chưa có báo cáo.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(state.reports, key = { it.str("id") ?: it.hashCode().toString() }) { report ->
                Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("${report.str("status") ?: "Báo cáo"} · ${report.str("startDate").orEmpty()} – ${report.str("endDate").orEmpty()}", fontWeight = FontWeight.Bold)
                        Text("${report.str("id").orEmpty()} · ${report.str("version").orEmpty()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row {
                            if (report.str("status") == "READY") TextButton(onClick = { report.str("id")?.let(onDownload) }) { Icon(Icons.Rounded.Download, null); Text("Tải PDF") }
                            if (report.str("status") == "FAILED") TextButton(enabled = !state.saving, onClick = { retry(report) }) { Text("Thử lại") }
                        }
                    }
                }
            }
        }
    }
}

private fun JsonObject.str(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
private fun JsonObject.int(key: String): Int? = this[key]?.jsonPrimitive?.intOrNull
