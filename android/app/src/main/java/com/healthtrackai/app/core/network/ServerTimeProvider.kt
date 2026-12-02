package com.healthtrackai.app.core.network

import java.time.Instant
import java.util.Date
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ServerTimeProvider @Inject constructor() {
    private val offsetMillis = AtomicLong(UNSYNCHRONIZED)

    fun observe(
        serverDate: Date?,
        requestStartedAtMillis: Long,
        responseReceivedAtMillis: Long,
    ) {
        if (serverDate == null) return
        val midpoint = requestStartedAtMillis + (responseReceivedAtMillis - requestStartedAtMillis) / 2
        offsetMillis.set(serverDate.time + DATE_PRECISION_MILLIS / 2 - midpoint)
    }

    fun now(): Instant {
        val offset = offsetMillis.get().takeUnless { it == UNSYNCHRONIZED } ?: 0L
        return Instant.ofEpochMilli(System.currentTimeMillis() + offset - SAFETY_MARGIN_MILLIS)
    }

    private companion object {
        const val UNSYNCHRONIZED = Long.MIN_VALUE
        const val DATE_PRECISION_MILLIS = 1_000L
        const val SAFETY_MARGIN_MILLIS = 1_000L
    }
}
