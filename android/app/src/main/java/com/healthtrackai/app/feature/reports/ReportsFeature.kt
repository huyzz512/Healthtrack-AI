package com.healthtrackai.app.feature.reports

import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material.icons.rounded.Assessment
import com.healthtrackai.app.ui.components.HealthEmptyState
import com.healthtrackai.app.ui.components.HealthSkeletonCard

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.MedicalInformation
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.healthtrackai.app.R
import com.healthtrackai.app.core.di.healthTrackEntryPoint
import com.healthtrackai.app.core.network.contract.PhaseApi
import com.healthtrackai.app.feature.analytics.*
import com.healthtrackai.app.feature.auth.AuthRepository
import com.healthtrackai.app.feature.medicalrecords.CachedMedicalFile
import com.healthtrackai.app.feature.medicalrecords.MedicalRecordsCache
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID

data class ReportsUiState(
    val loading: Boolean = true, val saving: Boolean = false, val downloading: Boolean = false,
    val reports: List<JsonObject> = emptyList(), val hasMore: Boolean = false, val page: Int = 0,
    val selection: AnalyticsSelection = AnalyticsSelection(), val options: JsonObject? = null,
    val goals: List<JsonObject> = emptyList(), val error: String? = null, val message: String? = null,
)

class ReportsViewModel(private val api: PhaseApi, private val auth: AuthRepository, private val cache: MedicalRecordsCache) : ViewModel() {
    private val analytics = AnalyticsRepository(api, auth)
    private val mutable = MutableStateFlow(ReportsUiState())
    val state = mutable.asStateFlow()
    var pendingSave: CachedMedicalFile? = null
        private set
    private var createAttempt: Pair<JsonObject, String>? = null
    private val retryAttempts = mutableMapOf<String, Pair<Int, String>>()
    private var pendingAccount: String? = null
    init { loadOptions(); refresh() }
    fun change(selection: AnalyticsSelection) { if (!mutable.value.saving) mutable.update { it.copy(selection = selection, error = null) } }
    fun loadOptions() = viewModelScope.launch {
        try {
            val opts = analytics.options()
            mutable.update { it.copy(options = opts) }
            val goals = analytics.goals()
            mutable.update { it.copy(goals = goals) }
        }
        catch (failure: CancellationException) { throw failure }
        catch (failure: Exception) { mutable.update { it.copy(error = failure.analyticsMessage("Không tải được lựa chọn báo cáo.")) } }
    }
    fun refresh(more: Boolean = false) = viewModelScope.launch {
        if (more && (mutable.value.loading || !mutable.value.hasMore)) return@launch
        val page = if (more) mutable.value.page + 1 else 1
        mutable.update { it.copy(loading = true, error = null) }
        try {
            val response = auth.authorizedRequest { api.reports(page = page) }
            if (!response.isSuccessful) throw response.analyticsFailure()
            val body = response.body() ?: error("Phản hồi máy chủ không hợp lệ.")
            mutable.update { current ->
                current.copy(
                    loading = false,
                    reports = ((if (more) current.reports else emptyList()) + body.data).distinctBy { it.text("id") },
                    page = page,
                    hasMore = page.toLong() * body.meta.pageSize < body.meta.total,
                )
            }
        } catch (failure: CancellationException) {
            mutable.update { it.copy(loading = false) }
            throw failure
        } catch (failure: Exception) {
            mutable.update { it.copy(loading = false, error = failure.analyticsMessage("Không tải được báo cáo.")) }
        }
    }
    fun create() {
        if (mutable.value.saving) return
        val selection = mutable.value.selection
        mutate {
            val body = selection.request(report = true)
            val attempt = createAttempt?.takeIf { it.first == body } ?: (body to UUID.randomUUID().toString()).also { createAttempt = it }
            auth.authorizedRequest { api.createReport(attempt.second, body) }.analyticsData()
            createAttempt = null
            "Đã gửi yêu cầu tạo báo cáo."
        }
    }
    fun retry(report: JsonObject) {
        if (mutable.value.saving) return
        mutate {
            val id = requireNotNull(report.text("id"))
            val version = (report["version"] as? JsonPrimitive)?.intOrNull ?: error("Thiếu phiên bản báo cáo.")
            val attempt = retryAttempts[id]?.takeIf { it.first == version } ?: (version to UUID.randomUUID().toString()).also { retryAttempts[id] = it }
            auth.authorizedRequest { api.retryReport(id, attempt.second, buildJsonObject { put("expectedVersion", version) }) }.analyticsData()
            retryAttempts.remove(id)
            "Đã gửi yêu cầu thử lại."
        }
    }
    private fun mutate(block: suspend () -> String): Job {
        mutable.update { it.copy(saving = true, error = null, message = null) }
        return viewModelScope.launch {
            try {
                val message = block()
                mutable.update { it.copy(saving = false, message = message) }
                refresh()
            } catch (failure: CancellationException) {
                mutable.update { it.copy(saving = false) }
                throw failure
            } catch (failure: Exception) {
                mutable.update { it.copy(saving = false, error = failure.analyticsMessage("Không tạo được báo cáo.")) }
            }
        }
    }
    suspend fun poll(): Boolean {
        val pending = mutable.value.reports.filter { it.text("status") in setOf("REQUESTED", "GENERATING") }
        if (pending.isEmpty()) return false
        if (mutable.value.loading || mutable.value.saving) return true
        try {
            val updates = pending.associate { report ->
                val id = requireNotNull(report.text("id"))
                id to auth.authorizedRequest { api.report(id) }.analyticsData()
            }
            mutable.update { current -> current.copy(reports = current.reports.map { updates[it.text("id")] ?: it }) }
            return true
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            mutable.update { it.copy(error = failure.analyticsMessage("Không cập nhật được trạng thái báo cáo. Hãy tải lại.")) }
            return false
        }
    }
    suspend fun download(id: String): CachedMedicalFile {
        check(!mutable.value.downloading) { "Đang tải một báo cáo khác." }
        mutable.update { it.copy(downloading = true, error = null) }
        try {
            val account = auth.currentAccountId() ?: error("Hãy đăng nhập lại.")
            val response = auth.authorizedRequest { api.reportContent(id) }
            if (!response.isSuccessful) throw response.analyticsFailure()
            val body = response.body() ?: error("Tệp báo cáo rỗng.")
            val cached = withContext(Dispatchers.IO) {
                body.use {
                    val contentType = it.contentType()?.toString()?.substringBefore(';')
                    require(contentType == "application/pdf") { "Tệp báo cáo không đúng định dạng PDF. Hãy tải lại sau." }
                    cache.cacheDownload(id, it.byteStream(), contentType, it.contentLength())
                }
            }
            check(account == auth.currentAccountId()) { "Tài khoản đã thay đổi. Hãy tải lại báo cáo." }
            pendingSave = cached
            pendingAccount = account
            return cached
        } finally { mutable.update { it.copy(downloading = false) } }
    }
    fun downloadError(failure: Exception) { mutable.update { it.copy(error = failure.analyticsMessage("Không tải hoặc lưu được PDF.")) } }
    suspend fun fileForSave(): CachedMedicalFile {
        check(pendingAccount != null && pendingAccount == auth.currentAccountId()) { "Tài khoản đã thay đổi. Hãy tải lại báo cáo." }
        return pendingSave ?: error("Hãy tải lại báo cáo để lưu tệp.")
    }
    fun clearPendingSave() { pendingSave = null; pendingAccount = null }
    fun saved() { mutable.update { it.copy(message = "Đã lưu PDF vào vị trí bạn chọn.") } }
}

