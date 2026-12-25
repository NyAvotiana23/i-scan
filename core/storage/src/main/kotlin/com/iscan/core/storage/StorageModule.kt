package com.iscan.core.storage

import android.content.Context
import com.iscan.core.model.ExportSettingsRepository
import com.iscan.core.model.FieldRepository
import com.iscan.core.model.ImageStore
import com.iscan.core.model.SettingsFile
import com.iscan.core.model.SettingsRepository
import com.iscan.core.model.StorageMonitor
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object StorageModule {
    @Provides
    @Singleton
    fun imageStore(
        @ApplicationContext context: Context,
    ): ImageStore = openImageStore(context)

    @Provides
    @Singleton
    fun settings(
        @ApplicationContext context: Context,
    ): SettingsRepository = DataStoreSettings(context)

    @Provides
    @Singleton
    fun exportSettings(
        @ApplicationContext context: Context,
        fields: FieldRepository,
    ): ExportSettingsRepository = DataStoreExportSettings(context.settings, fields.observeCustomFields())

    @Provides
    fun settingsFile(
        @ApplicationContext context: Context,
    ): SettingsFile = DataStoreSettingsFile(context)

    @Provides
    fun storageMonitor(
        @ApplicationContext context: Context,
    ): StorageMonitor = FileStorageMonitor(context)
}
