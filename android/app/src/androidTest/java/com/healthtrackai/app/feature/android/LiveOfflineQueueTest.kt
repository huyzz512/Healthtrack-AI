package com.healthtrackai.app.feature.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.healthtrackai.app.core.di.healthTrackEntryPoint
import com.healthtrackai.app.feature.nutrition.FoodEntriesQuery
import com.healthtrackai.app.feature.nutrition.FoodEntryCreateRequest
import com.healthtrackai.app.feature.nutrition.NutritionFailure
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

/** Run the two stages individually; the host controls only this device's adb reverse mapping. */
@RunWith(AndroidJUnit4::class)
class LiveOfflineQueueTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val entry get() = healthTrackEntryPoint(context)
    private fun marker(name: String) = File(context.filesDir, "live-qa-$name")

    @Before fun requireDemonstrationProfile() = runBlocking {
        assertTrue(InstrumentationRegistry.getArguments().getString("liveQa") == "true")
        assertTrue("Writes are restricted to the synthetic profile.",
            entry.authRepository().currentUser()?.fullName == "Hồ sơ minh họa")
    }

    @Test fun offlineStageCreatesEncryptedPendingFood() = runBlocking {
        val repository = entry.nutritionRepository()
        assertEquals(0, repository.pendingCreateCount())
        marker("go-offline").delete()
        val recorded = Instant.now().minusSeconds(10).toString()
        marker("payload-time").writeText(recorded)
        marker("offline-ready").writeText("READY")
        repeat(300) {
            if (marker("go-offline").exists()) return@repeat
            delay(100)
        }
        assertTrue("Host did not signal network isolation.", marker("go-offline").exists())
        try {
            repository.create(UUID.randomUUID().toString(), FoodEntryCreateRequest(
                "Yến mạch buổi sáng", BigDecimal.ONE, "SERVING", BigDecimal("123"), "SNACK", recorded,
            ))
            fail("An offline create must remain pending rather than claim server success.")
        } catch (failure: NutritionFailure) {
            assertEquals("OPERATION_PENDING", failure.code)
        }
        assertEquals(1, repository.pendingCreateCount())
        marker("offline-queued").writeText("QUEUED")
    }

    @Test fun reconnectStageReplaysPendingFoodExactlyOnce() = runBlocking {
        val repository = entry.nutritionRepository()
        val recorded = marker("payload-time").readText()
        assertEquals(1, repository.pendingCreateCount())
        repository.retryPendingCreates()
        assertEquals(0, repository.pendingCreateCount())
        repository.retryPendingCreates()
        val matches = repository.list(FoodEntriesQuery(pageSize = 100)).data.filter {
            it.foodName == "Yến mạch buổi sáng" && Instant.parse(it.consumedAt) == Instant.parse(recorded)
        }
        assertEquals(1, matches.size)
        val saved = matches.single()
        try {
            assertEquals(0, saved.caloriesKcal.compareTo(BigDecimal("123")))
            assertEquals(Instant.parse(recorded), Instant.parse(saved.consumedAt))
        } finally {
            repository.delete(saved.id, saved.version)
            listOf("payload-time", "offline-ready", "go-offline", "offline-queued").forEach { marker(it).delete() }
        }
    }
}
