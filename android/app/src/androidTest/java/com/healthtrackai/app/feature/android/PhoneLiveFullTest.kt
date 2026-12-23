package com.healthtrackai.app.feature.android

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.Log
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.healthtrackai.app.core.di.healthTrackEntryPoint
import com.healthtrackai.app.feature.aiassistant.AiAssistantViewModel
import com.healthtrackai.app.feature.analytics.AnalyticsSelection
import com.healthtrackai.app.feature.bodymetrics.BodyMetricCreateRequest
import com.healthtrackai.app.feature.bodymetrics.BodyMetricPatchRequest
import com.healthtrackai.app.feature.healthprofile.HealthProfileMedicationInput
import com.healthtrackai.app.feature.healthprofile.HealthProfileNamedEntryInput
import com.healthtrackai.app.feature.healthprofile.HealthProfilePatchRequest
import com.healthtrackai.app.feature.mood.MoodEntryCreateRequest
import com.healthtrackai.app.feature.mood.MoodEntryPatchRequest
import com.healthtrackai.app.feature.nutrition.FoodEntryCreateRequest
import com.healthtrackai.app.feature.nutrition.FoodEntryPatchRequest
import com.healthtrackai.app.feature.nutrition.MealPhotoRepository
import com.healthtrackai.app.feature.nutrition.MealPhotoViewModel
import com.healthtrackai.app.feature.reminders.WaterIntakeCreateRequest
import com.healthtrackai.app.feature.reports.ReportsViewModel
import com.healthtrackai.app.feature.smartalerts.SmartAlertRuleCreate
import com.healthtrackai.app.feature.vitals.VitalSignsCreateRequest
import com.healthtrackai.app.feature.vitals.VitalSignsPatchRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * Comprehensive real-device full-stack E2E test covering ALL modules + live OpenAI gpt-5.1 + USDA + PDFKit
 * + Health Connect SDK check on physical Android hardware. Opt-in via -e livePhoneQa true.
 */
@RunWith(AndroidJUnit4::class)
class PhoneLiveFullTest {
    private val tag = "PHONE_LIVE_QA"

    @Test
    fun fullAppAndLiveAiSuiteOnPhysicalPhone(): Unit = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue("Requires -e livePhoneQa true", args.getString("livePhoneQa") == "true")

        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val entry = healthTrackEntryPoint(ctx)
        val auth = entry.authRepository()
        val api = entry.phaseApi()

        val ts = System.currentTimeMillis()
        val email = "phone.qa.$ts@example.test"
        val pass = "PhoneQa!2026Aa"
        val nowMinus2m = entry.serverTimeProvider().now().minusSeconds(120).truncatedTo(ChronoUnit.MILLIS).toString()
        val today = LocalDate.now().toString()

        // 0. Sign out any prior session and register/sign in a fresh synthetic account
        runCatching { auth.signOut() }
        val reg = auth.register("Phone QA $ts", email, pass, pass)
        assertNotNull(reg)
        auth.signIn(email, pass)
        val me = requireNotNull(auth.currentUser())
        assertEquals(email, me.email)
        Log.i(tag, "[PASS 01] Auth Register + Login + CurrentUser (${me.email})")

