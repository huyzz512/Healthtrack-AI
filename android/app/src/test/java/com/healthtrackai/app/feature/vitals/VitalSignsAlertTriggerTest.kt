package com.healthtrackai.app.feature.vitals

import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.core.network.contract.ApiPageEnvelope
import com.healthtrackai.app.core.network.contract.ApiPageMeta
import com.healthtrackai.app.feature.smartalerts.SmartAlertDto
import com.healthtrackai.app.feature.smartalerts.SmartAlertEvidenceDto
import com.healthtrackai.app.feature.smartalerts.SmartAlertOptionsDto
import com.healthtrackai.app.feature.smartalerts.SmartAlertRuleCreate
import com.healthtrackai.app.feature.smartalerts.SmartAlertRuleDto
import com.healthtrackai.app.feature.smartalerts.SmartAlertsRepository
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VitalSignsAlertTriggerTest {
    @Test
    fun `saving a vital sign surfaces matching active smart alert banner and dismiss clears it`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val savedDto = VitalSignDto(
                id = "vital-123",
                measuredAt = "2026-12-20T10:00:00Z",
                heartRateBpm = 135.0,
                systolicMmHg = null,
                diastolicMmHg = null,
                bodyTemperatureCelsius = null,
                respiratoryRatePerMin = null,
                oxygenSaturationPercent = null,
                sourceType = "USER_INPUT",
                sourceRecordId = null,
                sourceApp = null,
                sourceDevice = null,
                version = 1,
                createdAt = "2026-12-20T10:00:00Z",
                updatedAt = "2026-12-20T10:00:00Z",
            )
            val matchingAlert = SmartAlertDto(
                id = "alert-1",
                ruleId = "rule-1",
                ruleVersion = 1,
                severity = "INFO",
                status = "ACTIVE",
                validity = "VALID",
                invalidationReason = null,
                title = "Nhịp tim cao hơn ngưỡng cá nhân",
                message = "135 bpm vượt ngưỡng trên 110 bpm bạn đã cài đặt.",
                referenceOnly = true,
                evidence = SmartAlertEvidenceDto(
                    metric = "heartRateBpm",
                    value = 135.0,
                    unit = "bpm",
                    lower = 50.0,
                    upper = 110.0,
                    measuredAt = "2026-12-20T10:00:00Z",
                    sourceType = "USER_INPUT",
                    sourceId = "vital-123",
                    sourceVersion = 1,
                ),
                triggeredAt = "2026-12-20T10:00:01Z",
                evaluatedAt = "2026-12-20T10:00:01Z",
                lastObservedAt = "2026-12-20T10:00:00Z",
                notificationEligibleAt = null,
                version = 1,
            )
            val vitalsRepo = object : VitalSignsRepository {
                override suspend fun list(query: VitalSignsQuery) =
                    ApiPageEnvelope(listOf(savedDto), ApiPageMeta(1, 20, 1))
                override suspend fun get(id: String) = savedDto
                override suspend fun create(idempotencyKey: String, request: VitalSignsCreateRequest) = savedDto
                override suspend fun update(id: String, request: VitalSignsPatchRequest) = savedDto
                override suspend fun delete(id: String, expectedVersion: Int) = Unit
            }
            val alertsRepo = object : SmartAlertsRepository {
                override suspend fun options(): SmartAlertOptionsDto = error("unused")
                override suspend fun rules(): List<SmartAlertRuleDto> = emptyList()
                override suspend fun alerts() = ApiPageEnvelope(listOf(matchingAlert), ApiPageMeta(1, 50, 1))
                override suspend fun alert(id: String) = matchingAlert
                override suspend fun createRule(request: SmartAlertRuleCreate): SmartAlertRuleDto = error("unused")
                override suspend fun updateRule(rule: SmartAlertRuleDto, lower: Double?, upper: Double?, enabled: Boolean, notificationsEnabled: Boolean, policyVersion: String?): SmartAlertRuleDto = error("unused")
                override suspend fun deleteRule(rule: SmartAlertRuleDto) = Unit
                override suspend fun updateAlert(alert: SmartAlertDto, status: String) = matchingAlert
            }

            val vm = VitalSignsViewModel(
                repository = vitalsRepo,
                serverTimeProvider = ServerTimeProvider(),
                zoneId = ZoneOffset.UTC,
                smartAlertsRepository = alertsRepo,
            )
            advanceUntilIdle()
            vm.startCreate()
            vm.updateDraft(vm.uiState.value.draft!!.copy(heartRateBpm = "135"))
            vm.save()
            advanceUntilIdle()

            assertEquals("alert-1", vm.uiState.value.triggeredAlert?.id)
            vm.dismissAlertBanner()
            assertNull(vm.uiState.value.triggeredAlert)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
