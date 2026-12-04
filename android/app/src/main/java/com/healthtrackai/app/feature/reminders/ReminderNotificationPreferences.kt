package com.healthtrackai.app.feature.reminders

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

interface ReminderNotificationSettings {
    val showDetails: Flow<Boolean>
    suspend fun setShowDetails(enabled: Boolean)
}

@Singleton
class ReminderNotificationPreferences @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : ReminderNotificationSettings {
    override val showDetails: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[SHOW_DETAILS_KEY] ?: false
    }

    override suspend fun setShowDetails(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[SHOW_DETAILS_KEY] = enabled }
    }

    private companion object {
        val SHOW_DETAILS_KEY = booleanPreferencesKey("reminder_notification_show_details")
    }
}
