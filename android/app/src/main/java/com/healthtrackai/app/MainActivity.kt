package com.healthtrackai.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.SideEffect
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
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appContext = applicationContext
        setContent {
            val modeState = produceState(initialValue = ThemeMode.SYSTEM) {
                appContext.themeModeFlow.collect { value = it }
            }
            val themeMode = modeState.value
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
                HealthTrackNavHost(themeMode = themeMode, onThemeModeChange = { mode ->
                    scope.launch { appContext.setThemeMode(mode) }
                })
            }
        }
    }
}