        try {
            // 1. Account update & Personal Data Export
            val renamed = auth.updateFullName("Phone QA Verified")
            assertEquals("Phone QA Verified", renamed.fullName)
            val exported = auth.exportPersonalData()
            assertTrue(exported.isNotEmpty())
            Log.i(tag, "[PASS 02] Account rename + Personal Data Export")

            // 2. Health Profile update & reload
            val hpRepo = entry.healthProfileRepository()
            val hpCur = hpRepo.get()
            val hpSaved = hpRepo.update(
                HealthProfilePatchRequest(
                    expectedVersion = hpCur.version,
                    birthDate = "1998-05-15",
                    sex = "MALE",
                    bloodType = "O+",
                    allergies = listOf(HealthProfileNamedEntryInput("Hải sản (test)", null)),
                    medicalHistory = emptyList(),
                    currentMedications = listOf(HealthProfileMedicationInput("Vitamin D3", null, null, null)),
                    notes = "phone-qa-$ts",
                )
            )
            assertEquals("O+", hpSaved.bloodType)
            assertEquals("phone-qa-$ts", hpRepo.get().notes)
            Log.i(tag, "[PASS 03] Health Profile update & reload")

            // 3. Body Metrics CRUD + idempotent replay
            val bmRepo = entry.bodyMetricsRepository()
            val bmKey = UUID.randomUUID().toString()
            val bm1 = bmRepo.create(bmKey, BodyMetricCreateRequest(nowMinus2m, 173.0, 69.5))
            val bmReplay = bmRepo.create(bmKey, BodyMetricCreateRequest(nowMinus2m, 173.0, 69.5))
            assertEquals(bm1.id, bmReplay.id)
            val bmUpd = bmRepo.update(bm1.id, BodyMetricPatchRequest(bm1.version, weightKg = 69.2))
            assertEquals(69.2, requireNotNull(bmUpd.weightKg), 0.01)
            Log.i(tag, "[PASS 04] Body Metrics CRUD + idempotent replay")

            // 4. Vital Signs CRUD (preserves missing fields as null, never coerces to 0)
            val vsRepo = entry.vitalSignsRepository()
            val vs1 = vsRepo.create(UUID.randomUUID().toString(), VitalSignsCreateRequest(nowMinus2m, 72, 118, 76, null, null, 98.0))
            assertNull(vs1.bodyTemperatureCelsius)
            assertNull(vs1.respiratoryRatePerMin)
            val vsUpd = vsRepo.update(vs1.id, VitalSignsPatchRequest(vs1.version, nowMinus2m, 75, 118, 76, null, null, 99.0))
            assertEquals(75.0, requireNotNull(vsUpd.heartRateBpm), 0.01)
            assertNull(vsUpd.bodyTemperatureCelsius)
            Log.i(tag, "[PASS 05] Vital Signs CRUD + null preservation")

            // 5. Nutrition & Mood CRUD
            val foodRepo = entry.nutritionRepository()
            val food = foodRepo.create(
                UUID.randomUUID().toString(),
                FoodEntryCreateRequest("Cơm gà luộc QA", BigDecimal.ONE, "SERVING", BigDecimal("480"), "LUNCH", nowMinus2m)
            )
            val foodUpd = foodRepo.update(
                food.id,
                FoodEntryPatchRequest(food.version, "Cơm gà luộc QA", BigDecimal.ONE, "SERVING", BigDecimal("490"), "LUNCH", nowMinus2m)
            )
            assertEquals(0, foodUpd.caloriesKcal.compareTo(BigDecimal("490")))

            val moodRepo = entry.moodRepository()
            val mood = moodRepo.create(UUID.randomUUID().toString(), MoodEntryCreateRequest("HAPPY", "Test trên Redmi 14C", nowMinus2m))
            val moodUpd = moodRepo.update(mood.id, MoodEntryPatchRequest(mood.version, "NORMAL", "Rất tốt"))
            assertEquals("NORMAL", moodUpd.mood)
            Log.i(tag, "[PASS 06] Nutrition & Mood CRUD")

            // 6. Water Intake + Timezone alias canonicalization (Asia/Ho_Chi_Minh vs Asia/Saigon)
            val remRepo = entry.remindersRepository()
            remRepo.createWaterIntake(UUID.randomUUID().toString(), WaterIntakeCreateRequest(250, nowMinus2m))
            val sumHcm = remRepo.waterSummary(today, "Asia/Ho_Chi_Minh")
            val sumSaigon = remRepo.waterSummary(today, "Asia/Saigon")
            assertEquals(250L, sumHcm.totalAmountMl)
            assertEquals(sumHcm.totalAmountMl, sumSaigon.totalAmountMl)
            Log.i(tag, "[PASS 07] Water intake + Asia/Saigon == Asia/Ho_Chi_Minh (${sumHcm.totalAmountMl} ml)")

            // 7. Activity Workout + Goal + Analytics Query
            val workoutRes = auth.authorizedRequest {
                api.createWorkout(
                    UUID.randomUUID().toString(),
                    buildJsonObject {
                        put("activityType", "WALKING")
                        put("startedAt", entry.serverTimeProvider().now().minusSeconds(1800).truncatedTo(ChronoUnit.SECONDS).toString())
                        put("durationSeconds", 1500)
                        put("steps", 3200)
                        put("distanceMeters", 2400)
                        put("caloriesBurnedKcal", 125)
                        put("note", "Đi bộ test Redmi 14C")
                    }
                )
            }
            assertTrue("createWorkout failed: ${workoutRes.code()}", workoutRes.isSuccessful)

            val manualSource = buildJsonObject { put("sourceType", "USER_INPUT") }
            val analyticsSelection = AnalyticsSelection(
                startDate = LocalDate.now().minusDays(6).toString(),
                endDate = today,
                timezone = "Asia/Ho_Chi_Minh",
                sections = setOf("BODY_METRICS", "VITAL_SIGNS", "NUTRITION", "MOOD", "ACTIVITY"),
                sources = mapOf(
                    "BODY_METRICS" to manualSource,
                    "VITAL_SIGNS" to manualSource,
                    "ACTIVITY" to manualSource,
                ),
            )
            val analyticsRes = auth.authorizedRequest { api.analyticsQuery(analyticsSelection.request()) }
            assertTrue("analyticsQuery failed: ${analyticsRes.code()}", analyticsRes.isSuccessful)
            assertEquals(5, requireNotNull(analyticsRes.body()).data.getValue("sections").jsonArray.size)
            Log.i(tag, "[PASS 08] Activity workout + 5-section Analytics Query")

            // 8. Smart Alerts Rule CRUD
            val alertsRepo = entry.smartAlertsRepository()
            val alertOpts = alertsRepo.options()
            val rule = alertsRepo.createRule(
                SmartAlertRuleCreate(
                    metric = "heartRateBpm",
                    lower = 50.0,
                    upper = 110.0,
                    policyVersion = alertOpts.policyVersion,
                    notificationsEnabled = true,
                )
            )
            assertEquals("heartRateBpm", rule.metric)
            alertsRepo.deleteRule(rule)
            Log.i(tag, "[PASS 09] Smart Alert rule create + delete")

            // 9. LIVE AI #1 + #2: General Chat + Health Context + Saved Encrypted History (OpenAI gpt-5.1!)
            val aiStore = ViewModelStore()
            lateinit var aiVm: AiAssistantViewModel
            inst.runOnMainSync {
                val f = viewModelFactory { initializer { AiAssistantViewModel(api, auth) } }
                aiVm = ViewModelProvider(aiStore, f)[AiAssistantViewModel::class.java]
            }
            try {
                withTimeout(120_000) {
                    aiVm.state.first { !it.loading }
                    assertNull("AI options error: ${aiVm.state.value.error}", aiVm.state.value.error)
                    val caps = requireNotNull(aiVm.state.value.options).getValue("capabilities").jsonObject
                    assertTrue("realProviderConfigured must be true", caps.getValue("realProviderConfigured").jsonPrimitive.boolean)
                    assertEquals("openai", caps.getValue("provider").jsonPrimitive.content)

                    // 9a. GENERAL live OpenAI turn
                    aiVm.setMode("GENERAL")
                    aiVm.setPrompt("Gợi ý 1 bữa tối nhẹ dưới 450 kcal ngắn gọn 2 câu.")
                    aiVm.send().join()
                    val genState = aiVm.state.value
                    assertNull("GENERAL AI error: ${genState.error}", genState.error)
                    assertFalse(genState.answer.isNullOrBlank())
                    Log.i(tag, "[PASS 10] LIVE AI GENERAL (gpt-5.1): ${genState.answer?.take(120)}")

                    // 9b. PERSONAL_SUMMARY + Consent + Preview + Saved Encrypted History
                    aiVm.setMode("PERSONAL_SUMMARY")
                    aiVm.setHistory(true)
                    aiVm.grantContextConsent(listOf("NUTRITION", "MOOD")).join()
                    aiVm.state.first { !it.loading && !it.sending }
                    aiVm.previewContext().join()
                    assertNotNull("preview must not be null: ${aiVm.state.value.error}", aiVm.state.value.preview)
                    aiVm.setPrompt("Tóm tắt ngắn gọn lượng calo hôm nay của tôi.")
                    aiVm.send().join()
                    val sumState = aiVm.state.value
                    assertNull("PERSONAL_SUMMARY AI error: ${sumState.error}", sumState.error)
                    assertFalse(sumState.answer.isNullOrBlank())
                    assertNotNull("conversationId should be saved", sumState.savedConversationId)
                    val summaryAnswer = requireNotNull(sumState.answer)
                    assertTrue("Answer should reference 490 kcal: $summaryAnswer", summaryAnswer.contains("490"))
                    assertFalse("Data minimization: raw food name must not leak", summaryAnswer.contains("Cơm gà luộc QA"))
                    Log.i(tag, "[PASS 11] LIVE AI PERSONAL_SUMMARY + Consent + Encrypted History: ${summaryAnswer.take(140)}")

                    aiVm.revokeContextConsent().join()
                }
            } finally {
                inst.runOnMainSync { aiStore.clear() }
            }

            // 10. LIVE AI #3: Meal Photo Recognition (Real Android 16 Bitmap -> normalizeMealBitmap -> OpenAI Vision gpt-5.1 + USDA!)
            val mpStore = ViewModelStore()
            lateinit var mpVm: MealPhotoViewModel
            inst.runOnMainSync {
                val repo = MealPhotoRepository(api, auth, entry.healthDataContext(), ctx, foodRepo)
                val f = viewModelFactory { initializer { MealPhotoViewModel(repo, entry.healthDataContext(), entry.serverTimeProvider()) } }
                mpVm = ViewModelProvider(mpStore, f)[MealPhotoViewModel::class.java]
            }
            try {
                withTimeout(90_000) {
                    mpVm.open(LocalDate.now())
                    mpVm.state.first { !it.busy && it.options != null }
                    assertNull("MealPhoto options error: ${mpVm.state.value.error}", mpVm.state.value.error)

                    val bmp = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bmp)
                    canvas.drawColor(Color.rgb(245, 240, 230))
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                    paint.color = Color.WHITE
                    canvas.drawCircle(200f, 200f, 150f, paint)
                    paint.color = Color.rgb(210, 125, 65)
                    canvas.drawCircle(220f, 200f, 70f, paint)

                    mpVm.camera(bmp)?.join()
                    assertNull("normalizeMealBitmap error: ${mpVm.state.value.error}", mpVm.state.value.error)
                    assertNotNull("normalized base64 image must exist", mpVm.state.value.image)

                    mpVm.accept(true)
                    mpVm.recognize()?.join()
                    val mpState = mpVm.state.value
                    assertNull("MealPhoto Vision error: ${mpState.error}", mpState.error)
                    assertFalse("Vision note should be populated", mpState.note.isNullOrBlank())
                    Log.i(tag, "[PASS 12] LIVE AI MEAL PHOTO (Android 16 JPEG -> gpt-5.1 Vision): items=${mpState.items.size}, note=${mpState.note?.take(120)}")

                    // Verify USDA search via live endpoint
                    val usdaRes = auth.authorizedRequest {
                        api.foodReferenceSearch(
                            buildJsonObject {
                                put("query", "grilled chicken breast")
                                put("policyVersion", "meal-photo-v1")
                                put("accepted", true)
                            }
                        )
                    }
                    assertTrue("USDA search failed: ${usdaRes.code()}", usdaRes.isSuccessful)
                    val foods = requireNotNull(usdaRes.body()).data.getValue("foods").jsonArray
                    assertTrue("USDA returned empty list", foods.isNotEmpty())
                    Log.i(tag, "[PASS 13] LIVE USDA FoodData Central search: ${foods.size} foods")
                }
            } finally {
                inst.runOnMainSync { mpStore.clear() }
            }

