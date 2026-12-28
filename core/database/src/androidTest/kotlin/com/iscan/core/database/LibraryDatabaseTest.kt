package com.iscan.core.database

import androidx.room3.testing.MigrationTestHelper
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.iscan.core.model.BackupError
import com.iscan.core.model.CustomFieldDefinition
import com.iscan.core.model.FieldRef
import com.iscan.core.model.ImportState
import com.iscan.core.model.Outcome
import com.iscan.core.model.SearchScope
import com.iscan.core.model.errorOrNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The database of a backup: an exact copy, and a file of unknown origin that must never harm the current one. */
@RunWith(AndroidJUnit4::class)
class LibraryDatabaseTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val folder = File(instrumentation.targetContext.cacheDir, "library-test")
    private val copy = File(folder, "copy.db")

    @get:Rule(order = 0)
    internal val db = DatabaseRule()

    @get:Rule(order = 1)
    val helper = MigrationTestHelper(instrumentation, copy, BundledSQLiteDriver(), IScanDatabase::class)

    @Before
    fun createFolder() {
        folder.deleteRecursively()
        folder.mkdirs()
    }

    @After
    fun deleteFolder() {
        folder.deleteRecursively()
    }

    /** Corrections, personal fields, a book, a deleted document whose number must not come back, and an import. */
    private suspend fun fillLibrary() {
        val category = db.category("carte").id
        val field =
            db.reading.fields
                .create("Stand", CustomFieldDefinition.Keywords(listOf("Stand")))
                .value()
        val card = db.scan(category, "a", "b")
        db.reading.read(card, "Boulangerie Martln\n01 23 45 67 89\nStand B12", "Verso")
        val corrected = "Boulangerie Martin\n01 23 45 67 89\nStand B12"
        db.reading.contents
            .correctText(
                card.parts
                    .first()
                    .images
                    .first()
                    .id,
                corrected,
            ).value()
        db.reading.values
            .addValue(card.id, null, FieldRef.Custom(field), "C3")
            .value()
        db.reading.values
            .removeValue(card.id, db.reading.firstId(card.id, PHONE))
            .value()
        val book = db.scan(db.category("livre").id, "c", "d", "e")
        db.reading.read(book, "Salon", "Exposants", "Plan")
        db.reading.contents
            .setLabel(book.id, "Salon 2026")
            .value()
        db.documents.delete(setOf(db.scan(category, "f").id)).value()
        db.database.imports().insert(ImportBatchEntity("import", ImportState.RUNNING, "plan"))
    }

    private fun <T> onFile(
        file: File,
        block: (SQLiteConnection) -> T,
    ): T = BundledSQLiteDriver().open(file.path).use(block)

    private fun change(sql: String) = onFile(copy) { it.execSQL(sql) }

    /** Every row of every table, except the import, which is not restored. */
    private fun dump(file: File): Map<String, List<String>> =
        onFile(file) { connection ->
            connection
                .rows("SELECT name FROM sqlite_master WHERE type = 'table' ORDER BY name")
                .map { "${it.single()}" }
                .filterNot { it.startsWith("SearchIndex_") || it.startsWith("Import") }
                .associateWith { table -> connection.rows("SELECT * FROM `$table`").map { "$it" }.sorted() }
        }

    private fun SQLiteConnection.rows(sql: String): List<List<String?>> =
        prepare(sql).use { row ->
            buildList {
                while (row.step()) add(List(row.getColumnCount()) { if (row.isNull(it)) null else row.getText(it) })
            }
        }

    private suspend fun adopt(version: Int = IScanDatabase.VERSION) = db.library.adopt(copy, version)

    @Test
    fun theCopyHoldsTheWholeLibrary() =
        runTest {
            fillLibrary()
            val live = File(folder, "live.db")
            db.library.copyTo(live)

            val saved = db.library.copyTo(copy).value()
            val adopted = adopt().value()

            assertEquals(2, adopted.documentCount)
            assertEquals(db.imageFiles().map { it.name }.toSet(), adopted.imageNames)
            assertEquals(saved, adopted)
            val before = dump(live)
            assertTrue("${before.keys}", before.getValue("Correction").isNotEmpty() && "Counter" in before)
            assertEquals(before, dump(copy))
            assertEquals(listOf(listOf("0")), onFile(copy) { it.rows("SELECT COUNT(*) FROM ImportBatch") })
            // The current library did not change either.
            val after = File(folder, "after.db").also { db.library.copyTo(it) }
            assertEquals(before, dump(after))
        }

    @Test
    fun anAdoptedDatabaseCanBeOpenedSearchedAndCompleted() =
        runTest {
            fillLibrary()
            db.library.copyTo(copy)
            adopt().value()

            val restored = openDatabase(instrumentation.targetContext, copy.path)
            try {
                val rules = RulesProvider(restored, db.settings)
                val fixture = ReadingFixture(restored, rules, db.queue, db.documents)
                assertEquals(
                    1,
                    restored
                        .search()
                        .observeMatches("\"martin*\"", SearchScope.EVERYTHING)
                        .first()
                        .size,
                )
                assertEquals(3, restored.counters().next(db.category("carte").id))
                assertEquals(listOf("C3", "B12").sorted(), fixture.shown(1, FieldRef.Custom(1)).sorted())
            } finally {
                restored.close()
            }
        }

    @Test
    fun everyOlderVersionIsBroughtToTheCurrentOne() =
        runTest {
            (1 until IScanDatabase.VERSION).forEach { version ->
                listOf("", "-journal", "-wal", "-shm").forEach { File(copy.path + it).delete() }
                helper.createDatabase(version).apply {
                    execSQL(
                        "INSERT INTO Category VALUES " +
                            "(1, 'Livre', 'livre', 'BOOK', 'PAGES', 2, '', 50, 'MAXIMUM', 1, 0, 2)",
                    )
                    execSQL("INSERT INTO Counter VALUES (1, 'livre', 'livres', 7)")
                    val label = if (version == 1) "" else ", NULL"
                    execSQL("INSERT INTO Document VALUES (4, 1, 7, NULL, 1796477550000, 'Europe/Paris', 'SCAN'$label)")
                    close()
                }

                assertEquals(1, adopt(version).value().documentCount)
                assertEquals(
                    listOf(listOf("${IScanDatabase.VERSION}")),
                    onFile(copy) { it.rows("PRAGMA user_version") },
                )
            }
        }

    @Test
    fun aHostileDatabaseIsRefused() =
        runTest {
            fillLibrary()
            val attacks =
                listOf(
                    "DROP TABLE Prompt",
                    "DROP INDEX index_Counter_prefix",
                    "ALTER TABLE Document ADD COLUMN extra TEXT",
                    "CREATE TRIGGER evil AFTER INSERT ON Document BEGIN DELETE FROM Document; END",
                    "CREATE VIEW evil AS SELECT * FROM Document",
                    "UPDATE ScanImage SET ocrStatus = 'EVIL'",
                    "UPDATE Category SET quality = 'EVIL'",
                    "UPDATE Document SET zoneId = 'Nowhere/Evil'",
                    "UPDATE Counter SET folder = '../evil' WHERE folder = 'livres'",
                    "UPDATE ScanImage SET partId = 9999",
                    "UPDATE room_master_table SET identity_hash = 'evil'",
                    "PRAGMA user_version = 0",
                    "PRAGMA user_version = 1",
                )
            attacks.forEach { attack ->
                copy.delete()
                db.library.copyTo(copy).value()
                change("PRAGMA foreign_keys = OFF")
                change(attack)
                assertEquals(attack, BackupError.DAMAGED, adopt().errorOrNull())
            }
            assertEquals(
                2,
                db.library
                    .copyTo(File(folder, "after.db"))
                    .value()
                    .documentCount,
            )
        }

    @Test
    fun aLaterVersionIsRefusedForWhatItIs() =
        runTest {
            db.library.copyTo(copy)
            change("PRAGMA user_version = ${IScanDatabase.VERSION + 1}")

            assertEquals(Outcome.Failure(BackupError.TOO_RECENT), adopt(IScanDatabase.VERSION + 1))
        }

    @Test
    fun aDamagedFileIsRefused() =
        runTest {
            fillLibrary()
            copy.writeText("not a database".repeat(1_000))
            assertEquals(BackupError.DAMAGED, adopt().errorOrNull())

            copy.delete()
            db.library.copyTo(copy)
            val bytes = copy.readBytes()
            // Everything after the first pages is lost.
            (8_192 until bytes.size).forEach { bytes[it] = 0x55 }
            copy.writeBytes(bytes)
            assertEquals(BackupError.DAMAGED, adopt().errorOrNull())
        }
}
