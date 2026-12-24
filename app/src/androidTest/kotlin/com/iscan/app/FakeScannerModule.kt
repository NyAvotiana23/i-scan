package com.iscan.app

import com.iscan.core.scanner.DocumentScanner
import com.iscan.core.scanner.FakeDocumentScanner
import com.iscan.core.scanner.ScannerModule
import dagger.Module
import dagger.Provides
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import javax.inject.Singleton

@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [ScannerModule::class])
object FakeScannerModule {
    @Provides
    @Singleton
    fun fakeScanner(): FakeDocumentScanner = FakeDocumentScanner()

    @Provides
    fun scanner(fake: FakeDocumentScanner): DocumentScanner = fake
}
