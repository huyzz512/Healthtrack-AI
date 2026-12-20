package com.healthtrackai.app.feature.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.healthtrackai.app.core.di.healthTrackEntryPoint
import com.healthtrackai.app.feature.bodymetrics.BodyMetricCreateRequest
import com.healthtrackai.app.feature.bodymetrics.BodyMetricPatchRequest
import com.healthtrackai.app.feature.vitals.VitalSignsCreateRequest
import com.healthtrackai.app.feature.vitals.VitalSignsPatchRequest
import com.healthtrackai.app.feature.nutrition.FoodEntryCreateRequest
import com.healthtrackai.app.feature.nutrition.FoodEntryPatchRequest
import com.healthtrackai.app.feature.mood.MoodEntryCreateRequest
import com.healthtrackai.app.feature.mood.MoodEntryPatchRequest
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/** Opt-in live checks. Only newly created temporary rows in the synthetic profile are deleted. */
@RunWith(AndroidJUnit4::class)
class LiveRepositorySmokeTest {
    private val entry get() = healthTrackEntryPoint(InstrumentationRegistry.getInstrumentation().targetContext)
    private val whenRecorded get() = Instant.now().minusSeconds(172800).toString()
    private fun key() = UUID.randomUUID().toString()

    @Before fun requireDemonstrationProfile() = runBlocking {
        assertTrue("Set liveQa=true explicitly before running this suite.",
            InstrumentationRegistry.getArguments().getString("liveQa") == "true")
        assertTrue("Live writes are restricted to the synthetic demonstration profile.",
            entry.authRepository().currentUser()?.fullName == "Hồ sơ minh họa")
    }

    @Test fun bodyMetricsCrudAndReplayUseRealAndroidSerializer() = runBlocking {
        val repository = entry.bodyMetricsRepository()
        val request = BodyMetricCreateRequest(whenRecorded, 172.0, 68.5)
        val operation = key()
        val created = repository.create(operation, request)
        var version = created.version
        try {
            assertEquals(created.id, repository.create(operation, request).id)
            assertEquals(68.5, requireNotNull(repository.get(created.id).weightKg), 0.001)
            val updated = repository.update(created.id, BodyMetricPatchRequest(version, weightKg = 68.4))
            version = updated.version
            assertEquals(created.version + 1, version)
            assertEquals(68.4, requireNotNull(updated.weightKg), 0.001)
        } finally { repository.delete(created.id, version) }
    }

    @Test fun vitalSignsCrudRetainsOptionalMissingReadings() = runBlocking {
        val repository = entry.vitalSignsRepository()
        val time = whenRecorded
        val created = repository.create(key(), VitalSignsCreateRequest(time, 72, null, null, null, null, null))
        var version = created.version
        try {
            assertNull(created.systolicMmHg)
            assertNull(created.oxygenSaturationPercent)
            val updated = repository.update(created.id, VitalSignsPatchRequest(version, time, 74, null, null, null, null, null))
            version = updated.version
            assertEquals(74.0, requireNotNull(updated.heartRateBpm), 0.0)
            assertNull(updated.systolicMmHg)
        } finally { repository.delete(created.id, version) }
    }

    @Test fun nutritionAndMoodRoundTripAndDeleteOwnTemporaryEntries() = runBlocking {
        val food = entry.nutritionRepository()
        val time = whenRecorded
        val created = food.create(key(), FoodEntryCreateRequest("Sữa chua", BigDecimal.ONE, "SERVING", BigDecimal("110"), "SNACK", time))
        var version = created.version
        try {
            val updated = food.update(created.id, FoodEntryPatchRequest(version, "Sữa chua", BigDecimal.ONE, "SERVING", BigDecimal("120"), "SNACK", time))
            version = updated.version
            assertEquals(0, updated.caloriesKcal.compareTo(BigDecimal("120")))
            assertEquals(created.id, food.get(created.id).id)
        } finally { food.delete(created.id, version) }
        val mood = entry.moodRepository()
        val entry = mood.create(key(), MoodEntryCreateRequest("NORMAL", "Nghỉ ngơi sau công việc", time))
        var moodVersion = entry.version
        try {
            val updated = mood.update(entry.id, MoodEntryPatchRequest(moodVersion, "HAPPY", null))
            moodVersion = updated.version
            assertEquals("HAPPY", updated.mood)
            assertNull(updated.note)
        } finally { mood.delete(entry.id, moodVersion) }
    }

    @Test fun activityAndAnalyticsUseLiveRetrofitPhaseApi() = runBlocking {
        val api = entry.phaseApi()
        val auth = entry.authRepository()
        val workouts = auth.authorizedRequest { api.workouts() }
        assertTrue(workouts.isSuccessful)
        assertTrue(requireNotNull(workouts.body()).data.size >= 10)
        val today = LocalDate.now().toString()
        val query = buildJsonObject {
            put("startDate", LocalDate.now().minusDays(6).toString())
            put("endDate", today)
            put("timezone", "Asia/Ho_Chi_Minh")
            put("sections", buildJsonArray { add("NUTRITION"); add("MOOD") })
        }
        val response = auth.authorizedRequest { api.analyticsQuery(query) }
        assertTrue(response.isSuccessful)
        assertEquals(2, requireNotNull(response.body()).data.getValue("sections").jsonArray.size)
        val goals = auth.authorizedRequest { api.goals() }
        assertTrue(goals.isSuccessful)
        assertEquals(5, requireNotNull(goals.body()).data.size)
    }

    @Test fun privateMedicalPdfDownloadsThroughAndroidCache() = runBlocking {
        val repository = entry.medicalRecordsRepository()
        val document = repository.list().data.first()
        val cached = repository.downloadContent(document.id, document.contentType)
        assertTrue(cached.file.exists())
        val header = ByteArray(5)
        cached.file.inputStream().use { assertEquals(5, it.read(header)) }
        assertEquals("%PDF-", String(header, Charsets.US_ASCII))
    }

    @Test fun alertsReportsAiAndHealthConnectReadActualCapabilities() = runBlocking {
        val auth = entry.authRepository()
        val api = entry.phaseApi()
        val alerts = auth.authorizedRequest { api.smartAlerts() }
        assertTrue(alerts.isSuccessful)
        assertTrue(requireNotNull(alerts.body()).data.isNotEmpty())
        assertEquals(6, entry.smartAlertsRepository().rules().size)
        assertTrue(entry.smartAlertsRepository().alerts().data.isNotEmpty())
        val reports = auth.authorizedRequest { api.reports() }
        assertTrue(reports.isSuccessful)
        assertTrue(requireNotNull(reports.body()).data.isNotEmpty())
        val ai = auth.authorizedRequest { api.aiOptions() }
        assertTrue(ai.isSuccessful)
        val provider = requireNotNull(ai.body()).data.getValue("capabilities").jsonObject.getValue("provider").jsonPrimitive.content
        assertTrue(provider in setOf("openai", "mock"))
        val connections = auth.authorizedRequest { api.syncConnections() }
        assertTrue(connections.isSuccessful)
        assertTrue(requireNotNull(connections.body()).data.isEmpty())
        assertTrue(entry.remindersRepository().listAllReminders().size >= 4)
    }
}
