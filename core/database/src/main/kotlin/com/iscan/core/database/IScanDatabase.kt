package com.iscan.core.database

import androidx.room3.Database
import androidx.room3.RoomDatabase
import androidx.room3.migration.Migration

/**
 * To change the schema: raise [VERSION], add a migration to [MIGRATIONS] and commit the new file of
 * `schemas/`. `MigrationTest` covers every past version. Destructive migrations are forbidden.
 */
@Database(
    entities = [
        CategoryEntity::class,
        CounterEntity::class,
        DocumentEntity::class,
        PartEntity::class,
        ScanImageEntity::class,
        SavedBatchEntity::class,
    ],
    version = IScanDatabase.VERSION,
)
internal abstract class IScanDatabase : RoomDatabase() {
    abstract fun categories(): CategoryDao

    abstract fun counters(): CounterDao

    abstract fun documents(): DocumentDao

    abstract fun parts(): PartDao

    abstract fun images(): ScanImageDao

    abstract fun savedBatches(): SavedBatchDao

    companion object {
        const val VERSION = 1
        const val FILE_NAME = "i-scan.db"
        val MIGRATIONS = emptyList<Migration>()
    }
}
