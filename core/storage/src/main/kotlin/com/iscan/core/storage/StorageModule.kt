package com.iscan.core.storage

import com.iscan.core.model.ImageStore
import com.iscan.core.model.StorageMonitor
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal interface StorageModule {
    @Binds
    fun imageStore(store: FileImageStore): ImageStore

    @Binds
    fun storageMonitor(monitor: FileStorageMonitor): StorageMonitor
}
