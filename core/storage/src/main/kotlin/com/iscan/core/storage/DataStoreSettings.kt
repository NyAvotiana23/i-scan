package com.iscan.core.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.iscan.core.model.ReadingSettings
import com.iscan.core.model.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

private val PHONE_REGION = stringPreferencesKey("phone_region")
private val LABEL_LENGTH = intPreferencesKey("label_length")

internal const val SETTINGS_NAME = "settings"

/** A damaged file gives the default settings: they must never prevent from opening the documents. */
internal val Context.settings by preferencesDataStore(
    name = SETTINGS_NAME,
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/** Same rule for a file that cannot be read. */
internal fun DataStore<Preferences>.readSafely(): Flow<Preferences> =
    data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }

internal class DataStoreSettings(
    private val store: DataStore<Preferences>,
) : SettingsRepository {
    constructor(context: Context) : this(context.settings)

    override val reading: Flow<ReadingSettings> =
        store
            .readSafely()
            .map { it.toReadingSettings() }
            .distinctUntilChanged()

    override suspend fun setPhoneRegion(region: String) {
        store.edit { it[PHONE_REGION] = region.uppercase() }
    }

    override suspend fun setLabelLength(length: Int) {
        store.edit { it[LABEL_LENGTH] = length.coerceIn(ReadingSettings.LABEL_LENGTHS) }
    }
}

internal fun Preferences.toReadingSettings() =
    ReadingSettings(
        phoneRegion = this[PHONE_REGION] ?: ReadingSettings.DEFAULT_PHONE_REGION,
        labelLength = this[LABEL_LENGTH] ?: ReadingSettings.DEFAULT_LABEL_LENGTH,
    )