@Composable
fun ReportsRoute(onBack: (() -> Unit)? = null) {
    val context = LocalContext.current
    val entry = remember(context) { healthTrackEntryPoint(context.applicationContext) }
    val factory = remember(entry) { object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST") override fun <T : ViewModel> create(modelClass: Class<T>): T = ReportsViewModel(entry.phaseApi(), entry.authRepository(), entry.medicalRecordsFileCache()) as T
    } }
    val vm: ReportsViewModel = viewModel(key = "reports", factory = factory)
    val state by vm.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val missingPdfViewerMessage = stringResource(R.string.report_open_missing)
    var fileError by remember { mutableStateOf<String?>(null) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri == null) vm.clearPendingSave() else scope.launch {
            try {
                val file = vm.fileForSave()
                withContext(Dispatchers.IO) {
                    val output = context.contentResolver.openOutputStream(uri) ?: error("Không mở được vị trí lưu tệp.")
                    output.use { target -> file.file.inputStream().use { it.copyTo(target) } }
                }
                fileError = null
                vm.saved()
            } catch (failure: Exception) { vm.downloadError(failure) }
            finally { vm.clearPendingSave() }
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val pendingIds = state.reports.filter { it.text("status") in setOf("REQUESTED", "GENERATING") }.map { it.text("id") }
    LaunchedEffect(vm, lifecycle, pendingIds) {
        if (pendingIds.isEmpty()) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            // At most two minutes per visible session; manual refresh remains available.
            repeat(24) { delay(5_000); if (!vm.poll()) return@repeatOnLifecycle }
        }
    }
    ReportsScreen(state, onBack, { vm.refresh(); if (state.options == null) vm.loadOptions() }, vm::change, vm::create, vm::retry,
        { vm.refresh(more = true) }, fileError, onFile = { id, open ->
            scope.launch {
                try {
                    val file = vm.download(id)
                    fileError = null
                    if (open) {
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.medicalrecords.fileprovider", file.file)
                        try { context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/pdf").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
                        catch (_: ActivityNotFoundException) { fileError = missingPdfViewerMessage }
                        vm.clearPendingSave()
                    } else save.launch("healthtrack-report-$id.pdf")
                } catch (failure: Exception) { vm.downloadError(failure) }
            }
        })
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ReportsScreen(state: ReportsUiState, onBack: (() -> Unit)?, refresh: () -> Unit, change: (AnalyticsSelection) -> Unit,
    create: () -> Unit, retry: (JsonObject) -> Unit, more: () -> Unit, fileError: String?, onFile: (String, Boolean) -> Unit) {
    var customizationExpanded by rememberSaveable { mutableStateOf(false) }
    var showReportInfo by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val pdfEnabled = (((state.options?.get("capabilities") as? JsonObject)?.get("realPdfEnabled")) as? JsonPrimitive)?.booleanOrNull == true
    LaunchedEffect(state.message) { state.message?.let { snackbar.showSnackbar(it) } }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                expandedHeight = if (LocalDensity.current.fontScale >= 1.5f) 96.dp else 64.dp,
                title = { Text(stringResource(R.string.report_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) },
                navigationIcon = { if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
                actions = {
                    IconButton(onClick = { showReportInfo = true }) {
                        Icon(
                            Icons.Outlined.Info,
                            contentDescription = "Thông tin báo cáo",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(onClick = refresh, enabled = !state.loading) { Icon(Icons.Rounded.Refresh, stringResource(R.string.refresh)) }
                },
            )
        },
    ) { padding ->
        PullToRefreshBox(isRefreshing = state.loading, onRefresh = { if (!state.loading && !state.saving) refresh() }, modifier = Modifier.fillMaxSize().padding(padding)) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "doctor-visit-presets") {
                DoctorVisitPresetsCard(
                    selection = state.selection,
                    options = state.options,
                    enabled = !state.saving,
                    onApplyPreset = { presetSelection ->
                        change(presetSelection)
                    },
                )
            }
            item {
                TextButton(onClick = { customizationExpanded = !customizationExpanded }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(if (customizationExpanded) R.string.report_customize_hide else R.string.report_customize_show))
                }
                AnimatedVisibility(visible = customizationExpanded, enter = expandVertically(tween(240)) + fadeIn(tween(200)), exit = shrinkVertically(tween(200)) + fadeOut(tween(180))) {
                    AnalyticsFilters(state.selection, state.options, state.goals, !state.saving, change)
                }
            }
            if (state.options != null && !pdfEnabled) item { Text(stringResource(R.string.report_pdf_unavailable), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
            item {
                Button(
                    onClick = create,
                    enabled = !state.saving && pdfEnabled && state.selection.sections.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.report_create)) }
            }
            if (state.loading && state.reports.isEmpty()) item { HealthSkeletonCard() }
            else if (state.saving || state.downloading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            state.error?.let { item { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) } }
            fileError?.let { item { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) } }
            item { Text(stringResource(R.string.report_history), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            if (state.reports.isEmpty() && !state.loading && state.error == null) item { HealthEmptyState(Icons.Rounded.Assessment, stringResource(R.string.report_empty), stringResource(R.string.health_empty_description)) }
            items(state.reports, key = { it.text("id") ?: it.hashCode().toString() }) { report ->
                val query = report["query"] as? JsonObject
                val status = report.text("status").orEmpty()
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) { Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(analyticsLabel(status), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        ReportStatusStepper(status = status)
                    }
                    val dateRangeText = if (query != null) {
                        val fmt = DateTimeFormatter.ofPattern("dd/MM/yyyy")
                        val start = runCatching { LocalDate.parse(query.text("startDate")).format(fmt) }.getOrDefault(query.text("startDate").orEmpty())
                        val end = runCatching { LocalDate.parse(query.text("endDate")).format(fmt) }.getOrDefault(query.text("endDate").orEmpty())
                        "$start – $end"
                    } else {
                        stringResource(R.string.report_query_missing)
                    }
                    Text(dateRangeText, style = MaterialTheme.typography.bodyMedium)
                    val sections = (query?.get("sections") as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                    Text(sections.map { analyticsLabel(it) }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    report.text("errorCode")?.let { Text(com.healthtrackai.app.core.network.contract.apiFailureMessage(it), color = MaterialTheme.colorScheme.error) }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val id = report.text("id")
                        if (id != null && status == "READY" && (report["contentAvailable"] as? JsonPrimitive)?.booleanOrNull == true) {
                            FilledTonalButton(onClick = { onFile(id, true) }, enabled = !state.downloading) { Text(stringResource(R.string.report_open)) }
                            OutlinedButton(onClick = { onFile(id, false) }, enabled = !state.downloading) { Text(stringResource(R.string.report_save)) }
                        }
                        if (status == "FAILED" && report.text("dataState") == "VALID") OutlinedButton(onClick = { retry(report) }, enabled = !state.saving) { Text(stringResource(R.string.report_retry)) }
                    }
                } }
            }
            if (state.hasMore) item { OutlinedButton(onClick = more, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.report_more)) } }
        }
        }
    }
    if (showReportInfo) {
        AlertDialog(
            onDismissRequest = { showReportInfo = false },
            title = { Text("Báo cáo PDF sức khỏe") },
            text = {
                Text(
                    "Báo cáo tổng hợp số liệu theo khoảng ngày và nguồn bạn chọn. Nguồn tự nhập luôn tách biệt với Health Connect để bác sĩ dễ đối chiếu.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = { TextButton(onClick = { showReportInfo = false }) { Text("Đã hiểu") } },
        )
    }
}

internal enum class DoctorVisitPreset(
    val title: String,
    val subtitle: String,
    val days: Long,
    val sections: Set<String>,
) {
    GENERAL_CHECKUP(
        title = "Khám tổng quát (30 ngày)",
        subtitle = "Thể chất · Sinh tồn · Dinh dưỡng · Tâm trạng",
        days = 30L,
        sections = setOf("BODY_METRICS", "VITAL_SIGNS", "NUTRITION", "MOOD"),
    ),
    CARDIO_VITALS(
        title = "Theo dõi Sinh tồn (14 ngày)",
        subtitle = "Huyết áp, nhịp tim, SpO2 & chỉ số cơ thể",
        days = 14L,
        sections = setOf("VITAL_SIGNS", "BODY_METRICS"),
    ),
    LIFESTYLE_NUTRITION(
        title = "Dinh dưỡng & Vận động (30 ngày)",
        subtitle = "Bữa ăn · Tâm trạng · Vận động nhập tay",
        days = 30L,
        sections = setOf("NUTRITION", "MOOD", "ACTIVITY"),
    ),
}

internal fun applyDoctorVisitPreset(
    current: AnalyticsSelection,
    options: JsonObject?,
    preset: DoctorVisitPreset,
): AnalyticsSelection {
    val updatedSources = current.sources.toMutableMap()
    preset.sections.forEach { section ->
        if (section !in updatedSources) {
            supportedSources(options, section)
                .firstOrNull { it.text("sourceType") == "USER_INPUT" }
                ?.let { updatedSources[section] = it }
        }
    }
    return current.range(preset.days).copy(
        sections = preset.sections,
        sources = updatedSources,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DoctorVisitPresetsCard(
    selection: AnalyticsSelection,
    options: JsonObject?,
    enabled: Boolean,
    onApplyPreset: (AnalyticsSelection) -> Unit,
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.MedicalInformation,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "Gói chuẩn bị đi khám",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(
                text = "Chọn nhanh bộ chỉ số phù hợp khi đi khám.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DoctorVisitPreset.entries.forEach { preset ->
                    val selected = selection.sections == preset.sections
                    FilterChip(
                        selected = selected,
                        onClick = { onApplyPreset(applyDoctorVisitPreset(selection, options, preset)) },
                        enabled = enabled,
                        label = { Text(preset.title) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ReportStatusStepper(status: String) {
    val label = when (status) {
        "REQUESTED" -> "1/3 · Đã tiếp nhận"
        "GENERATING" -> "2/3 · Đang tạo PDF"
        "READY" -> "3/3 · Sẵn sàng"
        "FAILED" -> "Cần thử lại"
        else -> status
    }
    val container = when (status) {
        "READY" -> MaterialTheme.colorScheme.secondaryContainer
        "FAILED" -> MaterialTheme.colorScheme.errorContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val content = when (status) {
        "READY" -> MaterialTheme.colorScheme.onSecondaryContainer
        "FAILED" -> MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }
    Surface(shape = RoundedCornerShape(999.dp), color = container) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = content,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}
