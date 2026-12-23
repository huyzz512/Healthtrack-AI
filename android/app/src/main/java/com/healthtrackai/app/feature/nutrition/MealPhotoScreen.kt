package com.healthtrackai.app.feature.nutrition

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.healthtrackai.app.core.di.healthTrackEntryPoint
import kotlinx.serialization.json.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MealPhotoRoute(date: LocalDate, onDismiss: () -> Unit, onChanged: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val entry = remember(context) { healthTrackEntryPoint(context) }
    val factory = remember(entry) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = MealPhotoViewModel(
                MealPhotoRepository(entry.phaseApi(), entry.authRepository(), entry.healthDataContext(), context, entry.nutritionRepository()),
                entry.healthDataContext(),
                entry.serverTimeProvider(),
            ) as T
        }
    }
    val vm: MealPhotoViewModel = viewModel(key = "meal-photo", factory = factory)
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(date) { vm.open(date) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { vm.select(it) } }
    val documents = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.select(it) } }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap -> bitmap?.let { vm.camera(it) } }
    val dismiss = {
        vm.close()
        onDismiss()
    }
    var showPolicySheet by remember { mutableStateOf(false) }
    var showSyncInfo by remember { mutableStateOf(false) }

    val formattedDate = remember(state.date) {
        runCatching { LocalDate.parse(state.date.toString()).format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) }
            .getOrDefault(state.date.toString())
    }
    val activeStep = when {
        state.items.any { !it.locked } -> 3
        state.image != null -> 2
        else -> 1
    }
    val softButtonColors = ButtonDefaults.buttonColors(
        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Dialog(
        onDismissRequest = dismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Scaffold(
                modifier = Modifier.systemBarsPadding().imePadding(),
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    TopAppBar(
                        title = {
                            Column {
                                Text("Bữa ăn từ ảnh", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(formattedDate, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        },
                        navigationIcon = {
                            IconButton(onClick = dismiss) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Đóng ảnh bữa ăn")
                            }
                        },
                        actions = {
                            IconButton(onClick = { showSyncInfo = true }) {
                                Icon(
                                    Icons.Outlined.Info,
                                    contentDescription = "Thông tin lưu trữ",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        },
                    )
                },
            ) { padding ->
                LazyColumn(
                    Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 32.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "meal-photo-stepper") {
                        MealPhotoStepBar(activeStep = activeStep)
                    }
                    item(key = "meal-photo-capture-card") {
                        val canPick = !state.busy && state.items.none { it.locked }
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                val encoded = state.image
                                if (encoded != null) {
                                    val image = remember(encoded) {
                                        val bytes = Base64.decode(encoded, Base64.NO_WRAP)
                                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                                    }
                                    image?.let {
                                        Image(
                                            it,
                                            "Ảnh bữa ăn đã chọn",
                                            Modifier.fillMaxWidth().heightIn(max = 200.dp).clip(RoundedCornerShape(12.dp)),
                                            contentScale = ContentScale.Crop,
                                        )
                                    }
                                } else {
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(140.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable(enabled = canPick) {
                                                runCatching { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                                                    .onFailure {
                                                        runCatching { documents.launch(arrayOf("image/*")) }
                                                            .onFailure { vm.showError("Không mở được thư viện ảnh.") }
                                                    }
                                            },
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    ) {
                                        Column(
                                            Modifier.fillMaxSize().padding(16.dp),
                                            verticalArrangement = Arrangement.Center,
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            Icon(
                                                Icons.Rounded.CameraAlt,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(34.dp),
                                            )
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                "Chạm để chọn ảnh bữa ăn",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                textAlign = TextAlign.Center,
                                            )
                                        }
                                    }
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            runCatching { camera.launch(null) }.onFailure { vm.showError("Không mở được máy ảnh. Hãy chọn từ thư viện.") }
                                        },
                                        enabled = canPick,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                    ) {
                                        Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Chụp ảnh", maxLines = 1)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            runCatching { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                                                .onFailure {
                                                    runCatching { documents.launch(arrayOf("image/*")) }
                                                        .onFailure { vm.showError("Không mở được thư viện ảnh.") }
                                                }
                                        },
                                        enabled = canPick,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                    ) {
                                        Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Thư viện", maxLines = 1)
                                    }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        "Loại bữa ăn",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        listOf("BREAKFAST" to "Sáng", "LUNCH" to "Trưa", "DINNER" to "Tối", "SNACK" to "Bữa phụ").forEach { (key, label) ->
                                            FilterChip(
                                                selected = state.meal == key,
                                                onClick = { vm.meal(key) },
                                                enabled = canPick,
                                                label = { Text(label) },
                                                modifier = Modifier.heightIn(min = 44.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item(key = "meal-photo-consent-card") {
                        val disclosure = state.options?.get("mealPhotos")?.jsonObject?.get("description")?.jsonPrimitive?.content
                        val canRecognize = state.accepted && state.image != null && !state.busy && state.items.none { it.locked }
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (disclosure != null) {
                                    Row(
                                        verticalAlignment = Alignment.Top,
                                        modifier = Modifier.fillMaxWidth().clickable(enabled = !state.busy) { vm.accept(!state.accepted) },
                                    ) {
                                        Checkbox(checked = state.accepted, onCheckedChange = vm::accept, enabled = !state.busy)
                                        Column(Modifier.weight(1f).padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                                            Text(
                                                "Gửi ảnh bữa ăn tới AI để gợi ý món và calo ước tính (hệ thống không lưu ảnh).",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                            TextButton(
                                                onClick = { showPolicySheet = true },
                                                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp),
                                                modifier = Modifier.heightIn(min = 32.dp),
                                            ) {
                                                Text("Xem chi tiết", style = MaterialTheme.typography.labelMedium)
                                            }
                                        }
                                    }
                                } else {
                                    TextButton(onClick = { vm.loadOptions() }, enabled = !state.busy) {
                                        Text("Tải thông tin quyền riêng tư")
                                    }
                                }
                                if (state.uncertain) {
                                    Text(
                                        "Kết quả trước chưa rõ. Bạn có thể kiểm tra lại hoặc chỉnh tay.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    OutlinedButton(
                                        onClick = vm::newAttempt,
                                        enabled = !state.busy,
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                    ) { Text("Nhận diện lại") }
                                }
                                Button(
                                    onClick = { vm.recognize() },
                                    enabled = canRecognize,
                                    colors = softButtonColors,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                ) {
                                    Text(if (state.uncertain) "Kiểm tra lại" else "Nhận diện món ăn")
                                }
                                if (!canRecognize && !state.busy && state.items.none { it.locked }) {
                                    Text(
                                        when {
                                            state.image == null && !state.accepted -> "Chọn ảnh và đánh dấu đồng ý để nhận diện."
                                            state.image == null -> "Hãy chụp hoặc chọn ảnh bữa ăn trước."
                                            else -> "Đánh dấu đồng ý ở trên để bắt đầu."
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                    if (state.busy) {
                        item {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                    state.error?.let { item { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) } }
                    state.note?.let { item { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
                    items(state.items, key = { it.id }) { row ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    if (row.saved) "Đã lưu" else if (row.pending) "Đang chờ đồng bộ" else "Kiểm tra món ăn",
                                    fontWeight = FontWeight.SemiBold,
                                )
                                OutlinedTextField(
                                    value = row.name,
                                    onValueChange = { vm.change(row.id, "name", it) },
                                    label = { Text("Tên món") },
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = !state.busy && !row.locked,
                                )
                                OutlinedTextField(
                                    value = row.grams,
                                    onValueChange = { vm.change(row.id, "grams", it) },
                                    label = { Text("Khẩu phần (g)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = !state.busy && !row.locked,
                                )
                                if (!row.locked) {
                                    OutlinedTextField(
                                        value = row.search,
                                        onValueChange = { vm.change(row.id, "search", it) },
                                        label = { Text("Từ khóa tra dinh dưỡng") },
                                        modifier = Modifier.fillMaxWidth(),
                                        enabled = !state.busy,
                                    )
                                    TextButton(
                                        onClick = { vm.lookup(row.id) },
                                        enabled = state.accepted && !state.busy && (row.search.isNotBlank() || row.name.isNotBlank()),
                                    ) { Text("Tra cứu dinh dưỡng") }
                                    row.candidates.forEach { ref ->
                                        OutlinedButton(
                                            onClick = { vm.reference(row.id, ref) },
                                            enabled = !state.busy,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) { Text("${ref.label} · ${ref.per100g} kcal/100 g") }
                                    }
                                }
                                Text(
                                    row.reference?.let { "${it.label} · ${it.per100g} kcal/100 g" } ?: "Calo nhập thủ công (ước tính).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                OutlinedTextField(
                                    value = row.kcal,
                                    onValueChange = { vm.change(row.id, "kcal", it) },
                                    label = { Text("Năng lượng ước tính (kcal)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = !state.busy && !row.locked,
                                )
                                if (row.reference != null) {
                                    Text("Tên lưu: ${confirmedFoodName(row)}", style = MaterialTheme.typography.labelSmall)
                                }
                                if (!row.locked) {
                                    TextButton(onClick = { vm.remove(row.id) }, enabled = !state.busy) {
                                        Text("Bỏ món", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                    item(key = "meal-photo-actions") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = vm::add,
                                enabled = !state.busy && state.items.size < 6,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Thêm món thủ công")
                            }
                            Button(
                                onClick = { vm.save(onChanged) },
                                enabled = !state.busy && state.items.any { !it.locked },
                                colors = softButtonColors,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) { Text("Lưu bữa ăn") }
                        }
                    }
                }
            }

            if (showPolicySheet) {
                val disclosure = state.options?.get("mealPhotos")?.jsonObject?.get("description")?.jsonPrimitive?.content
                ModalBottomSheet(
                    onDismissRequest = { showPolicySheet = false },
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                    containerColor = MaterialTheme.colorScheme.surface,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("Chi tiết xử lý ảnh & quyền riêng tư", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            (disclosure ?: "Ảnh bữa ăn chỉ được gửi tạm tới dịch vụ AI để gợi ý món và khẩu phần ước tính, không lưu trữ lâu dài trên hệ thống.")
                                .replace("Backend", "Hệ thống")
                                .replace("backend", "hệ thống")
                                .replace("abuse monitoring", "giám sát lạm dụng"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = { showPolicySheet = false },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) { Text("Đã hiểu") }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }

            if (showSyncInfo) {
                AlertDialog(
                    onDismissRequest = { showSyncInfo = false },
                    title = { Text("Lưu trữ & đồng bộ") },
                    text = {
                        Text(
                            "Ảnh và bản nháp chỉ giữ tạm trong phiên này. Nếu mất mạng khi lưu, món đã xác nhận sẽ tự đồng bộ lại khi có kết nối.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = { showSyncInfo = false }) { Text("Đã hiểu") }
                    },
                )
            }
        }
    }
}

@Composable
private fun MealPhotoStepBar(activeStep: Int) {
    val steps = listOf("1. Chọn ảnh", "2. Kiểm tra", "3. Lưu")
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        steps.forEachIndexed { index, label ->
            val stepNum = index + 1
            val current = stepNum == activeStep
            val passed = stepNum < activeStep
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp),
                color = when {
                    current -> MaterialTheme.colorScheme.primaryContainer
                    passed -> MaterialTheme.colorScheme.secondaryContainer
                    else -> MaterialTheme.colorScheme.surfaceContainerLow
                },
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                    color = if (current || passed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 7.dp),
                )
            }
        }
    }
}
