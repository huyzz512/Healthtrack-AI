package com.healthtrackai.app.feature.reminders

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import org.junit.Assert.assertEquals
import org.junit.Test

class ReminderDraftTest {
    @Test
    fun waterDraftProducesContractScheduleAndTarget() {
        val request = ReminderDraft(
            type = "WATER",
            title = "Uống nước",
            timezone = "Asia/Ho_Chi_Minh",
            startDate = "2026-12-01",
            weekdays = "1,3,5",
            waterTargetMl = "2000",
            waterStartTime = "08:00",
            waterEndTime = "20:00",
            waterIntervalMinutes = "120",
        ).toCreateRequest(Json)

        val schedule = Json.decodeFromJsonElement<WaterScheduleDto>(request.schedule)

        assertEquals(2_000, request.targetAmountMl)
        assertEquals(listOf(1, 3, 5), schedule.weekdays)
        assertEquals("08:00", schedule.startTime)
        assertEquals("20:00", schedule.endTime)
        assertEquals(120, schedule.intervalMinutes)
    }
}
