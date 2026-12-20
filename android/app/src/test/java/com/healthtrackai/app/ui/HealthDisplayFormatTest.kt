package com.healthtrackai.app.ui

import com.healthtrackai.app.core.presentation.*
import com.healthtrackai.app.feature.analytics.chartTickIndices
import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal
import java.time.ZoneId

class HealthDisplayFormatTest {
    @Test fun numbersUseVietnameseGroupingWithoutRedundantZeros() {
        assertEquals("6.503", formatHealthNumber(BigDecimal("6503.00")))
        assertEquals("155,25", formatHealthNumber(155.25))
        assertEquals("250", formatHealthNumber(250.0))
        assertEquals("0", formatHealthNumber(BigDecimal.ZERO))
    }
    @Test fun absentAndInvalidValuesNeverBecomeZero() {
        assertNull(formatHealthDecimal(null))
        assertNull(formatHealthDecimal("—"))
        assertEquals("—", formatHealthNumber(Double.NaN))
        assertEquals("0", formatHealthDecimal("0.00"))
    }
    @Test fun dateAndPreviewTimeAreDisplayOnlyAndUseTheRequestedZone() {
        assertEquals("12/04/2000", formatHealthDate("2000-04-12"))
        assertEquals("15:50 · 13/12/2026", formatHealthLocalTime("2026-12-13T08:50:48.634Z", ZoneId.of("Asia/Ho_Chi_Minh")))
        assertEquals("08:50 · 13/12/2026", formatHealthLocalTime("2026-12-13T08:50:48.634Z", ZoneId.of("UTC")))
        assertNull(formatHealthDate("2000-02-30"))
        assertNull(formatHealthLocalTime("invalid"))
    }
    @Test fun axisIncludesTheMiddleDayWithoutInvalidOrRepeatedIndices() {
        assertEquals(listOf(0, 3, 6), chartTickIndices(7))
        assertEquals(listOf(0, 14, 29), chartTickIndices(30))
        assertEquals(listOf(0), chartTickIndices(1))
        assertEquals(listOf(0, 1), chartTickIndices(2))
        assertTrue(chartTickIndices(0).isEmpty())
    }
}
