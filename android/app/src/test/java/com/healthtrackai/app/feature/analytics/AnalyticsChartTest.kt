package com.healthtrackai.app.feature.analytics

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class AnalyticsChartTest {
    @Test fun missingAndConflictedDaysRemainGapsWhileObservedZeroRemainsZero() {
        val series = Json.parseToJsonElement("""{"buckets":[{"date":"2026-12-01","state":"AVAILABLE","value":0},{"date":"2026-12-02","state":"NO_DATA","value":null},{"date":"2026-12-03","state":"CONFLICTED","value":8},{"date":"2026-12-04","state":"AVAILABLE","value":4}]}""").jsonObject
        val points = analyticsPoints(series)
        assertEquals(4, points.size)
        assertEquals(0.0, points[0].value!!, 0.0)
        assertNull(points[1].value); assertNull(points[2].value)
        assertEquals(4.0, points[3].value!!, 0.0)
    }

    @Test fun exactRationalUsesHalfUpWithoutDoubleRounding() {
        val bucket = Json.parseToJsonElement("""{"state":"AVAILABLE","value":1.23,"exactValue":{"numerator":"247","denominator":"200"}}""").jsonObject
        assertEquals("1.24", analyticsDecimal(bucket))
        assertEquals("0.13", analyticsDecimal(Json.parseToJsonElement("""{"state":"AVAILABLE","value":0.125}""").jsonObject))
    }

    @Test fun unavailableAndMoodBucketsNeverBecomeNumericScores() {
        listOf("NO_DATA", "CONFLICTED", "SOURCE_UNAVAILABLE", "OUTSIDE_RANGE", "LEGACY_UNSUPPORTED", "FUTURE_UNKNOWN").forEach { state ->
            assertNull(analyticsDecimal(buildJsonObject { put("state", state); put("value", 99) }))
        }
        assertNull(analyticsDecimal(Json.parseToJsonElement("""{"state":"AVAILABLE","value":null,"counts":{"HAPPY":2},"latestMood":"HAPPY"}""").jsonObject))
    }

    @Test fun lineSegmentsBreakAtNullAndAtDatesAbsentFromTheBuckets() {
        val points = listOf(
            AnalyticsPoint("2026-12-01", 1.0, "1", "AVAILABLE"),
            AnalyticsPoint("2026-12-02", 0.0, "0", "AVAILABLE"),
            AnalyticsPoint("2026-12-03", null, "—", "CONFLICTED"),
            AnalyticsPoint("2026-12-04", 4.0, "4", "PARTIAL"),
            AnalyticsPoint("2026-12-06", 6.0, "6", "AVAILABLE"),
            AnalyticsPoint("2026-12-07", 7.0, "7", "AVAILABLE"),
        )
        assertEquals(listOf(listOf(0, 1), listOf(3), listOf(4, 5)), analyticsLineSegments(points))
        assertEquals(0.0, points[1].value!!, 0.0)
        assertNull(points[2].value)
    }

    @Test fun lineSegmentsDoNotBridgeUnknownDatesOrUnavailablePoints() {
        assertEquals(emptyList<List<Int>>(), analyticsLineSegments(emptyList()))
        assertEquals(emptyList<List<Int>>(), analyticsLineSegments(listOf(AnalyticsPoint("2026-12-01", null, "—", "NO_DATA"))))
        assertEquals(listOf(listOf(0), listOf(1)), analyticsLineSegments(listOf(
            AnalyticsPoint("invalid", 1.0, "1", "AVAILABLE"),
            AnalyticsPoint("2026-12-02", 2.0, "2", "AVAILABLE"),
        )))
    }
}
