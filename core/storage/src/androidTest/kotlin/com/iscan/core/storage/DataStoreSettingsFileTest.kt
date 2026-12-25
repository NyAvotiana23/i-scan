package com.iscan.core.storage

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The settings of a backup come from a file of unknown origin. */
@RunWith(AndroidJUnit4::class)
class DataStoreSettingsFileTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(context.cacheDir, "settings-test")
    private val file = File(folder, "settings.preferences_pb")
    private val settings = DataStoreSettingsFile(context)

    @Before
    fun prepare() {
        folder.deleteRecursively()
        folder.mkdirs()
    }

    private suspend fun write(vararg values: Preferences.Pair<*>) {
        file.delete()
        val job = Job()
        val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { file }
        store.edit { it.putAll(*values) }
        job.cancelAndJoin()
    }

    @Test
    fun acceptsWhatTheApplicationWrites() =
        runBlocking {
            write(
                stringPreferencesKey("phone_region") to "BE",
                intPreferencesKey("label_length") to 30,
                intPreferencesKey("export_documents_per_lot") to 25,
                stringPreferencesKey("a_later_setting") to "x",
            )

            assertEquals(true, settings.isValid(file))
        }

    @Test
    fun refusesValuesThatTheScreensCouldNotShow() =
        runBlocking {
            listOf(
                stringPreferencesKey("phone_region") to "../..",
                intPreferencesKey("phone_region") to 1,
                intPreferencesKey("label_length") to Int.MAX_VALUE,
                intPreferencesKey("label_length") to -1,
                stringPreferencesKey("label_length") to "long",
                intPreferencesKey("export_documents_per_lot") to 0,
            ).forEach { value ->
                write(value)
                assertEquals("$value", false, settings.isValid(file))
            }
        }

    @Test
    fun refusesAFileThatIsNotOne() =
        runBlocking {
            write(stringPreferencesKey("phone_region") to "FR")
            val valid = file.readBytes()
            listOf(ByteArray(1_000) { -1 }, "not settings".toByteArray(), valid.copyOf(valid.size - 1)).forEach {
                file.writeBytes(it)
                assertEquals("${it.size} bytes", false, settings.isValid(file))
            }
        }
}
