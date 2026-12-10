package com.healthtrackai.app.feature.healthdata

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.healthtrackai.app.feature.auth.AuthRepository
import com.healthtrackai.app.feature.auth.AuthSessionEventBus
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*

val HEALTH_SECTIONS = listOf("BODY_METRICS", "VITAL_SIGNS", "ACTIVITY", "SLEEP")
val ALL_HEALTH_SECTIONS = HEALTH_SECTIONS + listOf("NUTRITION", "MOOD", "GOALS")
val MANUAL_BODY_SOURCE = buildJsonObject { put("sourceType", "USER_INPUT") }
val SECTION_LABELS = mapOf(
    "BODY_METRICS" to "Số đo cơ thể",
    "VITAL_SIGNS" to "Dấu hiệu sinh tồn",
    "ACTIVITY" to "Vận động",
    "SLEEP" to "Giấc ngủ",
    "NUTRITION" to "Dinh dưỡng",
    "MOOD" to "Tâm trạng",
    "GOALS" to "Mục tiêu"
)
data class HealthQuerySelection(
    val accountId: String? = null,
    val startDate: String = LocalDate.now().minusDays(6).toString(),
    val endDate: String = LocalDate.now().toString(),
    val timezone: String = ZoneId.systemDefault().id,
    val sources: Map<String, JsonObject> = emptyMap(),
    val revision: Long = 0,
) {
    fun analyticsBody(sections: Set<String>, goalIds: Set<String> = emptySet(), maxDays: Long = 366): JsonObject {
        val from = LocalDate.parse(startDate)
        val to = LocalDate.parse(endDate)
        require(!to.isBefore(from) && java.time.temporal.ChronoUnit.DAYS.between(from, to) < maxDays) { "Hãy chọn khoảng ngày từ 1 đến $maxDays ngày." }
        require(sections.isNotEmpty()) { "Chọn ít nhất một nhóm dữ liệu." }
        require("GOALS" !in sections || goalIds.isNotEmpty()) { "Chọn mục tiêu cụ thể để xem." }
        return buildJsonObject {
            put("startDate", startDate)
            put("endDate", endDate)
            put("timezone", timezone)
            put("sections", JsonArray(sections.sorted().map(::JsonPrimitive)))
            sections.forEach { section ->
                val key = sourceField(section)
                if (key != null) put(key, sources[section]?.sourcePolicy() ?: error("Chọn nguồn cho ${SECTION_LABELS[section]} trước."))
            }
            if ("GOALS" in sections) put("goalIds", JsonArray(goalIds.sorted().map(::JsonPrimitive)))
        }
    }
}
fun sourceField(section: String) = when (section) {
    "BODY_METRICS" -> "bodySource"
    "VITAL_SIGNS" -> "vitalsSource"
    "ACTIVITY" -> "activitySource"
    "SLEEP" -> "sleepSource"
    else -> null
}
fun JsonObject.sourcePolicy(): JsonObject = buildJsonObject {
    put("sourceType", text("sourceType") ?: error("Nguồn không hợp lệ."))
    if (text("sourceType") == "HEALTH_CONNECT") {
        put("connectionId", text("connectionId") ?: error("Thiếu kết nối."))
        put("sourceApp", text("sourceApp") ?: error("Thiếu ứng dụng nguồn."))
    }
}
fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
fun JsonObject.array(key: String): JsonArray = this[key] as? JsonArray ?: JsonArray(emptyList())
fun JsonObject.sourceLabel(): String = when (text("sourceType")) {
    "USER_INPUT" -> "Tự nhập"
    "HEALTH_CONNECT" -> "Health Connect · ${text("sourceApp").orEmpty()}${if(text("connectionStatus")=="DISCONNECTED") " · Đã ngắt" else ""}"
    else -> text("sourceType").orEmpty()
}
fun sameSource(a: JsonObject?, b: JsonObject?): Boolean = a != null && b != null && a.sourcePolicy() == b.sourcePolicy()

