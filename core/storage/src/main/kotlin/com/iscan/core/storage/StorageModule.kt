package com.iscan.core.storage

import android.content.Context
import com.iscan.core.model.ImageStore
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
    fun storageMonitor(
        @ApplicationContext context: Context,
    ): StorageMonitor = FileStorageMonitor(context)
}
