package com.healthtrackai.app.feature.analytics

import com.healthtrackai.app.feature.reports.DoctorVisitPreset
import com.healthtrackai.app.feature.reports.applyDoctorVisitPreset
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PeriodComparisonTest {
    @Test
    fun `returns null when fewer than 4 observed points exist`() {
        val points = listOf(
            AnalyticsPoint("2026-12-18", 60.0, "60", "AVAILABLE"),
            AnalyticsPoint("2026-12-19", null, "—", "NO_DATA"),
            AnalyticsPoint("2026-12-20", 61.0, "61", "AVAILABLE"),
        )
        assertNull(computePeriodComparison(points))
    }

    @Test
    fun `computes honest descriptive delta ignoring missing days`() {
        val points = listOf(
            AnalyticsPoint("2026-12-15", 100.0, "100", "AVAILABLE"),
            AnalyticsPoint("2026-12-16", 100.0, "100", "AVAILABLE"),
            AnalyticsPoint("2026-12-17", null, "—", "NO_DATA"),
            AnalyticsPoint("2026-12-18", 120.0, "120", "AVAILABLE"),
            AnalyticsPoint("2026-12-19", 120.0, "120", "AVAILABLE"),
        )
        val stats = computePeriodComparison(points)
        assertNotNull(stats)
        assertEquals(4, stats!!.observedCount)
        assertEquals(5, stats.totalCount)
        assertEquals(100.0, stats.minValue, 0.001)
        assertEquals(120.0, stats.maxValue, 0.001)
        assertEquals(20.0, stats.deltaPercent!!, 0.001)
    }

    @Test
    fun `doctor visit preset selects explicit USER_INPUT sources without inferring Health Connect`() {
        val options = Json.parseToJsonElement(
            """
            {
              "sources": [
                {"sourceType": "USER_INPUT", "supportedSections": ["BODY_METRICS", "VITAL_SIGNS", "ACTIVITY"]},
                {"sourceType": "HEALTH_CONNECT", "connectionId": "hc-1", "sourceApp": "fit", "supportedSections": ["BODY_METRICS", "SLEEP"]}
              ]
            }
            """.trimIndent(),
        ).jsonObject

        val selection = applyDoctorVisitPreset(
            current = AnalyticsSelection(timezone = "Asia/Ho_Chi_Minh"),
            options = options,
            preset = DoctorVisitPreset.CARDIO_VITALS,
        )

        assertEquals(setOf("VITAL_SIGNS", "BODY_METRICS"), selection.sections)
        assertEquals("USER_INPUT", selection.sources["VITAL_SIGNS"]?.text("sourceType"))
        assertEquals("USER_INPUT", selection.sources["BODY_METRICS"]?.text("sourceType"))
        assertNull(selection.sources["SLEEP"])
        val payload = selection.request(report = true)
        assertEquals("false", payload["includeAiSummary"].toString())
    }
}
