package com.iscan.core.database

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iscan.core.model.OcrStatus
import com.iscan.core.model.OcrTask
import com.iscan.core.model.StoredImage
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The queue in the database, interruptions included. */
@RunWith(AndroidJUnit4::class)
class OcrTaskStoreTest {
    @get:Rule
    internal val db = DatabaseRule()
    private val tasks get() = db.reading.tasks

    @Test
    fun aNewCardDoesNotWaitForAWholeBook() =
        runTest {
            val book = db.scan(db.category("livre").id, "p1", "p2", "p3")
            assertEquals(
                book.parts
                    .first()
                    .images
                    .single()
                    .id,
                tasks.next()?.imageId,
            )
            val card = db.scan(db.category("carte").id, "a", "b")

            val next = List(4) { tasks.next()?.imageId }

            assertEquals((card.parts + book.parts.drop(1)).map { it.images.single().id }, next)
            assertNull(tasks.next())
            assertTrue(db.queue.starts >= 2)
        }

    @Test
    fun aKilledApplicationResumesThenGivesUpOnAnImageThatStopsIt() =
        runTest {
            val card = db.scan(db.category("carte").id, "a")
            repeat(3) {
                assertTrue(tasks.next() is OcrTask.Read)
                assertEquals(OcrStatus.RUNNING, db.document(card.id).ocrStatus)
                db.restart()
                tasks.recover()
            }

            assertNull(tasks.next())
            assertEquals(OcrStatus.ERROR, db.document(card.id).ocrStatus)
            db.reading.contents.rerunOcr(
                setOf(
                    card.parts
                        .single()
                        .images
                        .single()
                        .id,
                ),
            )
            assertTrue(tasks.next() is OcrTask.Read)
        }

    @Test
    fun aFailedImageComesBackAfterTheOthersAndAStoppedOneIsNotCounted() =
        runTest {
            val card = db.scan(db.category("carte").id, "a", "b")
            val (first, second) = card.parts.map { it.images.single().id }

            tasks.next()
            tasks.fail(first)
            assertEquals(second, tasks.next()?.imageId)
            tasks.release(second)
            assertEquals(second, tasks.next()?.imageId)
            db.reading.read(second, "")
            tasks.saveReduction(second, image = null)
            repeat(2) {
                assertEquals(first, tasks.next()?.imageId)
                tasks.fail(first)
            }

            assertNull(tasks.next())
            assertEquals(OcrStatus.ERROR, db.document(card.id).ocrStatus)
        }

    @Test
    fun theReductionFollowsTheReadingEvenAfterAnInterruption() =
        runTest {
            val card = db.scan(db.category("carte").id, "a")
            val id =
                card.parts
                    .single()
                    .images
                    .single()
                    .id
            tasks.next()
            db.reading.read(id, "Alpha")
            db.restart()

            val task = tasks.next() as OcrTask.Reduce
            tasks.saveReduction(id, StoredImage(task.fileName, widthPx = 10, heightPx = 5))

            assertNull(tasks.next())
            val image =
                db
                    .document(card.id)
                    .parts
                    .single()
                    .images
                    .single()
            assertEquals(10 to 5, image.widthPx to image.heightPx)
            assertEquals(OcrStatus.DONE, image.ocrStatus)
        }

    @Test
    fun aReadingThatEndsAfterTheImageIsGoneIsIgnored() =
        runTest {
            val card = db.scan(db.category("carte").id, "a")
            val id = checkNotNull(tasks.next()).imageId
            db.documents.delete(setOf(card.id)).value()

            db.reading.read(id, "Alpha")

            assertNull(tasks.next())
        }
}
