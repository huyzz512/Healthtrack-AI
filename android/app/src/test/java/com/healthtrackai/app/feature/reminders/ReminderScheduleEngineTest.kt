package com.healthtrackai.app.feature.reminders

import java.time.Instant
import java.util.TimeZone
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

    @Test
    fun skipsMedicationDoseInDstGap() {
        val next = ReminderScheduleEngine.next(
            medicationReminder("America/New_York", "02:30"),
            Instant.parse("2026-03-08T06:00:00Z"),
            json,
        )

        assertEquals(Instant.parse("2026-03-15T06:30:00Z"), next?.dueAt)
    }

    @Test
    fun medicationDstFoldUsesOnlyEarlierOffset() {
        val next = ReminderScheduleEngine.next(
            medicationReminder("America/New_York", "01:30"),
            Instant.parse("2026-11-01T05:45:00Z"),
            json,
        )

        assertEquals(Instant.parse("2026-11-08T06:30:00Z"), next?.dueAt)
    }

    @Test
    fun recurringScheduleStaysInReminderTimezoneWhenDeviceTimezoneChanges() {
        val reminder = medicationReminder("America/New_York", "08:00")
        val before = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
            val utcDevice = ReminderScheduleEngine.next(reminder, Instant.parse("2026-06-01T00:00:00Z"), json)?.dueAt
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
            val tokyoDevice = ReminderScheduleEngine.next(reminder, Instant.parse("2026-06-01T00:00:00Z"), json)?.dueAt
            assertEquals(Instant.parse("2026-06-07T12:00:00Z"), utcDevice)
            assertEquals(utcDevice, tokyoDevice)
        } finally {
            TimeZone.setDefault(before)
        }
    }

    @Test
    fun appointmentKeepsItsUtcInstantAcrossDeviceTimezoneChanges() {
        val reminder = ReminderDto(
            id = "appointment-id",
            type = "APPOINTMENT",
            title = "Lịch hẹn",
            timezone = "America/New_York",
            schedule = buildJsonObject {
                put("kind", "APPOINTMENT_ONCE")
                put("remindBeforeMinutes", 0)
            },
            appointment = AppointmentInput("2026-11-01T06:30:00Z"),
            status = "ACTIVE",
            version = 2,
            requiresReview = false,
            createdAt = "2026-01-01T00:00:00Z",
            updatedAt = "2026-01-01T00:00:00Z",
        )
        val before = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
            val alarm = ReminderScheduleEngine.next(reminder, Instant.parse("2026-11-01T00:00:00Z"), json)
            assertEquals(Instant.parse("2026-11-01T06:30:00Z"), alarm?.dueAt)
        } finally {
            TimeZone.setDefault(before)
        }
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

    private fun medicationReminder(timezone: String, time: String) = ReminderDto(
        id = "medication-id",
        type = "MEDICATION",
        title = "Thuốc",
        timezone = timezone,
        schedule = buildJsonObject {
            put("kind", "MEDICATION_TIMES")
            put("weekdays", kotlinx.serialization.json.buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive(7)) })
            put("times", kotlinx.serialization.json.buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive(time)) })
        },
        status = "ACTIVE",
        version = 1,
        requiresReview = false,
        createdAt = "2026-01-01T00:00:00Z",
        updatedAt = "2026-01-01T00:00:00Z",
    )
}
