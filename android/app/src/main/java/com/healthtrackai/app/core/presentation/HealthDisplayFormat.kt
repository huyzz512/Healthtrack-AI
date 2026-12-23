package com.healthtrackai.app.core.presentation

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val healthLocale = Locale.forLanguageTag("vi-VN")

/** Presentation only: never change request values, units or the presence of observations. */
fun formatHealthNumber(value: Number): String = value.toString().toBigDecimalOrNull()?.let {
    NumberFormat.getNumberInstance(healthLocale).apply {
        minimumFractionDigits = 0
        maximumFractionDigits = 2
        isGroupingUsed = true
    }.format(it)
} ?: "—"

fun formatHealthOneDecimal(value: Number): String = value.toString().toBigDecimalOrNull()?.let {
    NumberFormat.getNumberInstance(healthLocale).apply {
        minimumFractionDigits = 0
        maximumFractionDigits = 1
        isGroupingUsed = true
    }.format(it)
} ?: "—"

fun formatHealthPercent(value: Number): String = value.toString().toBigDecimalOrNull()?.let {
    NumberFormat.getIntegerInstance(healthLocale).format(it.setScale(0, RoundingMode.HALF_UP))
} ?: "—"

fun formatHealthDecimal(value: String?): String? = value?.toBigDecimalOrNull()?.let(::formatHealthNumber)

fun formatHealthDate(value: String?): String? = value?.let {
    runCatching { LocalDate.parse(it).format(DateTimeFormatter.ofPattern("dd/MM/yyyy", healthLocale)) }.getOrNull()
}

fun formatHealthLocalTime(value: String?, zone: ZoneId = ZoneId.systemDefault()): String? = value?.let {
    runCatching {
        DateTimeFormatter.ofPattern("HH:mm · dd/MM/yyyy", healthLocale).withZone(zone).format(Instant.parse(it))
    }.getOrNull()
}
