package com.healthtrackai.app.core.network.contract

import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

open class ApiFailure(
    val code: String,
    val httpStatus: Int? = null,
    val traceId: String? = null,
    val details: kotlinx.serialization.json.JsonElement? = null,
    val retryAfterSeconds: Long? = null,
    cause: Throwable? = null,
) : Exception(apiFailureMessage(code), cause)

fun parseApiFailure(
    httpStatus: Int,
    responseBody: String?,
    json: Json,
    retryAfterHeader: String? = null,
): ApiFailure {
    val error = if (responseBody.isNullOrBlank()) {
        null
    } else {
        try {
            json.decodeFromString<ApiErrorEnvelope>(responseBody).error
        } catch (_: SerializationException) {
            null
        }
    }
    val details = error?.details
    val detailsRetryAfter = (details as? JsonObject)
        ?.get("retryAfterSeconds")
        ?.let { value -> runCatching { value.jsonPrimitive.content.toLong() }.getOrNull() }
    val headerRetryAfter = retryAfterHeader?.toLongOrNull()
    return ApiFailure(
        code = error?.code ?: fallbackApiErrorCode(httpStatus),
        httpStatus = httpStatus,
        traceId = error?.traceId,
        details = details,
        retryAfterSeconds = detailsRetryAfter ?: headerRetryAfter,
    )
}

private fun fallbackApiErrorCode(httpStatus: Int): String = when (httpStatus) {
    401 -> "AUTH_TOKEN_INVALID"
    403 -> "FORBIDDEN_RESOURCE"
    404 -> "RESOURCE_NOT_FOUND"
    409 -> "VERSION_CONFLICT"
    410 -> "RESOURCE_DELETED"
    413 -> "REQUEST_TOO_LARGE"
    429 -> "AUTH_RATE_LIMITED"
    in 500..599 -> "SERVER_UNAVAILABLE"
    else -> "REQUEST_REJECTED"
}

