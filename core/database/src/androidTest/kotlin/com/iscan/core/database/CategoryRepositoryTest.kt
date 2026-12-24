package com.iscan.core.database

import androidx.room3.executeSQL
import androidx.room3.useWriterConnection
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iscan.core.model.CategoryError
import com.iscan.core.model.CategoryIdentifiers
import com.iscan.core.model.CategorySettings
import com.iscan.core.model.Organization
import com.iscan.core.model.Outcome
import com.iscan.core.model.StorageError
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CategoryRepositoryTest {
    @get:Rule
    internal val db = DatabaseRule()

    private val brochure =
        CategorySettings(
            "Brochure",
            Organization.FACES,
            "brochure",
            "brochures",
            faceNames = listOf("Recto", "", "Dos"),
        )

    @Test
    fun aNewDatabaseHasTheProvidedCategoriesOnce() =
        runTest {
            db.restart()

            val all = db.categories.observeAll().first()

            assertEquals(listOf("Carte de visite", "Flyer", "Livre de salon"), all.map { it.settings.name })
            assertEquals(listOf("carte", "flyer", "livre"), all.map { it.settings.prefix })
            assertEquals(listOf("cartes-de-visite", "flyers", "livres"), all.map { it.settings.folder })
            assertEquals(
                listOf(Organization.FACES, Organization.FACES, Organization.PAGES),
                all.map { it.settings.organization },
            )
            assertEquals(listOf(2, 2, 20), all.map { it.settings.scanLimit })
            assertTrue(all.all { it.isBuiltIn && !it.isHidden && !it.isIdentityFrozen })
        }

    @Test
    fun keepsEverySettingOfAPersonalCategory() =
        runTest {
            val id = db.categories.create(brochure).value()

            val saved = checkNotNull(db.categories.observe(id).first())

            assertEquals(brochure, saved.settings)
            assertFalse(saved.isBuiltIn)
            assertEquals(
                id,
                db.categories
                    .observeAll()
                    .first()
                    .last()
                    .id,
            )
        }

    @Test
    fun refusesNamesAndIdentifiersAlreadyTaken() =
        runTest {
            db.categories.create(brochure).value()
            val other = CategorySettings("Autre", Organization.FACES, "autre", "autres")

            assertRefused(CategoryError.NameTaken, db.categories.create(other.copy(name = " BRÔCHURE ")))
            assertRefused(CategoryError.PrefixTaken, db.categories.create(other.copy(prefix = "carte")))
            assertRefused(CategoryError.FolderTaken, db.categories.create(other.copy(folder = "flyers")))
            assertRefused(CategoryError.PrefixInvalid, db.categories.create(other.copy(prefix = "../x")))
        }

    @Test
    fun aDeletedCategoryKeepsItsIdentifiersReserved() =
        runTest {
            val id = db.categories.create(brochure).value()

            assertEquals(Outcome.Success(Unit), db.categories.delete(id))

            assertNull(db.categories.observe(id).first())
            assertRefused(CategoryError.PrefixTaken, db.categories.create(brochure))
            assertEquals(CategoryIdentifiers("brochure-2", "brochures-2"), db.categories.suggestIdentifiers("Brochure"))
        }

    @Test
    fun identityIsFrozenOnceADocumentHasExisted() =
        runTest {
            val id = db.categories.create(brochure).value()
            assertEquals(Outcome.Success(Unit), db.categories.update(id, brochure.copy(prefix = "depliant")))
            db.documents.delete(setOf(db.scan(id, "a").id))
            val used = brochure.copy(prefix = "depliant")

            assertRefused(CategoryError.IdentityFrozen, db.categories.update(id, used.copy(prefix = "autre")))
            assertRefused(CategoryError.IdentityFrozen, db.categories.update(id, used.copy(folder = "autres")))
            assertRefused(
                CategoryError.IdentityFrozen,
                db.categories.update(id, used.copy(organization = Organization.PAGES)),
            )
            assertEquals(Outcome.Success(Unit), db.categories.update(id, used.copy(name = "Plaquette")))
        }

    @Test
    fun theFaceLimitCannotGoBelowAnExistingDocument() =
        runTest {
            val flyer = db.category("flyer")
            assertEquals(Outcome.Success(Unit), db.categories.update(flyer.id, flyer.settings.copy(maxFaces = 6)))
            db.scan(flyer.id, "a", "b")
            val long = db.scan(flyer.id, "a", "b", "c", "d")

            val refused = db.categories.update(flyer.id, flyer.settings.copy(maxFaces = 3))

            val error = (refused as Outcome.Failure).error as CategoryError.FaceLimitExceeded
            assertEquals(3, error.limit)
            assertEquals(listOf(long.id to "flyer-002"), error.documents.map { it.id to it.code })
            assertEquals(6, db.category("flyer").settings.maxFaces)
            assertEquals(Outcome.Success(Unit), db.categories.update(flyer.id, flyer.settings.copy(maxFaces = 4)))
        }

    @Test
    fun onlyAnEmptyPersonalCategoryCanBeDeleted() =
        runTest {
            val id = db.categories.create(brochure).value()
            val document = db.scan(id, "a")

            assertRefused(CategoryError.BuiltIn, db.categories.delete(db.category("carte").id))
            assertRefused(CategoryError.NotEmpty(1), db.categories.delete(id))
            db.documents.delete(setOf(document.id))
            assertEquals(Outcome.Success(Unit), db.categories.delete(id))
            assertRefused(CategoryError.NotFound, db.categories.delete(id))
        }

    @Test
    fun theScanPanelShowsVisibleCategoriesMostUsedFirst() =
        runTest {
            val book = db.category("livre")
            db.scan(book.id, "a")
            db.categories.setHidden(db.category("carte").id, true)

            val panel = db.categories.observeForScan().first()

            assertEquals(listOf("livre", "flyer"), panel.map { it.settings.prefix })
            assertEquals(
                3,
                db.categories
                    .observeAll()
                    .first()
                    .size,
            )
        }

    @Test
    fun keepsTheOrderChosenByTheUser() =
        runTest {
            val (card, flyer, book) =
                db.categories
                    .observeAll()
                    .first()
                    .map { it.id }

            db.categories.reorder(listOf(book, card)).value()

            assertEquals(
                listOf(book, card, flyer),
                db.categories
                    .observeAll()
                    .first()
                    .map { it.id },
            )
        }

    @Test
    fun aPendingScanKeepsItsCategory() =
        runTest {
            val id = db.categories.create(brochure).value()
            db.store.killAt(InterruptibleImageStore.Step.PREPARED)
            runCatching { db.documents.create(id, db.uris("a")) }
            db.restart()

            assertRefused(CategoryError.PendingScans, db.categories.delete(id))

            db.recovery.discard(
                db.store
                    .stagedBatches()
                    .single()
                    .id,
            )
            assertEquals(Outcome.Success(Unit), db.categories.delete(id))
        }

    @Test
    fun tellsWhenThePhoneIsFull() =
        runTest {
            db.database.useWriterConnection { it.executeSQL("PRAGMA max_page_count = 1") }
            val long = brochure.copy(faceNames = List(2) { "x".repeat(100_000) })

            assertRefused(CategoryError.Storage(StorageError.NOT_ENOUGH_SPACE), db.categories.create(long))
            assertEquals(
                3,
                db.categories
                    .observeAll()
                    .first()
                    .size,
            )
        }

    private fun assertRefused(
        error: CategoryError,
        result: Outcome<*, CategoryError>,
    ) = assertEquals(Outcome.Failure(error), result)
}
