package com.iscan.core.database

import android.content.Context
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.iscan.core.model.CategoryRepository
import com.iscan.core.model.DocumentRepository
import com.iscan.core.model.ScanRecovery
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

    companion object {
        @Provides
        @Singleton
        fun database(
            @ApplicationContext context: Context,
        ): IScanDatabase = openDatabase(context, IScanDatabase.FILE_NAME)
    }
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
        .build()
