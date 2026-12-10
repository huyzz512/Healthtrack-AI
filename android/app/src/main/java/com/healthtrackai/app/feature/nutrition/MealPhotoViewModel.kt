package com.healthtrackai.app.feature.nutrition

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.ApiFailure
import com.healthtrackai.app.core.network.contract.apiFailureMessage
import com.healthtrackai.app.feature.healthdata.HealthDataContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.*
import java.time.*
import java.math.BigDecimal
import java.util.UUID

data class MealReference(val id: String, val label: String, val per100g: String)
data class MealPhotoItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val search: String = "",
    val grams: String = "",
    val kcal: String = "",
    val reference: MealReference? = null,
    val candidates: List<MealReference> = emptyList(),
    val locked: Boolean = false,
    val saved: Boolean = false,
    val pending: Boolean = false
)
data class MealPhotoState(
    val options: JsonObject? = null,
    val image: String? = null,
    val accepted: Boolean = false,
    val busy: Boolean = false,
    val items: List<MealPhotoItem> = emptyList(),
    val note: String? = null,
    val error: String? = null,
    val uncertain: Boolean = false,
    val meal: String = "LUNCH",
    val date: LocalDate = LocalDate.now()
)

internal fun confirmedFoodName(row: MealPhotoItem): String = if (row.reference == null)row.name.trim() else row.name.trim().take(132)+" · Ước tính USDA"

