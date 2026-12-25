package com.iscan.core.export

import android.util.Log
import com.iscan.core.model.ExportContent
import com.iscan.core.model.ExportContents
import com.iscan.core.model.ExportError
import com.iscan.core.model.ExportScope
import com.iscan.core.model.ExportState
import com.iscan.core.model.ExportStore
import com.iscan.core.model.Outcome
import com.iscan.core.model.SettingsRepository
import com.iscan.core.model.StorageMonitor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.FileNotFoundException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "ExportRunner"

/** Runs the export of the journal from its beginning to its result. */
@Singleton
internal class ExportRunner
    @Inject
    constructor(
        private val store: ExportStore,
        private val requests: ExportRequests,
        private val settings: SettingsRepository,
        private val journal: ExportJournal,
        private val folder: ExportFolder,
        private val storage: StorageMonitor,
    ) {
        /** A cancelled export may still be deleting its files when the next one starts. */
        private val running = Mutex()

        /** Does nothing without a request. After an interruption, it goes on after the last finished lot. */
        suspend fun run() =
            running.withLock {
                val export = journal.current()?.takeIf { it.isActive } ?: return@withLock
                val outcome =
                    attempt {
                        if (export.waitsForOcr) waitForTexts(export)
                        writeAgainIfChanged(export)
                    }
                // Nothing will continue it: its finished lots only take space.
                if (outcome is Outcome.Failure) folder.of(export.id).deleteRecursively()
                journal.change(export.id) {
                    when (outcome) {
                        is Outcome.Success -> it.copy(result = outcome.value)
                        is Outcome.Failure -> it.copy(error = outcome.error)
                    }
                }
            }

        /** Deletes the files that no export needs any more. */
        suspend fun clean() = running.withLock { folder.clean(journal.current()?.id) }

        private suspend fun waitForTexts(export: StoredExport) {
            store.observeContents(export.scope.toModel()).first { contents ->
                val isReady = contents.unreadCount == 0
                if (!isReady) journal.show(export.id, ExportState.WaitingForOcr(contents.unreadCount))
                isReady
            }
        }

        /** A document deleted, or a face scanned again, makes the first reading useless. Not a second time. */
        private suspend fun writeAgainIfChanged(export: StoredExport): Outcome<StoredResult, ExportError> =
            try {
                write(export)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalStateException) {
                startAgain(export, e)
            } catch (e: FileNotFoundException) {
                startAgain(export, e)
            }

        private suspend fun startAgain(
            export: StoredExport,
            cause: Exception,
        ): Outcome<StoredResult, ExportError> {
            Log.i(TAG, "Documents changed, starting again: ${cause.javaClass.simpleName}")
            return write(export)
        }

        private suspend fun write(export: StoredExport): Outcome<StoredResult, ExportError> {
            folder.clean(export.id)
            val contents = store.observeContents(export.scope.toModel()).first()
            if (contents.documentIds.isEmpty()) return Outcome.Failure(ExportError.NO_DOCUMENT)
            return writeDocuments(export, contents)
        }

        private suspend fun writeDocuments(
            export: StoredExport,
            contents: ExportContents,
        ): Outcome<StoredResult, ExportError> {
            val ids = contents.documentIds
            val summary = store.summaryOf(contents, export.content)
            val reading = settings.reading.first()
            val request = requests.of(export, reading, contents, store.manualFields(ids))
            val directory = folder.of(export.id)
            val finished =
                request.finishedLots(directory, summary, "$request ${summary.maxFaces} ${reading.labelLength} $ids")
            val missingBytes = summary.estimateSize(export.content) - finished.sumOf { it.length() }
            if (storage.freeBytes() < missingBytes) return Outcome.Failure(ExportError.NOT_ENOUGH_SPACE)

            val doneIds = ids.take(finished.size * (request.documentsPerLot ?: 0))
            val lots = FinishedLots(finished, imageCountOf(doneIds))
            journal.show(export.id, ExportState.Running(lots.imageCount, summary.imageCount))
            val documents = store.documents(ids.drop(doneIds.size)).map { it.toExport(reading.labelLength) }
            val files =
                Exporter(directory).export(request, summary, documents, lots) {
                    journal.show(export.id, ExportState.Running(it.imagesDone, it.imageCount))
                }
            val totalBytes = files.sumOf { it.length() }
            val names = files.map { it.name }
            return Outcome.Success(StoredResult(names, summary.documentCount, totalBytes, request.prompt))
        }

        private suspend fun imageCountOf(documentIds: List<Long>): Int =
            if (documentIds.isEmpty()) {
                0
            } else {
                store.observeContents(ExportScope.Selection(documentIds.toSet())).first().imageCount
            }
    }

/** Counts what an export will hold. The size of the images only matters when they are part of it. */
internal suspend fun ExportStore.summaryOf(
    contents: ExportContents,
    content: ExportContent,
) = ExportSummary(
    documentCount = contents.documentIds.size,
    maxFaces = contents.maxFaces,
    imageCount = contents.imageCount,
    imageBytes = if (content == ExportContent.FULL_ZIP) imageBytes(contents.documentIds) else 0,
    textBytes = contents.textBytes,
)

/** Turns the failures of an export into what the user is told. */
private inline fun attempt(block: () -> Outcome<StoredResult, ExportError>): Outcome<StoredResult, ExportError> =
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: IOException) {
        failure(e, e.toExportError())
    } catch (expected: RuntimeException) {
        // The database or the system: without this, WorkManager would forget the export and its screen would wait.
        failure(expected, ExportError.WRITE_FAILED)
    }

private fun failure(
    cause: Exception,
    error: ExportError,
): Outcome.Failure<ExportError> {
    // Only the kind of failure: its message could contain the text of a document.
    Log.w(TAG, "Export failed: ${cause.javaClass.simpleName}")
    return Outcome.Failure(error)
}
