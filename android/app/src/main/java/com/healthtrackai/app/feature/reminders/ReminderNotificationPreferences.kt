package com.healthtrackai.app.feature.reminders

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

interface ReminderNotificationSettings {
    val showDetails: Flow<Boolean>
    suspend fun setShowDetails(enabled: Boolean)
    suspend fun vibrationEnabled(accountId: String, reminderId: String): Boolean = true
    suspend fun setVibrationEnabled(accountId: String, reminderId: String, enabled: Boolean) = Unit
    suspend fun clearVibrationSetting(accountId: String, reminderId: String) = Unit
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

    override suspend fun vibrationEnabled(accountId: String, reminderId: String): Boolean {
        val key = vibrationKey(accountId, reminderId)
        return dataStore.data.map { it[key] ?: true }.first()
    }

    override suspend fun setVibrationEnabled(accountId: String, reminderId: String, enabled: Boolean) {
        val key = vibrationKey(accountId, reminderId)
        dataStore.edit { preferences -> preferences[key] = enabled }
    }

    override suspend fun clearVibrationSetting(accountId: String, reminderId: String) {
        val key = vibrationKey(accountId, reminderId)
        dataStore.edit { preferences -> preferences.remove(key) }
    }

    private companion object {
        val SHOW_DETAILS_KEY = booleanPreferencesKey("reminder_notification_show_details")
    }
}

private fun vibrationKey(accountId: String, reminderId: String) =
    booleanPreferencesKey("reminder_vibration_${accountId}_${reminderId}")
