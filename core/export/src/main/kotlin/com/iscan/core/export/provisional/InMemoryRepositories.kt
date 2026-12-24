package com.iscan.core.export.provisional

import com.iscan.core.model.CategoryRules
import com.iscan.core.model.ExportColumn
import com.iscan.core.model.ExportField
import com.iscan.core.model.ExportPreset
import com.iscan.core.model.ExportPresetRepository
import com.iscan.core.model.ExportSettings
import com.iscan.core.model.ExportSettingsRepository
import com.iscan.core.model.Outcome
import com.iscan.core.model.PresetError
import com.iscan.core.model.PresetOptions
import com.iscan.core.model.Prompt
import com.iscan.core.model.PromptDefaults
import com.iscan.core.model.PromptError
import com.iscan.core.model.PromptRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

// Until the tables exist, the application uses these too. They will then only serve the tests.

/** Keeps prompts in memory, with the rules of [PromptRepository]. */
class InMemoryPromptRepository(
    provided: Prompt,
) : PromptRepository {
    override val prompts = MutableStateFlow(listOf(provided))
    override val defaults = MutableStateFlow(PromptDefaults(provided.id))
    private val providedId = provided.id

    override suspend fun create(
        name: String,
        text: String,
    ): Outcome<Long, PromptError> {
        val id = prompts.value.maxOf { it.id } + 1
        return save(Prompt(id, name.trim(), text), id)
    }

    override suspend fun update(
        id: Long,
        name: String,
        text: String,
    ): Outcome<Unit, PromptError> {
        val current = find(id) ?: return Outcome.Failure(PromptError.NOT_FOUND)
        return save(current.copy(name = name.trim(), text = text), Unit)
    }

    override suspend fun delete(id: Long): Outcome<Unit, PromptError> {
        val current = find(id)
        if (current == null || current.isBuiltIn) {
            return Outcome.Failure(if (current == null) PromptError.NOT_FOUND else PromptError.BUILT_IN)
        }
        prompts.update { all -> all - current }
        defaults.update { old ->
            PromptDefaults(
                generalId = if (old.generalId == id) providedId else old.generalId,
                byCategory = old.byCategory.filterValues { it != id },
            )
        }
        return Outcome.Success(Unit)
    }

    override suspend fun setGeneral(id: Long): Outcome<Unit, PromptError> {
        if (find(id) == null) return Outcome.Failure(PromptError.NOT_FOUND)
        defaults.update { it.copy(generalId = id) }
        return Outcome.Success(Unit)
    }

    override suspend fun setForCategory(
        categoryId: Long,
        promptId: Long?,
    ): Outcome<Unit, PromptError> {
        if (promptId != null && find(promptId) == null) return Outcome.Failure(PromptError.NOT_FOUND)
        defaults.update { old ->
            val others = old.byCategory - categoryId
            old.copy(byCategory = if (promptId == null) others else others + (categoryId to promptId))
        }
        return Outcome.Success(Unit)
    }

    private fun find(id: Long) = prompts.value.find { it.id == id }

    private fun <T> save(
        prompt: Prompt,
        result: T,
    ): Outcome<T, PromptError> {
        val others = prompts.value.filterNot { it.id == prompt.id }
        val error =
            when {
                prompt.name.isBlank() -> PromptError.NAME_BLANK
                prompt.text.isBlank() -> PromptError.TEXT_BLANK
                others.any { it.name.isSameName(prompt.name) } -> PromptError.NAME_TAKEN
                else -> null
            }
        if (error != null) return Outcome.Failure(error)
        prompts.value = (others + prompt).sortedWith(compareBy({ !it.isBuiltIn }, { it.name.lowercase() }))
        return Outcome.Success(result)
    }
}

/** Keeps presets in memory, with the rules of [ExportPresetRepository]. */
class InMemoryPresetRepository : ExportPresetRepository {
    override val presets = MutableStateFlow(emptyList<ExportPreset>())

    override suspend fun create(
        name: String,
        options: PresetOptions,
    ): Outcome<Long, PresetError> {
        val id = (presets.value.maxOfOrNull { it.id } ?: 0) + 1
        return save(ExportPreset(id, name.trim(), options), id)
    }

    override suspend fun rename(
        id: Long,
        name: String,
    ): Outcome<Unit, PresetError> {
        val current = presets.value.find { it.id == id } ?: return Outcome.Failure(PresetError.NOT_FOUND)
        return save(current.copy(name = name.trim()), Unit)
    }

    override suspend fun delete(id: Long): Outcome<Unit, PresetError> {
        presets.update { all -> all.filterNot { it.id == id } }
        return Outcome.Success(Unit)
    }

    private fun <T> save(
        preset: ExportPreset,
        result: T,
    ): Outcome<T, PresetError> {
        val others = presets.value.filterNot { it.id == preset.id }
        val error =
            when {
                preset.name.isBlank() -> PresetError.NAME_BLANK
                others.any { it.name.isSameName(preset.name) } -> PresetError.NAME_TAKEN
                else -> null
            }
        if (error != null) return Outcome.Failure(error)
        presets.value = (others + preset).sortedBy { it.name.lowercase() }
        return Outcome.Success(result)
    }
}

class InMemoryExportSettings : ExportSettingsRepository {
    override val settings = MutableStateFlow(ExportSettings())
    override val customFields = MutableStateFlow(emptyList<ExportField>())

    override suspend fun setColumns(columns: List<ExportColumn>?) {
        val id = ExportColumn.Provided.DOCUMENT_ID
        settings.update { it.copy(columns = columns?.let { all -> if (id in all) all else listOf(id) + all }) }
    }

    override suspend fun setDocumentsPerLot(count: Int) {
        settings.update { it.copy(documentsPerLot = count.coerceIn(ExportSettings.DOCUMENTS_PER_LOT_RANGE)) }
    }
}

private fun String.isSameName(other: String) = CategoryRules.comparableName(this) == CategoryRules.comparableName(other)
