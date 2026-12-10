package com.healthtrackai.app.feature.healthdata

import com.healthtrackai.app.core.network.contract.*
import com.healthtrackai.app.feature.auth.AuthRepository
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import retrofit2.Response

@Serializable data class ObservationSource(val sourceType: String, val connectionId: String? = null, val sourceApp: String? = null, val sourceDeviceType: Int? = null)
@Serializable data class ObservationEvent(val time: String? = null, val startTime: String? = null, val endTime: String? = null)
@Serializable data class HealthObservation(val id: String, val kind: String, val source: ObservationSource, val event: ObservationEvent, val observedAt: String? = null, val summary: JsonObject, val editable: Boolean, val version: Int, val dataState: String, val detailPath: String)
@Singleton
class HealthDataRepository @Inject constructor(private val api: PhaseApi, private val auth: AuthRepository, val context: HealthDataContext, private val json: Json) {
    suspend fun <T> request(block: suspend () -> Response<T>): T {
        val fence = context.fence(); val response = auth.authorizedRequest(block)
        if (!context.isCurrent(fence)) throw kotlinx.coroutines.CancellationException("Account changed")
        if (!response.isSuccessful) throw parseApiFailure(response.code(), response.errorBody()?.string(), json, response.headers()["Retry-After"])
        return response.body() ?: error("Phản hồi máy chủ rỗng.")
    }
    suspend fun options(): JsonObject = request { api.healthDataOptions() }.data
    suspend fun history(category: String, section: String, selection: HealthQuerySelection, allSources: Boolean, page: Int = 1,metric:String?=null): ApiPageEnvelope<HealthObservation> {
        val zone = ZoneId.of(selection.timezone)
        val query = mutableMapOf("from" to LocalDate.parse(selection.startDate).atStartOfDay(zone).toInstant().toString(), "to" to LocalDate.parse(selection.endDate).plusDays(1).atStartOfDay(zone).toInstant().toString(), "page" to page.toString(), "pageSize" to "20")
        if(metric!=null)query["metric"]=metric
        if (!allSources) {
            val source = selection.sources[section] ?: error("Chọn nguồn dữ liệu trước.")
            source.sourcePolicy().forEach { (key,value) -> query[key] = value.jsonPrimitive.content }
        }
        return request { api.healthHistory(category, query) }
    }
    suspend fun detail(row: HealthObservation): JsonObject = request { api.importedRecord(row.id) }.data
    suspend fun validate(selection: HealthQuerySelection, sections: Set<String>): JsonObject {
        val options = options()
        sections.filter { it in HEALTH_SECTIONS }.forEach { section ->
            val chosen = selection.sources[section] ?: error("Chọn nguồn cho ${SECTION_LABELS[section]} trước.")
            val available = options.array("sources").mapNotNull { it as? JsonObject }.any { option -> sameSource(option, chosen) && option.array("supportedSections").any { it.jsonPrimitive.content == section } && (option.text("sourceType") != "HEALTH_CONNECT" || option.text("connectionStatus") == "ACTIVE") }
            check(available) { "Nguồn ${SECTION_LABELS[section]} không khả dụng. Hãy chọn lại nguồn." }
        }
        return options
    }
}
