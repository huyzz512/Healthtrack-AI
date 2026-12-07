package com.healthtrackai.app.feature.reminders

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.put

data class ReminderDraft(
    val type: String = "WATER",
    val title: String = "",
    val notes: String = "",
    val timezone: String = ZoneId.systemDefault().id,
    val startDate: String = LocalDate.now().toString(),
    val endDate: String = "",
    val weekdays: String = "1,2,3,4,5,6,7",
    val waterTargetMl: String = "",
    val waterStartTime: String = "08:00",
    val waterEndTime: String = "20:00",
    val waterIntervalMinutes: String = "120",
    val bedtime: String = "22:00",
    val wakeTime: String = "06:00",
    val sleepLeadMinutes: String = "30",
    val medicationTimes: String = "08:00,20:00",
    val medicationName: String = "",
    val dosage: String = "",
    val instructions: String = "",
    val appointmentLocalDateTime: String = "",
    val appointmentProvider: String = "",
    val appointmentLocation: String = "",
    val appointmentLeadMinutes: String = "60",
    val vibrationEnabled: Boolean = true,
)

fun ReminderDraft.primaryReminderTime(): String = when (type) {
    "SLEEP" -> bedtime
    "MEDICATION" -> medicationTimes.split(',').firstOrNull()?.trim()?.takeIf(String::isNotBlank) ?: "08:00"
    "APPOINTMENT" -> appointmentLocalDateTime.substringAfter(' ', "08:00").takeIf(String::isNotBlank) ?: "08:00"
    else -> waterStartTime
}

fun ReminderDraft.withPrimaryReminderTime(value: String): ReminderDraft = when (type) {
    "SLEEP" -> copy(bedtime = value)
    "MEDICATION" -> {
        val times = medicationTimes.split(',').map(String::trim).filter(String::isNotBlank).toMutableList()
        if (times.isEmpty()) times += value else times[0] = value
        copy(medicationTimes = times.distinct().sorted().joinToString(","))
    }
    "APPOINTMENT" -> {
        val date = appointmentLocalDateTime.substringBefore(' ').takeIf(String::isNotBlank) ?: LocalDate.now().toString()
        copy(appointmentLocalDateTime = "$date $value")
    }
    else -> copy(waterStartTime = value)
}

fun ReminderDraft.replaceMedicationTime(oldValue: String, value: String): ReminderDraft {
    val times = medicationTimes.split(',').map(String::trim).filter(String::isNotBlank).toMutableList()
    val index = times.indexOf(oldValue)
    if (index < 0) times += value else times[index] = value
    return copy(medicationTimes = times.distinct().sorted().joinToString(","))
}

fun ReminderDraft.repeatDaySet(): Set<Int> = weekdays.split(',').mapNotNull(String::toIntOrNull).filter { it in 1..7 }.toSet()

fun ReminderDraft.repeatSummary(): String = when {
    type == "APPOINTMENT" -> "Một lần"
    startDate.isNotBlank() && startDate == endDate -> "Một lần"
    repeatDaySet() == (1..7).toSet() -> "Hàng ngày"
    repeatDaySet() == (1..5).toSet() -> "Thứ 2 – Thứ 6"
    else -> repeatDaySet().sorted().joinToString(", ") { day ->
        when (day) { 1 -> "T2"; 2 -> "T3"; 3 -> "T4"; 4 -> "T5"; 5 -> "T6"; 6 -> "T7"; else -> "CN" }
    }.ifBlank { "Chưa chọn ngày" }
}

data class ReminderDraftValidation(val message: String)

