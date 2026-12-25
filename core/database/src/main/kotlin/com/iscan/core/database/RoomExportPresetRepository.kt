package com.iscan.core.database

import com.iscan.core.model.CategoryRules
import com.iscan.core.model.ExportPreset
import com.iscan.core.model.ExportPresetRepository
import com.iscan.core.model.Outcome
import com.iscan.core.model.PresetError
import com.iscan.core.model.PresetOptions
import com.iscan.core.model.exportColumnsOf
import com.iscan.core.model.toStorage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** Identifier that no saved preset has. */
private const val NEW_PRESET = 0L

internal class RoomExportPresetRepository
    @Inject
    constructor(
        private val database: IScanDatabase,
    ) : ExportPresetRepository {
        private val dao = database.presets()

        override val presets: Flow<List<ExportPreset>> =
            dao.observeAll().map { all -> all.map { it.toModel() } }.distinctUntilChanged()

        override suspend fun create(
            name: String,
            options: PresetOptions,
        ): Outcome<Long, PresetError> =
            check(NEW_PRESET, name) {
                val id = dao.insert(options.toEntity(name))
                dao.insert(existing(options.categoryIds.orEmpty()).map { PresetCategoryEntity(id, it) })
                id
            }

        override suspend fun rename(
            id: Long,
            name: String,
        ): Outcome<Unit, PresetError> =
            check(id, name) { dao.rename(id, name.trim(), CategoryRules.comparableName(name)) }

        override suspend fun delete(id: Long): Outcome<Unit, PresetError> =
            database.writeSafely({ PresetError.NOT_SAVED }) { Outcome.Success(dao.delete(id)) }

        /** A category deleted while the preset was being named is left out. */
        private suspend fun existing(categoryIds: Set<Long>) = categoryIds intersect database.categories().orderedIds()

        private suspend fun <T> check(
            id: Long,
            name: String,
            save: suspend () -> T,
        ): Outcome<T, PresetError> =
            database.writeSafely({ PresetError.NOT_SAVED }) {
                when {
                    id != NEW_PRESET && !dao.exists(id) -> Outcome.Failure(PresetError.NOT_FOUND)
                    name.isBlank() -> Outcome.Failure(PresetError.NAME_BLANK)
                    dao.isNameTaken(CategoryRules.comparableName(name), id) -> Outcome.Failure(PresetError.NAME_TAKEN)
                    else -> Outcome.Success(save())
                }
            }
    }

private fun PresetOptions.toEntity(name: String) =
    ExportPresetEntity(
        name = name.trim(),
        comparableName = CategoryRules.comparableName(name),
        content = content,
        hasAllCategories = categoryIds == null,
        columns = columns?.toStorage(),
        documentsPerLot = documentsPerLot,
        promptId = promptId,
    )

private fun PresetWithCategories.toModel() =
    ExportPreset(
        id = preset.id,
        name = preset.name,
        options =
            PresetOptions(
                categoryIds = if (preset.hasAllCategories) null else categories.map { it.categoryId }.toSet(),
                content = preset.content,
                columns = preset.columns?.let(::exportColumnsOf),
                documentsPerLot = preset.documentsPerLot,
                promptId = preset.promptId,
            ),
    )
