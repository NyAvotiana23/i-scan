package com.iscan.core.model

import kotlinx.coroutines.flow.Flow

/** A usual export, started again in one tap. */
data class ExportPreset(
    val id: Long,
    val name: String,
    val options: PresetOptions,
)

data class PresetOptions(
    /** Null for all of them, those created later included. A deleted category leaves the set, even if it was alone. */
    val categoryIds: Set<Long>?,
    val content: ExportContent,
    /** See [ExportOptions.columns]. */
    val columns: List<ExportColumn>?,
    val documentsPerLot: Int?,
    /** Null for the prompt selected by [PromptDefaults], also used once the chosen one is deleted. */
    val promptId: Long?,
) {
    val scope: ExportScope
        get() = categoryIds?.let(ExportScope::Categories) ?: ExportScope.All
}

/** Why a change to a preset was refused. */
enum class PresetError {
    NOT_FOUND,
    NAME_BLANK,

    /** Names are compared without case or accents. */
    NAME_TAKEN,
    NOT_SAVED,
}

interface ExportPresetRepository {
    /** Emits the presets by name. */
    val presets: Flow<List<ExportPreset>>

    suspend fun create(
        name: String,
        options: PresetOptions,
    ): Outcome<Long, PresetError>

    suspend fun rename(
        id: Long,
        name: String,
    ): Outcome<Unit, PresetError>

    suspend fun delete(id: Long): Outcome<Unit, PresetError>
}
