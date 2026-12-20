package com.healthtrackai.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.core.view.WindowCompat
import com.healthtrackai.app.core.designsystem.HealthTrackTheme
import com.healthtrackai.app.core.designsystem.ThemeMode
import com.healthtrackai.app.core.designsystem.setThemeMode
import com.healthtrackai.app.core.designsystem.themeModeFlow
import com.healthtrackai.app.core.navigation.HealthTrackNavHost
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val smartAlertDeepLinkId = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        smartAlertDeepLinkId.value = smartAlertId(intent)
        enableEdgeToEdge()
        val appContext = applicationContext
        setContent {
            val modeState = produceState(initialValue = ThemeMode.SYSTEM) {
                appContext.themeModeFlow.collect { value = it }
            }
            val themeMode = modeState.value
            val alertId = smartAlertDeepLinkId.value
            val scope = rememberCoroutineScope()
            val darkModeEnabled = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            SideEffect {
                val insetsController = WindowCompat.getInsetsController(window, window.decorView)
                insetsController.isAppearanceLightStatusBars = !darkModeEnabled
                insetsController.isAppearanceLightNavigationBars = !darkModeEnabled
            }
            HealthTrackTheme(darkTheme = darkModeEnabled) {
                com.healthtrackai.app.feature.healthdata.HealthDataLifecycle()
                HealthTrackNavHost(
                    themeMode = themeMode,
                    onThemeModeChange = { mode ->
                        scope.launch { appContext.setThemeMode(mode) }
                    },
                    smartAlertId = alertId,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        smartAlertDeepLinkId.value = smartAlertId(intent)
    }

    private fun smartAlertId(intent: Intent?): String? {
        val uri = intent?.data ?: return null
        if (uri.scheme != "healthtrack" || uri.host != "smart-alerts") return null
        return uri.lastPathSegment?.takeIf { it.matches(UUID_PATTERN) }
    }

    private companion object {
        val UUID_PATTERN = Regex("(?i)^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$")
    }
}
