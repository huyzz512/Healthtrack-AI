package com.healthtrackai.app.feature.vitals

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VitalSignsTrendTest {
    @Test
    fun daysWithoutReadingsRemainEmptyAndLatestReadingWinsPerDay() {
        val firstDay = LocalDate.parse("2026-03-01")
        val lastReading = vitalSign(
            id = "00000000-0000-0000-0000-000000000062",
            measuredAt = "2026-03-01T18:00:00Z",
        )
        val earlierReading = vitalSign(
            id = "00000000-0000-0000-0000-000000000061",
            measuredAt = "2026-03-01T08:00:00Z",
        )

        val points = buildVitalTrendPoints(
            records = listOf(earlierReading, lastReading),
            days = listOf(firstDay, firstDay.plusDays(1)),
            zone = ZoneId.of("UTC"),
        )

        assertEquals(lastReading.id, points[0].second?.id)
        assertNull(points[1].second)
    }
}
