package com.healthtrackai.app.feature.analytics

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class AnalyticsSelectionTest {
    private val base = AnalyticsSelection(startDate = "2026-01-01", endDate = "2026-01-30", timezone = "Asia/Ho_Chi_Minh")
    private val manual = buildJsonObject { put("sourceType", "USER_INPUT"); put("supportedSections", buildJsonArray { add("BODY_METRICS") }); put("coverage", "metadata") }
    private val imported = buildJsonObject { put("sourceType", "HEALTH_CONNECT"); put("connectionId", "11111111-1111-4111-8111-111111111111"); put("sourceApp", "example.sleep"); put("connectionStatus", "ACTIVE"); put("supportedSections", buildJsonArray { add("SLEEP") }) }

    @Test fun customRangeAndReportUseTheSameApprovedSelection() {
        val selection = base.copy(sections = setOf("BODY_METRICS", "SLEEP", "GOALS", "NUTRITION"), sources = mapOf("BODY_METRICS" to manual, "SLEEP" to imported), goalIds = setOf("goal-a"))
        val query = selection.request()
        val report = selection.request(report = true)
        assertEquals("2026-01-30", query.text("endDate"))
        assertEquals(query, JsonObject(report.filterKeys { it != "includeAiSummary" }))
        assertEquals(JsonPrimitive(false), report["includeAiSummary"])
        assertEquals(setOf("sourceType"), (query["bodySource"] as JsonObject).keys)
        assertEquals(setOf("sourceType", "connectionId", "sourceApp"), (query["sleepSource"] as JsonObject).keys)
    }

    @Test fun deselectedSectionsDoNotLeakSourcesOrGoalIds() {
        val body = base.copy(sources = mapOf("BODY_METRICS" to manual, "SLEEP" to imported), goalIds = setOf("old-goal")).request()
        assertFalse(body.containsKey("bodySource")); assertFalse(body.containsKey("sleepSource")); assertFalse(body.containsKey("goalIds"))
    }

    @Test fun inclusiveRangeAccepts366DatesAndRejects367() {
        base.copy(startDate = "2024-01-01", endDate = "2024-12-31").request()
        assertThrows(IllegalArgumentException::class.java) { base.copy(startDate = "2024-01-01", endDate = "2025-01-01").request() }
    }

    @Test fun invalidDatesReversedRangeAndEmptySelectionAreRejected() {
        listOf(base.copy(startDate = "2026-02-30"), base.copy(startDate = "2026-02-01"), base.copy(sections = emptySet()), base.copy(startDate = "0000-01-01"))
            .forEach { selection -> assertThrows(IllegalArgumentException::class.java) { selection.request() } }
    }

    @Test fun sleepRequiresAnExplicitSourceAndSupportsManualOrHealthConnect() {
        assertThrows(IllegalArgumentException::class.java) { base.copy(sections = setOf("SLEEP")).request() }
        assertThrows(IllegalArgumentException::class.java) { base.copy(sections = setOf("SLEEP"), sources = mapOf("SLEEP" to buildJsonObject { put("sourceType", "HEALTH_CONNECT") })).request() }
        assertEquals("USER_INPUT", (base.copy(sections = setOf("SLEEP"), sources = mapOf("SLEEP" to manual)).request()["sleepSource"] as JsonObject).text("sourceType"))
        assertEquals(imported.text("sourceApp"), (base.copy(sections = setOf("SLEEP"), sources = mapOf("SLEEP" to imported)).request()["sleepSource"] as JsonObject).text("sourceApp"))
    }

    @Test fun goalsRequireOneToTenExplicitIds() {
        assertThrows(IllegalArgumentException::class.java) { base.copy(sections = setOf("GOALS")).request() }
        assertThrows(IllegalArgumentException::class.java) { base.copy(sections = setOf("GOALS"), goalIds = (1..11).map { "goal-$it" }.toSet()).request() }
    }

    @Test fun sourceChoicesRespectSupportedSections() {
        val manualSleep = buildJsonObject { put("sourceType", "USER_INPUT"); put("supportedSections", buildJsonArray { add("SLEEP") }) }
        val options = buildJsonObject { put("sources", JsonArray(listOf(manual, imported, manualSleep))) }
        assertEquals(listOf(imported, manualSleep), supportedSources(options, "SLEEP"))
        assertEquals(listOf(manual), supportedSources(options, "BODY_METRICS"))
    }
}