class MealPhotoViewModel(private val repo: MealPhotoData, private val health: HealthDataContext, private val clock: ServerTimeProvider): ViewModel() {
    private val mutable = MutableStateFlow(MealPhotoState())
    val state = mutable.asStateFlow()
    private var job: Job? = null
    private var sequence = 0L
    private var recognitionKey = UUID.randomUUID().toString()
    private var consumedAt: String? = null
    private var owner = health.state.value.accountId
    init {
        viewModelScope.launch {
            health.restoreOrNull()
            health.state.collect { selection ->
                if (owner != selection.accountId) {
                    owner = selection.accountId
                    job?.cancel()
                    sequence++
                    mutable.value = MealPhotoState()
                    recognitionKey = UUID.randomUUID().toString()
                    consumedAt = null
                }
            }
        }
    }
    fun open(date: LocalDate) {
        mutable.value = mutable.value.copy(date = date)
        if (mutable.value.options == null)loadOptions()
    }
    fun close() {
        job?.cancel()
        sequence++
        mutable.value = MealPhotoState()
        recognitionKey = UUID.randomUUID().toString()
        consumedAt = null
    }
    fun loadOptions() = run { mutable.value = mutable.value.copy(options = repo.options()) }
    fun accept(value: Boolean) { if (!mutable.value.busy)mutable.value = mutable.value.copy(accepted = value) }
    fun meal(value: String) {
        if (mutable.value.items.none { it.locked } && !mutable.value.busy) {
            consumedAt = null
            mutable.value = mutable.value.copy(meal = value)
        }
    }
    fun showError(message: String) { mutable.value = mutable.value.copy(error = message) }
    fun select(uri: Uri) = run {
        val image = repo.image(uri)
        newImage(image)
    }
    fun camera(bitmap: Bitmap) = run {
        try {
            newImage(kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { normalizeMealBitmap(bitmap) })
        }finally { bitmap.recycle() }
    }
    private fun newImage(image: String) {
        recognitionKey = UUID.randomUUID().toString()
        consumedAt = null
        mutable.value = mutable.value.copy(image = image, items = emptyList(), note = null, error = null, uncertain = false)
    }
    fun newAttempt() {
        if (!mutable.value.busy) {
            recognitionKey = UUID.randomUUID().toString()
            mutable.value = mutable.value.copy(uncertain = false, error = null)
        }
    }
    private fun policy() = mutable.value.options?.get("mealPhotos")?.jsonObject?.get("policyVersion")?.jsonPrimitive?.content ?: error("Chưa tải được chính sách ảnh.")
    fun recognize() = run {
        val current = mutable.value
        check(current.accepted) { "Hãy đọc và đồng ý gửi ảnh trước." }
        val image = current.image ?: error("Chọn ảnh bữa ăn trước.")
        check(current.items.none { it.locked }) { "Bữa ăn có món đã lưu. Đóng và mở lại để tạo bữa mới." }
        val provider = current.options?.get("policies")?.jsonObject?.get("provider")?.jsonObject?.get("version")?.jsonPrimitive?.content ?: error("Chưa tải chính sách AI.")
        mutable.value = mutable.value.copy(uncertain = true)
        val turn = try { repo.recognize(image, provider, policy(), recognitionKey) }catch(failure: ApiFailure) {
            if (failure.code in setOf(
                    "VALIDATION_FAILED",
                    "AI_CONSENT_REQUIRED",
                    "AI_CONSENT_CHANGED",
                    "AI_CONTEXT_TOO_LARGE",
                    "AI_BUDGET_EXCEEDED",
                    "AI_RATE_LIMITED"
                ))mutable.value = mutable.value.copy(uncertain = false)
            throw failure
        }
        val answer = turn["answer"]?.jsonPrimitive?.contentOrNull ?: error("Lượt AI chưa có kết quả. Không tự gửi lại bằng lượt mới.")
        val draft = Json.parseToJsonElement(answer).jsonObject
        val items = draft["items"]?.jsonArray?.map { value ->
            val row = value.jsonObject
            MealPhotoItem(
                name = row["name"]?.jsonPrimitive?.content.orEmpty(),
                search = row["searchTerm"]?.jsonPrimitive?.content.orEmpty(),
                grams = row["grams"]?.jsonPrimitive?.contentOrNull.orEmpty()
            )
        }.orEmpty()
        check(items.size<=6 && items.all { it.name.isNotBlank() && it.name.length<=150 }) { "Kết quả nhận diện không hợp lệ." }
        mutable.value = mutable.value.copy(items = items, note = draft["note"]?.jsonPrimitive?.content, uncertain = false)
    }
    fun add() {
        if (!mutable.value.busy && mutable.value.items.size<6)mutable.value = mutable.value.copy(items = mutable.value.items+MealPhotoItem())
    }
    fun remove(id: String) {
        if (!mutable.value.busy)mutable.value = mutable.value.copy(items = mutable.value.items.filterNot { it.id == id && !it.locked })
    }
    fun change(id: String, field: String, value: String) {
        if (mutable.value.busy)return
        mutable.value = mutable.value.copy(
            items = mutable.value.items.map { row ->
                if (row.id != id || row.locked)row else when (field) {
                    "name" -> row.copy(name = value.take(150), reference = null, kcal = "", candidates = emptyList())
                    "search" -> row.copy(search = value.take(100), candidates = emptyList())
                    "grams" -> row.copy(grams = value.take(12), kcal = row.reference?.let { portionCalories(value, it.per100g) } ?: row.kcal)
                    "kcal" -> row.copy(kcal = value.take(12), reference = null)
                    else -> row
                }
            },
            error = null
        )
    }
    fun lookup(id: String) = run {
        check(mutable.value.accepted) { "Hãy đọc và đồng ý chính sách tra món trước." }
        val row = mutable.value.items.first { it.id == id }
        check(!row.locked)
        val result = repo.search(row.search.ifBlank { row.name }, policy())
        val refs = result["foods"]?.jsonArray?.map { item ->
            val food = item.jsonObject
            MealReference(
                food["id"]!!.jsonPrimitive.content,
                food["description"]!!.jsonPrimitive.content,
                food["kcalPer100g"]!!.jsonPrimitive.content
            )
        }.orEmpty()
        mutable.value = mutable.value.copy(
            items = mutable.value.items.map { if (it.id == id)it.copy(candidates = refs) else it },
            note = if (refs.isEmpty())"Chưa tìm thấy nguồn phù hợp. Bạn có thể đổi từ khóa hoặc nhập kcal thủ công." else mutable.value.note
        )
    }
    fun reference(id: String, ref: MealReference) {
        if (!mutable.value.busy)mutable.value = mutable.value.copy(
            items = mutable.value.items.map {
                if (it.id == id && !it.locked)it.copy(reference = ref, kcal = portionCalories(it.grams, ref.per100g).orEmpty(), candidates = emptyList())else it
            }
        )
    }
    fun save(onChanged: () -> Unit) = run {
        val fence = health.fence()
        val current = mutable.value
        check(current.items.isNotEmpty()) { "Chưa có món để lưu." }
        val unconfirmed = current.items.filterNot { it.locked }
        check(unconfirmed.isNotEmpty()) { "Các món đã lưu hoặc đang chờ đồng bộ. Hãy kiểm tra nhật ký." }
        val zone = ZoneId.systemDefault()
        val now = clock.now()
        check(current.date<=now.atZone(zone).toLocalDate()) { "Không ghi bữa ăn cho ngày tương lai." }
        val event = consumedAt ?: current.date.atTime(now.atZone(zone).toLocalTime()).atZone(zone).toInstant().toString().also { consumedAt = it }
        val requests = unconfirmed.map {row ->
            val grams = row.grams.replace(',', '.').toBigDecimalOrNull()
            val kcal = row.kcal.replace(',', '.').toBigDecimalOrNull()
            check(
                row.name.trim().isNotBlank() && grams != null && grams>BigDecimal.ZERO && grams<=BigDecimal(5000) && grams.scale()<=2 && kcal != null && kcal>=BigDecimal.ZERO && kcal<=BigDecimal("99999999.99") && kcal.scale()<=2
            ) { "Kiểm tra tên món, gram và kcal (tối đa 2 chữ số thập phân)." }
            row to FoodEntryCreateRequest(confirmedFoodName(row), grams, "G", kcal, current.meal, event)
        }
        for ((row, request)in requests) {
            check(health.isCurrent(fence)) { "Tài khoản đã thay đổi." }
            mutable.value = mutable.value.copy(items = mutable.value.items.map { if (it.id == row.id)it.copy(locked = true)else it })
            try {
                repo.save(row.id, request, fence)
                mutable.value = mutable.value.copy(items = mutable.value.items.map { if (it.id == row.id)it.copy(saved = true)else it })
                onChanged()
            }catch(e: CancellationException) { throw e }catch(e: ApiFailure) {
                val pending = e.code == "OPERATION_PENDING"
                mutable.value = mutable.value.copy(items = mutable.value.items.map { if (it.id == row.id)it.copy(locked = pending, pending = pending)else it })
                if (pending)onChanged()
                throw e
            }
        }
        mutable.value = mutable.value.copy(note = "Đã lưu các món đã xác nhận. Bạn có thể xem trong nhật ký.")
    }
    private fun run(block: suspend() -> Unit): Job? {
        if (mutable.value.busy)return null
        val requestSequence = ++sequence
        return viewModelScope.launch {
            mutable.value = mutable.value.copy(busy = true, error = null)
            try { block() }catch(e: CancellationException) { throw e }catch(e: Exception) {
                if (requestSequence == sequence)mutable.value = mutable.value.copy(error = if (e is ApiFailure)apiFailureMessage(e.code)else e.message ?: "Không thực hiện được thao tác.")
            }
            finally { if (requestSequence == sequence)mutable.value = mutable.value.copy(busy = false) }
        }.also { job = it }
    }
}
