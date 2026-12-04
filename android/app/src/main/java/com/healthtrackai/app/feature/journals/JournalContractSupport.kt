package com.healthtrackai.app.feature.journals

import com.healthtrackai.app.core.network.contract.ContractFormats
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

internal object JournalContractSupport {
    const val MAX_PAGE = 1_000_000
    const val MAX_PAGE_SIZE = 100
    const val MAX_EXPECTED_VERSION = Int.MAX_VALUE - 1
    val MAX_DECIMAL = BigDecimal("99999999.99")
    val RETRYABLE_CREATE_FAILURES = setOf(
        "NETWORK_UNAVAILABLE",
        "SERVER_UNAVAILABLE",
        "DATABASE_UNAVAILABLE",
        "SERVER_RESPONSE_INVALID",
    )
    private val UTC_INSTANT_PATTERN = Regex(
        "^(?!0000)\\d{4}-\\d{2}-\\d{2}T(?:[01]\\d|2[0-3]):[0-5]\\d:[0-5]\\d(?:\\.\\d{1,3})?Z$",
    )

    fun isCanonicalUuid(value: String): Boolean {
        val parsed = runCatching { UUID.fromString(value) }.getOrNull()
        return parsed != null && parsed.toString() == value.lowercase()
    }

    fun parseUtcInstant(value: String): Instant? {
        if (!UTC_INSTANT_PATTERN.matches(value)) return null
        return ContractFormats.parseUtcInstantOrNull(value)
    }

    fun isValidZoneId(timezone: String): Boolean =
        timezone.isNotBlank() && runCatching { ZoneId.of(timezone) }.isSuccess

    fun containsUnsafeTextChars(value: String): Boolean {
        var index = 0
        while (index < value.length) {
            val ch = value[index]
            if (ch == '\u0000') return true
            if (Character.isHighSurrogate(ch)) {
                if (index + 1 >= value.length || !Character.isLowSurrogate(value[index + 1])) {
                    return true
                }
                index += 2
            } else if (Character.isLowSurrogate(ch)) {
                return true
            } else {
                index += 1
            }
        }
        return false
    }

    fun BigDecimal.isContractDecimal(minimum: BigDecimal, maximum: BigDecimal): Boolean =
        compareTo(minimum) >= 0 &&
            compareTo(maximum) <= 0 &&
            stripTrailingZeros().scale() <= 2
}
