package com.iscan.core.database

import androidx.room3.AutoMigration
import androidx.room3.Database
import androidx.room3.RoomDatabase
import androidx.room3.migration.Migration

/**
 * To change the schema: raise [VERSION], add an automatic migration, or one written by hand to [MIGRATIONS], and
 * commit the new file of `schemas/`. `MigrationTest` covers every past version. Destructive migrations are forbidden.
 */
@Database(
    entities = [
        CategoryEntity::class,
        CounterEntity::class,
        DocumentEntity::class,
        PartEntity::class,
        ScanImageEntity::class,
        SavedBatchEntity::class,
        OcrResultEntity::class,
        OcrLineEntity::class,
        DetectedCodeEntity::class,
        ExtractedFieldEntity::class,
        CorrectionEntity::class,
        CorrectionHistoryEntity::class,
        DraftEntity::class,
        CustomFieldEntity::class,
        DisabledFieldEntity::class,
        SearchEntryEntity::class,
        SearchIndexEntity::class,
        ImportBatchEntity::class,
        ImportedDocumentEntity::class,
        PromptEntity::class,
        CategoryPromptEntity::class,
        ExportPresetEntity::class,
        PresetCategoryEntity::class,
        TagEntity::class,
        DocumentTagEntity::class,
        FolderEntity::class,
        DocumentFolderEntity::class,
    ],
    version = IScanDatabase.VERSION,
    autoMigrations = [
        AutoMigration(from = 1, to = 2, spec = AddReading::class),
        // Imports: two tables, and the file of origin of each image.
        AutoMigration(from = 2, to = 3),
        // Prompts and presets of the exports. ProvidedPrompt fills the first table.
        AutoMigration(from = 3, to = 4),
        // Tags, and the search in one kind of information.
        AutoMigration(from = 4, to = 5, spec = AddTags::class),
        // Folders, and the folder of each document.
        AutoMigration(from = 5, to = 6),
    ],
)
@Suppress("TooManyFunctions") // One accessor per group of queries: it holds no logic.
internal abstract class IScanDatabase : RoomDatabase() {
    abstract fun categories(): CategoryDao

    abstract fun counters(): CounterDao

    abstract fun documents(): DocumentDao

    abstract fun parts(): PartDao

    abstract fun images(): ScanImageDao

    abstract fun savedBatches(): SavedBatchDao

    abstract fun reading(): ReadingDao

    abstract fun readingWriter(): ReadingWriteDao

    abstract fun corrections(): CorrectionDao

    abstract fun history(): HistoryDao

    abstract fun drafts(): DraftDao

    abstract fun fields(): FieldDao

    abstract fun search(): SearchDao

    abstract fun ocrTasks(): OcrTaskDao

    abstract fun followUp(): FollowUpDao

    abstract fun imports(): ImportDao

    abstract fun exports(): ExportDao

    abstract fun prompts(): PromptDao

    abstract fun presets(): ExportPresetDao

    abstract fun tags(): TagDao

    abstract fun folders(): FolderDao

    companion object {
        const val VERSION = 6
        const val FILE_NAME = "i-scan.db"
        val MIGRATIONS = emptyList<Migration>()
    }
}
