package com.healthtrackai.app.core.network.contract

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiFailureTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `parses shared error envelope including trace details and retry delay`() {
        val failure = parseApiFailure(
            httpStatus = 429,
            responseBody = """
                {
                  "error": {
                    "code": "AUTH_RATE_LIMITED",
                    "message": "Do not use this server message",
                    "details": { "retryAfterSeconds": 45 },
                    "traceId": "trace-456"
                  }
                }
            """.trimIndent(),
            json = json,
            retryAfterHeader = "30",
        )

        assertEquals("AUTH_RATE_LIMITED", failure.code)
        assertEquals(429, failure.httpStatus)
        assertEquals("trace-456", failure.traceId)
        assertEquals(45L, failure.retryAfterSeconds)
        assertTrue(failure.details is JsonObject)
        assertEquals("Bạn thao tác quá nhanh. Vui lòng đợi rồi thử lại.", failure.message)
    }

    @Test
    fun `uses retry header and safe status fallback for malformed envelopes`() {
        val failure = parseApiFailure(401, "{malformed", json, "12")

        assertEquals("AUTH_TOKEN_INVALID", failure.code)
        assertEquals(401, failure.httpStatus)
        assertEquals(12L, failure.retryAfterSeconds)
        assertEquals(null, failure.traceId)
    }

    @Test
    fun `maps the backend health metric validation code without legacy alias`() {
        assertEquals(ApiErrorCode.HEALTH_METRIC_INVALID, ApiErrorCode.fromWire("HEALTH_METRIC_INVALID"))
        assertEquals(ApiErrorCode.UNKNOWN, ApiErrorCode.fromWire("BODY_METRIC_INVALID"))
    }

    @Test
    fun `parses nutrition and mood domain invalid error envelopes`() {
        val nutritionFailure = parseApiFailure(
            httpStatus = 422,
            responseBody = """
                {
                  "error": {
                    "code": "NUTRITION_ENTRY_INVALID",
                    "message": "Raw server message",
                    "details": null,
                    "traceId": "trace-nutrition"
                  }
                }
            """.trimIndent(),
            json = json,
        )
        val moodFailure = parseApiFailure(
            httpStatus = 422,
            responseBody = """
                {
                  "error": {
                    "code": "MOOD_ENTRY_INVALID",
                    "message": "Raw server message",
                    "details": null,
                    "traceId": "trace-mood"
                  }
                }
            """.trimIndent(),
            json = json,
        )

        assertEquals(ApiErrorCode.NUTRITION_ENTRY_INVALID, ApiErrorCode.fromWire(nutritionFailure.code))
        assertEquals("Thông tin dinh dưỡng chưa hợp lệ.", nutritionFailure.message)
        assertEquals(ApiErrorCode.MOOD_ENTRY_INVALID, ApiErrorCode.fromWire(moodFailure.code))
        assertEquals("Thông tin tâm trạng chưa hợp lệ.", moodFailure.message)
    }
}
