package com.iscan.core.storage

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.iscan.core.model.ExportColumn
import com.iscan.core.model.ExportField
import com.iscan.core.model.ExportSettings
import com.iscan.core.model.ExportSettingsRepository
import com.iscan.core.model.FieldRepository
import com.iscan.core.model.exportColumnsOf
import com.iscan.core.model.toStorage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val COLUMNS = stringPreferencesKey("export_columns")
private val DOCUMENTS_PER_LOT = intPreferencesKey("export_documents_per_lot")

internal class DataStoreExportSettings(
    private val store: DataStore<Preferences>,
    fields: FieldRepository,
) : ExportSettingsRepository {
    override val settings: Flow<ExportSettings> =
        store
            .readSafely()
            .map { saved ->
                ExportSettings(
                    columns = saved[COLUMNS]?.let(::exportColumnsOf),
                    documentsPerLot = saved[DOCUMENTS_PER_LOT] ?: ExportSettings.DEFAULT_DOCUMENTS_PER_LOT,
                )
            }.distinctUntilChanged()

    override val customFields: Flow<List<ExportField>> =
        fields.observeCustomFields().map { all -> all.map { ExportField(ExportColumn.Custom(it.id), it.name) } }

    override suspend fun setColumns(columns: List<ExportColumn>?) {
        store.edit { saved ->
            if (columns == null) {
                saved.remove(COLUMNS)
            } else {
                val id = ExportColumn.Provided.DOCUMENT_ID
                saved[COLUMNS] = (if (id in columns) columns else listOf(id) + columns).toStorage()
            }
        }
    }

    override suspend fun setDocumentsPerLot(count: Int) {
        store.edit { it[DOCUMENTS_PER_LOT] = count.coerceIn(ExportSettings.DOCUMENTS_PER_LOT_RANGE) }
    }
}
