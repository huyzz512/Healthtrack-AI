package com.healthtrackai.app.feature.analytics

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class AnalyticsPresentationTest {
    private fun result(state: String, value: String, previous: String = "null", metric: String = "steps", aggregation: String = "SUM", extra: String = ""): Pair<JsonObject, JsonObject> {
        val series = Json.parseToJsonElement("""{"metric":"$metric","unit":"STEPS","aggregation":"$aggregation","state":"$state","summary":{"state":"$state","value":$value,"observedTo":"2026-12-08T07:00:00Z"$extra},"lastKnownSummary":$previous}""").jsonObject
        val data = buildJsonObject { put("sections", buildJsonArray { add(buildJsonObject { put("section", "ACTIVITY"); put("series", buildJsonArray { add(series) }) }) }) }
        return data to series
    }
    @Test fun partialUsesConfirmedValueAndItsOwnUpdateTime() {
        val (data, series) = result("PARTIAL", "null", """{"state":"AVAILABLE","value":44900,"observedTo":"2026-12-08T07:15:00Z"}""")
        val display = analysisMetric(data, "ACTIVITY", series)
        assertEquals("44.900 bước", display.value)
        assertEquals("2026-12-08T07:15:00Z", display.updatedAt)
        assertEquals("PARTIAL", display.state)
    }
    @Test fun missingAndUnavailableValuesNeverBecomeZeroOrUseStaleFallback() {
        for(state in listOf("NO_DATA", "SOURCE_UNAVAILABLE", "CONFLICTED", "FUTURE_STATE")) {
            val (data, series) = result(state, "null", """{"state":"AVAILABLE","value":42,"observedTo":"2026-12-08T07:15:00Z"}""")
            assertNull(analysisMetric(data, "ACTIVITY", series).value)
        }
    }
    @Test fun serverConfirmedZeroIsDisplayedAsZero() {
        val (data, series) = result("AVAILABLE", "0")
        assertEquals("0 bước", analysisMetric(data, "ACTIVITY", series).value)
    }
    @Test fun moodUsesExistingVietnameseLabelsWithoutInventingNumericTotal() {
        val (data, series) = result("AVAILABLE", "null", metric = "mood", aggregation = "COUNTS", extra = ",\"latestMood\":\"HAPPY\"")
        assertEquals("Vui vẻ", analysisMetric(data, "ACTIVITY", series).value)
    }
    @Test fun averageIsExplicitAndInvalidNumbersRemainMissing() {
        val (data, series) = result("AVAILABLE", "65.25", metric = "weightKg", aggregation = "MEAN")
        assertEquals("Trung bình trong khoảng đã chọn", analysisMetric(data, "ACTIVITY", series).caption)
        assertEquals("—", analysisNumber("not-a-number"))
    }
}
