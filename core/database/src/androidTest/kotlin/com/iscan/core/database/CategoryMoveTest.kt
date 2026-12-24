package com.iscan.core.database

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val PHONE_1 = "01 23 45 67 89"
private const val PHONE_2 = "02 98 76 54 32"

/** Corrections of a document that goes from pages to faces, or back. */
@RunWith(AndroidJUnit4::class)
class CategoryMoveTest {
    @get:Rule
    internal val db = DatabaseRule()
    private val reading get() = db.reading

    private suspend fun move(
        id: Long,
        prefix: String,
    ) = db.documents.changeCategory(setOf(id), db.category(prefix).id).value()

    @Test
    fun aValueRemovedFromOnePageStaysVisibleIfAnotherShowsIt() =
        runTest {
            val book = db.scan(db.category("livre").id, "a", "b")
            reading.read(book, "Alpha\n$PHONE_1\n$PHONE_2", "Beta\n$PHONE_1")
            reading.values.removeValue(book.id, reading.firstId(book.id, PHONE)).value()
            reading.values.removeValue(book.id, reading.firstId(book.id, PHONE)).value()

            move(book.id, "carte")

            assertEquals(listOf(PHONE_1), reading.shown(book.id, PHONE))
        }

    @Test
    fun aValueRestoredOnOnePageStaysVisible() =
        runTest {
            val card = db.scan(db.category("carte").id, "a", "b")
            reading.read(card, "Alpha\n$PHONE_1", "Beta")
            reading.values.removeValue(card.id, reading.firstId(card.id, PHONE)).value()
            move(card.id, "livre")
            val removed =
                reading
                    .content(card.id)
                    .sheets
                    .first()
                    .removed
                    .single()
            reading.values.restoreValue(card.id, removed.id).value()

            move(card.id, "carte")

            assertEquals(listOf(PHONE_1), reading.shown(card.id, PHONE))
        }

    @Test
    fun theLabelOfABookComesBackWithThePages() =
        runTest {
            val book = db.scan(db.category("livre").id, "a", "b")
            reading.read(book, "Alpha", "Beta")
            reading.contents.setLabel(book.id, "Salon").value()

            move(book.id, "carte")
            assertEquals("Alpha", db.document(book.id).label)
            move(book.id, "livre")

            assertEquals("Salon", db.document(book.id).label)
        }
}
