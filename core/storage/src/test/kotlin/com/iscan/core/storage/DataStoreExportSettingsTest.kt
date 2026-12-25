package com.iscan.core.storage

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.iscan.core.model.ExportColumn
import com.iscan.core.model.ExportSettings
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DataStoreExportSettingsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun TestScope.settings() =
        DataStoreExportSettings(
            PreferenceDataStoreFactory.create(scope = backgroundScope) { File(folder.root, "settings.preferences_pb") },
            emptyFlow(),
        )

    // One write per test, as in DataStoreSettingsTest.
    @Test
    fun startsWith25DocumentsAndKeepsTheLotWithinItsLimits() =
        runTest {
            val settings = settings()
            assertEquals(ExportSettings(columns = null, documentsPerLot = 25), settings.settings.first())

            settings.setDocumentsPerLot(100_000)

            assertEquals(ExportSettings.DOCUMENTS_PER_LOT_RANGE.last, settings.settings.first().documentsPerLot)
        }

    @Test
    fun keepsTheColumnsWithTheIdentifierOfTheDocument() =
        runTest {
            val settings = settings()

            settings.setColumns(listOf(ExportColumn.Custom(4)))

            val expected = listOf(ExportColumn.Provided.DOCUMENT_ID, ExportColumn.Custom(4))
            assertEquals(expected, settings.settings.first().columns)
        }
}
