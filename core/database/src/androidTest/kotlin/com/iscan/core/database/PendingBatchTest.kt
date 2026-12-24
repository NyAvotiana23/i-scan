package com.iscan.core.database

import androidx.room3.executeSQL
import androidx.room3.useWriterConnection
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.iscan.core.database.InterruptibleImageStore.Step
import com.iscan.core.model.BatchId
import com.iscan.core.model.Document
import com.iscan.core.model.DocumentError
import com.iscan.core.model.Outcome
import com.iscan.core.model.StorageError
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

private const val FAIL_INSERTS =
    "CREATE TRIGGER failure BEFORE INSERT ON ScanImage BEGIN SELECT RAISE(ABORT, 'test'); END"

/** What happens to a batch when its document, or another batch, changes before it is saved. */
@RunWith(AndroidJUnit4::class)
class PendingBatchTest {
    @get:Rule
    internal val db = DatabaseRule()

    @Test
    fun aPendingReplacementNeverOverwritesANewerScan() =
        runTest {
            val card = db.scan(db.category("carte").id, "first")
            val face = card.parts.single().id
            interrupted { db.documents.replacePart(face, db.uris("older").single()) }

            db.documents.replacePart(face, db.uris("newer").single()).value()
            db.recovery.resumeAtStartup()

            assertEquals(listOf(listOf("newer")), db.contentOf(db.document(card.id)))
            assertEquals(emptyList<Any>(), db.recovery.pending.value)
            assertEquals(emptyList<Any>(), db.recovery.recovered.value)
            assertTrue(db.filesIn("staging").isEmpty())
        }

    @Test
    fun anImageIsAddedAfterThePendingReplacement() =
        runTest {
            val card = db.scan(db.category("carte").id, "first")
            val face = card.parts.single().id
            interrupted { db.documents.replacePart(face, db.uris("new").single()) }

            db.documents.addImage(face, db.uris("more").single()).value()

            assertEquals(listOf(listOf("new", "more")), db.contentOf(db.document(card.id)))
        }

    @Test
    fun theSessionsOfABookKeepTheirOrder() =
        runTest {
            val book = db.scan(db.category("livre").id, "a")
            interrupted { db.documents.addParts(book.id, db.uris("b")) }

            db.documents.addParts(book.id, db.uris("c")).value()

            assertEquals(listOf(listOf("a"), listOf("b"), listOf("c")), db.contentOf(db.document(book.id)))
        }

    @Test
    fun aSessionWaitsForTheOneBeforeIt() =
        runTest {
            val book = db.scan(db.category("livre").id, "a")
            sql(FAIL_INSERTS)
            db.documents.addParts(book.id, db.uris("b"))

            val second = db.documents.addParts(book.id, db.uris("c"))

            val error = (second as Outcome.Failure).error as DocumentError.Storage
            assertEquals(StorageError.WAITING_FOR_EARLIER, error.cause)
            assertEquals(2, db.recovery.pending.value.size)
            sql("DROP TRIGGER failure")
            db.restart()
            db.recovery.resumeAtStartup()
            assertEquals(listOf(listOf("a"), listOf("b"), listOf("c")), db.contentOf(db.document(book.id)))
        }

    @Test
    fun tryingAgainAlsoSavesTheOlderSessionThatStoppedTheApplication() =
        runTest {
            val book = db.scan(db.category("livre").id, "a")
            interrupted { db.documents.addParts(book.id, db.uris("b")) }
            val older =
                db.store
                    .stagedBatches()
                    .single()
                    .id
            db.store.setAttempts(older, 3)
            val batch = BatchId("newer")
            val error = DocumentError.Storage(StorageError.WAITING_FOR_EARLIER, batch)
            assertEquals(Outcome.Failure(error), db.documents.addParts(book.id, db.uris("c"), batchId = batch))

            db.documents.addParts(book.id, db.uris("c"), batchId = batch).value()

            assertEquals(listOf(listOf("a"), listOf("b"), listOf("c")), db.contentOf(db.document(book.id)))
            assertEquals(emptyList<Any>(), db.recovery.pending.value)
        }

