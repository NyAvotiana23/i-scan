package com.iscan.core.storage

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.iscan.core.model.ReadingSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DataStoreSettingsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun TestScope.settings() =
        DataStoreSettings(
            PreferenceDataStoreFactory.create(scope = backgroundScope) { File(folder.root, "settings.preferences_pb") },
        )

    // One write per test: DataStore cannot replace its file on Windows, where these tests also run.
    @Test
    fun startsWithTheDefaultsAndKeepsTheRegion() =
        runTest {
            val settings = settings()
            assertEquals(ReadingSettings("FR", 40), settings.reading.first())

            settings.setPhoneRegion("be")

            assertEquals(ReadingSettings("BE", 40), settings.reading.first())
        }

    @Test
    fun keepsTheLabelLengthWithinItsLimits() =
        runTest {
            val settings = settings()

            settings.setLabelLength(500)

            assertEquals(ReadingSettings("FR", 60), settings.reading.first())
        }
}
