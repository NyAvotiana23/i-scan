package com.iscan.core.importer

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal interface ImporterModule {
    @Binds
    fun fileReader(reader: ContentImportFileReader): ImportFileReader

    @Binds
    fun importService(service: WorkManagerImportService): ImportService
}
