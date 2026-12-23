package com.healthtrackai.app.feature.dashboard

import com.healthtrackai.app.core.network.contract.PhaseApi
import com.healthtrackai.app.feature.analytics.analyticsData
import com.healthtrackai.app.feature.analytics.analyticsDecimal
import com.healthtrackai.app.feature.analytics.objects
import com.healthtrackai.app.feature.analytics.supportedSources
import com.healthtrackai.app.feature.analytics.text
import com.healthtrackai.app.feature.auth.AuthRepository
import kotlinx.serialization.json.*
import java.math.BigDecimal
import java.time.LocalDate

enum class OverviewSummaryStatus { LOADING, SIGN_IN_REQUIRED, AVAILABLE, NO_DATA, PARTIAL, UNAVAILABLE, NOT_SYNCED, CHOOSE_SOURCE }

data class ActivityOverview(
    val status: OverviewSummaryStatus = OverviewSummaryStatus.LOADING,
    val minutes: BigDecimal? = null,
    val sessions: BigDecimal? = null,
    val date: String? = null,
    val error: String? = null,
    val partial: Boolean = false,
    val goalProgress: OverviewGoalProgress? = null,
)

data class OverviewGoalProgress(val percent: BigDecimal, val unit: String) {
    val fraction: Float get() = percent.movePointLeft(2).toFloat().coerceIn(0f, 1f)
}