fun ReminderDraft.toCreateRequest(
    json: Json,
    unchangedAppointmentAt: String? = null,
): ReminderCreateRequest {
    val normalizedTitle = title.trim()
    require(normalizedTitle.isNotEmpty() && normalizedTitle.codePointCount(0, normalizedTitle.length) <= 150) {
        "Tên nhắc lịch cần có từ 1 đến 150 ký tự."
    }
    val zone = runCatching { ZoneId.of(timezone.trim()) }.getOrNull()
        ?: throw IllegalArgumentException("Hãy nhập múi giờ IANA hợp lệ, ví dụ Asia/Ho_Chi_Minh.")
    val notesValue = notes.trim().ifEmpty { null }
    require(notesValue == null || notesValue.codePointCount(0, notesValue.length) <= 1000) {
        "Ghi chú không được vượt quá 1.000 ký tự."
    }
    val recurringStart = if (type == "APPOINTMENT") null else validDate(startDate, "Ngày bắt đầu")
    val recurringEnd = if (type == "APPOINTMENT" || endDate.isBlank()) null else validDate(endDate, "Ngày kết thúc")
    require(recurringStart == null || recurringEnd == null || !recurringEnd.isBefore(recurringStart)) {
        "Ngày kết thúc không được trước ngày bắt đầu."
    }
    val dayList = if (type == "APPOINTMENT") emptyList() else parseWeekdays(weekdays)

    return when (type) {
        "WATER" -> {
            val target = positiveInt(waterTargetMl, "Mục tiêu nước")
            val start = validTime(waterStartTime, "Giờ bắt đầu")
            val end = validTime(waterEndTime, "Giờ kết thúc")
            require(start < end) { "Giờ bắt đầu phải trước giờ kết thúc trong cùng ngày." }
            val interval = boundedInt(waterIntervalMinutes, 1, 1440, "Khoảng cách (phút)")
            ReminderCreateRequest(
                type = type,
                title = normalizedTitle,
                timezone = zone.id,
                schedule = json.encodeToJsonElement(
                    WaterScheduleDto.serializer(),
                    WaterScheduleDto(weekdays = dayList, startTime = waterStartTime, endTime = waterEndTime, intervalMinutes = interval),
                ),
                notes = notesValue,
                startDate = recurringStart.toString(),
                endDate = recurringEnd?.toString(),
                targetAmountMl = target,
            )
        }
        "SLEEP" -> {
            val lead = boundedInt(sleepLeadMinutes, 0, 1439, "Nhắc trước (phút)")
            ReminderCreateRequest(
                type = type,
                title = normalizedTitle,
                timezone = zone.id,
                schedule = json.encodeToJsonElement(
                    SleepScheduleDto.serializer(),
                    SleepScheduleDto(
                        weekdays = dayList,
                        bedtime = bedtime.also { validTime(it, "Giờ đi ngủ") },
                        wakeTime = wakeTime.also { validTime(it, "Giờ thức dậy") },
                        remindBeforeMinutes = lead,
                    ),
                ),
                notes = notesValue,
                startDate = recurringStart.toString(),
                endDate = recurringEnd?.toString(),
            )
        }
        "MEDICATION" -> {
            val times = medicationTimes.split(',').map(String::trim).also { list ->
                require(list.isNotEmpty() && list.size <= 24) { "Cần nhập từ 1 đến 24 giờ uống thuốc." }
                list.forEach { validTime(it, "Giờ uống thuốc") }
                require(list.distinct().size == list.size) { "Các giờ uống thuốc không được trùng nhau." }
            }.sorted()
            val name = medicationName.trim()
            require(name.isNotEmpty() && name.codePointCount(0, name.length) <= 150) {
                "Tên thuốc cần có từ 1 đến 150 ký tự."
            }
            val dose = dosage.trim().ifEmpty { null }
            require(dose == null || dose.codePointCount(0, dose.length) <= 120) {
                "Liều dùng không được vượt quá 120 ký tự."
            }
            val instructionText = instructions.trim().ifEmpty { null }
            require(instructionText == null || instructionText.codePointCount(0, instructionText.length) <= 1000) {
                "Hướng dẫn không được vượt quá 1.000 ký tự."
            }
            ReminderCreateRequest(
                type = type,
                title = normalizedTitle,
                timezone = zone.id,
                schedule = json.encodeToJsonElement(
                    MedicationScheduleDto.serializer(),
                    MedicationScheduleDto(weekdays = dayList, times = times),
                ),
                notes = notesValue,
                startDate = recurringStart.toString(),
                endDate = recurringEnd?.toString(),
                medication = MedicationInput(name, dose, instructionText),
            )
        }
        "APPOINTMENT" -> {
            val lead = boundedInt(appointmentLeadMinutes, 0, 1439, "Nhắc trước (phút)")
            val localDateTime = runCatching {
                LocalDateTime.parse(appointmentLocalDateTime.trim(), APPOINTMENT_FORMAT)
            }.getOrNull() ?: throw IllegalArgumentException("Hãy nhập ngày giờ hẹn theo dạng yyyy-MM-dd HH:mm.")
            val offsets = zone.rules.getValidOffsets(localDateTime)
            require(offsets.isNotEmpty()) { "Giờ hẹn không tồn tại do thay đổi giờ mùa hè; hãy chọn giờ khác." }
            val scheduledAt = localDateTime.toInstant(offsets.first()).truncatedTo(ChronoUnit.MILLIS)
            require(
                !scheduledAt.isBefore(Instant.now().truncatedTo(ChronoUnit.MILLIS)) ||
                    scheduledAt.toString() == unchangedAppointmentAt,
            ) {
                "Thời gian hẹn mới phải từ hiện tại trở đi."
            }
            ReminderCreateRequest(
                type = type,
                title = normalizedTitle,
                timezone = zone.id,
                schedule = json.encodeToJsonElement(
                    AppointmentScheduleDto.serializer(),
                    AppointmentScheduleDto(remindBeforeMinutes = lead),
                ),
                notes = notesValue,
                appointment = AppointmentInput(
                    scheduledAt = scheduledAt.toString(),
                    healthcareProvider = appointmentProvider.trim().ifEmpty { null },
                    location = appointmentLocation.trim().ifEmpty { null },
                ),
            )
        }
        else -> throw IllegalArgumentException("Loại nhắc lịch không được hỗ trợ.")
    }
}

