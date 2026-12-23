package com.healthtrackai.app.feature.medicalrecords

import android.app.DatePickerDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import com.healthtrackai.app.ui.components.HealthEmptyState
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.healthtrackai.app.core.di.healthTrackEntryPoint
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun MedicalRecordsRoute(onBack: () -> Unit) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val entryPoint = remember(appContext) { healthTrackEntryPoint(appContext) }
    val repository = entryPoint.medicalRecordsRepository()
    val fileCache = entryPoint.medicalRecordsFileCache()
    val serverTimeProvider = entryPoint.serverTimeProvider()
    val factory = remember(repository, fileCache, serverTimeProvider) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                MedicalRecordsViewModel(repository, fileCache, serverTimeProvider) as T
        }
    }
    val viewModel: MedicalRecordsViewModel = viewModel(factory = factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            viewModel.filePreparationCancelled()
        } else {
            viewModel.setFilePreparing()
            scope.launch {
                try {
                    viewModel.setStagedFile(fileCache.stageUpload(context.contentResolver, uri))
                } catch (failure: MedicalFileValidationException) {
                    viewModel.filePreparationFailed(failure)
                } catch (failure: MedicalFileAccessException) {
                    viewModel.filePreparationFailed(failure)
                } catch (failure: CancellationException) {
                    throw failure
                }
            }
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is MedicalRecordsUiEffect.OpenCachedContent -> {
                    try {
                        openCachedContent(context, effect.file)
                    } catch (failure: ActivityNotFoundException) {
                        viewModel.openContentFailed()
                    } catch (failure: SecurityException) {
                        viewModel.openContentFailed()
                    } catch (failure: IllegalArgumentException) {
                        viewModel.openContentFailed()
                    }
                }
            }
        }
    }

    MedicalRecordsScreen(
        state = state,
        onBack = onBack,
        onRefresh = viewModel::refresh,
        onLoadMore = viewModel::loadMore,
        onSearch = viewModel::setSearchQuery,
        onSelectType = viewModel::selectType,
        onSetDateFrom = viewModel::setDateFrom,
        onSetDateTo = viewModel::setDateTo,
        onClearDateRange = viewModel::clearDateRange,
        onOpenDetail = viewModel::openDetail,
        onCloseDetail = viewModel::closeDetail,
        onStartCreate = viewModel::startCreate,
        onStartEdit = viewModel::startEdit,
        onUpdateDraft = viewModel::updateDraft,
        onCancelEditor = viewModel::cancelEditor,
        onPickFile = {
            viewModel.setFilePreparing()
            picker.launch(arrayOf("application/pdf", "image/jpeg", "image/png"))
        },
        onSubmitUpload = viewModel::submitUpload,
        onRetryUpload = viewModel::retryPendingUpload,
        onCancelUpload = viewModel::cancelUpload,
        onAbandonPendingUpload = viewModel::abandonConflictedUpload,
        onSaveMetadata = viewModel::saveMetadata,
        onDownload = viewModel::downloadContent,
        onRequestDelete = viewModel::requestDelete,
        onCancelDelete = viewModel::cancelDelete,
        onConfirmDelete = viewModel::confirmDelete,
        onDismissError = viewModel::dismissError,
        maximumDocumentDate = viewModel.maximumDocumentDate(),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MedicalRecordsScreen(
    state: MedicalRecordsUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onSearch: (String) -> Unit,
    onSelectType: (MedicalDocumentType?) -> Unit,
    onSetDateFrom: (LocalDate?) -> Unit,
    onSetDateTo: (LocalDate?) -> Unit,
    onClearDateRange: () -> Unit,
    onOpenDetail: (MedicalDocumentDto) -> Unit,
    onCloseDetail: () -> Unit,
    onStartCreate: () -> Unit,
    onStartEdit: () -> Unit,
    onUpdateDraft: (MedicalRecordDraft) -> Unit,
    onCancelEditor: () -> Unit,
    onPickFile: () -> Unit,
    onSubmitUpload: () -> Unit,
    onRetryUpload: () -> Unit,
    onCancelUpload: () -> Unit,
    onAbandonPendingUpload: () -> Unit,
    onSaveMetadata: () -> Unit,
    onDownload: (MedicalDocumentDto) -> Unit,
    onRequestDelete: () -> Unit,
    onCancelDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    onDismissError: () -> Unit,
    maximumDocumentDate: LocalDate,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showRecordsInfo by remember { mutableStateOf(false) }
    val isNestedPage = state.draft != null || state.selectedRecord != null
    val navigateBack = {
        when {
            state.draft != null -> onCancelEditor()
            state.selectedRecord != null -> onCloseDetail()
            else -> onBack()
        }
    }
    BackHandler(enabled = isNestedPage, onBack = navigateBack)

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                expandedHeight = if (LocalDensity.current.fontScale >= 1.5f) 96.dp else 64.dp,
                title = {
                    Text(
                        when {
                            state.draft != null -> if (state.isEditing) "Sửa hồ sơ y tế" else "Thêm hồ sơ y tế"
                            state.selectedRecord != null -> "Chi tiết hồ sơ"
                            else -> "Hồ sơ y tế"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = navigateBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
                    }
                },
                actions = {
                    if (!isNestedPage) {
                        IconButton(onClick = { showRecordsInfo = true }) {
                            Icon(
                                Icons.Outlined.Info,
                                contentDescription = "Thông tin bảo mật hồ sơ",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        IconButton(onClick = onRefresh, enabled = !state.isLoading) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Tải lại hồ sơ")
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (!isNestedPage) {
                FloatingActionButton(onClick = onStartCreate) {
                    Icon(Icons.Rounded.Add, contentDescription = "Thêm hồ sơ y tế")
                }
            }
        },
    ) { padding ->
        when {
            state.draft != null -> MedicalRecordEditor(
                state = state,
                draft = state.draft,
                onDraftChange = onUpdateDraft,
                onPickFile = onPickFile,
                onSubmitUpload = onSubmitUpload,
                onRetryUpload = onRetryUpload,
                onCancelUpload = onCancelUpload,
                onAbandonPendingUpload = onAbandonPendingUpload,
                onSaveMetadata = onSaveMetadata,
                maximumDocumentDate = maximumDocumentDate,
                modifier = Modifier.fillMaxSize().padding(padding),
            )
            state.selectedRecord != null -> MedicalRecordDetail(
                record = state.selectedRecord,
                isLoading = state.isDetailLoading,
                isDownloading = state.isDownloading,
                isSaving = state.isSaving,
                retryRemainingSeconds = state.retryRemainingSeconds,
                errorMessage = state.errorMessage,
                statusMessage = state.statusMessage,
                onEdit = onStartEdit,
                onDownload = { onDownload(state.selectedRecord) },
                onDelete = onRequestDelete,
                onDismissError = onDismissError,
                modifier = Modifier.fillMaxSize().padding(padding),
            )
            else -> MedicalRecordList(
                state = state,
                context = context,
                onLoadMore = onLoadMore,
                onSearch = onSearch,
                onSelectType = onSelectType,
                onSetDateFrom = onSetDateFrom,
                onSetDateTo = onSetDateTo,
                onClearDateRange = onClearDateRange,
                onOpenDetail = onOpenDetail,
                onRetryUpload = onRetryUpload,
                onCancelUpload = onCancelUpload,
                onAbandonPendingUpload = onAbandonPendingUpload,
                onDismissError = onDismissError,
                modifier = Modifier.fillMaxSize().padding(padding),
            )
        }
    }

    if (showRecordsInfo) {
        AlertDialog(
            onDismissRequest = { showRecordsInfo = false },
            title = { Text("Bảo mật hồ sơ y tế") },
            text = {
                Text(
                    "Tệp hồ sơ y tế được truyền qua kết nối bảo mật và chỉ lưu tạm trong bộ nhớ riêng của ứng dụng khi bạn mở xem.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = { TextButton(onClick = { showRecordsInfo = false }) { Text("Đã hiểu") } },
        )
    }

    if (state.isDeleteConfirmationOpen) {
        AlertDialog(
            onDismissRequest = onCancelDelete,
            title = { Text("Xóa hồ sơ y tế?") },
            text = { Text("Hồ sơ sẽ bị xóa khỏi danh sách của bạn.") },
            confirmButton = {
                TextButton(onClick = onConfirmDelete, enabled = !state.isSaving) { Text("Xóa", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = onCancelDelete) { Text("Hủy") } },
        )
    }
}

@Composable
private fun MedicalRecordList(
    state: MedicalRecordsUiState,
    context: android.content.Context,
    onLoadMore: () -> Unit,
    onSearch: (String) -> Unit,
    onSelectType: (MedicalDocumentType?) -> Unit,
    onSetDateFrom: (LocalDate?) -> Unit,
    onSetDateTo: (LocalDate?) -> Unit,
    onClearDateRange: () -> Unit,
    onOpenDetail: (MedicalDocumentDto) -> Unit,
    onRetryUpload: () -> Unit,
    onCancelUpload: () -> Unit,
    onAbandonPendingUpload: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearch,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                label = { Text("Tìm hồ sơ") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
            )
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = state.selectedType == null,
                        onClick = { onSelectType(null) },
                        label = { Text("Tất cả") },
                    )
                }
                items(MedicalDocumentType.entries.filter { it.wireValue != null }, key = { it.name }) { type ->
                    FilterChip(
                        selected = state.selectedType == type,
                        onClick = { onSelectType(type) },
                        label = { Text(type.label) },
                    )
                }
            }
        }
        item {
            DateFilterRow(
                context = context,
                dateFrom = state.dateFrom,
                dateTo = state.dateTo,
                onSetDateFrom = onSetDateFrom,
                onSetDateTo = onSetDateTo,
                onClear = onClearDateRange,
            )
        }
        if (state.errorMessage != null) {
            item {
                MedicalRecordMessage(
                    message = state.errorMessage,
                    isError = true,
                    onDismiss = onDismissError,
                )
            }
        }
        if (state.statusMessage != null) {
            item { MedicalRecordMessage(message = state.statusMessage, isError = false) }
        }
        state.pendingUpload?.let { pending ->
            item {
                PendingUploadCard(
                    isUploading = state.isUploading,
                    progress = state.uploadProgress,
                    retryRemainingSeconds = state.retryRemainingSeconds,
                    request = pending.request,
                    canRetry = state.pendingUploadCanRetry,
                    onRetry = onRetryUpload,
                    onCancel = onCancelUpload,
                    onAbandon = onAbandonPendingUpload,
                )
            }
        }
        if (state.isLoading && state.records.isEmpty()) {
            item {
                com.healthtrackai.app.ui.components.HealthSkeletonCard()
            }
        } else if (state.records.isEmpty()) {
            item {
                HealthEmptyState(Icons.Rounded.FolderOpen, "Chưa có hồ sơ phù hợp", "Thêm đơn thuốc, kết quả xét nghiệm hoặc tài liệu y tế của bạn.")
            }
        } else {
            item {
                Text(
                    "Danh sách · ${state.total} hồ sơ",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            items(state.records, key = MedicalDocumentDto::id) { record ->
                MedicalRecordHistoryCard(record = record, onClick = { onOpenDetail(record) })
            }
            if (state.hasMore) {
                item {
                    OutlinedButton(
                        onClick = onLoadMore,
                        enabled = !state.isLoadingMore,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (state.isLoadingMore) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Tải thêm")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MedicalRecordHistoryCard(record: MedicalDocumentDto, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DocumentTypeIcon(record.contentType)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    record.title,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${MedicalDocumentType.fromWire(record.type).label} · ${com.healthtrackai.app.core.presentation.formatHealthDate(record.documentDate) ?: record.documentDate ?: "Chưa ghi nhận ngày"}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    formatFileSize(record.sizeBytes),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

@Composable
private fun MedicalRecordDetail(
    record: MedicalDocumentDto,
    isLoading: Boolean,
    isDownloading: Boolean,
    isSaving: Boolean,
    retryRemainingSeconds: Int,
    errorMessage: String?,
    statusMessage: String?,
    onEdit: () -> Unit,
    onDownload: () -> Unit,
    onDelete: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (isLoading) item {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        if (errorMessage != null) item {
            MedicalRecordMessage(errorMessage, isError = true, onDismiss = onDismissError)
        }
        if (statusMessage != null) item { MedicalRecordMessage(statusMessage, isError = false) }
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    DocumentTypeIcon(record.contentType)
                    Text(record.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    MedicalRecordValue("Loại hồ sơ", MedicalDocumentType.fromWire(record.type).label)
                    MedicalRecordValue("Ngày tài liệu", com.healthtrackai.app.core.presentation.formatHealthDate(record.documentDate) ?: record.documentDate ?: "Chưa ghi nhận")
                    MedicalRecordValue("Dung lượng", formatFileSize(record.sizeBytes))
                    MedicalRecordValue("Định dạng", formatContentType(record.contentType))
                    MedicalRecordValue("Ngày tải lên", formatInstant(record.createdAt))
                    if (record.updatedAt != record.createdAt) {
                        MedicalRecordValue("Cập nhật gần nhất", formatInstant(record.updatedAt))
                    }
                }
            }
        }
        item {
            Button(
                onClick = onDownload,
                enabled = !isDownloading && retryRemainingSeconds == 0,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (isDownloading) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                } else {
                    Icon(Icons.Rounded.Download, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    when {
                        isDownloading -> "Đang tải tệp…"
                        retryRemainingSeconds > 0 -> "Thử mở lại sau $retryRemainingSeconds giây"
                        else -> "Mở tệp"
                    },
                )
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onEdit,
                    enabled = !isSaving,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Sửa thông tin")
                }
                OutlinedButton(
                    onClick = onDelete,
                    enabled = !isSaving,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Xóa hồ sơ")
                }
            }
        }
        item {
            Text(
                "Tệp tải về chỉ được lưu tạm trong bộ nhớ riêng của ứng dụng.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MedicalRecordEditor(
    state: MedicalRecordsUiState,
    draft: MedicalRecordDraft,
    onDraftChange: (MedicalRecordDraft) -> Unit,
    onPickFile: () -> Unit,
    onSubmitUpload: () -> Unit,
    onRetryUpload: () -> Unit,
    onCancelUpload: () -> Unit,
    onAbandonPendingUpload: () -> Unit,
    onSaveMetadata: () -> Unit,
    maximumDocumentDate: LocalDate,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val frozen = state.pendingUpload != null
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text(
                if (state.isEditing) {
                    "Chỉnh sửa thông tin hiển thị. Tệp gốc không bị thay đổi."
                } else {
                    "Tải tệp lên hồ sơ tài khoản của bạn."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (state.errorMessage != null) {
            item { MedicalRecordMessage(state.errorMessage, isError = true) }
        }
        item {
            OutlinedTextField(
                value = draft.title,
                onValueChange = { onDraftChange(draft.copy(title = it)) },
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.isSaving && !state.isUploading && !frozen,
                label = { Text("Tiêu đề") },
                placeholder = { Text("Ví dụ: Kết quả xét nghiệm tháng 6") },
                singleLine = true,
                supportingText = { Text("${draft.title.codePointCount(0, draft.title.length)} / 150") },
            )
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Loại hồ sơ", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(MedicalDocumentType.entries.filter { it.wireValue != null }, key = { it.name }) { type ->
                        FilterChip(
                            selected = draft.type == type,
                            onClick = { onDraftChange(draft.copy(type = type)) },
                            enabled = !state.isSaving && !state.isUploading && !frozen,
                            label = { Text(type.label) },
                        )
                    }
                }
            }
        }
        item {
            OutlinedButton(
                onClick = {
                    showMedicalDatePicker(
                        context = context,
                        selectedDate = draft.documentDate,
                        maximumDate = maximumDocumentDate,
                        onSelected = { onDraftChange(draft.copy(documentDate = it)) },
                    )
                },
                enabled = !state.isSaving && !state.isUploading && !frozen,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.CalendarMonth, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(draft.documentDate?.let(::formatDate) ?: "Chọn ngày tài liệu (không bắt buộc)")
            }
        }
        if (!state.isEditing) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Rounded.AttachFile, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    draft.stagedFile?.let { "Tệp đã sẵn sàng" } ?: "Chưa chọn tệp",
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    draft.stagedFile?.let {
                                        "${it.contentType} · ${formatFileSize(it.sizeBytes)}"
                                    } ?: "PDF, JPG, JPEG hoặc PNG · tối đa 10.000.000 byte",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (state.isPreparingFile) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            }
                        }
                        OutlinedButton(
                            onClick = onPickFile,
                            enabled = !frozen && !state.isUploading && !state.isPreparingFile,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (draft.stagedFile == null) "Chọn tệp" else "Chọn tệp khác")
                        }
                    }
                }
            }
        }
        if (state.isUploading) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    shape = RoundedCornerShape(18.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("Đang tải lên ${"%.0f".format(Locale.ROOT, state.uploadProgress * 100)}%")
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { state.uploadProgress },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TextButton(onClick = onCancelUpload) { Text("Hủy truyền") }
                    }
                }
            }
        }
        item {
            if (state.isEditing) {
                Button(
                    onClick = onSaveMetadata,
                    enabled = !state.isSaving,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (state.isSaving) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text("Lưu thay đổi")
                }
            } else if (state.pendingUpload != null) {
                if (state.pendingUploadCanRetry) {
                    Button(
                        onClick = onRetryUpload,
                        enabled = !state.isUploading && state.retryRemainingSeconds == 0,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            if (state.retryRemainingSeconds > 0) {
                                "Thử lại sau ${state.retryRemainingSeconds} giây"
                            } else {
                                "Thử lại lần tải lên"
                            },
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = onAbandonPendingUpload,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Bỏ thao tác xung đột")
                    }
                }
            } else {
                Button(
                    onClick = onSubmitUpload,
                    enabled = !state.isUploading && !state.isPreparingFile && draft.stagedFile != null,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Tải hồ sơ lên")
                }
            }
        }
    }
}

