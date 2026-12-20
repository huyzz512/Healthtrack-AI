package com.healthtrackai.app.feature.analytics

import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import com.healthtrackai.app.core.network.contract.parseApiFailure
import com.healthtrackai.app.feature.auth.AuthRepository
import com.healthtrackai.app.core.network.contract.PhaseApi
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*
import retrofit2.Response
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

val analyticsSections = listOf("BODY_METRICS", "VITAL_SIGNS", "ACTIVITY", "NUTRITION", "MOOD", "GOALS", "SLEEP")
private val sourceFields = mapOf("BODY_METRICS" to "bodySource", "VITAL_SIGNS" to "vitalsSource", "ACTIVITY" to "activitySource", "SLEEP" to "sleepSource")

/** Android form state; serializes only fields permitted by CCR-010. */
data class AnalyticsSelection(
    val startDate: String = LocalDate.now().minusDays(6).toString(),
    val endDate: String = LocalDate.now().toString(),
    val timezone: String = ZoneId.systemDefault().id,
    val sections: Set<String> = setOf("NUTRITION", "MOOD"),
    val sources: Map<String, JsonObject> = emptyMap(),
    val goalIds: Set<String> = emptySet(),
) {
    fun range(days: Long): AnalyticsSelection {
        val today = LocalDate.now(ZoneId.of(timezone))
        return copy(startDate = today.minusDays(days - 1).toString(), endDate = today.toString())
    }

    fun toggle(section: String) = copy(sections = if (section in sections) sections - section else sections + section)

    fun request(report: Boolean = false): JsonObject {
        require(timezone == "UTC" || (timezone.contains('/') && timezone in ZoneId.getAvailableZoneIds())) { "Múi giờ chưa được hỗ trợ. Hãy chọn múi giờ theo khu vực trong cài đặt thiết bị." }
        val start = runCatching { LocalDate.parse(startDate) }.getOrNull()
        val end = runCatching { LocalDate.parse(endDate) }.getOrNull()
        require(start != null && end != null && start.year in 1..9999 && end.year in 1..9999) { "Hãy chọn ngày hợp lệ." }
        require(!start.isAfter(end)) { "Ngày bắt đầu phải trước hoặc bằng ngày kết thúc." }
        require(ChronoUnit.DAYS.between(start, end) < 366) { "Chỉ được chọn tối đa 366 ngày." }
        require(sections.isNotEmpty() && sections.all { it in analyticsSections }) { "Hãy chọn ít nhất một nhóm dữ liệu hợp lệ." }
        val missing = sections.filter { it in sourceFields && sources[it] == null }
        require(missing.isEmpty()) { "Hãy chọn nguồn cho các nhóm dữ liệu đã bật." }
        require("GOALS" !in sections || goalIds.size in 1..10) { "Hãy chọn từ 1 đến 10 mục tiêu đang hoạt động." }
        return buildJsonObject {
            put("startDate", startDate); put("endDate", endDate); put("timezone", timezone)
            put("sections", JsonArray(analyticsSections.filter { it in sections }.map(::JsonPrimitive)))
            sections.forEach { section -> sourceFields[section]?.let { key ->
                val source = requireNotNull(sources[section])
                val type = source.text("sourceType")
                require(type in setOf("USER_INPUT", "HEALTH_CONNECT")) { "Nguồn dữ liệu chưa được hỗ trợ." }
                require(section != "SLEEP" || type == "HEALTH_CONNECT") { "Giấc ngủ hiện chỉ hỗ trợ Health Connect." }
                put(key, buildJsonObject {
                    put("sourceType", type)
                    if (type == "HEALTH_CONNECT") {
                        require(!source.text("connectionId").isNullOrBlank() && !source.text("sourceApp").isNullOrBlank()) { "Thiếu thông tin kết nối Health Connect." }
                        put("connectionId", source.getValue("connectionId")); put("sourceApp", source.getValue("sourceApp"))
                    }
                })
            } }
            if ("GOALS" in sections) put("goalIds", JsonArray(goalIds.map(::JsonPrimitive)))
            if (report) put("includeAiSummary", false)
        }
    }
}

fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
fun JsonObject.objects(key: String): List<JsonObject> = (this[key] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
fun supportedSources(options: JsonObject?, section: String): List<JsonObject> = options?.objects("sources").orEmpty().filter {
    (it["supportedSections"] as? JsonArray)?.any { item -> (item as? JsonPrimitive)?.contentOrNull == section } == true &&
        (section != "SLEEP" || it.text("sourceType") == "HEALTH_CONNECT")
}

/** Reuses existing authentication; no client-side source merging or inferred HC identity. */
class AnalyticsRepository(private val api: PhaseApi, private val auth: AuthRepository) {
    suspend fun options() = auth.authorizedRequest { api.analyticsOptions() }.analyticsData()
    suspend fun query(selection: AnalyticsSelection): JsonObject {
        val body = selection.request()
        return auth.authorizedRequest { api.analyticsQuery(body) }.analyticsData()
    }
    suspend fun goals(): List<JsonObject> {
        val rows = mutableListOf<JsonObject>()
        var page = 1
        do {
            val response = auth.authorizedRequest { api.goals(page = page, pageSize = 100) }
            if (!response.isSuccessful) throw response.analyticsFailure()
            val body = response.body() ?: error("Phản hồi máy chủ không hợp lệ.")
            rows += body.data
            if (page.toLong() * body.meta.pageSize >= body.meta.total || body.data.isEmpty()) break
            page++
        } while (true)
        return rows.filter { it.text("status") == "ACTIVE" }
    }
}

fun <T> Response<ApiDataEnvelope<T>>.analyticsData(): T {
    if (!isSuccessful) throw analyticsFailure()
    return body()?.data ?: error("Phản hồi máy chủ không hợp lệ.")
}

fun Throwable.analyticsMessage(fallback: String): String {
    if (this is CancellationException) throw this
    return when (this) {
        is com.healthtrackai.app.core.network.contract.ApiFailure -> message ?: fallback
        is IllegalArgumentException -> message ?: fallback
        is java.io.IOException -> "Không kết nối được máy chủ. Kiểm tra mạng rồi thử lại."
        else -> fallback
    }
}

fun Response<*>.analyticsFailure() = parseApiFailure(code(), errorBody()?.use { it.string() }, Json { ignoreUnknownKeys = true }, headers()["Retry-After"])
