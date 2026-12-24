package com.iscan.core.database

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.iscan.core.model.CategoryRepository
import com.iscan.core.model.DocumentRepository
import com.iscan.core.model.OrphanCleaner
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
    fun orphanCleaner(transaction: ImageTransaction): OrphanCleaner

    companion object {
        @Provides
        @Singleton
        fun database(
            @ApplicationContext context: Context,
        ): IScanDatabase = openDatabase(context, IScanDatabase.FILE_NAME)
    }
}

/** The SQLite shipped with the application behaves the same on every phone, whatever its Android version. */
internal fun openDatabase(
    context: Context,
    fileName: String,
): IScanDatabase =
    Room
        .databaseBuilder<IScanDatabase>(context, fileName)
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .apply { IScanDatabase.MIGRATIONS.forEach { addMigrations(it) } }
        .addCallback(ProvidedCategories(context))
        .build()
