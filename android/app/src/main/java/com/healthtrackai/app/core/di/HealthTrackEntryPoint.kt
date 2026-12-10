package com.healthtrackai.app.core.di

import android.content.Context
import com.healthtrackai.app.core.domain.LocalHealthEntryRepository
import com.healthtrackai.app.core.healthconnect.domain.HealthConnectGateway
import com.healthtrackai.app.core.network.contract.FoundationHealthApi
import com.healthtrackai.app.core.network.contract.PhaseApi
import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.feature.auth.AuthRepository
import com.healthtrackai.app.feature.auth.AuthSessionEventBus
import com.healthtrackai.app.feature.bodymetrics.BodyMetricsRepository
import com.healthtrackai.app.feature.healthprofile.HealthProfileRepository
import com.healthtrackai.app.feature.medicalrecords.MedicalRecordsFileCache
import com.healthtrackai.app.feature.medicalrecords.MedicalRecordsRepository
import com.healthtrackai.app.feature.mood.MoodRepository
import com.healthtrackai.app.feature.nutrition.NutritionRepository
import com.healthtrackai.app.feature.reminders.RemindersRepository
import com.healthtrackai.app.feature.reminders.ReminderScheduler
import com.healthtrackai.app.feature.reminders.ReminderNotificationPreferences
import com.healthtrackai.app.feature.vitals.VitalSignsRepository
import com.healthtrackai.app.feature.smartalerts.SmartAlertsRepository
import com.healthtrackai.app.feature.journals.JournalPendingStore
import com.healthtrackai.app.core.healthconnect.data.AndroidHealthConnectSnapshotReader
import com.healthtrackai.app.feature.healthconnect.HealthSyncRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json

@EntryPoint
@InstallIn(SingletonComponent::class)
interface HealthTrackEntryPoint {
    fun localHealthEntryRepository(): LocalHealthEntryRepository
    fun healthConnectGateway(): HealthConnectGateway
    fun foundationHealthApi(): FoundationHealthApi
    fun phaseApi(): PhaseApi
    fun serverTimeProvider(): ServerTimeProvider
    fun authRepository(): AuthRepository
    fun authSessionEventBus(): AuthSessionEventBus
    fun bodyMetricsRepository(): BodyMetricsRepository
    fun healthProfileRepository(): HealthProfileRepository
    fun medicalRecordsRepository(): MedicalRecordsRepository
    fun medicalRecordsFileCache(): MedicalRecordsFileCache
    fun nutritionRepository(): NutritionRepository
    fun moodRepository(): MoodRepository
    fun remindersRepository(): RemindersRepository
    fun vitalSignsRepository(): VitalSignsRepository
    fun smartAlertsRepository(): SmartAlertsRepository
    fun reminderScheduler(): ReminderScheduler

    fun reminderNotificationPreferences(): ReminderNotificationPreferences
    fun journalPendingStore(): JournalPendingStore
    fun healthConnectSnapshotReader(): AndroidHealthConnectSnapshotReader
    fun healthSyncRepository(): HealthSyncRepository
    fun healthDataRepository(): com.healthtrackai.app.feature.healthdata.HealthDataRepository
    fun healthDataContext(): com.healthtrackai.app.feature.healthdata.HealthDataContext
    fun json(): Json
}

fun healthTrackEntryPoint(context: Context): HealthTrackEntryPoint =
    EntryPointAccessors.fromApplication(context.applicationContext, HealthTrackEntryPoint::class.java)
