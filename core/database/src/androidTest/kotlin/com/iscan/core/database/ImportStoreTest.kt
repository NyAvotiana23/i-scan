package com.iscan.core.database

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iscan.core.database.InterruptibleImageStore.Step
import com.iscan.core.model.DocumentError
import com.iscan.core.model.DocumentSource
import com.iscan.core.model.ImageOrigin
import com.iscan.core.model.ImageUri
import com.iscan.core.model.ImportFailure
import com.iscan.core.model.ImportResult
import com.iscan.core.model.ImportState
import com.iscan.core.model.ImportedImage
import com.iscan.core.model.Outcome
import com.iscan.core.model.StorageError
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.OffsetDateTime

private const val IMPORT = "import"
private const val KEY = "import-0"

/** An import never creates a document twice, by half, or after its end. */
@RunWith(AndroidJUnit4::class)
class ImportStoreTest {
    @get:Rule
    internal val db = DatabaseRule()

    private val date = OffsetDateTime.parse("2025-03-01T10:00:00+02:00")

    private fun images(vararg names: String): List<ImportedImage> =
        db.uris(*names).zip(names.toList()) { uri, name ->
            ImportedImage(uri, ImageOrigin("$name.jpg", date, "digest-$name"))
        }

    private suspend fun create(
        vararg names: String,
        key: String = KEY,
    ) = db.imports.createDocument(IMPORT, key, db.category("carte").id, images(*names))

    private suspend fun results() =
        db.imports
            .observe()
            .first()
            ?.results

    private suspend fun codes() =
        db.documents
            .observeSummaries()
            .first()
            .map { it.code }

    private suspend fun begin() = db.imports.add(IMPORT, "plan").value()

    @Test
    fun theDocumentKeepsItsOriginAndIsNotAnnouncedAsAScan() =
        runTest {
            begin()

            val saved = db.document(create("a", "b").value().documentId)
            db.recovery.resumeAtStartup()

            assertEquals(DocumentSource.IMPORT, saved.source)
            assertEquals(
                listOf(ImageOrigin("a.jpg", date, "digest-a"), ImageOrigin("b.jpg", date, "digest-b")),
                saved.parts.map { it.images.single().origin },
            )
            assertEquals(listOf(ImportResult(KEY, failure = null)), results())
            assertTrue(
                db.recovery.recovered.value
                    .isEmpty(),
            )
            assertEquals(1, db.queue.starts)
        }

    @Test
    fun anImportInterruptedAtAnyStepCreatesItsDocumentOnce() =
        runTest {
            val steps = listOf(Step.BEFORE_PREPARE, Step.PREPARED, Step.PUBLISHED, Step.COMMITTED)
            steps.forEachIndexed { index, step ->
                begin()
                db.store.killAt(step)
                assertTrue(runCatching { create("a", "b", key = "$IMPORT-$index") }.exceptionOrNull() is Killed)
                db.restart()

                // Only the import finishes its own documents: it knows whether the user still wants them.
                db.recovery.resumeAtStartup()
                assertEquals("$step", if (step == Step.COMMITTED) index + 1 else index, codes().size)
                assertTrue(
                    db.recovery.pending.value
                        .isEmpty(),
                )

                val id = create("a", "b", key = "$IMPORT-$index").value().documentId

                assertEquals("$step", index + 1, codes().size)
                assertEquals(listOf(listOf("a"), listOf("b")), db.contentOf(db.document(id)))
                assertEquals(listOf(ImportResult("$IMPORT-$index", failure = null)), results())
                assertTrue(db.filesIn("staging").isEmpty())
                db.imports.close(IMPORT, ImportState.DONE).value()
                db.imports.delete(IMPORT).value()
            }
        }

    @Test
    fun aDocumentDeletedDuringTheImportDoesNotComeBack() =
        runTest {
            begin()
            val id = create("a").value().documentId
            db.documents.delete(setOf(id)).value()
            db.restart()

            create("a")

            assertEquals(emptyList<String>(), codes())
            assertEquals(listOf(ImportResult(KEY, failure = null)), results())
        }

