package com.healthtrackai.app

import android.app.Application
import android.util.Log
import com.healthtrackai.app.core.di.healthTrackEntryPoint
import com.healthtrackai.app.feature.auth.AuthSessionEvent
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@HiltAndroidApp
class HealthTrackApplication : Application() {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        val entryPoint = healthTrackEntryPoint(this)
        applicationScope.launch {
            entryPoint.authSessionEventBus().events.collect { event ->
                if (event == AuthSessionEvent.SignedOut || event == AuthSessionEvent.NeedsSignIn) {
                    try {
                        entryPoint.medicalRecordsFileCache().clearAll()
                    } catch (failure: java.io.IOException) {
                        Log.e(TAG, "Could not clear private medical-document cache.")
                    }
                    try {
                        entryPoint.reminderScheduler().scheduleAllCached()
                    } catch (failure: Exception) {
                        if (failure is kotlinx.coroutines.CancellationException) throw failure
                        Log.e(TAG, "Could not cancel scheduled reminder alarms after sign-out.")
                    }
                }
            }
        }
    }

    private companion object {
        const val TAG = "HealthTrackApplication"
    }
}
