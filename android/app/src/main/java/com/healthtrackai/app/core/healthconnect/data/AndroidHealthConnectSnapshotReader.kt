package com.healthtrackai.app.core.healthconnect.data

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.*
import androidx.health.connect.client.records.metadata.Metadata as HealthMetadata
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.*

/** Reads only the six allowlisted typed records. Call only from a foreground, permission-checked flow. */
@Singleton
class AndroidHealthConnectSnapshotReader @Inject constructor(@ApplicationContext private val context: Context) {
    suspend fun read(recordType: String, from: Instant, to: Instant): List<JsonObject> {
        require(from < to)
        val client = HealthConnectClient.getOrCreate(context)
        return when (recordType) {
            "WEIGHT" -> readPages<WeightRecord>(client, from, to) { record ->
                base(record.metadata).withPayload(
                    buildJsonObject {
                        put("time", record.time.toString().asNanosecondUtc())
                        put("weightKg", record.weight.inKilograms)
                    }
                )
            }
            "HEIGHT" -> readPages<HeightRecord>(client, from, to) { record ->
                base(record.metadata).withPayload(
                    buildJsonObject {
                        put("time", record.time.toString().asNanosecondUtc())
                        put("heightCm", record.height.inMeters * 100.0)
                    }
                )
            }
            "STEPS" -> readPages<StepsRecord>(client, from, to) { record ->
                base(record.metadata).withPayload(
                    buildJsonObject {
                        put("startTime", record.startTime.toString().asNanosecondUtc())
                        put("endTime", record.endTime.toString().asNanosecondUtc())
                        put("count", record.count)
                    }
                )
            }
            "HEART_RATE" -> readPages<HeartRateRecord>(client, from, to) { record ->
                val samples = JsonArray(
                    record.samples.map { sample ->
                        buildJsonObject {
                            put("time", sample.time.toString().asNanosecondUtc())
                            put("bpm", sample.beatsPerMinute)
                        }
                    }
                )
                base(record.metadata).withPayload(
                    buildJsonObject {
                        put("startTime", record.startTime.toString().asNanosecondUtc())
                        put("endTime", record.endTime.toString().asNanosecondUtc())
                        put("samples", samples)
                    }
                )
            }
            "SLEEP" -> readPages<SleepSessionRecord>(client, from, to) { record ->
                val stages = JsonArray(
                    record.stages.map { stage ->
                        buildJsonObject {
                            put("startTime", stage.startTime.toString().asNanosecondUtc())
                            put("endTime", stage.endTime.toString().asNanosecondUtc())
                            put("stageCode", stage.stage)
                        }
                    }
                )
                base(record.metadata).withPayload(
                    buildJsonObject {
                        put("startTime", record.startTime.toString().asNanosecondUtc())
                        put("endTime", record.endTime.toString().asNanosecondUtc())
                        put("stages", stages)
                    }
                )
            }
            "EXERCISE" -> readPages<ExerciseSessionRecord>(client, from, to) { record ->
                base(record.metadata).withPayload(
                    buildJsonObject {
                        put("startTime", record.startTime.toString().asNanosecondUtc())
                        put("endTime", record.endTime.toString().asNanosecondUtc())
                        put("exerciseTypeCode", record.exerciseType)
                    }
                )
            }
            else -> error("Unsupported Health Connect record type")
        }
    }

    private suspend inline fun <reified T : Record> readPages(
        client: HealthConnectClient,
        from: Instant,
        to: Instant,
        crossinline map: (T) -> JsonObject,
    ): List<JsonObject> {
        val output = mutableListOf<JsonObject>()
        var token: String? = null
        var pages = 0
        do {
            check(++pages <= 1000) { "Health Connect snapshot page limit exceeded" }
            val page = client.readRecords(
                ReadRecordsRequest(
                    recordType = T::class,
                    timeRangeFilter = TimeRangeFilter.between(from, to),
                    pageSize = 1000,
                    pageToken = token,
                )
            )
            page.records.forEach { record ->
                val eventTime = when (record) {
                    is WeightRecord -> record.time
                    is HeightRecord -> record.time
                    is StepsRecord -> record.startTime
                    is HeartRateRecord -> record.startTime
                    is SleepSessionRecord -> record.startTime
                    is ExerciseSessionRecord -> record.startTime
                    else -> return@forEach
                }
                if (eventTime >= from && eventTime < to) {
                    check(output.size < 100_000) { "Quá nhiều bản ghi. Lượt đồng bộ chưa hoàn tất." }
                    output += map(record)
                }
            }
            token = page.pageToken
        } while (!token.isNullOrEmpty())
        return output
    }

    private fun base(metadata: HealthMetadata): JsonObject = buildJsonObject {
        put("sourceRecordId", metadata.id)
        put("sourceApp", metadata.dataOrigin.packageName)
        val deviceType = metadata.device?.type
        if (deviceType == null) put("sourceDeviceType", JsonNull) else put("sourceDeviceType", deviceType)
        put("sourceModifiedAt", metadata.lastModifiedTime.toString().asNanosecondUtc())
    }
    private fun JsonObject.withPayload(payload: JsonObject): JsonObject = buildJsonObject {
        this@withPayload.forEach { (key, value) -> put(key, value) }
        put("payload", payload)
    }

    private fun String.asNanosecondUtc(): String {
        val instant = Instant.parse(this)
        return "%04d-%02d-%02dT%02d:%02d:%02d.%09dZ".format(
            java.util.Locale.ROOT,
            instant.atZone(java.time.ZoneOffset.UTC).year,
            instant.atZone(java.time.ZoneOffset.UTC).monthValue,
            instant.atZone(java.time.ZoneOffset.UTC).dayOfMonth,
            instant.atZone(java.time.ZoneOffset.UTC).hour,
            instant.atZone(java.time.ZoneOffset.UTC).minute,
            instant.atZone(java.time.ZoneOffset.UTC).second,
            instant.nano,
        )
    }
}
