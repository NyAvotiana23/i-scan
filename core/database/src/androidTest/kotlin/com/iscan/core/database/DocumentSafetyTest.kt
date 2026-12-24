package com.iscan.core.database

import androidx.room3.executeSQL
import androidx.room3.useWriterConnection
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iscan.core.database.InterruptibleImageStore.Step
import com.iscan.core.model.BatchId
import com.iscan.core.model.DocumentError
import com.iscan.core.model.ImageUri
import com.iscan.core.model.Outcome
import com.iscan.core.model.StorageError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Interruptions, failures and concurrency. */
@RunWith(AndroidJUnit4::class)
class DocumentSafetyTest {
    @get:Rule
    internal val db = DatabaseRule()

    @Test
    fun aSessionSurvivesTheEndOfTheProcessAtAnyStep() =
        runTest {
            val book = db.category("livre").id
            val steps = listOf(Step.PREPARED, Step.PUBLISHED, Step.COMMITTED, Step.OLD_FILES_DELETED)

            steps.forEachIndexed { index, step ->
                db.store.killAt(step)
                assertTrue(
                    runCatching { db.documents.create(book, db.uris("a", "b", "c")) }.exceptionOrNull() is Killed,
                )
                db.deleteSources()
                db.restart()

                db.recovery.resumeAtStartup()
                db.restart()
                db.recovery.resumeAtStartup()

                val all = db.documents.observeSummaries().first()
                assertEquals("$step", index + 1, all.size)
                assertEquals("$step", "livre-%03d".format(index + 1), all.first().code)
                assertEquals(listOf(listOf("a"), listOf("b"), listOf("c")), db.contentOf(db.document(all.first().id)))
                assertTrue(db.filesIn("staging").isEmpty())
            }
        }

    @Test
    fun aRecoveredScanIsAnnouncedUntilItIsDismissed() =
        runTest {
            db.store.killAt(Step.PREPARED)
            runCatching { db.documents.create(db.category("carte").id, db.uris("a")) }
            db.restart()
            db.recovery.resumeAtStartup()

            // The application stops before the user sees the message.
            db.restart()
            db.recovery.resumeAtStartup()

            val id =
                db.documents
                    .observeSummaries()
                    .first()
                    .single()
                    .id
            assertEquals(
                listOf(id),
                db.recovery.recovered.value
                    .map { it.documentId },
            )
            db.recovery.dismissRecovered()
            assertTrue(
                db.recovery.recovered.value
                    .isEmpty(),
            )
            db.restart()
            db.recovery.resumeAtStartup()
            assertTrue(
                db.recovery.recovered.value
                    .isEmpty(),
            )
        }

    /** The process dies after the commit: the old image is no longer mentioned, the new one is. */
    @Test
    fun replacingAFaceSurvivesAnInterruptionBeforeTheOldFileIsDeleted() =
        runTest {
            val card = db.scan(db.category("carte").id, "old")
            db.store.killAt(Step.COMMITTED)
            runCatching { db.documents.replacePart(card.parts.single().id, db.uris("new").single()) }
            db.restart()

            db.recovery.resumeAtStartup()

            assertEquals(listOf(listOf("new")), db.contentOf(db.document(card.id)))
            assertEquals(1, db.imageFiles().size)
            assertEquals(1, db.filesIn("quarantine").size)
        }

    @Test
    fun aDatabaseFailureKeepsTheImagesForAnotherTry() =
        runTest {
            val card = db.category("carte").id
            val batch = BatchId("batch")
            sql("CREATE TRIGGER failure BEFORE INSERT ON ScanImage BEGIN SELECT RAISE(ABORT, 'test'); END")

            val result = db.documents.create(card, db.uris("a", "b"), batchId = batch)

            assertEquals(Outcome.Failure(DocumentError.Storage(StorageError.WRITE_FAILED, batch)), result)
            assertEquals(
                listOf(batch),
                db.recovery.pending.value
                    .map { it.batchId },
            )
            assertTrue(
                db.documents
                    .observeSummaries()
                    .first()
                    .isEmpty(),
            )

            sql("DROP TRIGGER failure")
            db.deleteSources()
            db.recovery.retry(batch)

            assertTrue(
                db.recovery.pending.value
                    .isEmpty(),
            )
            val saved =
                db.document(
                    db.recovery.recovered.value
                        .single()
                        .documentId,
                )
            assertEquals("carte-001", saved.code)
            assertEquals(listOf(listOf("a"), listOf("b")), db.contentOf(saved))
        }

    @Test
    fun aFailedReplacementOrDeletionLeavesTheDocumentIntact() =
        runTest {
            val card = db.scan(db.category("carte").id, "a")
            sql("CREATE TRIGGER failure BEFORE INSERT ON SavedBatch BEGIN SELECT RAISE(ABORT, 'test'); END")
            sql("CREATE TRIGGER failure2 BEFORE DELETE ON Document BEGIN SELECT RAISE(ABORT, 'test'); END")

            val replaced = db.documents.replacePart(card.parts.single().id, db.uris("new").single())
            val deleted = db.documents.delete(setOf(card.id))

            assertTrue((replaced as Outcome.Failure).error is DocumentError.Storage)
            assertEquals(Outcome.Failure(DocumentError.Storage(StorageError.WRITE_FAILED)), deleted)
            assertEquals(listOf(listOf("a")), db.contentOf(db.document(card.id)))
        }

