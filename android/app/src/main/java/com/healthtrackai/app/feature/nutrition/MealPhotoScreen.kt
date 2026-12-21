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
import androidx.compose.material.icons.rounded.CameraAlt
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
        object: ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST") override fun<T: ViewModel> create(modelClass: Class<T>): T = MealPhotoViewModel(
                MealPhotoRepository(entry.phaseApi(), entry.authRepository(), entry.healthDataContext(), context, entry.nutritionRepository()),
                entry.healthDataContext(),
                entry.serverTimeProvider()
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
    Dialog(
        onDismissRequest = dismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(Modifier.fillMaxSize()) {
            Scaffold(
                modifier = Modifier.systemBarsPadding().imePadding(),
                topBar = {
                    TopAppBar(
                        title = { Text("Bữa ăn từ ảnh") },
                        navigationIcon = { IconButton(onClick = dismiss) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Đóng ảnh bữa ăn") } }
                    )
                }
            ) {padding ->
                LazyColumn(
                    Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 32.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        val formattedDate = remember(state.date) {
                            runCatching { LocalDate.parse(state.date.toString()).format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) }
                                .getOrDefault(state.date.toString())
                        }
                        Text("Bữa ăn ngày $formattedDate", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Chụp hoặc chọn ảnh → kiểm tra món và khẩu phần → lưu vào nhật ký.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    item {
                        val canPick = !state.busy && state.items.none { it.locked }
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
                                    Modifier.fillMaxWidth().heightIn(max = 220.dp).clip(RoundedCornerShape(16.dp)),
                                    contentScale = ContentScale.Crop,
                                )
                            }
                        } else {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(160.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable(enabled = canPick) {
                                        runCatching { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                                            .onFailure {
                                                runCatching { documents.launch(arrayOf("image/*")) }
                                                    .onFailure { vm.showError("Không mở được thư viện ảnh.") }
                                            }
                                    },
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
                                        modifier = Modifier.size(36.dp),
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        "Chạm để chọn ảnh bữa ăn",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        "Ảnh chỉ dùng tạm trong phiên này để gợi ý món ăn.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = {
                                    runCatching { camera.launch(null) }.onFailure { vm.showError("Không mở được máy ảnh. Hãy chọn ảnh từ thư viện.") }
                                },
                                enabled = canPick,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            ) {
                                Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Chụp ảnh")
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
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            ) {
                                Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Thư viện ảnh")
                            }
                        }
                    }
                    item {
                        val disclosure = state.options?.get("mealPhotos")?.jsonObject?.get("description")?.jsonPrimitive?.content
                        var showFullPolicy by remember { mutableStateOf(false) }
                        if (disclosure != null) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        "Ảnh chỉ được gửi tới dịch vụ AI để ước tính tên món và calo, không lưu lại trên hệ thống. Bạn luôn có thể chỉnh sửa trước khi lưu.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    TextButton(
                                        onClick = { showFullPolicy = !showFullPolicy },
                                        contentPadding = PaddingValues(0.dp),
                                    ) {
                                        Text(if (showFullPolicy) "Ẩn chi tiết quyền riêng tư" else "Xem chi tiết quyền riêng tư")
                                    }
                                    if (showFullPolicy) {
                                        Text(disclosure, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth().clickable(enabled = !state.busy) { vm.accept(!state.accepted) },
                                    ) {
                                        Checkbox(checked = state.accepted, onCheckedChange = vm::accept, enabled = !state.busy)
                                        Text(
                                            "Tôi đồng ý gửi ảnh để gợi ý món ăn và calo ước tính.",
                                            Modifier.weight(1f),
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                }
                            }
                        } else TextButton(onClick = { vm.loadOptions() }, enabled = !state.busy) { Text("Tải thông tin quyền riêng tư") }
                        if (state.uncertain) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Kết quả lượt trước chưa chắc chắn. Bạn có thể kiểm tra lại hoặc chỉnh sửa thủ công.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedButton(onClick = vm::newAttempt, enabled = !state.busy) { Text("Thử nhận diện lại") }
                        }
                        Spacer(Modifier.height(8.dp))
                        val canRecognize = state.accepted && state.image != null && !state.busy && state.items.none { it.locked }
                        Button(
                            onClick = { vm.recognize() },
                            enabled = canRecognize,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) { Text(if (state.uncertain) "Kiểm tra lại lượt này" else "Nhận diện món ăn") }
                        if (!canRecognize && !state.busy && state.items.none { it.locked }) {
                            Text(
                                when {
                                    state.image == null && !state.accepted -> "Chọn ảnh bữa ăn và đánh dấu đồng ý để bắt đầu nhận diện."
                                    state.image == null -> "Hãy chụp hoặc chọn ảnh bữa ăn trước."
                                    else -> "Đánh dấu đồng ý ở trên để bắt đầu nhận diện."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                    if (state.busy)item {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text("Đang xử lý…", style = MaterialTheme.typography.bodySmall)
                    }
                    state.error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
                    state.note?.let { item { Text(it, style = MaterialTheme.typography.bodySmall) } }
                    item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("BREAKFAST" to "Sáng", "LUNCH" to "Trưa", "DINNER" to "Tối", "SNACK" to "Bữa phụ").forEach {(key, label) ->
                                FilterChip(
                                    selected = state.meal == key,
                                    onClick = { vm.meal(key) },
                                    enabled = !state.busy && state.items.none { it.locked },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                    items(state.items, key = { it.id }) {row ->
                        OutlinedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    if (row.saved)"Đã lưu" else if (row.pending)"Đang chờ đồng bộ trong nhật ký" else "Kiểm tra món ăn",
                                    fontWeight = FontWeight.SemiBold
                                )
                                OutlinedTextField(
                                    value = row.name,
                                    onValueChange = { vm.change(row.id, "name", it) },
                                    label = { Text("Tên món") },
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = !state.busy && !row.locked
                                )
                                OutlinedTextField(
                                    value = row.grams,
                                    onValueChange = { vm.change(row.id, "grams", it) },
                                    label = { Text("Khẩu phần (gram) · hãy xác nhận") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = !state.busy && !row.locked
                                )
                                if (!row.locked) {
                                    OutlinedTextField(
                                        value = row.search,
                                        onValueChange = { vm.change(row.id, "search", it) },
                                        label = { Text("Từ khóa tra món (ưu tiên tiếng Anh)") },
                                        modifier = Modifier.fillMaxWidth(),
                                        enabled = !state.busy
                                    )
                                    TextButton(
                                        onClick = { vm.lookup(row.id) },
                                        enabled = state.accepted && !state.busy && (row.search.isNotBlank() || row.name.isNotBlank())
                                    ) { Text("Tra dinh dưỡng USDA") }
                                    row.candidates.forEach {ref ->
                                        OutlinedButton(onClick = { vm.reference(row.id, ref) }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text("${ref.label} · ${ref.per100g} kcal/100 g") }
                                    }
                                }
                                Text(
                                    row.reference?.let { "USDA FoodData Central #${it.id} · ${it.label} · ${it.per100g} kcal/100 g" } ?: "Kcal nhập thủ công. Chưa chọn nguồn tra cứu.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                OutlinedTextField(
                                    value = row.kcal,
                                    onValueChange = { vm.change(row.id, "kcal", it) },
                                    label = { Text("Kcal cho khẩu phần này · ước tính") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = !state.busy && !row.locked
                                )
                                if (row.reference != null)Text("Tên khi lưu: ${confirmedFoodName(row)}", style = MaterialTheme.typography.labelSmall)
                                if (!row.locked)TextButton(onClick = { vm.remove(row.id) }, enabled = !state.busy) { Text("Bỏ món này") }
                            }
                        }
                    }
                    item {
                        TextButton(onClick = vm::add, enabled = !state.busy && state.items.size<6) { Text("Thêm món thủ công") }
                        Button(
                            onClick = { vm.save(onChanged) },
                            enabled = !state.busy && state.items.any { !it.locked },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Xác nhận và lưu các món chưa lưu") }
                        Text(
                            "Khi mạng gián đoạn, món đã xác nhận được giữ trong hàng đợi nhật ký. Món đã lưu hoặc chờ đồng bộ sẽ bị khóa ở đây để tránh ghi trùng.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}
