package com.iscan.core.database

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iscan.core.model.Outcome
import com.iscan.core.model.Tag
import com.iscan.core.model.TagError
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TagRepositoryTest {
    @get:Rule
    internal val db = DatabaseRule()
    private val tags get() = RoomTagRepository(db.database)

    @Test
    fun aDocumentHasSeveralTagsUntilItIsDeleted() =
        runTest {
            val clients = tags.create(" Clients ").value()
            val lyon = tags.create("Lyon", clients).value()
            val card = db.scan(db.category("carte").id, "a").id
            val flyer = db.scan(db.category("flyer").id, "a").id

            tags.assign(setOf(card, flyer), clients, isAssigned = true).value()
            // Giving it again changes nothing.
            tags.assign(setOf(card), clients, isAssigned = true).value()
            tags.assign(setOf(card), lyon, isAssigned = true).value()
            tags.assign(setOf(flyer), clients, isAssigned = false).value()
            assertEquals(mapOf(card to setOf(clients, lyon)), tags.observeAssignments().first())

            db.documents.delete(setOf(card)).value()
            assertEquals(emptyMap<Long, Set<Long>>(), tags.observeAssignments().first())
            assertEquals(listOf(Tag(clients, "Clients", null), Tag(lyon, "Lyon", clients)), tags.observeAll().first())
        }

    @Test
    fun refusesNamesAndParentsThatWouldConfuse() =
        runTest {
            val clients = tags.create("Clients").value()
            val lyon = tags.create("Lyon", clients).value()

            assertEquals(Outcome.Failure(TagError.NameBlank), tags.create("  "))
            assertEquals(Outcome.Failure(TagError.NameTaken), tags.create("CLIENTS"))
            assertEquals(Outcome.Failure(TagError.ParentInvalid), tags.create("Est", parentId = 99))
            assertEquals(Outcome.Failure(TagError.ParentInvalid), tags.update(Tag(clients, "Clients", lyon)))
            assertEquals(Outcome.Failure(TagError.ParentInvalid), tags.update(Tag(clients, "Clients", clients)))
            assertEquals(Outcome.Failure(TagError.NotFound), tags.update(Tag(99, "Est", null)))
            assertEquals(Outcome.Failure(TagError.NotFound), tags.assign(setOf(99), clients, isAssigned = true))
            assertEquals(Outcome.Success(Unit), tags.update(Tag(lyon, "lyon", null)))
        }

    @Test
    fun theChildrenOfADeletedTagGoUp() =
        runTest {
            val clients = tags.create("Clients").value()
            val lyon = tags.create("Lyon", clients).value()
            val east = tags.create("Est", lyon).value()

            tags.delete(lyon).value()

            assertEquals(listOf(Tag(clients, "Clients", null), Tag(east, "Est", clients)), tags.observeAll().first())
        }
}
