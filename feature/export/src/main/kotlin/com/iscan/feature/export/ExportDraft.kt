package com.iscan.feature.export

import com.iscan.core.model.Category
import com.iscan.core.model.ExportContent
import com.iscan.core.model.ExportOptions
import com.iscan.core.model.ExportOverview
import com.iscan.core.model.ExportPreset
import com.iscan.core.model.ExportScope
import com.iscan.core.model.ExportSettings
import com.iscan.core.model.PresetOptions
import com.iscan.core.model.Prompt
import com.iscan.core.model.PromptDefaults
import java.io.Serializable
import java.time.LocalDate

internal enum class ScopeKind { ALL, CATEGORIES, PERIOD, SELECTION }

/** Choices of the export screen. Serializable, so that they survive if Android kills the application. */
internal data class ExportDraft(
    val kind: ScopeKind = ScopeKind.ALL,
    val categoryIds: Set<Long> = emptySet(),
    val from: LocalDate? = null,
    val to: LocalDate? = null,
    val content: ExportContent = ExportContent.FULL_ZIP,
    val isSplit: Boolean = false,
    /** Null follows the default prompts. */
    val promptId: Long? = null,
) : Serializable {
    /** Moves the other end along, so that a period is never upside down. */
    fun withFrom(date: LocalDate?) = copy(from = date, to = if (date != null && to != null) maxOf(date, to) else to)

    fun withTo(date: LocalDate?) = copy(to = date, from = if (date != null && from != null) minOf(date, from) else from)

    fun withCategory(
        id: Long,
        isChosen: Boolean,
    ) = copy(categoryIds = if (isChosen) categoryIds + id else categoryIds - id)

    fun scope(selection: Set<Long>): ExportScope =
        when (kind) {
            ScopeKind.ALL -> ExportScope.All
            ScopeKind.CATEGORIES -> ExportScope.Categories(categoryIds)
            ScopeKind.PERIOD -> ExportScope.Period(from, to)
            ScopeKind.SELECTION -> ExportScope.Selection(selection)
        }

    private companion object {
        private const val serialVersionUID = 1L
    }
}

/** Lists the export screen chooses from. */
internal data class ExportChoices(
    val categories: List<Category>,
    val presets: List<ExportPreset>,
    val prompts: List<Prompt>,
    val defaults: PromptDefaults,
    val settings: ExportSettings,
) {
    /** Returns the prompt [chosen] by the user if it still exists, or the default one for these documents. */
    fun prompt(
        chosen: Long?,
        overview: ExportOverview?,
    ): Prompt {
        val default = defaults.promptFor(overview?.categoryIds.orEmpty())
        return listOf(chosen, default).firstNotNullOfOrNull { id -> prompts.find { it.id == id } }
            ?: prompts.first { it.isBuiltIn }
    }
}

internal data class ExportFormState(
    val draft: ExportDraft,
    val selection: Set<Long>,
    val choices: ExportChoices,
    /** Null while it is computed. */
    val overview: ExportOverview?,
) {
    val prompt: Prompt
        get() = choices.prompt(draft.promptId, overview)

    val scope: ExportScope
        get() = draft.scope(selection)

    /** Null when everything goes to a single file. */
    val documentsPerLot: Int?
        get() = choices.settings.documentsPerLot.takeIf { draft.isSplit && draft.content.isZip }

    val fileCount: Int
        get() {
            val perLot = documentsPerLot ?: return 1
            return ((overview?.documentCount ?: 0) + perLot - 1) / perLot
        }

    /** A preset keeps categories. A period or a selection would make no sense later. */
    val presetOptions: PresetOptions?
        get() {
            val hasCategories = draft.kind == ScopeKind.CATEGORIES && draft.categoryIds.isNotEmpty()
            if (draft.kind != ScopeKind.ALL && !hasCategories) return null
            return PresetOptions(
                categoryIds = draft.categoryIds.takeIf { hasCategories },
                content = draft.content,
                columns = choices.settings.columns,
                documentsPerLot = documentsPerLot,
                promptId = draft.promptId,
            )
        }

    fun toOptions(): ExportOptions =
        ExportOptions(scope, draft.content, choices.settings.columns, documentsPerLot, prompt.id)
}

internal fun ExportPreset.toOptions(
    choices: ExportChoices,
    overview: ExportOverview,
): ExportOptions =
    ExportOptions(
        scope = options.scope,
        content = options.content,
        columns = options.columns,
        documentsPerLot = options.documentsPerLot,
        promptId = choices.prompt(options.promptId, overview).id,
    )