@Composable
private fun PendingUploadCard(
    isUploading: Boolean,
    progress: Float,
    retryRemainingSeconds: Int,
    request: MedicalDocumentUploadRequest,
    canRetry: Boolean,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onAbandon: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Lần tải lên đang chờ", fontWeight = FontWeight.SemiBold)
            Text(
                "${request.title} · ${request.type} · ${formatFileSize(request.file.sizeBytes)}",
                style = MaterialTheme.typography.bodySmall,
            )
            if (isUploading) {
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = onCancel) { Text("Hủy truyền") }
            } else {
                if (canRetry) {
                    Text(
                        "Thử lại sẽ dùng cùng mã yêu cầu và cùng nội dung tệp.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    FilledTonalButton(
                        onClick = onRetry,
                        enabled = retryRemainingSeconds == 0,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (retryRemainingSeconds > 0) "Thử lại sau $retryRemainingSeconds giây" else "Thử lại")
                    }
                } else {
                    Text(
                        "Mã thao tác đã được dùng cho nội dung khác. Không gửi lại tự động.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedButton(onClick = onAbandon, modifier = Modifier.fillMaxWidth()) {
                        Text("Bỏ thao tác xung đột")
                    }
                }
            }
        }
    }
}

@Composable
private fun DateFilterRow(
    context: android.content.Context,
    dateFrom: LocalDate?,
    dateTo: LocalDate?,
    onSetDateFrom: (LocalDate?) -> Unit,
    onSetDateTo: (LocalDate?) -> Unit,
    onClear: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    showMedicalDatePicker(context, dateFrom, null, onSetDateFrom)
                },
                modifier = Modifier.weight(1f),
            ) {
                Text(dateFrom?.let { "Từ ${formatDate(it)}" } ?: "Từ ngày", maxLines = 1)
            }
            OutlinedButton(
                onClick = {
                    showMedicalDatePicker(context, dateTo, null, onSetDateTo)
                },
                modifier = Modifier.weight(1f),
            ) {
                Text(dateTo?.let { "Đến ${formatDate(it)}" } ?: "Đến ngày", maxLines = 1)
            }
        }
        if (dateFrom != null || dateTo != null) {
            TextButton(onClick = onClear) { Text("Xóa lọc ngày") }
        }
    }
}