    @Test
    fun aBatchThatAlwaysStopsTheApplicationEndsUpWaitingForTheUser() =
        runTest {
            db.store.killAt(Step.PREPARED)
            runCatching { db.documents.create(db.category("carte").id, db.uris("a")) }
            repeat(3) {
                db.restart()
                db.store.killAt(Step.BEFORE_PREPARE)
                assertTrue(runCatching { db.recovery.resumeAtStartup() }.exceptionOrNull() is Killed)
            }
            db.restart()

            db.recovery.resumeAtStartup()

            val pending =
                db.recovery.pending.value
                    .single()
            assertEquals(DocumentError.Storage(StorageError.INTERRUPTED, pending.batchId), pending.cause)
            db.recovery.discard(pending.batchId)
            assertTrue(
                db.recovery.pending.value
                    .isEmpty(),
            )
            assertTrue(db.filesIn("staging").isEmpty())
        }

    @Test
    fun theSameBatchIsNeverSavedTwice() =
        runTest {
            val card = db.category("carte").id
            val batch = BatchId("same")

            val first = db.documents.create(card, db.uris("a"), batchId = batch).value()
            val second = db.documents.create(card, db.uris("a"), batchId = batch).value()

            assertEquals(first, second)
            db.recovery.resumeAtStartup()
            assertTrue(
                "Already told",
                db.recovery.recovered.value
                    .isEmpty(),
            )
            assertEquals(
                1,
                db.documents
                    .observeSummaries()
                    .first()
                    .size,
            )

            val part =
                db
                    .document(first.documentId)
                    .parts
                    .single()
                    .id
            val added = BatchId("added")
            repeat(2) { db.documents.addImage(part, db.uris("b").single(), batchId = added).value() }
            assertEquals(listOf(listOf("a", "b")), db.contentOf(db.document(first.documentId)))
        }

    @Test
    fun unreadableImagesAreReportedAndTheOthersSaved() =
        runTest {
            val good = db.uris("a", "b")
            val images = listOf(good[0], ImageUri("file:///missing.jpg"), good[1])

            val saved = db.documents.create(db.category("livre").id, images).value()

            assertEquals(listOf(2), saved.missingImages)
            assertEquals(listOf(listOf("a"), listOf("b")), db.contentOf(db.document(saved.documentId)))
        }

    @Test
    fun cleaningDuringASaveTouchesNothing() =
        runBlocking {
            val prepared = CompletableDeferred<Unit>()
            val cleaned = CompletableDeferred<Unit>()
            db.store.onStep = {
                if (it == Step.PREPARED) {
                    prepared.complete(Unit)
                    cleaned.await()
                }
            }
            val card = db.category("carte").id
            val scan = async(Dispatchers.Default) { db.documents.create(card, db.uris("a", "b")).value() }
            prepared.await()

            db.recovery.resumeAtStartup()
            cleaned.complete(Unit)

            assertEquals(listOf(listOf("a"), listOf("b")), db.contentOf(db.document(scan.await().documentId)))
            assertEquals(
                1,
                db.documents
                    .observeSummaries()
                    .first()
                    .size,
            )
            assertTrue(
                db.recovery.recovered.value
                    .isEmpty(),
            )
        }

    @Test
    fun simultaneousScansAndMovesNeverShareANumber() =
        runBlocking {
            val card = db.category("carte").id
            val book = db.category("livre").id
            val images = db.uris("a")
            val books = List(20) { db.scan(book, "p").id }

            withContext(Dispatchers.IO) {
                val scans = List(20) { async { db.documents.create(card, images).value() } }
                val moves = books.map { async { db.documents.changeCategory(setOf(it), card).value() } }
                (scans + moves).awaitAll()
            }

            val codes =
                db.documents
                    .observeSummaries(card)
                    .first()
                    .map { it.code }
            assertEquals((1..40).map { "carte-%03d".format(it) }, codes.sorted())
        }

    /** With 1,000 documents, reading a whole table for each of them would freeze the list. */
    @Test
    fun theListFindsPartsAndImagesByIndex() =
        runTest {
            val steps = mutableListOf<String>()
            db.database.useWriterConnection { connection ->
                connection.usePrepared("EXPLAIN QUERY PLAN $SELECT_SUMMARIES") { statement ->
                    while (statement.step()) steps += statement.getText(3)
                }
            }

            assertTrue("$steps", steps.any { it.startsWith("SEARCH Part") })
            assertTrue("$steps", steps.none { it.startsWith("SCAN Part") || it.startsWith("SCAN ScanImage") })
        }

    private suspend fun sql(statement: String) = db.database.useWriterConnection { it.executeSQL(statement) }
}
