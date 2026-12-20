package com.healthtrackai.app.feature.dashboard

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class OverviewGoalProgressTest {
    private fun row(state: String = "AVAILABLE", actual: JsonElement = JsonPrimitive(15), percent: JsonElement = JsonPrimitive(50),
        id: String = "goal-a", date: String = "2026-12-13", source: String = "USER_INPUT", unit: String = "MINUTES") = buildJsonObject {
        put("goalId", id); put("date", date); put("state", state); put("actualValue", actual)
        put("completionPercent", percent); put("unit", unit)
        put("source", buildJsonObject { put("sourceType", source) })
    }
    private fun dashboard(vararg rows: JsonObject) = buildJsonObject {
        put("date", "2026-12-13")
        put("goalSelection", buildJsonObject { put("goalIds", buildJsonArray { add("goal-a") }) })
        put("sections", buildJsonArray { add(buildJsonObject { put("section", "GOALS"); put("goalPeriods", JsonArray(rows.toList())) }) })
    }
    @Test fun observedZeroIsValidButMissingOrUnconfirmedProgressStaysAbsent() {
        val zero = dashboardGoalProgress(dashboard(row(actual = JsonPrimitive(0), percent = JsonPrimitive(0))))
        assertNotNull(zero)
        assertEquals(0f, zero!!.fraction, 0f)
        assertNull(dashboardGoalProgress(dashboard(row(actual = JsonNull))))
        assertNull(dashboardGoalProgress(dashboard(row(percent = JsonNull))))
        listOf("NO_DATA", "CONFLICTED", "SOURCE_UNAVAILABLE", "UNKNOWN").forEach {
            assertNull(dashboardGoalProgress(dashboard(row(state = it))))
        }
    }
    @Test fun unselectedGoalsOtherSourcesAndOtherDaysCannotSupplyTheActivityBar() {
        assertNull(dashboardGoalProgress(dashboard(row(id = "unselected"))))
        assertNull(dashboardGoalProgress(dashboard(row(source = "HEALTH_CONNECT"))))
        assertNull(dashboardGoalProgress(dashboard(row(date = "2026-12-12"))))
        assertNull(dashboardGoalProgress(dashboard(row(unit = "UNKNOWN"))))
    }
    @Test fun manualMinuteGoalIsPreferredAndExceedingTheTargetOnlyClampsTheDrawing() {
        val value = dashboardGoalProgress(dashboard(row(unit = "STEPS"), row(percent = JsonPrimitive(125))))
        assertEquals("MINUTES", value?.unit)
        assertEquals("125", value?.percent?.toPlainString())
        assertEquals(1f, value!!.fraction, 0f)
    }
}
