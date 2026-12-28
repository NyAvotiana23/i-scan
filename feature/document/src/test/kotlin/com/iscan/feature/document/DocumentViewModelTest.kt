package com.iscan.feature.document

import androidx.lifecycle.SavedStateHandle
import com.iscan.core.model.DocumentError
import com.iscan.core.model.ImageUri
import com.iscan.core.model.StorageError
import com.iscan.core.ui.testing.FakeCategoryRepository
import com.iscan.core.ui.testing.FakeDocumentRepository
import com.iscan.core.ui.testing.MainDispatcherRule
import com.iscan.core.ui.testing.sampleCategory
import com.iscan.core.ui.testing.sampleDocument
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class DocumentViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val card = sampleCategory(1, "Carte")
    private val flyer = sampleCategory(2, "Flyer")
    private val documents =
        FakeDocumentRepository(sampleDocument(1, card, partCount = 2), categories = listOf(card, flyer))
    private val viewModel by lazy {
        DocumentViewModel(
            SavedStateHandle(mapOf("documentId" to 1L)),
            documents,
            FakeCategoryRepository(card, flyer),
        )
    }

    private suspend fun contentWhen(condition: (DocumentState.Content) -> Boolean) =
        viewModel.state.filterIsInstance<DocumentState.Content>().first(condition)

    @Test
    fun reordersThenDeletesAFace() =
        runTest {
            viewModel.reorder(listOf(102, 101))
            contentWhen { content -> content.document.parts.map { it.id } == listOf(102L, 101L) }

            viewModel.deletePart(102)
            contentWhen { content -> content.document.parts.map { it.id } == listOf(101L) }
        }

    @Test
    fun addsImagesOfTheGalleryAsFaces() =
        runTest {
            viewModel.addFaces(listOf(ImageUri("a"), ImageUri("b")))
            contentWhen { it.document.parts.size == 4 && !it.isAddingFaces }

            documents.missingImages = listOf(1)
            viewModel.addFaces(listOf(ImageUri("c")))
            contentWhen { it.refusal == DocumentError.Storage(StorageError.UNREADABLE_IMAGE) }
        }

    @Test
    fun movesToAnotherCategory() =
        runTest {
            assertEquals(listOf(flyer), contentWhen { true }.moveTargets)

            viewModel.moveTo(flyer.id)

            assertEquals(listOf(card), contentWhen { it.document.category == flyer }.moveTargets)
        }

    @Test
    fun showsWhyAChangeWasRefused() =
        runTest {
            documents.refusal = DocumentError.LastPart
            viewModel.deletePart(101)
            contentWhen { it.refusal == DocumentError.LastPart }

            viewModel.dismissRefusal()
            contentWhen { it.refusal == null }
        }

    @Test
    fun explainsADocumentDeletedElsewhere() =
        runTest {
            documents.delete(setOf(1))

            viewModel.state.first { it == DocumentState.Missing }
        }

    @Test
    fun closesAfterItsOwnDeletion() =
        runTest {
            viewModel.delete()

            viewModel.state.first { it == DocumentState.Deleted }
        }
}
