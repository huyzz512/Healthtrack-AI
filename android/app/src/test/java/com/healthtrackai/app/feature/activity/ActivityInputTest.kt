package com.healthtrackai.app.feature.activity

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class ActivityInputTest {
    @Test fun sourceOptionMetadataIsNeverSentToGoalCreate() {
        val manual = Json.parseToJsonElement("""{"sourceType":"USER_INPUT","supportedGoalTypes":["STEPS"],"coverage":{}}""").jsonObject
        assertEquals(Json.parseToJsonElement("""{"sourceType":"USER_INPUT"}"""), activitySourceRequest(manual))
        val imported = Json.parseToJsonElement("""{"sourceType":"HEALTH_CONNECT","connectionId":"connection-id","sourceApp":"example.steps","supportedGoalTypes":["STEPS"],"coverage":{}}""").jsonObject
        assertEquals(setOf("sourceType", "connectionId", "sourceApp"), activitySourceRequest(imported).keys)
        assertThrows(IllegalArgumentException::class.java) { activitySourceRequest(buildJsonObject { put("sourceType", "HEALTH_CONNECT") }) }
    }

    @Test fun targetsRespectFinitePositiveTwoDecimalServerBounds() {
        listOf("0", "-1", "NaN", "Infinity", "1.001", "10000000000", "").forEach { assertFalse(it, validGoalTarget(it)) }
        listOf("0.01", "8000", "12.50", "9999999999.99").forEach { assertTrue(it, validGoalTarget(it)) }
    }
}