@Composable
private fun MedicalRecordValue(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun DocumentTypeIcon(contentType: String) {
    val isPdf = contentType == "application/pdf"
    Box(
    modifier = Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.material3.Surface(
            modifier = Modifier.fillMaxSize(),
            color = if (isPdf) com.healthtrackai.app.ui.theme.HealthPalette.ActivityBackground else com.healthtrackai.app.ui.theme.HealthPalette.NutritionBackground,
            shape = RoundedCornerShape(14.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    if (isPdf) Icons.Rounded.PictureAsPdf else Icons.Rounded.Description,
                    contentDescription = if (isPdf) "Tệp PDF" else "Tệp hình ảnh",
                    tint = if (isPdf) com.healthtrackai.app.ui.theme.HealthPalette.ActivityAccent else com.healthtrackai.app.ui.theme.HealthPalette.NutritionAccent,
                )
            }
        }
    }
}

@Composable
private fun MedicalRecordMessage(
    message: String,
    isError: Boolean,
    onDismiss: (() -> Unit)? = null,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isError) MaterialTheme.colorScheme.errorContainer
            else MaterialTheme.colorScheme.secondaryContainer,
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                message,
                modifier = Modifier.weight(1f),
                color = if (isError) MaterialTheme.colorScheme.onErrorContainer
                else MaterialTheme.colorScheme.onSecondaryContainer,
                style = MaterialTheme.typography.bodyMedium,
            )
            if (onDismiss != null) {
                TextButton(onClick = onDismiss) { Text("Đóng") }
            }
        }
    }
}

