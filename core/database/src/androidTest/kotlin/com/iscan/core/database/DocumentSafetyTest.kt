package com.iscan.core.database

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iscan.core.model.DocumentError
import com.iscan.core.model.Outcome
import com.iscan.core.model.StorageError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.Duration.Companion.seconds

/** Concurrency, interruptions and volume. */
@RunWith(AndroidJUnit4::class)
class DocumentSafetyTest {
    @get:Rule
    internal val db = DatabaseRule()

    @Test
    fun simultaneousScansAndMovesNeverShareANumber() =
        runBlocking {
            val card = db.category("carte").id
            val book = db.category("livre").id
            val books = List(20) { db.scan(book, "p").id }

            withContext(Dispatchers.IO) {
                val scans = List(20) { async { db.documents.create(card, uris("a")).value() } }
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

    @Test
    fun aFailureAfterTheCopyLeavesNothingAndUsesNoNumber() =
        runTest {
            val card = db.category("carte").id
            db.store.afterPublish = { error("Interrupted") }

            val failure = runCatching { db.documents.create(card, uris("a")) }.exceptionOrNull()

            assertTrue(failure is IllegalStateException)
            assertTrue(db.store.publishedFiles.isEmpty())
            db.store.afterPublish = {}
            assertEquals("carte-001", db.scan(card, "a").code)
        }

    @Test
    fun aRefusedCopyIsExplained() =
        runTest {
            db.store.stageError = StorageError.NOT_ENOUGH_SPACE

            val result = db.documents.create(db.category("carte").id, uris("a"))

            assertEquals(Outcome.Failure(DocumentError.Storage(StorageError.NOT_ENOUGH_SPACE)), result)
            assertTrue(
                db.documents
                    .observeSummaries()
                    .first()
                    .isEmpty(),
            )
        }

    @Test
    fun theStartupCleaningRemovesWhatAKilledApplicationLeft() =
        runTest {
            val saved = db.scan(db.category("carte").id, "a", "b")
            // Killed while copying, then killed between the move and the transaction.
            db.store.stage(uris("staged"))
            db.store.imageFile("lost").writeText("lost")
            db.restart()

            db.transaction.removeOrphanFiles()

            assertTrue(db.store.stagedFiles.isEmpty())
            assertEquals(2, db.store.publishedFiles.size)
            assertEquals(listOf(listOf("a"), listOf("b")), db.contentOf(db.document(saved.id)))
        }

    @Test
    fun listsAThousandDocumentsQuickly() =
        runBlocking {
            val card = db.category("carte").id
            repeat(1_000) { db.documents.create(card, uris("recto", "verso")).value() }

            // Generous limit: it catches a query that reads every table for each document, not a slow emulator.
            val all = withTimeout(5.seconds) { db.documents.observeSummaries().first() }

            assertEquals(1_000, all.size)
            assertEquals("carte-1000", all.first().code)
        }
}
