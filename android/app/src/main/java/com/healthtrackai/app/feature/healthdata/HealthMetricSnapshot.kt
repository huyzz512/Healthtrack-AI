package com.healthtrackai.app.feature.healthdata

import kotlinx.serialization.json.JsonObject

/** Display-only server aggregates; never used for goals, reports or AI facts. */
data class HealthMetricSnapshot(val summary: JsonObject, val updatedAt: String?)

fun healthMetricSnapshot(result: JsonObject?, section: String, metric: String): HealthMetricSnapshot? {
    val group = result?.array("sections")?.mapNotNull { it as? JsonObject }
        ?.find { it.text("section") == section } ?: return null
    val series = group.array("series").mapNotNull { it as? JsonObject }
        .find { it.text("metric") == metric } ?: return null
    val current = series["summary"] as? JsonObject
    if (series.text("state") == "AVAILABLE" && current?.text("state") == "AVAILABLE") {
        return HealthMetricSnapshot(current, current.text("observedTo") ?: result.text("asOf"))
    }
    if (series.text("state") != "PARTIAL") return null
    val previous = series["lastKnownSummary"] as? JsonObject ?: return null
    if (previous.text("state") != "AVAILABLE" || previous.text("observedTo") == null) return null
    return HealthMetricSnapshot(previous, previous.text("observedTo"))
}

fun sameHealthOverviewQuery(a: HealthQuerySelection?, b: HealthQuerySelection): Boolean =
    a != null && a.accountId != null && a.copy(revision = 0) == b.copy(revision = 0)
