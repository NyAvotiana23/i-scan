package com.iscan.feature.importer

import com.iscan.core.importer.FailedFile
import com.iscan.core.importer.GroupingError
import com.iscan.core.importer.ImportRun
import com.iscan.core.model.Category

/** Steps of an import, in order. */
internal sealed interface ImportUiState {
    data object Loading : ImportUiState

    data object ChoosingFiles : ImportUiState

    data class Reading(
        val done: Int,
        val total: Int,
    ) : ImportUiState

    /** None of the chosen files can be imported. */
    data class NothingReadable(
        val failedFiles: List<FailedFile>,
    ) : ImportUiState

    data class ChoosingCategory(
        val categories: List<Category>,
        /** Category whose preview was changed by hand: any other choice loses these changes. */
        val editedCategoryId: Long? = null,
    ) : ImportUiState

    data class Previewing(
        val draft: ImportDraft,
        val category: Category,
        val error: GroupingError?,
    ) : ImportUiState

    data class Running(
        val run: ImportRun,
    ) : ImportUiState

    /** The phone is full. */
    data class Suspended(
        val run: ImportRun,
    ) : ImportUiState

    data class Finished(
        val run: ImportRun,
    ) : ImportUiState

    /** Nothing left to show: the screen must close. */
    data object Closed : ImportUiState
}
