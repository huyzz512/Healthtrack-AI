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

    @Test
    fun pickerTimesUpdateContractFieldsWithoutChangingTheScheduleShape() {
        val water = ReminderDraft(
            type = "WATER",
            title = "Uống nước",
            timezone = "Asia/Ho_Chi_Minh",
            startDate = "2026-12-01",
            waterTargetMl = "1800",
        ).withPrimaryReminderTime("09:35")
        val schedule = Json.decodeFromJsonElement<WaterScheduleDto>(water.toCreateRequest(Json).schedule)
        assertEquals("09:35", schedule.startTime)
        assertEquals("WATER_INTERVAL", schedule.kind)

        val medication = ReminderDraft(
            type = "MEDICATION",
            title = "Thuốc",
            timezone = "Asia/Ho_Chi_Minh",
            startDate = "2026-12-01",
            medicationName = "Vitamin",
        ).replaceMedicationTime("08:00", "09:35")
        val medicationSchedule = Json.decodeFromJsonElement<MedicationScheduleDto>(medication.toCreateRequest(Json).schedule)
        assertEquals(listOf("09:35", "20:00"), medicationSchedule.times)
    }

    @Test
    fun oneTimeRepeatUsesIsoWeekdayAndInclusiveSingleDayRange() {
        val once = ReminderDraft(
            type = "SLEEP",
            title = "Đi ngủ",
            timezone = "Asia/Ho_Chi_Minh",
            startDate = "2026-12-07",
            endDate = "2026-12-07",
            weekdays = "1",
        )
        val schedule = Json.decodeFromJsonElement<SleepScheduleDto>(once.toCreateRequest(Json).schedule)
        assertEquals(listOf(1), schedule.weekdays)
        assertEquals("Một lần", once.repeatSummary())
        assertEquals(setOf(1, 3, 5), once.copy(weekdays = "1,3,5").repeatDaySet())
    }
}
