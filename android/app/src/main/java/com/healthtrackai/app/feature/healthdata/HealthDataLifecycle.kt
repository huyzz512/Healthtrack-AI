package com.healthtrackai.app.feature.healthdata

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.healthtrackai.app.core.di.healthTrackEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.ZonedDateTime

@Composable
fun HealthDataLifecycle(){
    val context=LocalContext.current.applicationContext;val entry=remember(context){healthTrackEntryPoint(context)}
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner, entry) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var refreshOnResume = true
            while (true) {
                try {
                    val selection = entry.healthDataContext().load()
                    if (refreshOnResume) selection.accountId?.let { entry.healthDataContext().invalidate(it) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Feature state displays sign-in and storage errors.
                }
                refreshOnResume = false
                val now = ZonedDateTime.now()
                val midnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
                // Wake at midnight; also detect clock/timezone changes while the app is open.
                delay(Duration.between(now, midnight).toMillis().coerceIn(1L, 60_000L))
            }
        }
    }
}
