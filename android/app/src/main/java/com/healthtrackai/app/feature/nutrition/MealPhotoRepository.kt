package com.healthtrackai.app.feature.nutrition

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Base64
import com.healthtrackai.app.core.network.contract.*
import com.healthtrackai.app.feature.auth.AuthRepository
import com.healthtrackai.app.feature.healthdata.HealthDataContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.math.BigDecimal
import java.math.RoundingMode
import retrofit2.Response
import androidx.core.graphics.createBitmap

interface MealPhotoData {
    suspend fun options(): JsonObject
    suspend fun recognize(image: String, providerPolicy: String, policy: String, key: String): JsonObject
    suspend fun search(query: String, policy: String): JsonObject
    suspend fun save(key: String, body: FoodEntryCreateRequest, fence: Pair<String,Long>): FoodEntryDto
    suspend fun image(uri: Uri): String
}

internal fun portionCalories(grams: String, per100g: String): String? {
    val amount = grams.replace(',', '.').toBigDecimalOrNull() ?: return null
    val reference = per100g.toBigDecimalOrNull() ?: return null
    if(amount <= BigDecimal.ZERO || amount > BigDecimal(5000) || reference < BigDecimal.ZERO || reference > BigDecimal(1000)) return null
    return amount.multiply(reference).divide(BigDecimal(100), 2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
}

class MealPhotoRepository(private val api: PhaseApi, private val auth: AuthRepository,
    private val health: HealthDataContext, private val context: Context, private val nutrition: NutritionRepository): MealPhotoData {
    private suspend fun request(block: suspend () -> Response<ApiDataEnvelope<JsonObject>>): JsonObject {
        val fence = health.fence()
        val response = auth.authorizedRequest(block)
        if(!health.isCurrent(fence)) throw CancellationException("Account changed")
        if(!response.isSuccessful) throw parseApiFailure(response.code(), response.errorBody()?.string(), Json { ignoreUnknownKeys = true }, response.headers()["Retry-After"])
        return response.body()?.data ?: throw ApiFailure("SERVER_RESPONSE_INVALID")
    }
    override suspend fun options() = request { api.aiOptions() }
    override suspend fun recognize(image: String, providerPolicy: String, policy: String, key: String): JsonObject = request {
        api.sendAiTurn(key, buildJsonObject {
            put("mode", "GENERAL"); put("prompt", "Nhận diện các món ăn trong ảnh, gợi ý khẩu phần gram để tôi kiểm tra. Không tự lưu nhật ký.")
            put("providerPolicyVersion", providerPolicy); put("saveHistory", false); put("includeHistory", false)
            put("conversationId", JsonNull); put("expectedConversationVersion", JsonNull)
            put("mealPhoto", buildJsonObject { put("imageBase64", image); put("policyVersion", policy); put("accepted", true) })
        })
    }
    override suspend fun search(query: String, policy: String) = request {
        api.foodReferenceSearch(buildJsonObject { put("query",query.trim());put("policyVersion",policy);put("accepted",true) })
    }
    override suspend fun save(key: String, body: FoodEntryCreateRequest, fence: Pair<String,Long>): FoodEntryDto {
        if(!health.isCurrent(fence)) throw CancellationException("Account changed")
        val result = nutrition.create(key, body)
        if(!health.isCurrent(fence)) throw CancellationException("Account changed")
        health.invalidate(fence.first)
        return result
    }
    override suspend fun image(uri: Uri): String = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val output = ByteArrayOutputStream(); val buffer = ByteArray(8192); var total = 0
            while(true) { val count = input.read(buffer);if(count < 0) break;total += count;require(total <= 20 * 1024 * 1024) { "Ảnh quá lớn, hãy chọn ảnh dưới 20 MB." };output.write(buffer,0,count) }
            output.toByteArray()
        } ?: error("Không mở được ảnh đã chọn.")
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
        require(bounds.outWidth in 1..12000 && bounds.outHeight in 1..12000) { "Ảnh không hợp lệ hoặc kích thước quá lớn." }
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
            val ratio = 512.0 / maxOf(info.size.width,info.size.height).coerceAtLeast(512)
            decoder.setTargetSize((info.size.width * ratio).toInt().coerceAtLeast(1),(info.size.height * ratio).toInt().coerceAtLeast(1));decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        try { normalizeMealBitmap(bitmap) } finally { bitmap.recycle() }
    }
}

internal fun normalizeMealBitmap(bitmap: Bitmap): String {
    val ratio = 512.0 / maxOf(bitmap.width,bitmap.height).coerceAtLeast(512)
    val clean = createBitmap((bitmap.width * ratio).toInt().coerceAtLeast(1),(bitmap.height * ratio).toInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888)
    try {
        val canvas = Canvas(clean);canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(bitmap,null,android.graphics.Rect(0,0,clean.width,clean.height),android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        for(quality in listOf(85,70,55,40,25)) {
            val output=ByteArrayOutputStream();check(clean.compress(Bitmap.CompressFormat.JPEG,quality,output));val bytes=stripMealJpegMetadata(output.toByteArray())
            if(bytes.size <= 65536) return Base64.encodeToString(bytes,Base64.NO_WRAP)
        }
        error("Ảnh quá nhiều chi tiết. Hãy chụp gần bữa ăn hơn.")
    } finally { clean.recycle() }
}

/** Fresh sRGB bitmaps can still acquire an encoder-generated ICC APP2 segment.
 * Drop APP1..APP15/comments, preserving the scan bytes without re-encoding. */
internal fun stripMealJpegMetadata(bytes: ByteArray): ByteArray {
    require(bytes.size >= 4 && bytes[0].toInt() and 255 == 255 && bytes[1].toInt() and 255 == 216) { "Ảnh JPEG không hợp lệ." }
    val output=ByteArrayOutputStream();output.write(bytes,0,2);var cursor=2
    while(cursor < bytes.size - 2) {
        val start=cursor
        require(bytes[cursor++].toInt() and 255 == 255) { "Ảnh JPEG không hợp lệ." }
        while(cursor < bytes.size && bytes[cursor].toInt() and 255 == 255)cursor++
        require(cursor + 2 < bytes.size) { "Ảnh JPEG không hợp lệ." }
        val marker=bytes[cursor++].toInt() and 255
        if(marker == 218){output.write(bytes,start,bytes.size-start);return output.toByteArray()}
        val length=(bytes[cursor].toInt() and 255)*256+(bytes[cursor+1].toInt() and 255)
        require(length >= 2 && cursor + length <= bytes.size - 2) { "Ảnh JPEG không hợp lệ." }
        cursor+=length
        if(marker !in 225..239 && marker != 254) output.write(bytes,start,cursor-start)
    }
    error("Ảnh JPEG chưa hoàn chỉnh.")
}
