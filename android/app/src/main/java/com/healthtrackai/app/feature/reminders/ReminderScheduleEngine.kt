package com.healthtrackai.app.feature.reminders

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement

data class ReminderAlarm(
    val dueAt: Instant,
    val notifyAt: Instant,
)

class ReminderScheduleException(cause: Throwable) : Exception(
    "Không thể đọc cấu hình lịch nhắc đã được xác nhận.",
    cause,
)

object ReminderScheduleEngine {
    fun next(reminder: ReminderDto, after: Instant, json: Json): ReminderAlarm? {
        if (reminder.status != "ACTIVE" || reminder.requiresReview || reminder.schedule == null) return null
        return try {
            when (reminder.type) {
                "APPOINTMENT" -> appointment(reminder, after, json)
                "WATER" -> water(reminder, after, json)
                "SLEEP" -> sleep(reminder, after, json)
                "MEDICATION" -> medication(reminder, after, json)
                else -> null
            }
        } catch (failure: Exception) {
            if (failure is ReminderScheduleException) throw failure
            throw ReminderScheduleException(failure)
        }
    }

    fun latestDueAtOrBefore(reminder: ReminderDto, at: Instant, json: Json): Instant? {
        if (reminder.status != "ACTIVE" || reminder.requiresReview || reminder.schedule == null) return null
        return try {
            when (reminder.type) {
                "APPOINTMENT" -> reminder.appointment?.scheduledAt?.let(Instant::parse)?.takeIf { !it.isAfter(at) }
                "WATER" -> latestWaterDue(reminder, at, json)
                "SLEEP" -> latestSleepDue(reminder, at, json)
                "MEDICATION" -> latestMedicationDue(reminder, at, json)
                else -> null
            }
        } catch (failure: Exception) {
            if (failure is ReminderScheduleException) throw failure
            throw ReminderScheduleException(failure)
        }
    }

    private fun appointment(reminder: ReminderDto, after: Instant, json: Json): ReminderAlarm? {
        val appointment = reminder.appointment ?: return null
        val schedule = json.decodeFromJsonElement<AppointmentScheduleDto>(reminder.schedule!!)
        val due = Instant.parse(appointment.scheduledAt)
        val notifyAt = due.minus(schedule.remindBeforeMinutes.toLong(), ChronoUnit.MINUTES)
        return ReminderAlarm(due, notifyAt).takeIf { notifyAt.isAfter(after) }
    }

    private fun water(reminder: ReminderDto, after: Instant, json: Json): ReminderAlarm? {
        val schedule = json.decodeFromJsonElement<WaterScheduleDto>(reminder.schedule!!)
        val zone = ZoneId.of(reminder.timezone)
        val start = LocalTime.parse(schedule.startTime)
        val end = LocalTime.parse(schedule.endTime)
        require(schedule.intervalMinutes > 0) { "Khoảng cách nhắc nước cần lớn hơn 0." }
        if (start >= end) return null
        return recurring(reminder, after, zone, schedule.weekdays) { date ->
            var minute = start.hour * 60 + start.minute
            val endMinute = end.hour * 60 + end.minute
            while (minute < endMinute) {
                val local = LocalDateTime.of(date, LocalTime.of(minute / 60, minute % 60))
                val due = resolve(local, zone)
                if (due != null && due.isAfter(after)) return@recurring ReminderAlarm(due, due)
                minute += schedule.intervalMinutes
            }
            null
        }
    }

    private fun sleep(reminder: ReminderDto, after: Instant, json: Json): ReminderAlarm? {
        val schedule = json.decodeFromJsonElement<SleepScheduleDto>(reminder.schedule!!)
        val zone = ZoneId.of(reminder.timezone)
        val bedtime = LocalTime.parse(schedule.bedtime)
        return recurring(reminder, after, zone, schedule.weekdays) { date ->
            val due = resolve(LocalDateTime.of(date, bedtime), zone) ?: return@recurring null
            val notifyAt = due.minus(schedule.remindBeforeMinutes.toLong(), ChronoUnit.MINUTES)
            ReminderAlarm(due, notifyAt).takeIf { notifyAt.isAfter(after) }
        }
    }

