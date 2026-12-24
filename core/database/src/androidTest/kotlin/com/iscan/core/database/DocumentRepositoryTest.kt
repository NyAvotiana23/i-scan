package com.iscan.core.database

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iscan.core.model.DocumentError
import com.iscan.core.model.DocumentSource
import com.iscan.core.model.OcrStatus
import com.iscan.core.model.Organization
import com.iscan.core.model.Outcome
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZoneId
import java.util.TimeZone

@RunWith(AndroidJUnit4::class)
class DocumentRepositoryTest {
    @get:Rule
    internal val db = DatabaseRule()

    @Test
    fun createsOneFacePerImage() =
        runTest {
            val card = db.scan(db.category("carte").id, "recto", "verso")

            assertEquals("carte-001", card.code)
            assertEquals(listOf(listOf("recto"), listOf("verso")), db.contentOf(card))
            assertEquals(listOf(1, 2), card.parts.map { it.position })
            assertEquals(OcrStatus.PENDING, card.ocrStatus)
            assertEquals(0, card.scanLimit)
        }

    @Test
    fun showsTheFaceNamesOfTheCategory() =
        runTest {
            val card = db.category("carte")
            db.categories.update(card.id, card.settings.copy(faceNames = listOf("Recto"))).value()

            assertEquals(listOf("Recto", null), db.scan(card.id, "a", "b").parts.map { it.name })
        }

    @Test
    fun neverExceedsTheFaceLimit() =
        runTest {
            val category = db.category("carte").id
            val card = db.scan(category, "a", "b")

            val created = db.documents.create(category, db.uris("a", "b", "c"))
            val added = db.documents.addParts(card.id, db.uris("c"))

            assertEquals(Outcome.Failure(DocumentError.FaceLimitExceeded(2, emptyList())), created)
            val error = (added as Outcome.Failure).error as DocumentError.FaceLimitExceeded
            assertEquals(listOf("carte-001"), error.documents.map { it.code })
            assertEquals(listOf(listOf("a"), listOf("b")), db.contentOf(db.document(card.id)))
            assertEquals("carte-002", db.scan(category, "a").code)
        }

    @Test
    fun savesABookSessionBySession() =
        runTest {
            val book = db.scan(db.category("livre").id, *Array(20) { "p${it + 1}" })
            db.restart()

            db.documents.addParts(book.id, db.uris("p21", "p22")).value()

            val saved = db.document(book.id)
            assertEquals((1..22).toList(), saved.parts.map { it.position })
            assertEquals((1..22).map { listOf("p$it") }, db.contentOf(saved))
        }

    @Test
    fun addsAndReplacesTheImagesOfAFace() =
        runTest {
            val face = db.scan(db.category("flyer").id, "a", "b")
            val first = face.parts.first().id

            db.documents.addImage(first, db.uris("a2").single()).value()
            assertEquals(listOf(listOf("a", "a2"), listOf("b")), db.contentOf(db.document(face.id)))

            db.documents.replacePart(first, db.uris("new").single()).value()
            assertEquals(listOf(listOf("new"), listOf("b")), db.contentOf(db.document(face.id)))
            assertEquals(
                first,
                db
                    .document(face.id)
                    .parts
                    .first()
                    .id,
            )
            assertEquals(2, db.imageFiles().size)
        }

    @Test
    fun aFaceScannedAgainInAnImportedDocumentIsAScan() =
        runTest {
            val flyer = db.category("flyer").id
            val id =
                db.documents
                    .create(flyer, db.uris("a", "b"), DocumentSource.IMPORT)
                    .value()
                    .documentId

            db.documents
                .replacePart(
                    db
                        .document(id)
                        .parts
                        .first()
                        .id,
                    db.uris("new").single(),
                ).value()

            val saved = db.document(id)
            assertEquals(DocumentSource.IMPORT, saved.source)
            assertEquals(
                listOf(DocumentSource.SCAN, DocumentSource.IMPORT),
                saved.parts.map { it.images.single().source },
            )
        }

