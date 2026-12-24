package com.iscan.core.model

import kotlinx.coroutines.flow.Flow

data class ExportSettings(
    /** Chosen columns in order, with [ExportColumn.Provided.DOCUMENT_ID]. Null for the default ones. */
    val columns: List<ExportColumn>? = null,
    val documentsPerLot: Int = DEFAULT_DOCUMENTS_PER_LOT,
) {
    companion object {
        const val DEFAULT_DOCUMENTS_PER_LOT = 25
        val DOCUMENTS_PER_LOT_RANGE = 5..200
    }
}

/** A personal field offered as a column. */
data class ExportField(
    val column: ExportColumn.Custom,
    val name: String,
)

/** Choices kept from one export to the next. */
interface ExportSettingsRepository {
    val settings: Flow<ExportSettings>

    /** Emits the personal fields, in the order of their columns by default. */
    val customFields: Flow<List<ExportField>>

    /** Saves the columns, or null for the default ones. `document_id` is put first if it is missing. */
    suspend fun setColumns(columns: List<ExportColumn>?)

    /** Keeps [count] within [ExportSettings.DOCUMENTS_PER_LOT_RANGE]. */
    suspend fun setDocumentsPerLot(count: Int)
}
