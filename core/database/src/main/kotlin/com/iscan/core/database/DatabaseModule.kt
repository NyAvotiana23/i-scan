package com.iscan.core.database

import android.content.Context
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.iscan.core.model.CategoryRepository
import com.iscan.core.model.ContentRepository
import com.iscan.core.model.DocumentRepository
import com.iscan.core.model.DraftRepository
import com.iscan.core.model.ExportPresetRepository
import com.iscan.core.model.ExportStore
import com.iscan.core.model.FieldRepository
import com.iscan.core.model.FolderRepository
import com.iscan.core.model.ImportStore
import com.iscan.core.model.LibraryDatabase
import com.iscan.core.model.OcrTaskStore
import com.iscan.core.model.PromptRepository
import com.iscan.core.model.ScanRecovery
import com.iscan.core.model.SearchRepository
import com.iscan.core.model.TagRepository
import com.iscan.core.model.ValueRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface DatabaseModule {
    @Binds
    fun categoryRepository(repository: RoomCategoryRepository): CategoryRepository

    @Binds
    fun documentRepository(repository: RoomDocumentRepository): DocumentRepository

    @Binds
    fun scanRecovery(recovery: RoomScanRecovery): ScanRecovery

    @Binds
    fun contentRepository(repository: RoomContentRepository): ContentRepository

    @Binds
    fun valueRepository(repository: RoomValueRepository): ValueRepository

    @Binds
    fun fieldRepository(repository: RoomFieldRepository): FieldRepository

    @Binds
    fun searchRepository(repository: RoomSearchRepository): SearchRepository

    @Binds
    fun draftRepository(repository: RoomDraftRepository): DraftRepository

    @Binds
    fun ocrTaskStore(store: RoomOcrTaskStore): OcrTaskStore

    @Binds
    fun importStore(store: RoomImportStore): ImportStore

    companion object {
        @Provides
        @Singleton
        fun database(
            @ApplicationContext context: Context,
        ): IScanDatabase = openDatabase(context, IScanDatabase.FILE_NAME)
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface TagModule {
    @Binds
    fun tagRepository(repository: RoomTagRepository): TagRepository

    @Binds
    fun folderRepository(repository: RoomFolderRepository): FolderRepository
}

@Module
@InstallIn(SingletonComponent::class)
internal interface ExportDataModule {
    @Binds
    fun libraryDatabase(library: RoomLibraryDatabase): LibraryDatabase

    @Binds
    fun exportStore(store: RoomExportStore): ExportStore

    @Binds
    fun promptRepository(repository: RoomPromptRepository): PromptRepository

    @Binds
    fun presetRepository(repository: RoomExportPresetRepository): ExportPresetRepository
}

/**
 * The SQLite shipped with the application behaves the same on every phone, whatever its Android version.
 *
 * With this journal, unlike Room's default one, a finished transaction survives a power cut. Otherwise the images
 * of the last scans would no longer be mentioned by any document.
 */
internal fun openDatabase(
    context: Context,
    fileName: String,
): IScanDatabase =
    Room
        .databaseBuilder<IScanDatabase>(context, fileName)
        .setDriver(BundledSQLiteDriver())
        .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
        .setQueryCoroutineContext(Dispatchers.IO)
        .apply { IScanDatabase.MIGRATIONS.forEach { addMigrations(it) } }
        .addCallback(ProvidedCategories(context))
        .addCallback(ProvidedPrompt(context))
        .build()
