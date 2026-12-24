package com.iscan.core.scanner

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Public so that interface tests can replace it with `@TestInstallIn` and a fake scanner. */
@Module
@InstallIn(SingletonComponent::class)
interface ScannerModule {
    @Binds
    fun documentScanner(scanner: MlKitDocumentScanner): DocumentScanner
}
