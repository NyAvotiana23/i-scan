package com.iscan.core.database

import androidx.room3.testing.MigrationTestHelper
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.iscan.core.model.ExportContent
import com.iscan.core.model.ImportResult
import com.iscan.core.model.ImportState
import com.iscan.core.model.OcrStatus
import com.iscan.core.model.OcrTask
import com.iscan.core.model.PresetOptions
import com.iscan.core.model.PromptDefaults
import com.iscan.core.model.SavedScan
import com.iscan.core.model.SearchScope
import com.iscan.core.model.StoredImport
import com.iscan.core.model.documentCode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
            val found = database.search().observeMatches("\"flyer 007*\"", SearchScope.EVERYTHING).first()
            val waiting = database.ocrTasks().nextToRead()
            val saved = database.savedBatches().find("batch")?.toModel()
            database.close()
            assertEquals("flyer-007", documentCode(summary.prefix, summary.number))
            assertEquals("a.jpg", summary.firstFile)
            assertEquals(listOf(1L), found)
            assertEquals("a.jpg", waiting?.fileName)
            assertEquals(SavedScan(documentId = 1, missingImages = listOf(2, 5)), saved)
        }

    /** A book, a face with two photos, a number left by a deleted document. */
    @Test
    fun aWholeLibraryOfTheFirstVersionIsKeptAndWaitsToBeRead() =
        runTest {
            helper.createDatabase(1).apply {
                execSQL(
                    "INSERT INTO Category VALUES " +
                        "(1, 'Carte', 'carte', 'CARD', 'FACES', 2, '', 20, 'STANDARD', 1, 0, 1), " +
                        "(2, 'Livre', 'livre', 'BOOK', 'PAGES', 2, '', 50, 'MAXIMUM', 1, 0, 2)",
                )
                execSQL("INSERT INTO Counter VALUES (1, 'carte', 'cartes', 3), (2, 'livre', 'livres', 1)")
                execSQL(
                    "INSERT INTO Document VALUES " +
                        "(1, 1, 1, NULL, 1796477530000, 'Europe/Paris', 'SCAN'), " +
                        "(3, 1, 3, NULL, 1796477540000, 'Europe/Paris', 'SCAN'), " +
                        "(4, 2, 1, NULL, 1796477550000, 'Europe/Paris', 'SCAN')",
                )
                execSQL("INSERT INTO Part VALUES (1, 1, 1), (2, 1, 2), (5, 3, 1), (6, 4, 1), (7, 4, 2)")
                execSQL(
                    "INSERT INTO ScanImage VALUES " +
                        listOf("1, 1, 1", "2, 1, 2", "3, 2, 1", "4, 5, 1", "5, 6, 1", "6, 7, 1")
                            .joinToString { "($it, 'image-${it.first()}.jpg', 2100, 2970, 'SCAN', 'PENDING')" },
                )
                close()
            }

            // Migrated by the application itself: the helper does not create the triggers of the search index.
            val database = openDatabase(instrumentation.targetContext, MIGRATED_DATABASE)
            val summaries = database.documents().observeSummaries(null).first()
            val files = database.images().allFileNames()
            val queued =
                List(files.size) {
                    checkNotNull(database.ocrTasks().nextToRead()).also { database.ocrTasks().start(it.id) }.fileName
                }
            val afterLast = database.ocrTasks().nextToRead()
            database.checkExports(categoryId = 2)
            database.readSearchAndDelete(imageId = 5)
            database.close()
            assertEquals(
                setOf("carte-001", "carte-003", "livre-001"),
                summaries.map { documentCode(it.prefix, it.number) }.toSet(),
            )
            assertEquals(List(6) { "image-${it + 1}.jpg" }.toSet(), queued.toSet())
            assertNull(afterLast)
        }

    /** Read and corrected in version 2: everything is still there, and an import can start. */
    @Test
    fun aLibraryOfTheSecondVersionKeepsItsTextsAndAcceptsAnImport() =
        runTest {
            createLibraryOfTheSecondVersion()

            val database = openDatabase(instrumentation.targetContext, MIGRATED_DATABASE)
            val image = checkNotNull(database.images().find(5))
            val found = database.search().observeMatches("\"salon*\"", SearchScope.EVERYTHING).first()
            database.imports().insert(ImportBatchEntity("import", ImportState.RUNNING, "plan"))
            database.imports().insert(ImportedDocumentEntity("import-0", "import"))
            val import =
                database
                    .imports()
                    .observe()
                    .first()
                    ?.toModel()
            val fingerprints = database.images().fingerprints()
            database.checkExports(categoryId = 1)
            database.readSearchAndDelete(imageId = 5)
            database.close()
            assertEquals("a.jpg", image.fileName)
            assertEquals(OcrStatus.DONE, image.ocrStatus)
            assertNull(image.originName)
            assertEquals(listOf(4L), found)
            assertEquals(
                StoredImport("import", ImportState.RUNNING, "plan", listOf(ImportResult("import-0", null))),
                import,
            )
            assertEquals(emptyList<String>(), fingerprints)
        }

    /** An import was running in version 3: it is still there, with the prompts and presets of version 4. */
    @Test
    fun aLibraryOfTheThirdVersionKeepsItsImportAndReceivesThePrompt() =
        runTest {
            helper.createDatabase(3).apply {
                execSQL(
                    "INSERT INTO Category VALUES " +
                        "(1, 'Livre', 'livre', 'BOOK', 'PAGES', 2, '', 50, 'MAXIMUM', 1, 0, 2)",
                )
                execSQL("INSERT INTO Counter VALUES (1, 'livre', 'livres', 1)")
                execSQL(
                    "INSERT INTO Document VALUES (4, 1, 1, 'Salon', 1796477550000, 'Europe/Paris', 'IMPORT', 'Salon')",
                )
                execSQL("INSERT INTO Part VALUES (6, 4, 1)")
                execSQL(
                    "INSERT INTO ScanImage VALUES (5, 6, 1, 'a.jpg', 2100, 2970, 'IMPORT', 'DONE', 0, 1, 0, 0, " +
                        "'salon.pdf', '2026-12-04T10:00:00+01:00', 'abc')",
                )
                execSQL("INSERT INTO ImportBatch VALUES ('import', 'RUNNING', 'plan', NULL, 0)")
                execSQL("INSERT INTO ImportedDocument VALUES ('import-0', 'import', NULL, NULL)")
                close()
            }

            val database = openDatabase(instrumentation.targetContext, MIGRATED_DATABASE)
            val image = checkNotNull(database.images().find(5))
            val import = checkNotNull(database.imports().observe().first()).toModel()
            database.checkExports(categoryId = 1)
            database.close()
            assertEquals("salon.pdf", image.originName)
            assertEquals("abc", image.originSha256)
            assertEquals(listOf(ImportResult("import-0", null)), import.results)
        }

    /** Tags can be given, and what was read in version 4 is searched again to be divided by scope. */
    @Test
    fun aLibraryOfTheFourthVersionReceivesTheTagsAndANewIndex() =
        runTest {
            helper.createDatabase(4).apply {
                execSQL(
                    "INSERT INTO Category VALUES " +
                        "(1, 'Livre', 'livre', 'BOOK', 'PAGES', 2, '', 50, 'MAXIMUM', 1, 0, 2)",
                )
                execSQL("INSERT INTO Counter VALUES (1, 'livre', 'livres', 1)")
                execSQL(
                    "INSERT INTO Document VALUES (4, 1, 1, 'Salon', 1796477550000, 'Europe/Paris', 'SCAN', 'Salon')",
                )
                execSQL("INSERT INTO Part VALUES (6, 4, 1)")
                execSQL(
                    "INSERT INTO ScanImage VALUES (5, 6, 1, 'a.jpg', 2100, 2970, 'SCAN', 'DONE', 0, 1, 0, 0, " +
                        "NULL, NULL, NULL)",
                )
                execSQL("INSERT INTO OcrResult VALUES (5, 'Salon', 'test', 1796477550000)")
                execSQL("INSERT INTO SearchEntry VALUES (1, 4, 6, 'livre-001 salon')")
                execSQL("INSERT INTO SearchIndex(SearchIndex) VALUES('rebuild')")
                close()
            }

            val database = openDatabase(instrumentation.targetContext, MIGRATED_DATABASE)
            val before = database.search().observeMatches("\"salon*\"", SearchScope.EVERYTHING).first()
            val tasks = RoomOcrTaskStore(database, RulesProvider(database, FakeSettings()))
            val task = tasks.next()
            tasks.extract(imageId = 5)
            val after = database.search().observeMatches("\"salon*\"", SearchScope.TEXT).first()
            val tags = RoomTagRepository(database)
            val tag = tags.create("Clients").value()
            tags.assign(setOf(4), tag, isAssigned = true).value()
            val assignments = tags.observeAssignments().first()
            database.close()
            assertEquals(listOf(4L), before)
            assertEquals(OcrTask.Extract(5), task)
            assertEquals(listOf(4L), after)
            assertEquals(mapOf(4L to setOf(tag)), assignments)
        }

    /** The provided prompt is there, and the new tables accept a choice of the user. */
    private suspend fun IScanDatabase.checkExports(categoryId: Long) {
        val prompts = RoomPromptRepository(this, instrumentation.targetContext)
        val provided = prompts.prompts.first().single()
        assertEquals("Recherche d’entreprises", provided.name)
        assertEquals(provided.originalText, provided.text)
        val mine = prompts.create("Le mien", "Texte").value()
        prompts.setForCategory(categoryId, mine).value()
        assertEquals(PromptDefaults(provided.id, mapOf(categoryId to mine)), prompts.defaults.first())
        val options = PresetOptions(setOf(categoryId), ExportContent.CSV, columns = null, documentsPerLot = 25, mine)
        val presets = RoomExportPresetRepository(this)
        presets.create("Livres", options).value()
        assertEquals(
            options,
            presets.presets
                .first()
                .single()
                .options,
        )
    }

    private suspend fun createLibraryOfTheSecondVersion() {
        helper.createDatabase(2).apply {
            execSQL(
                "INSERT INTO Category VALUES " +
                    "(1, 'Livre', 'livre', 'BOOK', 'PAGES', 2, '', 50, 'MAXIMUM', 1, 0, 2)",
            )
            execSQL("INSERT INTO Counter VALUES (1, 'livre', 'livres', 1)")
            execSQL(
                "INSERT INTO Document VALUES (4, 1, 1, 'Salon', 1796477550000, 'Europe/Paris', 'SCAN', 'Salon')",
            )
            execSQL("INSERT INTO Part VALUES (6, 4, 1)")
            execSQL("INSERT INTO ScanImage VALUES (5, 6, 1, 'a.jpg', 2100, 2970, 'SCAN', 'DONE', 0, 1, 0, 0)")
            execSQL("INSERT INTO OcrResult VALUES (5, 'Salon', 'test', 1796477550000)")
            execSQL("INSERT INTO SearchEntry VALUES (1, 4, 6, 'livre-001 salon')")
            // The helper does not create the triggers that feed the index.
            execSQL("INSERT INTO SearchIndex(SearchIndex) VALUES('rebuild')")
            close()
        }
    }

    /** The migrated tables and index work together: a new text is found, and forgotten with its document. */
    private suspend fun IScanDatabase.readSearchAndDelete(imageId: Long) {
        RoomOcrTaskStore(this, RulesProvider(this, FakeSettings()))
            .saveReading(imageId, recognized("Salon du bois\n01 23 45 67 89"), codes = emptyList())
        assertEquals(listOf(4L), search().observeMatches("\"bois*\"", SearchScope.EVERYTHING).first())

        documents().delete(setOf(4))

        assertEquals(emptyList<Long>(), search().observeMatches("\"bois*\"", SearchScope.EVERYTHING).first())
        assertEquals(emptyList<Long>(), search().observeMatches("\"livre 001*\"", SearchScope.EVERYTHING).first())
    }
}
