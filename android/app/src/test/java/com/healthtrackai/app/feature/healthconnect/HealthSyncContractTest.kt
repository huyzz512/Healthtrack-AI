package com.healthtrackai.app.feature.healthconnect

import com.healthtrackai.app.core.network.contract.parseApiFailure
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class HealthSyncContractTest {
    @Test
    fun `health sync error envelope preserves contract error code instead of generic HTTP status`() {
        val body = """{"error":{"code":"HEALTH_SYNC_CONSENT_REQUIRED","message":"Consent needed","traceId":"hc-1"}}"""
        val failure = parseApiFailure(422, body, Json { ignoreUnknownKeys = true })
        assertEquals("HEALTH_SYNC_CONSENT_REQUIRED", failure.code)
        assertEquals(422, failure.httpStatus)
        assertEquals("hc-1", failure.traceId)
    }

    @Test
    fun `supported permission mapping covers all 6 CCR-008 health record types`() {
        assertEquals(
            setOf("STEPS", "HEART_RATE", "SLEEP", "EXERCISE", "WEIGHT", "HEIGHT"),
            HealthSyncRepository.TYPES_BY_PERMISSION.keys,
        )
    }
}