fun apiFailureMessage(code: String): String = when (code) {
    "AI_PROVIDER_UNAVAILABLE" -> "Nhà cung cấp AI chưa sẵn sàng. Vui lòng kiểm tra cấu hình và số dư API."
    "AI_PROVIDER_TIMEOUT" -> "AI phản hồi quá thời gian chờ. Bạn có thể chủ động thử lại."
    "AI_BUDGET_EXCEEDED" -> "Đã chạm giới hạn chi phí AI của ứng dụng. Vui lòng đợi kỳ tiếp theo."
    "AI_RATE_LIMITED", "AI_CAPACITY_UNAVAILABLE" -> "AI đang giới hạn lượt xử lý. Vui lòng đợi rồi thử lại."
    "AI_TURN_FAILED", "AI_TURN_CANCELLED" -> "Lượt AI trước chưa thành công. Bạn có thể chủ động gửi lại."
    "AI_OUTPUT_REJECTED" -> "Phản hồi AI chưa đạt điều kiện an toàn hoặc định dạng. Bạn có thể thử câu hỏi khác."
    "AI_EPHEMERAL_RESULT_UNAVAILABLE" -> "Phản hồi tạm thời trước không được lưu. Hãy gửi câu hỏi mới."
    "AI_REQUEST_IN_PROGRESS" -> "Lượt AI vẫn đang xử lý. Vui lòng đợi."
    "AI_CONSENT_REQUIRED", "AI_CONSENT_CHANGED" -> "Hãy tải lại chính sách và xác nhận đồng ý trước khi dùng dữ liệu sức khỏe."
    "AI_CONTEXT_CHANGED" -> "Dữ liệu hoặc phạm vi đã thay đổi. Hãy xem trước lại trước khi gửi."
    "RESOURCE_VERSION_CONFLICT" -> "Cuộc trò chuyện đã thay đổi. Bấm gửi lại để tải phiên bản mới."
    "AUTH_INVALID_CREDENTIALS" -> "Email/số điện thoại hoặc mật khẩu không chính xác."
    "AUTH_IDENTITY_UNAVAILABLE" -> "Thông tin này đã được đăng ký. Hãy đăng nhập hoặc dùng thông tin khác."
    "AUTH_ACCOUNT_UNVERIFIED" -> "Tài khoản chưa được xác minh. Hãy nhập mã OTP đã nhận."
    "AUTH_ACCOUNT_LOCKED" -> "Tài khoản đang tạm khóa. Vui lòng thử lại sau."
    "AUTH_ACCOUNT_DISABLED" -> "Tài khoản hiện không hoạt động. Vui lòng liên hệ hỗ trợ."
    "AUTH_OTP_INVALID" -> "Mã OTP không đúng hoặc đã được sử dụng."
    "AUTH_OTP_EXPIRED" -> "Mã OTP đã hết hạn. Hãy yêu cầu gửi lại mã."
    "AUTH_OTP_ATTEMPTS_EXCEEDED" -> "Bạn đã nhập sai OTP quá số lần cho phép."
    "AUTH_OTP_RESEND_LIMIT" -> "Bạn đã yêu cầu gửi lại OTP quá số lần cho phép."
    "AUTH_OTP_UNAVAILABLE" -> "Dịch vụ gửi OTP hiện không khả dụng. Vui lòng thử lại sau."
    "AUTH_CONTACT_ALREADY_VERIFIED" -> "Thông tin liên hệ đã được xác minh."
    "AUTH_RATE_LIMITED" -> "Bạn thao tác quá nhanh. Vui lòng đợi rồi thử lại."
    "AUTH_REFRESH_INVALID", "AUTH_TOKEN_INVALID", "AUTH_TOKEN_EXPIRED", "AUTH_REQUIRED" ->
        "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
    "AUTH_CONFIGURATION_UNAVAILABLE" -> "Dịch vụ xác thực chưa được cấu hình đầy đủ."
    "VALIDATION_FAILED" -> "Thông tin gửi lên chưa hợp lệ. Hãy kiểm tra lại các trường."
    "HEALTH_METRIC_INVALID" -> "Giá trị chỉ số sức khỏe chưa hợp lệ. Hãy kiểm tra các trường."
    "WATER_INTAKE_INVALID" -> "Lượng nước hoặc ngày được chọn không hợp lệ."
    "NUTRITION_ENTRY_INVALID" -> "Thông tin dinh dưỡng chưa hợp lệ."
    "MOOD_ENTRY_INVALID" -> "Thông tin tâm trạng chưa hợp lệ."
    "SERVER_UNAVAILABLE", "DATABASE_UNAVAILABLE" -> "Máy chủ tạm thời không khả dụng. Vui lòng thử lại."
    "NETWORK_UNAVAILABLE" -> "Không thể kết nối máy chủ. Hãy kiểm tra mạng và địa chỉ API."
    "SESSION_STORAGE_ERROR" -> "Không thể lưu phiên đăng nhập an toàn trên thiết bị."
    "SERVER_RESPONSE_INVALID" -> "Máy chủ trả về dữ liệu không hợp lệ."
    "REQUEST_REJECTED" -> "Máy chủ từ chối yêu cầu. Vui lòng kiểm tra thông tin."
    "FORBIDDEN_RESOURCE" -> "Bạn không có quyền thực hiện thao tác này."
    "RESOURCE_NOT_FOUND" -> "Không tìm thấy bản ghi hoặc bạn không có quyền truy cập."
    "VERSION_CONFLICT" -> "Dữ liệu đã thay đổi ở nơi khác. Hãy tải lại trước khi sửa."
    "IDEMPOTENCY_CONFLICT" -> "Yêu cầu trước đó có dữ liệu khác. Hãy tải lại và thử lại."
    "RESOURCE_DELETED" -> "Bản ghi này đã được xóa trên máy chủ."
    "REQUEST_TOO_LARGE" -> "Dữ liệu gửi lên vượt quá giới hạn cho phép."
    "FILE_TYPE_UNSUPPORTED" -> "Định dạng tệp này chưa được hỗ trợ."
    "FILE_TOO_LARGE" -> "Tệp vượt quá dung lượng cho phép."
    "FILE_STORAGE_UNAVAILABLE" -> "Không thể lưu tệp trên máy chủ. Vui lòng thử lại."
    "FILE_TRANSFER_LIMITED" -> "Tốc độ truyền tệp đang bị giới hạn. Hãy đợi rồi thử lại."
    "UPLOAD_IN_PROGRESS" -> "Lần tải lên này vẫn đang được xử lý. Hãy chờ một chút rồi thử lại cùng thao tác."
    "REMINDER_INVALID_SCHEDULE" -> "Lịch nhắc không hợp lệ hoặc thời điểm không còn phù hợp."
    "REPORT_NOT_READY" -> "Báo cáo chưa sẵn sàng."
    "REPORT_GENERATION_FAILED" -> "Không thể tạo báo cáo. Vui lòng thử lại."
    "SMART_ALERT_RULE_EXISTS" -> "Bạn đã có quy tắc theo dõi cho chỉ số này. Hãy chỉnh sửa quy tắc hiện có."
    "SMART_ALERT_POLICY_CHANGED" -> "Chính sách theo dõi đã cập nhật. Hãy tải lại quy tắc trước khi bật hoặc sửa ngưỡng."
    "OPERATION_PENDING" -> "Đã lưu yêu cầu được mã hóa trên thiết bị; sẽ gửi lại khi bạn đồng bộ."
    "LOCAL_DATA_UNAVAILABLE" -> "Không thể đọc dữ liệu nhắc lịch đã mã hóa. Dữ liệu vẫn được giữ nguyên."
    else -> "Đã xảy ra lỗi khi kết nối máy chủ. Vui lòng thử lại."
}
