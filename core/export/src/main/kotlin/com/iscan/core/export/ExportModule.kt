package com.iscan.core.export

import android.content.Context
import com.iscan.core.model.ExportService
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

/** Public so that an interface test can replace it with a fake service. */
@Module
@InstallIn(SingletonComponent::class)
interface ExportServiceModule {
    @Binds
    fun exportService(service: WorkManagerExportService): ExportService
}

@Module
@InstallIn(SingletonComponent::class)
internal object ExportModule {
    /** The same path as in `export_paths.xml`, which only lets the application share this folder. */
    @Provides
    fun folder(
        @ApplicationContext context: Context,
    ): ExportFolder = ExportFolder(File(context.cacheDir, "exports"))

    @Provides
    @Singleton
    fun journal(
        @ApplicationContext context: Context,
        folder: ExportFolder,
    ): ExportJournal = ExportJournal(File(context.filesDir, "export.json"), folder)
}
