package com.healthtrackai.app.feature.reminders

import java.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Test

class ReminderScheduleEngineTest {
    private val json = Json

    @Test
    fun skipsNonexistentRecurringTimeDuringDstGap() {
        val reminder = waterReminder(
            timezone = "America/New_York",
            startTime = "02:30",
            endTime = "03:00",
            intervalMinutes = 30,
        )

        val next = ReminderScheduleEngine.next(
            reminder,
            Instant.parse("2026-03-08T06:00:00Z"),
            json,
        )

        assertEquals(Instant.parse("2026-03-15T06:30:00Z"), next?.dueAt)
    }

    @Test
    fun usesFirstOccurrenceOnlyDuringDstFold() {
        val reminder = waterReminder(
            timezone = "America/New_York",
            startTime = "01:00",
            endTime = "02:30",
            intervalMinutes = 30,
        )

        val next = ReminderScheduleEngine.next(
            reminder,
            Instant.parse("2026-11-01T05:45:00Z"),
            json,
        )

        assertEquals(Instant.parse("2026-11-01T07:00:00Z"), next?.dueAt)
    }

    private fun waterReminder(
        timezone: String,
        startTime: String,
        endTime: String,
        intervalMinutes: Int,
    ) = ReminderDto(
        id = "reminder-id",
        type = "WATER",
        title = "Uống nước",
        timezone = timezone,
        schedule = buildJsonObject {
            put("kind", "WATER_INTERVAL")
            put("weekdays", kotlinx.serialization.json.buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive(7)) })
            put("startTime", startTime)
            put("endTime", endTime)
            put("intervalMinutes", intervalMinutes)
        },
        status = "ACTIVE",
        version = 1,
        requiresReview = false,
        createdAt = "2026-01-01T00:00:00Z",
        updatedAt = "2026-01-01T00:00:00Z",
    )
}
