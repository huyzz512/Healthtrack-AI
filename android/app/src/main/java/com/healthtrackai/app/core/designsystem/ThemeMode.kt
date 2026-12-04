package com.healthtrackai.app.core.designsystem

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode { SYSTEM, LIGHT, DARK }

private val Context.themePreferences by preferencesDataStore(name = "display_preferences")
private val THEME_MODE = stringPreferencesKey("theme_mode")

val Context.themeModeFlow: Flow<ThemeMode>
    get() = themePreferences.data.map { preferences ->
        preferences[THEME_MODE]?.let { stored -> ThemeMode.entries.firstOrNull { it.name == stored } }
            ?: ThemeMode.SYSTEM
    }

suspend fun Context.setThemeMode(mode: ThemeMode) {
    themePreferences.edit { it[THEME_MODE] = mode.name }
}
