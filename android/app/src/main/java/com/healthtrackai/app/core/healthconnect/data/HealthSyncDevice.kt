package com.healthtrackai.app.core.healthconnect.data

import android.content.Context
import androidx.core.content.edit
import androidx.health.connect.client.HealthConnectClient
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.JsonObject

/** Device boundary for the existing foreground sync. It never writes Health Connect records. */
interface HealthSyncDevice {
    fun installationId(): String
    fun sdkStatus(): Int
    suspend fun permissions(): Set<String>
    suspend fun read(recordType: String, from: Instant, to: Instant): List<JsonObject>
}

@Singleton
class AndroidHealthSyncDevice @Inject constructor(
    @ApplicationContext private val context: Context,
    private val reader: AndroidHealthConnectSnapshotReader,
) : HealthSyncDevice {
    @Synchronized
    override fun installationId(): String {
        val preferences = context.getSharedPreferences("health_sync_installation", Context.MODE_PRIVATE)
        return preferences.getString("installation_id", null) ?: UUID.randomUUID().toString().also { id ->
            preferences.edit { putString("installation_id", id) }
        }
    }

    override fun sdkStatus(): Int = HealthConnectClient.getSdkStatus(context)
    override suspend fun permissions(): Set<String> =
        HealthConnectClient.getOrCreate(context).permissionController.getGrantedPermissions()
    override suspend fun read(recordType: String, from: Instant, to: Instant): List<JsonObject> =
        reader.read(recordType, from, to)
}