    @Test
    fun aCancelledImportCreatesNothingMore() =
        runTest {
            begin()
            db.store.onStep = { if (it == Step.PREPARED) db.imports.close(IMPORT, ImportState.CANCELLED) }

            assertEquals(Outcome.Failure(DocumentError.NotFound), create("a"))
            db.imports.fail(IMPORT, KEY, ImportFailure("UNREADABLE", null))

            assertEquals(emptyList<String>(), codes())
            assertEquals(emptyList<ImportResult>(), results())
            assertTrue(db.filesIn("staging").isEmpty())
            assertTrue(
                db.recovery.pending.value
                    .isEmpty(),
            )
        }

    @Test
    fun whatACancelledImportLeftIsDeletedAtTheNextStart() =
        runTest {
            begin()
            db.store.killAt(Step.PREPARED)
            runCatching { create("a") }
            db.restart()
            db.imports.close(IMPORT, ImportState.CANCELLED).value()

            db.recovery.resumeAtStartup()

            assertTrue(db.filesIn("staging").isEmpty())
            assertEquals(emptyList<String>(), codes())
        }

    @Test
    fun anUnreadableImageRefusesTheWholeDocument() =
        runTest {
            begin()
            val broken = ImportedImage(ImageUri("file:///missing.jpg"), ImageOrigin("missing.jpg", null, "digest"))

            val result = db.imports.createDocument(IMPORT, KEY, db.category("carte").id, images("a") + broken)

            val expected = DocumentError.Storage(StorageError.UNREADABLE_IMAGE, missingImages = listOf(2))
            assertEquals(Outcome.Failure(expected), result)
            assertEquals(emptyList<String>(), codes())
            assertTrue(db.filesIn("staging").isEmpty())
            assertTrue(
                db.recovery.pending.value
                    .isEmpty(),
            )
        }

    @Test
    fun aFileIsKnownWhileItsDocumentIsInTheLibrary() =
        runTest {
            begin()
            val id = create("a", "b").value().documentId
            db.scan(db.category("carte").id, "c")
            assertEquals(setOf("digest-a", "digest-b"), db.imports.fingerprints())

            db.documents.delete(setOf(id)).value()

            assertEquals(emptySet<String>(), db.imports.fingerprints())
        }

    @Test
    fun onlyOneImportIsKeptUntilItIsForgotten() =
        runTest {
            assertTrue(begin())
            assertEquals(false, db.imports.add("other", "plan").value())

            db.imports.delete(IMPORT).value()
            assertEquals(
                ImportState.RUNNING,
                db.imports
                    .observe()
                    .first()
                    ?.state,
            )

            db.imports.close(IMPORT, ImportState.DONE).value()
            db.imports.close(IMPORT, ImportState.CANCELLED).value()
            assertEquals(
                ImportState.DONE,
                db.imports
                    .observe()
                    .first()
                    ?.state,
            )

            db.imports.delete(IMPORT).value()
            assertNull(db.imports.observe().first())
        }

    @Test
    fun aSuspendedImportWaitsThenGoesOnOrIsCancelled() =
        runTest {
            begin()
            db.imports.close(IMPORT, ImportState.SUSPENDED).value()
            assertEquals(Outcome.Failure(DocumentError.NotFound), create("a"))
            db.imports.delete(IMPORT).value()
            assertEquals(
                ImportState.SUSPENDED,
                db.imports
                    .observe()
                    .first()
                    ?.state,
            )

            db.imports.reopen(IMPORT).value()
            create("a").value()
            assertEquals(1, codes().size)

            db.imports.close(IMPORT, ImportState.SUSPENDED).value()
            db.imports.close(IMPORT, ImportState.CANCELLED).value()
            db.imports.reopen(IMPORT).value()
            assertEquals(
                ImportState.CANCELLED,
                db.imports
                    .observe()
                    .first()
                    ?.state,
            )
        }

    @Test
    fun attemptsAreCountedPerDocumentAcrossRestarts() =
        runTest {
            begin()
            assertEquals(1, db.imports.startDocument(IMPORT, KEY))
            db.restart()
            assertEquals(2, db.imports.startDocument(IMPORT, KEY))
            assertEquals(1, db.imports.startDocument(IMPORT, "import-1"))
            db.imports.resetAttempts(IMPORT)
            assertEquals(1, db.imports.startDocument(IMPORT, "import-1"))
        }
}
