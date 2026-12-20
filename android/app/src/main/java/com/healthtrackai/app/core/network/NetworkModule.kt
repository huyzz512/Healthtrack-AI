package com.healthtrackai.app.core.network

import com.healthtrackai.app.BuildConfig
import com.healthtrackai.app.core.network.contract.FoundationHealthApi
import com.healthtrackai.app.core.network.contract.PhaseApi
import com.healthtrackai.app.feature.auth.AuthApi
import com.healthtrackai.app.feature.bodymetrics.BodyMetricsApi
import com.healthtrackai.app.feature.bodymetrics.BodyMetricsRepository
import com.healthtrackai.app.feature.bodymetrics.DefaultBodyMetricsRepository
import com.healthtrackai.app.feature.healthprofile.HealthProfileApi
import com.healthtrackai.app.feature.healthprofile.HealthProfileRepository
import com.healthtrackai.app.feature.healthprofile.DefaultHealthProfileRepository
import com.healthtrackai.app.feature.medicalrecords.DefaultMedicalRecordsRepository
import com.healthtrackai.app.feature.medicalrecords.MedicalRecordsApi
import com.healthtrackai.app.feature.medicalrecords.MedicalRecordsFileCache
import com.healthtrackai.app.feature.medicalrecords.MedicalRecordsCache
import com.healthtrackai.app.feature.medicalrecords.MedicalRecordsRepository
import com.healthtrackai.app.feature.mood.DefaultMoodRepository
import com.healthtrackai.app.feature.mood.MoodApi
import com.healthtrackai.app.feature.mood.MoodRepository
import com.healthtrackai.app.feature.nutrition.DefaultNutritionRepository
import com.healthtrackai.app.feature.nutrition.NutritionApi
import com.healthtrackai.app.feature.nutrition.NutritionRepository
import com.healthtrackai.app.feature.journals.JournalPendingStore
import com.healthtrackai.app.feature.reminders.RemindersApi
import com.healthtrackai.app.feature.vitals.DefaultVitalSignsRepository
import com.healthtrackai.app.feature.vitals.VitalSignsApi
import com.healthtrackai.app.feature.vitals.VitalSignsRepository
import com.healthtrackai.app.feature.smartalerts.SmartAlertsApi
import com.healthtrackai.app.feature.smartalerts.SmartAlertsRepository
import com.healthtrackai.app.feature.smartalerts.DefaultSmartAlertsRepository
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import com.healthtrackai.app.feature.auth.AuthRepository
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import java.util.concurrent.TimeUnit

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        isLenient = false
    }

    @Provides
    @Singleton
    fun provideOkHttpClient(
        serverTimeProvider: ServerTimeProvider,
        authorizationHeaderInterceptor: AuthorizationHeaderInterceptor,
    ): OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            // AI may legitimately use the contract's full 30-second server deadline.
            .readTimeout(35, TimeUnit.SECONDS)
            .callTimeout(45, TimeUnit.SECONDS)
            .addInterceptor(authorizationHeaderInterceptor)
            .addNetworkInterceptor { chain ->
                val requestStartedAtMillis = System.currentTimeMillis()
                val response = chain.proceed(chain.request())
                serverTimeProvider.observe(
                    response.headers.getDate("Date"),
                    requestStartedAtMillis,
                    System.currentTimeMillis(),
                )
                response
            }
            .build()

    @Provides
    @Singleton
    fun provideRetrofit(
        client: OkHttpClient,
        json: Json,
    ): Retrofit = Retrofit.Builder()
        .baseUrl(BuildConfig.API_BASE_URL)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()

    @Provides
    @Singleton
    fun provideFoundationHealthApi(retrofit: Retrofit): FoundationHealthApi =
        retrofit.create(FoundationHealthApi::class.java)

    @Provides
    @Singleton
    fun providePhaseApi(retrofit: Retrofit): PhaseApi = retrofit.create(PhaseApi::class.java)

    @Provides
    @Singleton
    fun provideAuthApi(retrofit: Retrofit): AuthApi = retrofit.create(AuthApi::class.java)

    @Provides
    @Singleton
    fun provideBodyMetricsApi(retrofit: Retrofit): BodyMetricsApi =
        retrofit.create(BodyMetricsApi::class.java)

    @Provides
    @Singleton
    fun provideBodyMetricsRepository(
        api: BodyMetricsApi,
        authRepository: AuthRepository,
        json: Json,
        serverTimeProvider: ServerTimeProvider,
    ): BodyMetricsRepository = DefaultBodyMetricsRepository(api, authRepository, json, serverTimeProvider)

    @Provides
    @Singleton
    fun provideHealthProfileApi(retrofit: Retrofit): HealthProfileApi =
        retrofit.create(HealthProfileApi::class.java)

    @Provides
    @Singleton
    fun provideHealthProfileRepository(
        api: HealthProfileApi,
        authRepository: AuthRepository,
        json: Json,
        serverTimeProvider: ServerTimeProvider,
    ): HealthProfileRepository = DefaultHealthProfileRepository(api, authRepository, json, serverTimeProvider)

    @Provides
    @Singleton
    fun provideMedicalRecordsApi(retrofit: Retrofit): MedicalRecordsApi =
        retrofit.create(MedicalRecordsApi::class.java)

    @Provides
    @Singleton
    fun provideMedicalRecordsRepository(
        api: MedicalRecordsApi,
        authRepository: AuthRepository,
        json: Json,
        serverTimeProvider: ServerTimeProvider,
        fileCache: MedicalRecordsFileCache,
    ): MedicalRecordsRepository =
        DefaultMedicalRecordsRepository(api, authRepository, json, serverTimeProvider, fileCache)

    @Provides
    @Singleton
    fun provideMedicalRecordsCache(fileCache: MedicalRecordsFileCache): MedicalRecordsCache = fileCache

    @Provides
    @Singleton
    fun provideNutritionApi(retrofit: Retrofit): NutritionApi =
        retrofit.create(NutritionApi::class.java)

    @Provides
    @Singleton
    fun provideNutritionRepository(
        api: NutritionApi,
        authRepository: AuthRepository,
        journalPendingStore: JournalPendingStore,
        json: Json,
        serverTimeProvider: ServerTimeProvider,
    ): NutritionRepository =
        DefaultNutritionRepository(api, authRepository, journalPendingStore, json, serverTimeProvider)

    @Provides
    @Singleton
    fun provideMoodApi(retrofit: Retrofit): MoodApi = retrofit.create(MoodApi::class.java)

    @Provides
    @Singleton
    fun provideMoodRepository(
        api: MoodApi,
        authRepository: AuthRepository,
        journalPendingStore: JournalPendingStore,
        json: Json,
        serverTimeProvider: ServerTimeProvider,
    ): MoodRepository =
        DefaultMoodRepository(api, authRepository, journalPendingStore, json, serverTimeProvider)

    @Provides
    @Singleton
    fun provideRemindersApi(retrofit: Retrofit): RemindersApi = retrofit.create(RemindersApi::class.java)

    @Provides
    @Singleton
    fun provideVitalSignsApi(retrofit: Retrofit): VitalSignsApi =
        retrofit.create(VitalSignsApi::class.java)

    @Provides
    @Singleton
    fun provideVitalSignsRepository(
        api: VitalSignsApi,
        authRepository: AuthRepository,
        json: Json,
        serverTimeProvider: ServerTimeProvider,
    ): VitalSignsRepository = DefaultVitalSignsRepository(api, authRepository, json, serverTimeProvider)

    @Provides
    @Singleton
    fun provideSmartAlertsApi(retrofit: Retrofit): SmartAlertsApi =
        retrofit.create(SmartAlertsApi::class.java)

    @Provides @Singleton
    fun provideSmartAlertsV2Api(retrofit: Retrofit): com.healthtrackai.app.feature.smartalerts.SmartAlertsV2Api = retrofit.create(com.healthtrackai.app.feature.smartalerts.SmartAlertsV2Api::class.java)

    @Provides
    @Singleton
    fun provideSmartAlertsRepository(
        api: SmartAlertsApi,
        authRepository: AuthRepository,
        pendingStore: JournalPendingStore,
        json: Json,
        v2:com.healthtrackai.app.feature.smartalerts.SmartAlertsV2Api,
        healthContext:com.healthtrackai.app.feature.healthdata.HealthDataContext,
    ): SmartAlertsRepository = DefaultSmartAlertsRepository(api, authRepository, pendingStore, json,v2,healthContext)
}
