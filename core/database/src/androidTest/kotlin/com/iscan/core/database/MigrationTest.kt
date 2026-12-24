package com.iscan.core.database

import androidx.room3.testing.MigrationTestHelper
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.iscan.core.model.SavedScan
import com.iscan.core.model.documentCode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val MIGRATED_DATABASE = "migration-test.db"

/** An update must never lose a scan. */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val file = instrumentation.targetContext.getDatabasePath(MIGRATED_DATABASE)

    @get:Rule
    val helper = MigrationTestHelper(instrumentation, file, BundledSQLiteDriver(), IScanDatabase::class)

    @Before
    fun deletePreviousFile() {
        instrumentation.targetContext.deleteDatabase(MIGRATED_DATABASE)
        file.parentFile?.mkdirs()
    }

    /** Version 1 is the oldest one installed: its content must reach the current version. */
    @Test
    fun aDocumentOfTheFirstVersionSurvivesEveryMigration() =
        runTest {
            helper.createDatabase(1).apply {
                execSQL(
                    "INSERT INTO Category VALUES " +
                        "(1, 'Flyer', 'flyer', 'FLYER', 'FACES', 2, '', 20, 'STANDARD', 1, 0, 1)",
                )
                execSQL("INSERT INTO Counter VALUES (1, 'flyer', 'flyers', 7)")
                execSQL("INSERT INTO Document VALUES (1, 1, 7, NULL, 1796477530000, 'Europe/Paris', 'SCAN')")
                execSQL("INSERT INTO Part VALUES (1, 1, 1)")
                execSQL("INSERT INTO SavedBatch VALUES ('batch', 1, '2,5', 1)")
                execSQL("INSERT INTO ScanImage VALUES (1, 1, 1, 'a.jpg', 2100, 2970, 'SCAN', 'PENDING')")
                close()
            }

            helper.runMigrationsAndValidate(IScanDatabase.VERSION, IScanDatabase.MIGRATIONS).close()

            val database = openDatabase(instrumentation.targetContext, MIGRATED_DATABASE)
            val summary =
                database
                    .documents()
                    .observeSummaries(null)
                    .first()
                    .single()
            val found = database.search().observeMatches("\"flyer 007*\"").first()
            val waiting = database.ocrTasks().nextToRead()
            val saved = database.savedBatches().find("batch")?.toModel()
            database.close()
            assertEquals("flyer-007", documentCode(summary.prefix, summary.number))
            assertEquals("a.jpg", summary.firstFile)
            assertEquals(listOf(1L), found)
            assertEquals("a.jpg", waiting?.fileName)
            assertEquals(SavedScan(documentId = 1, missingImages = listOf(2, 5)), saved)
        }
}
