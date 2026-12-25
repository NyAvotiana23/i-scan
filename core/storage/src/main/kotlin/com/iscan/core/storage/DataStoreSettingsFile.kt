package com.iscan.core.storage

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import com.iscan.core.model.ExportSettings
import com.iscan.core.model.ReadingSettings
import com.iscan.core.model.SettingsFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import java.io.File
import java.io.IOException

private const val TAG = "SettingsFile"
private val REGION = Regex("[A-Z]{2}")

internal class DataStoreSettingsFile(
    private val context: Context,
) : SettingsFile {
    /** DataStore replaces this file with a move: a copy of it is always complete. */
    override val file: File
        get() = context.preferencesDataStoreFile(SETTINGS_NAME)

    override suspend fun isValid(file: File): Boolean {
        val job = Job()
        val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { file }
        return try {
            store.data.first().let { saved ->
                saved.toReadingSettings().let { REGION.matches(it.phoneRegion) && it.labelLength in LABEL_LENGTHS } &&
                    saved.toExportSettings().documentsPerLot in ExportSettings.DOCUMENTS_PER_LOT_RANGE
            }
        } catch (e: IOException) {
            refused(e)
        } catch (e: ClassCastException) {
            // A text where a number is expected.
            refused(e)
        } finally {
            job.cancelAndJoin()
        }
    }

    private fun refused(cause: Exception): Boolean {
        Log.w(TAG, "Settings refused: ${cause.javaClass.simpleName}")
        return false
    }

    private companion object {
        val LABEL_LENGTHS = ReadingSettings.LABEL_LENGTHS
    }
}
