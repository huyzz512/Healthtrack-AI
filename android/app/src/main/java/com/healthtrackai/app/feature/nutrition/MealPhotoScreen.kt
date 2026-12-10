package com.healthtrackai.app.feature.nutrition

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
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
                        Text("Bữa ăn ngày ${state.date}", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Nhận diện → kiểm tra món và khẩu phần → xác nhận lưu. Ảnh và bản nháp chỉ giữ trong phiên này.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    runCatching { camera.launch(null) }.onFailure { vm.showError("Không mở được máy ảnh. Hãy chọn ảnh từ thư viện.") }
                                },
                                enabled = !state.busy && state.items.none { it.locked }
                            ) { Text("Chụp ảnh") }
                            OutlinedButton(
                                onClick = {
                                    runCatching { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }.onFailure { vm.showError("Không mở được thư viện ảnh.") }
                                },
                                enabled = !state.busy && state.items.none { it.locked }
                            ) { Text("Chọn ảnh") }
                            TextButton(
                                onClick = {
                                    runCatching { documents.launch(arrayOf("image/*")) }.onFailure { vm.showError("Không mở được tệp ảnh.") }
                                },
                                enabled = !state.busy && state.items.none { it.locked }
                            ) { Text("Chọn tệp ảnh") }
                        }
                    }
                    state.image?.let { encoded ->
                        item {
                            val image = remember(encoded) {
                                val bytes = Base64.decode(encoded, Base64.NO_WRAP)
                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                            }
                            image?.let {
                                Image(it, "Ảnh bữa ăn đã chọn", Modifier.fillMaxWidth().heightIn(max = 220.dp), contentScale = ContentScale.Fit)
                            }
                        }
                    }
                    item {
                        val disclosure = state.options?.get("mealPhotos")?.jsonObject?.get("description")?.jsonPrimitive?.content
                        if (disclosure != null) {
                            Text(disclosure, style = MaterialTheme.typography.bodySmall)
                            Row {
                                Checkbox(checked = state.accepted, onCheckedChange = vm::accept, enabled = !state.busy)
                                Text(
                                    "Tôi đồng ý gửi ảnh và tra tên món theo chính sách trên.",
                                    Modifier.weight(1f).padding(top = 10.dp),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }else TextButton(onClick = { vm.loadOptions() }, enabled = !state.busy) { Text("Tải chính sách xử lý ảnh") }
                        if (state.uncertain) {
                            Text(
                                "Kết quả lượt trước chưa chắc chắn. Kiểm tra cùng lượt sẽ không tạo lượt tính phí mới.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            OutlinedButton(onClick = vm::newAttempt, enabled = !state.busy) { Text("Tạo lượt nhận diện mới") }
                        }
                        Button(
                            onClick = { vm.recognize() },
                            enabled = state.accepted && state.image != null && !state.busy && state.items.none { it.locked }
                        ) { Text(if (state.uncertain)"Kiểm tra cùng lượt" else "Nhận diện món ăn") }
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
