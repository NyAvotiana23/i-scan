package com.iscan.feature.scan

import androidx.lifecycle.SavedStateHandle
import com.iscan.core.model.BatchId
import com.iscan.core.model.DocumentError
import com.iscan.core.model.ImageUri
import com.iscan.core.model.Organization
import com.iscan.core.model.ScanLaunch
import com.iscan.core.model.ScanPreparation
import com.iscan.core.model.ScanResult
import com.iscan.core.model.StorageError
import com.iscan.core.model.StorageMonitor
import com.iscan.core.model.StorageUsage
import com.iscan.core.scanner.FakeDocumentScanner
import com.iscan.core.ui.testing.FakeCategoryRepository
import com.iscan.core.ui.testing.FakeDocumentRepository
import com.iscan.core.ui.testing.FakeScanRecovery
import com.iscan.core.ui.testing.MainDispatcherRule
import com.iscan.core.ui.testing.sampleCategory
import com.iscan.core.ui.testing.sampleDocument
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class CaptureViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private object Launch : ScanLaunch

    private val card = sampleCategory(1, "Carte")
    private val book = sampleCategory(2, "Livre", Organization.PAGES)
    private val twoImages = ScanResult.Scanned(listOf(ImageUri("a"), ImageUri("b")))
    private val categories = FakeCategoryRepository(card, book)
    private val documents = FakeDocumentRepository(categories = listOf(card, book))
    private val storage = FakeStorage()
    private val recovery = FakeScanRecovery()
    private val pageLimits = mutableListOf<Int>()

    private fun savedState(
        target: ScanTarget,
        id: Long,
    ) = SavedStateHandle(mapOf("target" to target, "targetId" to id))

    private fun viewModel(savedState: SavedStateHandle) =
        CaptureViewModel(
            savedState,
            FakeDocumentScanner(),
            categories,
            documents,
            recovery,
            ScannerOnly(storage),
        )

    /** Does what the screen does until the scanner is open. */
    private suspend fun CaptureViewModel.openScanner() {
        prepare { limit ->
            pageLimits += limit
            flowOf(ScanPreparation.Ready(Launch))
        }
        assertEquals(CaptureState.Ready(Launch), state.value)
        onScannerOpened()
    }

    private suspend fun CaptureViewModel.scan() {
        openScanner()
        onScanResult(twoImages)
    }

    private val CaptureViewModel.saved
        get() = (state.value as CaptureState.Saved).document

    @Test
    fun scansOneCardAfterAnother() =
        runTest {
            val viewModel = viewModel(savedState(ScanTarget.NEW_DOCUMENT, card.id))

            viewModel.scan()
            assertEquals("carte-001", viewModel.saved.code)

            viewModel.scanNext(viewModel.saved)
            viewModel.scan()
            assertEquals("carte-002", viewModel.saved.code)
            assertEquals(listOf(50, 50), pageLimits)
        }

    @Test
    fun addsFacesFromTheConfirmationAndComesBackToIt() =
        runTest {
            val viewModel = viewModel(savedState(ScanTarget.NEW_DOCUMENT, card.id))
            viewModel.scan()

            viewModel.scanNext(viewModel.saved, isSameDocument = true)
            viewModel.scan()
            assertEquals(4, viewModel.saved.parts.size)

            viewModel.importFaces(viewModel.saved, listOf(ImageUri("c")))
            assertEquals(5, viewModel.saved.parts.size)
            assertEquals(1, documents.all.value.size)
        }

    @Test
    fun showsTheLabelAsSoonAsItIsRead() =
        runTest {
            val viewModel = viewModel(savedState(ScanTarget.NEW_DOCUMENT, card.id))
            viewModel.scan()

            documents.all.update { all -> all.map { it.copy(label = "Menuiserie Dupont") } }
            assertEquals("Menuiserie Dupont", viewModel.saved.label)

            viewModel.scanNext(viewModel.saved)
            documents.all.update { all -> all.map { it.copy(label = "Autre") } }
            assertEquals(false, viewModel.state.value is CaptureState.Saved)
        }

    @Test
    fun continuesTheSameBook() =
        runTest {
            val viewModel = viewModel(savedState(ScanTarget.NEW_DOCUMENT, book.id))

            viewModel.scan()
            viewModel.scanNext(viewModel.saved)
            viewModel.scan()

            assertEquals(4, viewModel.saved.parts.size)
            // « Modifier » opens the first page just added.
            assertEquals(viewModel.saved.parts[2].id, (viewModel.state.value as CaptureState.Saved).firstPartId)
            assertEquals(1, documents.all.value.size)
            assertEquals(listOf(20, 20), pageLimits)
        }

    @Test
    fun savesTheImagesEvenIfAndroidKilledTheApplicationDuringTheScan() =
        runTest {
            val savedState = savedState(ScanTarget.NEW_DOCUMENT, card.id)
            viewModel(savedState).openScanner()

            val restored = viewModel(savedState)
            assertEquals(CaptureState.Scanning, restored.state.value)
            restored.onScanResult(twoImages)

            assertEquals("carte-001", restored.saved.code)
        }

    @Test
    fun cancellingTheFirstScanCloses() =
        runTest {
            val viewModel = viewModel(savedState(ScanTarget.NEW_DOCUMENT, card.id))
            viewModel.openScanner()

            viewModel.onScanResult(ScanResult.Cancelled)

            assertEquals(CaptureState.Closed, viewModel.state.value)
        }

    @Test
    fun cancellingTheNextScanGoesBackToTheConfirmation() =
        runTest {
            val viewModel = viewModel(savedState(ScanTarget.NEW_DOCUMENT, card.id))
            viewModel.scan()
            viewModel.scanNext(viewModel.saved)
            viewModel.openScanner()

            viewModel.onScanResult(ScanResult.Cancelled)

            assertEquals("carte-001", viewModel.saved.code)
        }

    @Test
    fun keepsTheImagesWhenSavingFails() =
        runTest {
            val viewModel = viewModel(savedState(ScanTarget.NEW_DOCUMENT, card.id))
            val error = DocumentError.Storage(StorageError.NOT_ENOUGH_SPACE)
            documents.refusal = error
            viewModel.scan()
            assertEquals(CaptureState.NotSaved(error), viewModel.state.value)

            documents.refusal = null
            viewModel.save()

            assertEquals("carte-001", viewModel.saved.code)
        }

    @Test
    fun givesUpTheImagesKeptOnThePhoneOnlyWhenAsked() =
        runTest {
            val batch = BatchId("kept")
            documents.refusal = DocumentError.Storage(StorageError.NOT_ENOUGH_SPACE, batch)
            val viewModel = viewModel(savedState(ScanTarget.NEW_DOCUMENT, card.id))
            viewModel.scan()
            assertEquals(emptyList<BatchId>(), recovery.discarded)

            viewModel.leaveScan(isDiscarded = true)

            assertEquals(listOf(batch), recovery.discarded)
            assertEquals(CaptureState.Closed, viewModel.state.value)
        }

    @Test
    fun leavesTheImagesKeptOnThePhoneForLater() =
        runTest {
            documents.refusal = DocumentError.Storage(StorageError.WAITING_FOR_EARLIER, BatchId("kept"))
            val viewModel = viewModel(savedState(ScanTarget.NEW_DOCUMENT, card.id))
            viewModel.scan()
            assertTrue(viewModel.state.value.canWait)

            viewModel.leaveScan()

            assertEquals(emptyList<BatchId>(), recovery.discarded)
            assertEquals(CaptureState.Closed, viewModel.state.value)
        }

    @Test
    fun cannotBeLeftUntilTheScannerIsGone() =
        runTest {
            val viewModel = viewModel(savedState(ScanTarget.NEW_DOCUMENT, card.id))
            // The screen appears before the scanner opens: this is not a return.
            viewModel.onScreenResumed()
            viewModel.openScanner()
            assertTrue(viewModel.state.value.mustStay)

            viewModel.onScreenResumed()
            assertFalse(viewModel.state.value.mustStay)

            viewModel.onScanResult(twoImages)
            assertEquals("carte-001", viewModel.saved.code)
        }

    @Test
    fun usesOneIdentifierPerScan() =
        runTest {
            val viewModel = viewModel(savedState(ScanTarget.NEW_DOCUMENT, card.id))
            viewModel.scan()
            // Android can deliver the same result twice.
            viewModel.onScanResult(twoImages)
            viewModel.scanNext(viewModel.saved)
            viewModel.scan()

            val (first, repeated, second) = documents.batches
            assertEquals(first, repeated)
            assertNotEquals(first, second)
        }

    @Test
    fun reportsUnreadableImages() =
        runTest {
            documents.missingImages = listOf(2)
            val viewModel = viewModel(savedState(ScanTarget.NEW_DOCUMENT, card.id))

            viewModel.scan()

            assertEquals(listOf(2), (viewModel.state.value as CaptureState.Saved).missingImages)
        }

    @Test
    fun warnsAboutLowSpaceBeforeOpeningTheScanner() =
        runTest {
            storage.hasSpace = false
            val viewModel = viewModel(savedState(ScanTarget.NEW_DOCUMENT, card.id))
            viewModel.prepare { error("The scanner must stay closed") }
            assertEquals(CaptureState.LowSpace, viewModel.state.value)

            viewModel.retryPreparation(ignoreLowSpace = true)
            viewModel.openScanner()
        }

    @Test
    fun changesOnePartThenCloses() =
        runTest {
            val redo = viewModel(savedState(ScanTarget.REPLACE_PART, 101))
            redo.scan()
            val addition = viewModel(savedState(ScanTarget.MORE_IMAGES, 101))
            addition.scan()

            assertEquals(listOf("replacePart 101", "addImage 101"), documents.calls)
            assertEquals(CaptureState.Closed, redo.state.value)
            assertEquals(CaptureState.Closed, addition.state.value)
            assertEquals(listOf(1, 1), pageLimits)
        }

    @Test
    fun addsFacesToADocumentThenCloses() =
        runTest {
            documents.all.value = listOf(sampleDocument(1, card, partCount = 2))
            val viewModel = viewModel(savedState(ScanTarget.MORE_PARTS, 1))

            viewModel.scan()

            assertEquals(
                4,
                documents.all.value
                    .single()
                    .parts.size,
            )
            assertEquals(CaptureState.Closed, viewModel.state.value)
        }

    private class FakeStorage : StorageMonitor {
        var hasSpace = true

        override suspend fun hasSpaceForScan() = hasSpace

        override suspend fun usage() = StorageUsage(0, 0, 0)

        override suspend fun freeBytes() = 0L
    }
}

/** The scanner, as long as nobody chooses the free photo. */
private class ScannerOnly(
    private val storage: StorageMonitor,
) : CaptureOptions {
    override var isPhoto = false

    override suspend fun hasSpaceForScan() = storage.hasSpaceForScan()

    override fun newPhoto(): android.net.Uri = error("Not in photo mode")

    override suspend fun file(documentId: Long) = Unit
}
