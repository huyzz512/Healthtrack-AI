package com.healthtrackai.app.core.network

import com.healthtrackai.app.BuildConfig
import com.healthtrackai.app.core.network.contract.FoundationHealthApi
import com.healthtrackai.app.feature.auth.AuthApi
import com.healthtrackai.app.feature.bodymetrics.BodyMetricsApi
import com.healthtrackai.app.feature.bodymetrics.BodyMetricsRepository
import com.healthtrackai.app.feature.bodymetrics.DefaultBodyMetricsRepository
import com.healthtrackai.app.feature.reminders.RemindersApi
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
    fun provideOkHttpClient(serverTimeProvider: ServerTimeProvider): OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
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
    fun provideRemindersApi(retrofit: Retrofit): RemindersApi = retrofit.create(RemindersApi::class.java)
}