private fun showMedicalDatePicker(
    context: android.content.Context,
    selectedDate: LocalDate?,
    maximumDate: LocalDate?,
    onSelected: (LocalDate?) -> Unit,
) {
    val initial = selectedDate ?: maximumDate ?: LocalDate.now()
    val picker = DatePickerDialog(
        context,
        { _, year, month, dayOfMonth -> onSelected(LocalDate.of(year, month + 1, dayOfMonth)) },
        initial.year,
        initial.monthValue - 1,
        initial.dayOfMonth,
    )
    maximumDate?.let { maxDate ->
        picker.datePicker.maxDate = maxDate.plusDays(1).atStartOfDay(ZoneId.systemDefault())
            .toInstant().toEpochMilli() - 1
    }
    picker.setButton(
        DatePickerDialog.BUTTON_NEUTRAL,
        "Xóa",
    ) { _, _ -> onSelected(null) }
    picker.show()
}

private fun openCachedContent(context: android.content.Context, cachedFile: CachedMedicalFile) {
    val uri: Uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.medicalrecords.fileprovider",
        cachedFile.file,
    )
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, cachedFile.contentType)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(intent)
}

private fun formatContentType(contentType: String): String = when (contentType.lowercase(Locale.ROOT)) {
    "application/pdf" -> "Tài liệu PDF"
    "image/jpeg", "image/jpg" -> "Ảnh JPEG"
    "image/png" -> "Ảnh PNG"
    else -> "Tệp đính kèm"
}

private fun formatFileSize(sizeBytes: Long): String = when {
    sizeBytes < 1_000L -> "$sizeBytes byte"
    sizeBytes < 1_000_000L -> "${sizeBytes / 1_000} kB"
    else -> String.format(Locale.forLanguageTag("vi-VN"), "%.1f MB", sizeBytes / 1_000_000.0)
}

private fun formatDate(date: LocalDate): String =
    date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))

private fun formatInstant(value: String): String =
    runCatching {
        java.time.Instant.parse(value)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("HH:mm · dd/MM/yyyy"))
    }.getOrDefault("Chưa ghi nhận")