fun ReminderDraft.toPatchJson(expectedVersion: Int, current: ReminderDto, json: Json): JsonObject {
    val request = toCreateRequest(json, unchangedAppointmentAt = current.appointment?.scheduledAt)
    return buildJsonObject {
        put("expectedVersion", JsonPrimitive(expectedVersion))
        put("title", request.title)
        put("timezone", request.timezone)
        put("schedule", request.schedule)
        put("notes", request.notes?.let { JsonPrimitive(it) } ?: JsonNull)
        if (type != "APPOINTMENT") {
            put("startDate", request.startDate?.let(::JsonPrimitive) ?: JsonNull)
            put("endDate", request.endDate?.let(::JsonPrimitive) ?: JsonNull)
        } else {
            put("startDate", JsonNull)
            put("endDate", JsonNull)
        }
        if (type == "WATER") put("targetAmountMl", JsonPrimitive(request.targetAmountMl!!))
        else put("targetAmountMl", JsonNull)
        if (request.medication == null) put("medication", JsonNull)
        else put("medication", json.encodeToJsonElement(MedicationInput.serializer(), request.medication))
        if (request.appointment == null) put("appointment", JsonNull)
        else put("appointment", json.encodeToJsonElement(AppointmentInput.serializer(), request.appointment))
    }
}

fun ReminderDto.toDraft(json: Json): ReminderDraft {
    val scheduleElement = schedule
    val draftBase = ReminderDraft(
        type = type,
        title = title,
        notes = notes.orEmpty(),
        timezone = timezone,
        startDate = startDate ?: LocalDate.now().toString(),
        endDate = endDate.orEmpty(),
        waterTargetMl = targetAmountMl?.toString().orEmpty(),
        medicationName = medication?.medicationName.orEmpty(),
        dosage = medication?.dosage.orEmpty(),
        instructions = medication?.instructions.orEmpty(),
        appointmentLocalDateTime = appointment?.let {
            Instant.parse(it.scheduledAt).atZone(ZoneId.of(timezone)).toLocalDateTime().format(APPOINTMENT_FORMAT)
        }.orEmpty(),
        appointmentProvider = appointment?.healthcareProvider.orEmpty(),
        appointmentLocation = appointment?.location.orEmpty(),
    )
    if (scheduleElement == null) return draftBase
    return try {
        when (type) {
            "WATER" -> json.decodeFromJsonElement<WaterScheduleDto>(scheduleElement).let {
                draftBase.copy(
                    weekdays = it.weekdays.joinToString(","),
                    waterStartTime = it.startTime,
                    waterEndTime = it.endTime,
                    waterIntervalMinutes = it.intervalMinutes.toString(),
                )
            }
            "SLEEP" -> json.decodeFromJsonElement<SleepScheduleDto>(scheduleElement).let {
                draftBase.copy(
                    weekdays = it.weekdays.joinToString(","),
                    bedtime = it.bedtime,
                    wakeTime = it.wakeTime,
                    sleepLeadMinutes = it.remindBeforeMinutes.toString(),
                )
            }
            "MEDICATION" -> json.decodeFromJsonElement<MedicationScheduleDto>(scheduleElement).let {
                draftBase.copy(weekdays = it.weekdays.joinToString(","), medicationTimes = it.times.joinToString(","))
            }
            "APPOINTMENT" -> json.decodeFromJsonElement<AppointmentScheduleDto>(scheduleElement).let {
                draftBase.copy(appointmentLeadMinutes = it.remindBeforeMinutes.toString())
            }
            else -> draftBase
        }
    } catch (failure: Exception) {
        throw ReminderScheduleException(failure)
    }
}

private fun validDate(value: String, label: String): LocalDate =
    runCatching { LocalDate.parse(value.trim()) }.getOrNull()
        ?: throw IllegalArgumentException("$label cần theo dạng yyyy-MM-dd.")

private fun validTime(value: String, label: String): LocalTime =
    runCatching { LocalTime.parse(value.trim()) }.getOrNull()
        ?: throw IllegalArgumentException("$label cần theo dạng HH:mm.")

private fun positiveInt(value: String, label: String): Int =
    boundedInt(value, 1, Int.MAX_VALUE, label)

private fun boundedInt(value: String, minimum: Int, maximum: Int, label: String): Int {
    val parsed = value.trim().toIntOrNull()
    require(parsed != null && parsed in minimum..maximum) {
        "$label cần là số nguyên từ $minimum đến $maximum."
    }
    return parsed
}

private fun parseWeekdays(value: String): List<Int> {
    val days = value.split(',').map { it.trim().toIntOrNull() ?: 0 }
    require(days.isNotEmpty() && days.all { it in 1..7 } && days.distinct().size == days.size) {
        "Ngày lặp cần là các số duy nhất từ 1 đến 7 (Thứ Hai = 1)."
    }
    return days.sorted()
}

private val APPOINTMENT_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