    @Test
    fun reordersAndDeletesPages() =
        runTest {
            val book = db.scan(db.category("livre").id, "a", "b", "c")
            val (a, b, c) = book.parts.map { it.id }

            db.documents.reorderParts(book.id, listOf(c, a, b)).value()
            db.documents.deletePart(a).value()

            val saved = db.document(book.id)
            assertEquals(listOf(listOf("c"), listOf("b")), db.contentOf(saved))
            assertEquals(listOf(1, 2), saved.parts.map { it.position })
            val outdated = db.documents.reorderParts(book.id, listOf(c, a, b))
            assertEquals(Outcome.Failure(DocumentError.OrderOutdated), outdated)
            db.documents.deletePart(b).value()
            assertEquals(Outcome.Failure(DocumentError.LastPart), db.documents.deletePart(c))
        }

    @Test
    fun aMovedDocumentGetsANewNumberAndKeepsItsDateAndImages() =
        runTest {
            val book = db.category("livre").id
            db.scan(book, "x")
            val card = db.scan(db.category("carte").id, "a", "b")

            db.documents.changeCategory(setOf(card.id), book).value()

            val moved = db.document(card.id)
            assertEquals("livre-002", moved.code)
            assertEquals(card.addedAt, moved.addedAt)
            assertEquals(db.contentOf(card), db.contentOf(moved))
            assertEquals("carte-002", db.scan(db.category("carte").id, "c").code)
        }

    @Test
    fun movingIsRefusedAsAWholeWhenADocumentIsTooLong() =
        runTest {
            val book = db.category("livre").id
            val short = db.scan(book, "a")
            val long = db.scan(book, "a", "b", "c")

            val result = db.documents.changeCategory(setOf(short.id, long.id), db.category("carte").id)

            val error = (result as Outcome.Failure).error as DocumentError.FaceLimitExceeded
            assertEquals(2, error.limit)
            assertEquals(listOf("livre-002"), error.documents.map { it.code })
            assertEquals("livre-001", db.document(short.id).code)
        }

    @Test
    fun deletesFilesButNeverReusesTheNumber() =
        runTest {
            val category = db.category("flyer").id
            val flyer = db.scan(category, "a", "b")

            db.documents.delete(setOf(flyer.id))

            assertNull(db.documents.observe(flyer.id).first())
            assertTrue(db.imageFiles().isEmpty())
            assertEquals("flyer-002", db.scan(category, "c").code)
        }

    @Test
    fun listsNewestFirstAndFiltersByCategory() =
        runTest {
            val card = db.scan(db.category("carte").id, "recto", "verso")
            val personal = db.createCategory("Brochure", Organization.PAGES)
            val brochure = db.scan(personal, "p1")

            val all = db.documents.observeSummaries().first()

            assertEquals(listOf(brochure.id, card.id), all.map { it.id })
            assertEquals(listOf("brochure-001", "carte-001"), all.map { it.code })
            assertEquals(2, all.last().partCount)
            assertEquals(
                db
                    .document(card.id)
                    .parts
                    .first()
                    .images
                    .single()
                    .thumbnail,
                all.last().thumbnail,
            )
            assertEquals(OcrStatus.PENDING, all.last().ocrStatus)
            assertEquals(
                listOf(brochure.id),
                db.documents
                    .observeSummaries(personal)
                    .first()
                    .map { it.id },
            )
        }

    @Test
    fun keepsTheTimeZoneOfTheDayItWasAdded() =
        runTest {
            val phoneZone = TimeZone.getDefault()
            try {
                TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Auckland"))
                val card = db.scan(db.category("carte").id, "a")
                TimeZone.setDefault(TimeZone.getTimeZone("Europe/Paris"))

                assertEquals(ZoneId.of("Pacific/Auckland"), db.document(card.id).addedAt.zone)
                assertEquals(card.addedAt, db.document(card.id).addedAt)
            } finally {
                TimeZone.setDefault(phoneZone)
            }
        }
}