    @Test
    fun triesOnlyTheChosenScanAgain() =
        runTest {
            val card = db.category("carte").id
            sql(FAIL_INSERTS)
            val (first, second) = listOf(BatchId("first"), BatchId("second"))
            db.documents.create(card, db.uris("a"), batchId = first)
            db.documents.create(card, db.uris("b"), batchId = second)
            sql("DROP TRIGGER failure")

            db.recovery.retry(second)

            assertEquals(
                listOf(first),
                db.recovery.pending.value
                    .map { it.batchId },
            )
            assertEquals(1, db.recovery.recovered.value.size)
        }

    @Test
    fun aRefusedBatchWaitsWithItsReason() =
        runTest {
            val book = db.scan(db.category("livre").id, "a")
            interrupted { db.documents.addParts(book.id, db.uris("b")) }
            db.documents.delete(setOf(book.id)).value()

            db.recovery.resumeAtStartup()

            val pending =
                db.recovery.pending.value
                    .single()
            assertEquals(DocumentError.NotFound, pending.cause)
            // Its published image leaves at once, without waiting for a cleaning.
            db.recovery.discard(pending.batchId)
            assertTrue(db.imageFiles().isEmpty())
            assertTrue(db.filesIn("staging").isEmpty())
            assertEquals(emptyList<Any>(), db.recovery.pending.value)
        }

    @Test
    fun aBatchFollowsADocumentMovedToAnotherCategory() =
        runTest {
            val book = db.scan(db.category("livre").id, "a")
            interrupted { db.documents.addParts(book.id, db.uris("b")) }
            db.documents.changeCategory(setOf(book.id), db.category("flyer").id).value()

            db.recovery.resumeAtStartup()

            val moved: Document = db.document(book.id)
            assertEquals("flyer-001", moved.code)
            assertEquals(listOf(listOf("a"), listOf("b")), db.contentOf(moved))
        }

    @Test
    fun aDamagedDescriptionIsReportedAndStopsNothing() =
        runTest {
            val card = db.category("carte").id
            interrupted { db.documents.create(card, db.uris("a")) }
            val damaged =
                db.store
                    .stagedBatches()
                    .single()
                    .id
            interrupted { db.documents.create(card, db.uris("b")) }
            val files = InstrumentationRegistry.getInstrumentation().targetContext.filesDir
            File(files, "staging/${damaged.value}/manifest.json").writeText("{")

            db.recovery.resumeAtStartup()

            assertEquals(
                1,
                db.documents
                    .observeSummaries()
                    .first()
                    .size,
            )
            val pending =
                db.recovery.pending.value
                    .single()
            assertEquals(damaged, pending.batchId)
            assertEquals(DocumentError.Storage(StorageError.UNREADABLE_IMAGE, damaged), pending.cause)
            db.recovery.discard(damaged)
            assertTrue(db.filesIn("staging").isEmpty())
        }

    @Test
    fun anOrdinaryFailureIsNotAnInterruption() =
        runTest {
            sql(FAIL_INSERTS)
            db.documents.create(db.category("carte").id, db.uris("a"))
            repeat(4) { db.recovery.resumeAtStartup() }
            sql("DROP TRIGGER failure")

            db.recovery.resumeAtStartup()

            assertEquals(1, db.recovery.recovered.value.size)
        }

    /** Stops the application once the images are ready, then starts it again. */
    private suspend fun interrupted(save: suspend () -> Unit) {
        db.store.killAt(Step.PREPARED)
        assertTrue(runCatching { save() }.exceptionOrNull() is Killed)
        db.restart()
    }

    private suspend fun sql(statement: String) = db.database.useWriterConnection { it.executeSQL(statement) }
}
