package com.healthtrackai.app.feature.dashboard

import com.healthtrackai.app.core.network.contract.*
import com.healthtrackai.app.feature.analytics.*
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import retrofit2.Response
import java.time.LocalDate

class DashboardOverviewRepositoryTest {
    private val today = LocalDate.of(2026, 12, 12)
    private val source = OverviewSleepSource("11111111-1111-4111-8111-111111111111", "example.sleep", "ACTIVE")
    private fun repository(result: JsonObject, capture: (String, Array<out Any?>) -> Unit = { _, _ -> }) =
        ApiDashboardOverviewRepository(phaseProxy<PhaseApi> { method, args -> capture(method, args); Response.success(ApiDataEnvelope(result)) }, phaseTestAuth())

    private fun activity(state: String, value: JsonElement, unit: String = "MINUTES", goals: Int? = 37) = buildJsonObject {
        put("date", today.toString())
        if (goals != null) put("goalSelection", buildJsonObject { put("total", goals); put("limit", 10); put("goalIds", JsonArray(emptyList())) })
        put("sections", buildJsonArray { add(buildJsonObject {
            put("section", "ACTIVITY"); put("state", state)
            put("series", buildJsonArray { add(buildJsonObject {
                put("metric", "elapsedMinutes"); put("unit", unit); put("source", buildJsonObject { put("sourceType", "USER_INPUT") })
                put("summary", buildJsonObject { put("state", state); put("value", value) })
            }) })
        }) })
    }

    @Test fun confirmedZeroAndMissingDataRemainDifferentAndGoalCountUsesTotal() = runTest {
        var date: String? = null
        var zone: String? = null
        val zero = repository(activity("AVAILABLE", JsonPrimitive(0))) { method, args -> check(method == "dashboard"); date = args[0] as String; zone = args[1] as String }
            .daily(today, "Asia/Ho_Chi_Minh")
        assertEquals("0.00", zero.activity.minutes?.toPlainString())
        assertEquals(37, zero.activeGoalCount)
        assertEquals("2026-12-12", date); assertEquals("Asia/Ho_Chi_Minh", zone)
        val missing = repository(activity("NO_DATA", JsonNull, goals = null)).daily(today, "UTC")
        assertNull(missing.activity.minutes); assertNull(missing.activeGoalCount)
        assertEquals(OverviewSummaryStatus.NO_DATA, missing.activity.status)
    }

    @Test fun unavailableStatesAndWrongUnitsNeverBecomeHealthQuantities() = runTest {
        listOf("CONFLICTED", "SOURCE_UNAVAILABLE", "LEGACY_UNSUPPORTED", "UNKNOWN_STATE").forEach { state ->
            assertNull(repository(activity(state, JsonPrimitive(123))).daily(today, "UTC").activity.minutes)
        }
        assertNull(repository(activity("AVAILABLE", JsonPrimitive(5), unit = "HOURS")).daily(today, "UTC").activity.minutes)
        val confirmedNoGoals = repository(activity("NO_DATA", JsonNull, goals = 0)).daily(today, "UTC")
        assertEquals(0, confirmedNoGoals.activeGoalCount)
    }

    private fun sleepResult(buckets: JsonArray, state: String = "AVAILABLE", app: String = source.sourceApp) = buildJsonObject {
        put("sections", buildJsonArray { add(buildJsonObject {
            put("section", "SLEEP"); put("state", state)
            put("series", buildJsonArray { add(buildJsonObject {
                put("metric", "elapsedMinutes"); put("unit", "MINUTES")
                put("source", buildJsonObject { put("sourceType", "HEALTH_CONNECT"); put("connectionId", source.connectionId); put("sourceApp", app) })
                put("buckets", buckets)
            }) })
        }) })
    }

    private fun bucket(date: String, state: String, value: JsonElement, count: Int) = buildJsonObject {
        put("date", date); put("state", state); put("value", value); put("observationCount", count); put("excludedCount", 0)
    }

    @Test fun latestObservedSleepDayUsesOnlyExplicitSourceAndDoesNotFillTodaysGap() = runTest {
        var request: JsonObject? = null
        val result = sleepResult(buildJsonArray {
            add(bucket("2026-12-10", "AVAILABLE", JsonPrimitive(300), 1))
            add(bucket("2026-12-11", "AVAILABLE", JsonPrimitive(390.5), 1))
            add(bucket("2026-12-12", "NO_DATA", JsonNull, 0))
        })
        val value = repository(result) { method, args -> check(method == "analyticsQuery"); request = args[0] as JsonObject }.sleep(today, "UTC", source)
        assertEquals("390.50", value.minutes?.toPlainString())
        assertEquals("2026-12-11", value.date)
        assertEquals("2026-11-13", request?.text("startDate"))
        assertEquals(JsonArray(listOf(JsonPrimitive("SLEEP"))), request?.get("sections"))
        assertEquals(setOf("sourceType", "connectionId", "sourceApp"), (request?.get("sleepSource") as JsonObject).keys)
    }

    @Test fun newerConflictedSleepDayDoesNotFallBackToOldHealthyLookingNumber() = runTest {
        val result = sleepResult(buildJsonArray {
            add(bucket("2026-12-11", "AVAILABLE", JsonPrimitive(300), 1))
            add(bucket("2026-12-12", "CONFLICTED", JsonNull, 1))
        }, state = "PARTIAL")
        val value = repository(result).sleep(today, "UTC", source)
        assertEquals(OverviewSummaryStatus.PARTIAL, value.status)
        assertNull(value.minutes)
    }

    @Test fun sleepProvenanceMismatchAndNoDataCannotShowAnInventedDuration() = runTest {
        val mismatch = sleepResult(buildJsonArray { add(bucket(today.toString(), "AVAILABLE", JsonPrimitive(480), 1)) }, app = "example.other")
        assertEquals(OverviewSummaryStatus.UNAVAILABLE, repository(mismatch).sleep(today, "UTC", source).status)
        val empty = repository(sleepResult(JsonArray(emptyList()), state = "NO_DATA")).sleep(today, "UTC", source)
        assertEquals(OverviewSummaryStatus.NO_DATA, empty.status); assertNull(empty.minutes)
    }

    @Test fun onlyCompleteSupportedHealthConnectSleepSourcesAreSelectable() = runTest {
        val options = buildJsonObject { put("sources", buildJsonArray {
            add(buildJsonObject { put("sourceType", "HEALTH_CONNECT"); put("connectionId", source.connectionId); put("sourceApp", source.sourceApp); put("connectionStatus", "ACTIVE"); put("supportedSections", buildJsonArray { add("SLEEP") }) })
            add(buildJsonObject { put("sourceType", "USER_INPUT"); put("supportedSections", buildJsonArray { add("SLEEP") }) })
            add(buildJsonObject { put("sourceType", "HEALTH_CONNECT"); put("supportedSections", buildJsonArray { add("SLEEP") }) })
        }) }
        assertEquals(listOf(source), repository(options).sleepSources())
    }
}
