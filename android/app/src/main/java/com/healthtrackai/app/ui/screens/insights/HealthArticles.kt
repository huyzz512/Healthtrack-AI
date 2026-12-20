package com.healthtrackai.app.ui.screens.insights

data class HealthArticle(
    val title: String,
    val summary: String,
    val readingMinutes: Int,
    val tintStart: Long,
    val tintEnd: Long,
    val darkTintStart: Long,
    val darkTintEnd: Long,
    val body: String,
)

val healthArticles = listOf(
    HealthArticle(
        title = "Bắt đầu ngày mới với vận động nhẹ",
        summary = "Một vài phút giãn cơ giúp cơ thể tỉnh táo hơn.",
        readingMinutes = 4,
        tintStart = 0xFFCCFBF1,
        tintEnd = 0xFFDBEAFE,
        darkTintStart = 0xFF134E4A,
        darkTintEnd = 0xFF1E3A5F,
        body = "Bạn có thể bắt đầu bằng động tác xoay vai, vươn người và đi bộ nhẹ. Hãy chọn nhịp độ thoải mái, dừng lại nếu thấy khó chịu và duy trì thói quen phù hợp với thể trạng.",
    ),
    HealthArticle(
        title = "Uống nước đều trong ngày",
        summary = "Chia lượng nước thành những lần uống nhỏ.",
        readingMinutes = 3,
        tintStart = 0xFFFFEDD5,
        tintEnd = 0xFFFCE7F3,
        darkTintStart = 0xFF422006,
        darkTintEnd = 0xFF4A1D3D,
        body = "Đặt nhắc nhở nhẹ nhàng và để nước ở nơi dễ nhìn thấy. Nhu cầu mỗi người khác nhau; hãy điều chỉnh theo hoạt động, thời tiết và hướng dẫn của chuyên gia y tế.",
    ),
    HealthArticle(
        title = "Tạo thói quen ngủ ổn định",
        summary = "Giữ giờ ngủ và thức dậy nhất quán.",
        readingMinutes = 5,
        tintStart = 0xFFEDE9FE,
        tintEnd = 0xFFDBEAFE,
        darkTintStart = 0xFF2E1065,
        darkTintEnd = 0xFF1E3A5F,
        body = "Một lịch sinh hoạt ổn định và khoảng thời gian thư giãn trước khi ngủ có thể hỗ trợ chất lượng nghỉ ngơi. Hạn chế ánh sáng mạnh vào buổi tối nếu điều đó phù hợp với bạn.",
    ),
)
