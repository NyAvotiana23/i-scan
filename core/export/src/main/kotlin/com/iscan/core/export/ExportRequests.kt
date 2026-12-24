package com.iscan.core.export

import com.iscan.core.model.CategoryRepository
import com.iscan.core.model.CategorySettings
import com.iscan.core.model.ExportColumn
import com.iscan.core.model.ExportScope
import com.iscan.core.model.FieldRepository
import com.iscan.core.model.PromptRepository
import com.iscan.core.model.ReadingSettings
import kotlinx.coroutines.flow.first
import java.time.OffsetDateTime
import javax.inject.Inject

/** Turns the choices of the user into what the engine needs. */
internal class ExportRequests
    @Inject
    constructor(
        private val prompts: PromptRepository,
        private val fields: FieldRepository,
        private val categories: CategoryRepository,
    ) {
        suspend fun of(
            export: StoredExport,
            settings: ReadingSettings,
        ): ExportRequest {
            val customFields = fields.observeCustomFields().first()
            return ExportRequest(
                content = export.content,
                exportedAt = OffsetDateTime.parse(export.exportedAt),
                filters = filters(export.scope.toModel()),
                prompt = promptText(export.promptId),
                customFields = customFields,
                columns = export.columns() ?: ExportColumn.defaults(customFields.map { it.id }),
                documentsPerLot = export.documentsPerLot,
                phoneRegion = settings.phoneRegion,
            )
        }

        /** The general prompt replaces one deleted since the request. */
        private suspend fun promptText(id: Long): String {
            val all = prompts.prompts.first()
            val generalId = prompts.defaults.first().generalId
            return (all.find { it.id == id } ?: all.first { it.id == generalId }).text
        }

        private suspend fun filters(scope: ExportScope): ExportFilters =
            when (scope) {
                ExportScope.All -> ExportFilters("tout")
                is ExportScope.Categories -> filters(scope.ids)
                is ExportScope.Period -> ExportFilters("periode", from = scope.from, to = scope.to)
                is ExportScope.Selection -> ExportFilters("selection")
            }

        private suspend fun filters(categoryIds: Set<Long>): ExportFilters {
            val chosen: List<CategorySettings> =
                categories
                    .observeAll()
                    .first()
                    .filter { it.id in categoryIds }
                    .map { it.settings }
            return ExportFilters(chosen.singleOrNull()?.folder ?: "categories", chosen.map { it.prefix })
        }
    }
