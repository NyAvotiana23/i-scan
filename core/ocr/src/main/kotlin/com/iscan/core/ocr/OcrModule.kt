package com.iscan.core.ocr

import com.iscan.core.model.OcrQueue
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal interface OcrQueueModule {
    @Binds
    fun queue(queue: WorkManagerOcrQueue): OcrQueue
}

@Module
@InstallIn(SingletonComponent::class)
internal interface RecognitionModule {
    @Binds
    fun engine(engine: MlKitRecognitionEngine): RecognitionEngine
}