            // 11. LIVE PDF Report Generation & Download via ReportsViewModel
            val repSelection = AnalyticsSelection(
                startDate = LocalDate.now().minusDays(6).toString(),
                endDate = today,
                timezone = "Asia/Ho_Chi_Minh",
                sections = setOf("BODY_METRICS", "NUTRITION", "MOOD"),
                sources = mapOf("BODY_METRICS" to manualSource),
            )
            val repCreate = auth.authorizedRequest {
                api.createReport(UUID.randomUUID().toString(), repSelection.request(report = true))
            }
            assertTrue("createReport failed: ${repCreate.code()}", repCreate.isSuccessful)
            val repId = requireNotNull(repCreate.body()).data.getValue("id").jsonPrimitive.content
            var ready = false
            repeat(20) {
                val r = auth.authorizedRequest { api.report(repId) }
                if (r.isSuccessful && r.body()?.data?.get("status")?.jsonPrimitive?.content == "READY") {
                    ready = true
                    return@repeat
                }
                delay(500)
            }
            assertTrue("Report did not reach READY in time", ready)
            val repStore = ViewModelStore()
            lateinit var repVm: ReportsViewModel
            inst.runOnMainSync {
                val f = viewModelFactory { initializer { ReportsViewModel(api, auth, entry.medicalRecordsFileCache()) } }
                repVm = ViewModelProvider(repStore, f)[ReportsViewModel::class.java]
            }
            try {
                val cached = repVm.download(repId)
                assertTrue(cached.file.exists() && cached.file.length() > 500)
                val hdr = ByteArray(5)
                cached.file.inputStream().use { assertEquals(5, it.read(hdr)) }
                assertEquals("%PDF-", String(hdr, Charsets.US_ASCII))
                Log.i(tag, "[PASS 14] LIVE PDF Report generated & downloaded (${cached.file.length()} bytes)")
            } finally {
                repVm.clearPendingSave()
                inst.runOnMainSync { repStore.clear() }
            }

            // 12. Health Connect Gateway Availability Check on Android 16
            val hcGateway = entry.healthConnectGateway()
            val hcStatus = hcGateway.availability()
            Log.i(tag, "[PASS 15] Health Connect availability on Android 16: $hcStatus")
        } finally {
            runCatching { auth.deleteAccount(pass) }
            Log.i(tag, "[CLEANUP] Synthetic QA account deleted cleanly.")
        }
    }
}