/** Only observed progress for the dashboard's selected manual goals on this calendar day. */
internal fun dashboardGoalProgress(result: JsonObject): OverviewGoalProgress? {
    val selection = result["goalSelection"] as? JsonObject ?: return null
    val ids = (selection["goalIds"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.toSet()
    val candidates = result.objects("sections").firstOrNull { it.text("section") == "GOALS" }?.objects("goalPeriods").orEmpty()
        .filter { it.text("goalId") in ids && it.text("date") == result.text("date") && it.text("state") in setOf("AVAILABLE", "PARTIAL")
            && (it["source"] as? JsonObject)?.text("sourceType") == "USER_INPUT"
            && it.text("actualValue")?.toBigDecimalOrNull() != null }
        .sortedBy { if (it.text("unit") == "MINUTES") 0 else 1 }
    return candidates.firstNotNullOfOrNull { row ->
        val percent = row.text("completionPercent")?.toBigDecimalOrNull()
        val unit = row.text("unit")?.takeIf { it in setOf("MINUTES", "STEPS", "METERS", "KCAL", "SESSIONS") }
        if (percent != null && percent.signum() >= 0 && unit != null) OverviewGoalProgress(percent, unit) else null
    }
}

data class SleepOverview(
    val status: OverviewSummaryStatus = OverviewSummaryStatus.LOADING,
    val minutes: BigDecimal? = null,
    val date: String? = null,
    val error: String? = null,
)

data class OverviewSleepSource(val connectionId: String, val sourceApp: String, val connectionStatus: String?) {
    fun sameSource(other: OverviewSleepSource?) = other != null && connectionId == other.connectionId && sourceApp == other.sourceApp
}

data class DailyOverview(val activity: ActivityOverview, val activeGoalCount: Int?)

interface DashboardOverviewRepository {
    suspend fun daily(date: LocalDate, timezone: String): DailyOverview
    suspend fun sleepSources(): List<OverviewSleepSource>
    suspend fun sleep(date: LocalDate, timezone: String, source: OverviewSleepSource): SleepOverview
    suspend fun manualSleep(date: LocalDate, timezone: String): SleepOverview = SleepOverview(OverviewSummaryStatus.NOT_SYNCED)
}

/** Read-only CCR-010 APIs. Never combines Health Connect applications or infers missing quantities. */
class ApiDashboardOverviewRepository(private val api: PhaseApi, private val auth: AuthRepository) : DashboardOverviewRepository {
    override suspend fun daily(date: LocalDate, timezone: String): DailyOverview {
        val result = auth.authorizedRequest { api.dashboard(date.toString(), timezone) }.analyticsData()
        val section = result.objects("sections").firstOrNull { it.text("section") == "ACTIVITY" }
        val series = section?.objects("series").orEmpty()
        fun quantity(metric: String, unit: String): BigDecimal? {
            val row = series.singleOrNull { it.text("metric") == metric && it.text("unit") == unit } ?: return null
            // The dashboard contract explicitly uses USER_INPUT for activity.
            if ((row["source"] as? JsonObject)?.text("sourceType") != "USER_INPUT") return null
            return (row["summary"] as? JsonObject)?.let(::analyticsDecimal)?.toBigDecimalOrNull()
        }
        val minutes = quantity("elapsedMinutes", "MINUTES")
        val sessions = quantity("sessionCount", "SESSIONS")
        val status = when {
            minutes != null || sessions != null -> OverviewSummaryStatus.AVAILABLE
            section?.text("state") == "NO_DATA" -> OverviewSummaryStatus.NO_DATA
            section?.text("state") == "PARTIAL" -> OverviewSummaryStatus.PARTIAL
            else -> OverviewSummaryStatus.UNAVAILABLE
        }
        val count = (((result["goalSelection"] as? JsonObject)?.get("total")) as? JsonPrimitive)?.intOrNull?.takeIf { it >= 0 }
        return DailyOverview(ActivityOverview(status, minutes, sessions, result.text("date"), partial = section?.text("state") == "PARTIAL", goalProgress = dashboardGoalProgress(result)), count)
    }

    override suspend fun sleepSources(): List<OverviewSleepSource> {
        val options = auth.authorizedRequest { api.analyticsOptions() }.analyticsData()
        return supportedSources(options, "SLEEP").mapNotNull {
            val connectionId = it.text("connectionId")?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            val app = it.text("sourceApp")?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            OverviewSleepSource(connectionId, app, it.text("connectionStatus"))
        }.distinctBy { it.connectionId to it.sourceApp }
    }

    override suspend fun sleep(date: LocalDate, timezone: String, source: OverviewSleepSource): SleepOverview {
        val body = buildJsonObject {
            put("startDate", date.minusDays(29).toString()); put("endDate", date.toString()); put("timezone", timezone)
            put("sections", buildJsonArray { add("SLEEP") })
            put("sleepSource", buildJsonObject {
                put("sourceType", "HEALTH_CONNECT"); put("connectionId", source.connectionId); put("sourceApp", source.sourceApp)
            })
        }
        val result = auth.authorizedRequest { api.analyticsQuery(body) }.analyticsData()
        val section = result.objects("sections").singleOrNull { it.text("section") == "SLEEP" }
            ?: return SleepOverview(OverviewSummaryStatus.UNAVAILABLE)
        val series = section.objects("series").singleOrNull { it.text("metric") == "elapsedMinutes" && it.text("unit") == "MINUTES" }
            ?: return SleepOverview(if (section.text("state") == "NO_DATA") OverviewSummaryStatus.NO_DATA else OverviewSummaryStatus.UNAVAILABLE)
        val provenance = series["source"] as? JsonObject
        if (provenance == null || provenance.text("sourceType") != "HEALTH_CONNECT" || provenance.text("connectionId") != source.connectionId || provenance.text("sourceApp") != source.sourceApp) {
            return SleepOverview(OverviewSummaryStatus.UNAVAILABLE)
        }
        // This is the latest observed calendar day, not a guessed duration for a whole overnight session.
        val latest = series.objects("buckets").sortedBy { it.text("date") }.lastOrNull { bucket ->
            ((bucket["observationCount"] as? JsonPrimitive)?.intOrNull ?: 0) > 0 ||
                ((bucket["excludedCount"] as? JsonPrimitive)?.intOrNull ?: 0) > 0
        }
        val minutes = latest?.let(::analyticsDecimal)?.toBigDecimalOrNull()
        val status = when {
            minutes != null -> OverviewSummaryStatus.AVAILABLE
            latest != null || section.text("state") == "PARTIAL" -> OverviewSummaryStatus.PARTIAL
            section.text("state") == "NO_DATA" -> OverviewSummaryStatus.NO_DATA
            else -> OverviewSummaryStatus.UNAVAILABLE
        }
        return SleepOverview(status, minutes, latest?.text("date"))
    }

    override suspend fun manualSleep(date: LocalDate, timezone: String): SleepOverview {
        val response = auth.authorizedRequest { api.sleepSessions(page = 1, pageSize = 1) }
        if (!response.isSuccessful) return SleepOverview(OverviewSummaryStatus.NOT_SYNCED)
        val latest = response.body()?.data?.firstOrNull() ?: return SleepOverview(OverviewSummaryStatus.NOT_SYNCED)
        val mins = (latest["durationMinutes"] as? JsonPrimitive)?.intOrNull?.let { BigDecimal(it) }
            ?: return SleepOverview(OverviewSummaryStatus.NOT_SYNCED)
        val wakeDate = latest.text("endedAt")?.let {
            runCatching { java.time.Instant.parse(it).atZone(java.time.ZoneId.of(timezone)).toLocalDate().toString() }.getOrNull()
        } ?: date.toString()
        return SleepOverview(OverviewSummaryStatus.AVAILABLE, mins, wakeDate)
    }
}
