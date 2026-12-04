package com.healthtrackai.app.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        FoundationMetadataEntity::class,
        LocalHealthEntryEntity::class,
        ReminderCacheEntity::class,
        ReminderPendingOperationEntity::class,
        JournalPendingOperationEntity::class,
    ],
    exportSchema = true,
    version = 4,
)
abstract class HealthTrackDatabase : RoomDatabase() {
    abstract fun foundationMetadataDao(): FoundationMetadataDao
    abstract fun localHealthEntryDao(): LocalHealthEntryDao
    abstract fun reminderLocalDataDao(): ReminderLocalDataDao
    abstract fun journalPendingOperationDao(): JournalPendingOperationDao

    companion object {
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `local_health_entries` (
                        `id` TEXT NOT NULL,
                        `featureRoute` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `recordedAtEpochMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )""".trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_local_health_entries_featureRoute_recordedAtEpochMillis` " +
                        "ON `local_health_entries` (`featureRoute`, `recordedAtEpochMillis`)",
                )
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `reminder_cache` (
                        `accountId` TEXT NOT NULL,
                        `reminderId` TEXT NOT NULL,
                        `encryptedPayload` TEXT NOT NULL,
                        `updatedAtEpochMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`accountId`, `reminderId`)
                    )""".trimIndent(),
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `reminder_pending_operations` (
                        `accountId` TEXT NOT NULL,
                        `operationId` TEXT NOT NULL,
                        `kind` TEXT NOT NULL,
                        `idempotencyKey` TEXT,
                        `encryptedPayload` TEXT NOT NULL,
                        `createdAtEpochMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`accountId`, `operationId`)
                    )""".trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_reminder_pending_operations_accountId_createdAtEpochMillis` " +
                        "ON `reminder_pending_operations` (`accountId`, `createdAtEpochMillis`)",
                )
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `journal_pending_operations` (
                        `accountId` TEXT NOT NULL,
                        `operationId` TEXT NOT NULL,
                        `kind` TEXT NOT NULL,
                        `idempotencyKey` TEXT NOT NULL,
                        `encryptedPayload` TEXT NOT NULL,
                        `createdAtEpochMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`accountId`, `operationId`)
                    )""".trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_journal_pending_operations_accountId_kind_createdAtEpochMillis` " +
                        "ON `journal_pending_operations` (`accountId`, `kind`, `createdAtEpochMillis`)",
                )
            }
        }
    }
}
