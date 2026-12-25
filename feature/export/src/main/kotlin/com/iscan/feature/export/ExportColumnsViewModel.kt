package com.iscan.feature.export

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.ExportColumn
import com.iscan.core.model.ExportField
import com.iscan.core.model.ExportSettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

internal data class ColumnChoice(
    val column: ExportColumn,
    /** Name of a personal field, null for a provided column. */
    val customName: String?,
    val isChosen: Boolean,
) {
    val isRequired: Boolean
        get() = column == ExportColumn.Provided.DOCUMENT_ID

    /** Identifiers of personal fields are positive. */
    val key: Long
        get() =
            when (column) {
                is ExportColumn.Provided -> -1L - column.ordinal
                is ExportColumn.Custom -> column.fieldId
            }
}

@HiltViewModel
internal class ExportColumnsViewModel
    @Inject
    constructor(
        private val repository: ExportSettingsRepository,
    ) : ViewModel() {
        private val mutableColumns = MutableStateFlow<List<ColumnChoice>?>(null)

        /** Null while loading. A column left out keeps its place while the screen is open. */
        val columns = mutableColumns.asStateFlow()
        private var fields = emptyList<ExportField>()

        init {
            viewModelScope.launch {
                fields = repository.customFields.first()
                mutableColumns.value = choices(repository.settings.first().columns)
            }
        }

        fun toggle(choice: ColumnChoice) {
            if (choice.isRequired) return
            save(columns.value.orEmpty().map { if (it == choice) it.copy(isChosen = !it.isChosen) else it })
        }

        fun reorder(keys: List<Long>) = save(columns.value.orEmpty().sortedBy { keys.indexOf(it.key) })

        fun reset() = save(choices(null))

        private fun choices(chosen: List<ExportColumn>?): List<ColumnChoice> {
            val names = fields.associate { it.column to it.name }
            val all = ExportColumn.defaults(fields.map { it.column.fieldId })
            // A personal field deleted since is left out.
            val first = chosen?.filter { it in all } ?: all
            return (first + (all - first.toSet())).map { column ->
                ColumnChoice(column, (column as? ExportColumn.Custom)?.let(names::get), column in first)
            }
        }

        private fun save(choices: List<ColumnChoice>) {
            mutableColumns.value = choices
            val chosen = choices.filter { it.isChosen }.map { it.column }
            // The default columns are not frozen: a personal field created later joins them.
            val isDefault = chosen == ExportColumn.defaults(fields.map { it.column.fieldId })
            viewModelScope.launch { repository.setColumns(chosen.takeUnless { isDefault }) }
        }
    }
