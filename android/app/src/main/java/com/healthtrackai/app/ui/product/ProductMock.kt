package com.healthtrackai.app.ui.product

import java.time.LocalDate

/** Only demonstration fixtures. No record in this file is a server observation. */
object ProductMock {
    const val ENABLED = false
    fun trend(index: Int, period: Int): List<Float> = if (period == 0) metrics[index].trend else (if (period == 1) month else year).map { value -> when(index) { 0 -> value * 100; 1 -> value * 6; 2 -> value / 10 + 1; 3 -> value * 25; else -> 80 - value / 5 } }
    val recordUnits = mapOf("steps" to "bước", "sleep" to "giờ", "water" to "ml", "weight" to "kg")
    val name = "Minh Anh"
    const val heightCm = 168.0
    const val initialWeightKg = 60.0
    fun replyFor(question: String) = replies[questions.indexOf(question).takeIf {it >= 0} ?: 0]
    val comparisonPercent = listOf(12, 8, 5)
    val score = 82
    val month = listOf(34f, 39f, 42f, 37f, 46f, 51f, 43f, 48f, 50f, 53f, 49f, 57f, 54f, 56f, 60f, 52f, 58f, 62f, 55f, 59f, 65f, 61f, 66f, 59f, 67f, 70f, 63f, 68f, 72f, 69f)
    val year = listOf(42f, 46f, 44f, 51f, 54f, 50f, 58f, 60f, 56f, 64f, 67f, 69f)
    val metrics = listOf(
        DemoMetric("steps", "Bước chân", 6240.0, "bước", 8000.0, listOf(3200f, 5400f, 4100f, 7200f, 5900f, 8100f, 6240f), HealthIcon.Activity),
        DemoMetric("energy", "Năng lượng", 420.0, "kcal", 600.0, listOf(240f, 330f, 290f, 410f, 380f, 480f, 420f), HealthIcon.Flame),
        DemoMetric("sleep", "Giấc ngủ", 7.5, "giờ", 8.0, listOf(6.8f, 7.2f, 6.5f, 7.8f, 7.4f, 8f, 7.5f), HealthIcon.Moon),
        DemoMetric("water", "Nước", 1500.0, "ml", 2000.0, listOf(1200f, 1600f, 1400f, 2000f, 1700f, 1800f, 1500f), HealthIcon.Drop),
        DemoMetric("heart", "Nhịp tim nghỉ", 68.0, "bpm", null, listOf(72f, 70f, 71f, 69f, 68f, 70f, 68f), HealthIcon.Heart),
        DemoMetric("mood", "Tâm trạng", null, "Bình yên", null, emptyList(), HealthIcon.Smile),
    )
    val timeline = listOf(
        DemoEvent("1", "07:00", "Đi bộ buổi sáng", "25 phút · 2.400 bước", HealthIcon.Activity),
        DemoEvent("2", "07:45", "Bữa sáng đủ đầy", "Bánh mì trứng · 360 kcal", HealthIcon.Leaf),
        DemoEvent("3", "09:00", "Một khoảng nghỉ nhỏ", "Uống nước và thả lỏng vai", HealthIcon.Drop),
        DemoEvent("4", "12:00", "Bữa trưa", "Cơm, rau và cá · 580 kcal", HealthIcon.Leaf),
        DemoEvent("5", "20:00", "Nhắc uống thuốc", "Theo đơn của bạn · chưa đánh dấu", HealthIcon.Plus),
    )
    val habits = listOf("Đi bộ nhẹ 20 phút", "Uống đủ 2 lít nước", "Thư giãn trước giờ ngủ")
    val questions = listOf("Gợi ý nghỉ ngơi hôm nay", "Làm sao ngủ đều giờ hơn?", "Một bài thở ngắn")
    val replies = listOf(
        "Bạn có thể dành một khoảng nghỉ ngắn, thả lỏng vai và hít thở chậm. Hãy chọn nhịp độ khiến bạn thấy thoải mái.",
        "Thử giữ giờ đi ngủ và thức dậy tương đối đều, đồng thời tạo một khoảng thư giãn trước khi ngủ.",
        "Ngồi thoải mái, hít vào nhẹ nhàng rồi thở ra chậm. Dừng lại nếu thấy khó chịu."
    )
}
data class DemoMetric(val id: String, val title: String, val value: Double?, val unit: String, val target: Double?, val trend: List<Float>, val icon: HealthIcon)
data class DemoEvent(val id: String, val time: String, val title: String, val detail: String, val icon: HealthIcon)
data class DemoMessage(val id: Long, val text: String, val fromUser: Boolean)
enum class ProductTab { HOME, TODAY, ANALYTICS, PROFILE }
enum class ProductStatus { READY, LOADING, EMPTY, OFFLINE, ERROR }
data class ProductState(
    val tab: ProductTab = ProductTab.HOME,
    val status: ProductStatus = ProductStatus.READY,
    val selectedDate: LocalDate = LocalDate.now(),
    val metrics: List<DemoMetric> = ProductMock.metrics,
    val events: List<DemoEvent> = ProductMock.timeline,
    val checked: Set<Int> = setOf(0),
    val onboarding: Int = 0,
    val welcomed: Boolean = false,
    val consent: Boolean = false,
    val consentScreen: Boolean = false,
    val chat: Boolean = false,
    val draft: String = "",
    val typing: Boolean = false,
    val messages: List<DemoMessage> = emptyList(),
    val period: Int = 0,
    val metric: Int = 0,
    val updatedAt: String = "09:41",
    val sheet: Boolean = false,
    val weight: Double = ProductMock.initialWeightKg,
)
