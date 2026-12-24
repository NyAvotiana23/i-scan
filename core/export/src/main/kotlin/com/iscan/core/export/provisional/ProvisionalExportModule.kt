package com.iscan.core.export.provisional

import android.content.Context
import com.iscan.core.export.R
import com.iscan.core.export.defaultResearchPrompt
import com.iscan.core.model.ExportPresetRepository
import com.iscan.core.model.ExportService
import com.iscan.core.model.ExportSettingsRepository
import com.iscan.core.model.Prompt
import com.iscan.core.model.PromptRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Nothing is kept when the application closes. To be replaced by the database and the real service. */
@Module
@InstallIn(SingletonComponent::class)
object ProvisionalExportModule {
    @Provides
    @Singleton
    fun prompts(
        @ApplicationContext context: Context,
    ): PromptRepository {
        val text = context.resources.defaultResearchPrompt()
        val name = context.getString(R.string.export_default_prompt_name)
        return InMemoryPromptRepository(Prompt(id = 1, name = name, text = text, originalText = text))
    }

    @Provides
    @Singleton
    fun presets(): ExportPresetRepository = InMemoryPresetRepository()

    @Provides
    @Singleton
    fun settings(): ExportSettingsRepository = InMemoryExportSettings()

    @Provides
    @Singleton
    fun fakeService(): FakeExportService = FakeExportService()

    @Provides
    fun service(fake: FakeExportService): ExportService = fake
}
