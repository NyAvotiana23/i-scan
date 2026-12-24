package com.iscan.core.export

import android.database.SQLException
import android.util.Log
import com.iscan.core.model.ExportContent
import com.iscan.core.model.ExportContents
import com.iscan.core.model.ExportError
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

        /** Does nothing without a request. Safe to call again after an interruption: it starts from the beginning. */
        suspend fun run() =
            running.withLock {
                val export = journal.current()?.takeIf { it.isActive } ?: return@withLock
                val outcome =
                    attempt {
                        if (export.waitsForOcr) waitForTexts(export)
                        writeAgainIfChanged(export)
                    }
                journal.change(export.id) {
                    when (outcome) {
                        is Outcome.Success -> it.copy(result = outcome.value)
                        is Outcome.Failure -> it.copy(error = outcome.error)
                    }
                }
            }

        /** Deletes the files that no export needs any more. */
        suspend fun clean() = running.withLock { if (journal.current() == null) folder.clear() }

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
            folder.clear()
            val contents = store.observeContents(export.scope.toModel()).first()
            val summary = store.summaryOf(contents, export.content)
            val neededBytes = summary.estimateSize(export.content)
            return when {
                contents.documentIds.isEmpty() -> Outcome.Failure(ExportError.NO_DOCUMENT)
                storage.freeBytes() < neededBytes -> Outcome.Failure(ExportError.NOT_ENOUGH_SPACE)
                else -> Outcome.Success(write(export, contents, summary))
            }
        }

        private suspend fun write(
            export: StoredExport,
            contents: ExportContents,
            summary: ExportSummary,
        ): StoredResult {
            journal.show(export.id, ExportState.Running(0, summary.imageCount))
            val reading = settings.reading.first()
            val request = requests.of(export, reading)
            val files =
                Exporter(folder.directory).export(
                    request = request,
                    summary = summary,
                    documents = store.documents(contents.documentIds).map { it.toExport(reading.labelLength) },
                    onProgress = { journal.show(export.id, ExportState.Running(it.imagesDone, it.imageCount)) },
                )
            return StoredResult(
                files.map { it.name },
                summary.documentCount,
                files.sumOf { it.length() },
                request.prompt,
            )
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
    } catch (e: SQLException) {
        failure(e, ExportError.WRITE_FAILED)
    } catch (e: IllegalStateException) {
        failure(e, ExportError.WRITE_FAILED)
    } catch (e: IllegalArgumentException) {
        failure(e, ExportError.WRITE_FAILED)
    }

private fun failure(
    cause: Exception,
    error: ExportError,
): Outcome.Failure<ExportError> {
    // Only the kind of failure: its message could contain the text of a document.
    Log.w(TAG, "Export failed: ${cause.javaClass.simpleName}")
    return Outcome.Failure(error)
}