/** Only preferences and invalidation versions are shared; no health observations are cached here. */
@Singleton
class HealthDataContext(
    private val store: DataStore<Preferences>,
    private val auth: AuthRepository,
    events: AuthSessionEventBus,
    changes: HealthDataChangeBus,
    private val scope: CoroutineScope,
    private val currentTime: () -> ZonedDateTime = { ZonedDateTime.now() }
) {
    @Inject constructor(store: DataStore<Preferences>, auth: AuthRepository, events: AuthSessionEventBus, changes: HealthDataChangeBus): this(store, auth, events, changes, CoroutineScope(SupervisorJob()+Dispatchers.IO))
    private val mutable = MutableStateFlow(HealthQuerySelection())
    val state = mutable.asStateFlow()
    private val mutex = Mutex()
    private var observedDay = currentTime().toLocalDate()
    @Volatile private var sessionEpoch = 0L
    init {
        scope.launch {
            events.sessionRevision.drop(1).collect {
                mutex.withLock {
                    sessionEpoch++
                    mutable.value = HealthQuerySelection(revision = mutable.value.revision + 1)
                }
                try { if (auth.currentAccountId() != null)load() }catch(e: kotlinx.coroutines.CancellationException) { throw e }catch(_: Exception) { /* Consumers surface sign-in/storage errors on their next request. */ }
            }
        }
    }
    init { scope.launch { changes.changes.collect { owner -> invalidate(owner) } } }
    suspend fun restoreOrNull(): HealthQuerySelection? = try { load() }catch(e: kotlinx.coroutines.CancellationException) { throw e }catch(_: Exception) { null }
    suspend fun load(): HealthQuerySelection = mutex.withLock {
        val owner = auth.currentAccountId() ?: error("Hãy đăng nhập lại.")
        val now = currentTime()
        val today = now.toLocalDate()
        val zone = now.zone.id
        if (mutable.value.accountId == owner) {
            if (observedDay != today || mutable.value.timezone != zone) {
                mutable.value = mutable.value.copy(
                    startDate = today.minusDays(6).toString(),
                    endDate = today.toString(),
                    timezone = zone,
                    revision = mutable.value.revision + 1
                )
                observedDay = today
            }
            return@withLock mutable.value
        }
        val saved = store.data.first()[stringPreferencesKey("health_query_$owner")]
        val raw = saved?.let { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() }
        val savedSources = (raw?.get("sources") as? JsonObject)?.mapNotNull { (key, value) -> (value as? JsonObject)?.let { key to it } }?.toMap().orEmpty()
        // CCR-015: the approved manual body binding replaces only this preference.
        val sources = savedSources + ("BODY_METRICS" to MANUAL_BODY_SOURCE)
        if (sources != savedSources) store.edit {
            it[stringPreferencesKey("health_query_$owner")] = buildJsonObject { put("sources", JsonObject(sources)) }.toString()
        }
        check(auth.currentAccountId() == owner) { "Tài khoản đã thay đổi." }
        // Restore explicit sources, but never restore a stale historical date window.
        observedDay = today
        mutable.value = HealthQuerySelection(
            accountId = owner,
            startDate = today.minusDays(6).toString(),
            endDate = today.toString(),
            timezone = zone,
            sources = sources,
            revision = mutable.value.revision + 1
        )
        mutable.value
    }
    suspend fun select(section: String, source: JsonObject) {
        require(section != "BODY_METRICS" || source.text("sourceType") == "USER_INPUT") { "Chiều cao và cân nặng dùng số đo bạn tự nhập." }
        update {
            it.copy(sources = it.sources + (section to if (section == "BODY_METRICS") MANUAL_BODY_SOURCE else source))
        }
    }
    suspend fun recentDays() = update {
        val now = currentTime()
        it.copy(startDate = now.toLocalDate().minusDays(6).toString(), endDate = now.toLocalDate().toString(), timezone = now.zone.id)
    }
    suspend fun dates(from: String, to: String) {
        val a = LocalDate.parse(from)
        val b = LocalDate.parse(to)
        require(!b.isBefore(a) && java.time.temporal.ChronoUnit.DAYS.between(a, b) < 366) { "Khoảng ngày phải từ 1 đến 366 ngày." }
        update { it.copy(startDate = from, endDate = to) }
    }
    private suspend fun update(change: (HealthQuerySelection) -> HealthQuerySelection) {
        load()
        mutex.withLock {
            val current = mutable.value
            check(current.accountId != null && auth.currentAccountId() == current.accountId) { "Tài khoản đã thay đổi." }
            val next = change(current).copy(revision = current.revision + 1)
            val raw = buildJsonObject { put("sources", JsonObject(next.sources)) }
            store.edit { it[stringPreferencesKey("health_query_${current.accountId}")] = raw.toString() }
            check(auth.currentAccountId() == current.accountId) { "Tài khoản đã thay đổi." }
            mutable.value = next
        }
    }
    suspend fun fence(): Pair<String, Long> {
        load()
        return mutex.withLock {
            val owner = mutable.value.accountId
            check(owner != null && auth.currentAccountId() == owner) { "Tài khoản đã thay đổi." }
            owner to sessionEpoch
        }
    }
    suspend fun isCurrent(fence: Pair<String, Long>) = auth.currentAccountId() == fence.first && sessionEpoch == fence.second
    suspend fun invalidate(owner: String) {
        mutex.withLock {
            if (mutable.value.accountId == owner && auth.currentAccountId() == owner) mutable.value = mutable.value.copy(revision = mutable.value.revision + 1)
        }
    }
}