    private fun medication(reminder: ReminderDto, after: Instant, json: Json): ReminderAlarm? {
        val schedule = json.decodeFromJsonElement<MedicationScheduleDto>(reminder.schedule!!)
        val zone = ZoneId.of(reminder.timezone)
        val times = schedule.times.map(LocalTime::parse).sorted()
        return recurring(reminder, after, zone, schedule.weekdays) { date ->
            times.firstNotNullOfOrNull { time ->
                resolve(LocalDateTime.of(date, time), zone)
                    ?.takeIf { it.isAfter(after) }
                    ?.let { ReminderAlarm(it, it) }
            }
        }
    }

    private fun latestWaterDue(reminder: ReminderDto, at: Instant, json: Json): Instant? {
        val schedule = json.decodeFromJsonElement<WaterScheduleDto>(reminder.schedule!!)
        require(schedule.intervalMinutes > 0) { "Khoảng cách nhắc nước cần lớn hơn 0." }
        val zone = ZoneId.of(reminder.timezone)
        val start = LocalTime.parse(schedule.startTime)
        val end = LocalTime.parse(schedule.endTime)
        val startMinute = start.hour * 60 + start.minute
        val endMinute = end.hour * 60 + end.minute
        if (startMinute >= endMinute) return null
        val lastStep = (endMinute - 1 - startMinute) / schedule.intervalMinutes
        return latestRecurring(reminder, at, zone, schedule.weekdays) { date ->
            (lastStep downTo 0).firstNotNullOfOrNull { step ->
                val minute = startMinute + step * schedule.intervalMinutes
                resolve(LocalDateTime.of(date, LocalTime.of(minute / 60, minute % 60)), zone)
                    ?.takeIf { !it.isAfter(at) }
            }
        }
    }

    private fun latestSleepDue(reminder: ReminderDto, at: Instant, json: Json): Instant? {
        val schedule = json.decodeFromJsonElement<SleepScheduleDto>(reminder.schedule!!)
        val zone = ZoneId.of(reminder.timezone)
        val bedtime = LocalTime.parse(schedule.bedtime)
        return latestRecurring(reminder, at, zone, schedule.weekdays) { date ->
            resolve(LocalDateTime.of(date, bedtime), zone)?.takeIf { !it.isAfter(at) }
        }
    }

    private fun latestMedicationDue(reminder: ReminderDto, at: Instant, json: Json): Instant? {
        val schedule = json.decodeFromJsonElement<MedicationScheduleDto>(reminder.schedule!!)
        val zone = ZoneId.of(reminder.timezone)
        val times = schedule.times.map(LocalTime::parse).sortedDescending()
        return latestRecurring(reminder, at, zone, schedule.weekdays) { date ->
            times.firstNotNullOfOrNull { time ->
                resolve(LocalDateTime.of(date, time), zone)?.takeIf { !it.isAfter(at) }
            }
        }
    }

    private fun recurring(
        reminder: ReminderDto,
        after: Instant,
        zone: ZoneId,
        weekdays: List<Int>,
        slotForDate: (LocalDate) -> ReminderAlarm?,
    ): ReminderAlarm? {
        val lower = reminder.startDate?.let(LocalDate::parse)
        val upper = reminder.endDate?.let(LocalDate::parse)
        var date = after.atZone(zone).toLocalDate()
        if (lower != null && date.isBefore(lower)) date = lower
        repeat(370) {
            if (upper != null && date.isAfter(upper)) return null
            if ((lower == null || !date.isBefore(lower)) && date.dayOfWeek.value in weekdays) {
                val alarm = slotForDate(date)
                if (alarm != null && alarm.notifyAt.isAfter(after)) return alarm
            }

            date = date.plusDays(1)
        }
        return null
    }

    private fun latestRecurring(
        reminder: ReminderDto,
        at: Instant,
        zone: ZoneId,
        weekdays: List<Int>,
        slotForDate: (LocalDate) -> Instant?,
    ): Instant? {
        val lower = reminder.startDate?.let(LocalDate::parse)
        val upper = reminder.endDate?.let(LocalDate::parse)
        var date = at.atZone(zone).toLocalDate()
        repeat(370) {
            if (lower != null && date.isBefore(lower)) return null
            if ((upper == null || !date.isAfter(upper)) &&
                (lower == null || !date.isBefore(lower)) &&
                date.dayOfWeek.value in weekdays
            ) {
                slotForDate(date)?.let { return it }
            }
            date = date.minusDays(1)
        }
        return null
    }

    private fun resolve(local: LocalDateTime, zone: ZoneId): Instant? {
        val offsets = zone.rules.getValidOffsets(local)
        if (offsets.isEmpty()) return null
        return local.toInstant(offsets.first())
    }

}
