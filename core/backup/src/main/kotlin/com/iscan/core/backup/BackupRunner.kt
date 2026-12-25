package com.iscan.core.backup

import android.database.SQLException
import android.system.ErrnoException
import android.system.OsConstants
import android.util.Log
import com.iscan.core.model.BackupError
import com.iscan.core.model.BackupState
import com.iscan.core.model.BackupSummary
import com.iscan.core.model.ImageStore
import com.iscan.core.model.LibraryDatabase
import com.iscan.core.model.Outcome
import com.iscan.core.model.SettingsFile
import com.iscan.core.model.StorageMonitor
import com.iscan.core.model.isActive
import com.iscan.core.storage.createFolder
import com.iscan.core.storage.deleteOrLog
import com.iscan.core.storage.sync
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "BackupRunner"

/** Runs the request of the journal from its beginning to its result. */
@Singleton
internal class BackupRunner
    @Inject
    constructor(
        private val journal: BackupJournal,
        private val library: LibraryDatabase,
        private val images: ImageStore,
        private val settings: SettingsFile,
        private val storage: StorageMonitor,
        private val document: BackupDocument,
        private val swap: LibrarySwap,
        private val workspace: BackupWorkspace,
    ) {
        /** A cancelled request may still be deleting its files when the next one starts. */
        private val running = Mutex()

        /** Does nothing without a request. Safe to call again after an interruption: it starts from the beginning. */
        suspend fun run() =
            running.withLock {
                val request = journal.current()?.takeIf { it.state.isActive } ?: return@withLock
                withContext(Dispatchers.IO) {
                    val isSaving = request.state is BackupState.Saving
                    val end = attempt(isSaving) { if (isSaving) save(request) else check(request) }
                    end(request, end)
                }
            }

        /** Ends the request that Android keeps stopping. */
        suspend fun giveUp() =
            running.withLock {
                val request = journal.current()?.takeIf { it.state.isActive } ?: return@withLock
                end(request, BackupState.Failed(BackupError.INTERRUPTED))
            }

        private suspend fun end(
            request: BackupRequest,
            end: BackupState,
        ) {
            if (end is BackupState.Failed) {
                if (request.state is BackupState.Saving) document.delete(request.uri)
                discard()
            }
            document.forget(request.uri)
            // Cancelled in the meantime: what is ready is of no use.
            if (!journal.end(request.id, end)) discard()
        }

        /** Deletes the files that no request needs any more. */
        suspend fun clean() =
            running.withLock {
                val state = journal.current()?.state
                if (state?.isActive != true && state !is BackupState.Ready) discard()
            }

        private fun discard() {
            workspace.folder.deleteOrLog()
            // Once the user has confirmed, the prepared library belongs to the next start.
            if (swap.step() == null) swap.clear()
        }

        private suspend fun save(request: BackupRequest): BackupState {
            val copy = File(workspace.folder.apply { createFolder() }, DATABASE_ENTRY)
            copy.deleteOrLog()
            if (storage.freeBytes() < workspace.databaseBytes() + RESERVED_BYTES) refuse(BackupError.NOT_ENOUGH_SPACE)
            try {
                // An image deleted after the copy of the database is still mentioned in it.
                return BackupState.Saved(images.withoutDeletions { write(request, copy) }.toSummary())
            } finally {
                copy.deleteOrLog()
            }
        }

        private suspend fun write(
            request: BackupRequest,
            copy: File,
        ): BackupManifest {
            val contents = library.copyTo(copy)
            val source =
                BackupSource(
                    database = copy,
                    settings = settings.file,
                    images = contents.imageNames.map(images::imageFile),
                    thumbnails = contents.imageNames.map(images::thumbnailFile),
                    manifest =
                        BackupManifest(
                            format = FORMAT_VERSION,
                            schema = library.schemaVersion,
                            appVersion = workspace.appVersion,
                            createdAtMillis = System.currentTimeMillis(),
                            documentCount = contents.documentCount,
                            files = emptyList(),
                        ),
                )
            val available = document.freeBytes(request.uri)
            if (available != null && available < source.totalBytes + RESERVED_BYTES) {
                refuse(BackupError.NOT_ENOUGH_SPACE)
            }
            val progress = ProgressFilter { journal.show(request.id, BackupState.Saving(it)) }
            // A failure while closing means that the end was not written.
            val counted = CountingOutput(document.write(request.uri))
            val manifest = counted.buffered().use { BackupWriter(it, progress::report).write(source) }
            // An online storage may not know the size yet, and says zero.
            val size = document.size(request.uri) ?: 0
            if (size in 1 until counted.count) throw IOException("Incomplete file")
            return manifest
        }

        private suspend fun check(request: BackupRequest): BackupState {
            swap.clear()
            swap.prepared.createFolder()
            val size = document.size(request.uri)
            if (storage.freeBytes() < (size ?: 0) + RESERVED_BYTES) refuse(BackupError.NOT_ENOUGH_SPACE)
            val progress = ProgressFilter { journal.show(request.id, BackupState.Checking(it)) }
            val reader =
                BackupReader(
                    folder = swap.prepared,
                    // The reader asks from time to time, in the middle of a copy that cannot be suspended.
                    freeBytes = { runBlocking { storage.freeBytes() } },
                    onRead = { read -> if (size != null && size > 0) progress.report(read.toFloat() / size) },
                )
            val manifest = document.read(request.uri).buffered().use { reader.extract(it) }
            checkContents(manifest)
            return BackupState.Ready(manifest.toSummary())
        }

        private suspend fun checkContents(manifest: BackupManifest) {
            if (manifest.schema > library.schemaVersion) refuse(BackupError.TOO_RECENT)
            val file = File(swap.prepared, DATABASE_ENTRY)
            val contents =
                when (val adopted = library.adopt(file, manifest.schema)) {
                    is Outcome.Success -> adopted.value
                    is Outcome.Failure -> refuse(adopted.error)
                }
            // It may have been brought to the current version.
            file.sync()
            val present = manifest.files.map { it.path }.toSet()
            val lost = contents.imageNames.filter { "$IMAGES/$it" !in present } - manifest.missingImages.toSet()
            val saved = File(swap.prepared, SETTINGS_FILE)
            val isValid =
                lost.isEmpty() &&
                    contents.documentCount == manifest.documentCount &&
                    (!saved.exists() || settings.isValid(saved))
            if (!isValid) refuse(BackupError.DAMAGED)
            swap.prepared.walk().filter { it.isDirectory }.forEach { it.sync() }
        }
    }

private fun BackupManifest.toSummary() =
    BackupSummary(
        createdAtMillis = createdAtMillis,
        documentCount = documentCount,
        imageCount = files.count { it.path.startsWith("$IMAGES/") },
        missingImageCount = missingImages.size,
    )

/** Turns the failures of a request into what the user is told. */
private inline fun attempt(
    isSaving: Boolean,
    block: () -> BackupState,
): BackupState =
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: RefusedBackupException) {
        failure(e, e.error)
    } catch (e: IOException) {
        val error = if (isSaving) BackupError.WRITE_FAILED else BackupError.READ_FAILED
        failure(e, if (e.isFullPhone()) BackupError.NOT_ENOUGH_SPACE else error)
    } catch (e: SQLException) {
        failure(e, BackupError.WRITE_FAILED)
    } catch (e: SecurityException) {
        // The permission given by the picker is gone.
        failure(e, if (isSaving) BackupError.WRITE_FAILED else BackupError.READ_FAILED)
    } catch (e: IllegalArgumentException) {
        // The address no longer leads to a document.
        failure(e, if (isSaving) BackupError.WRITE_FAILED else BackupError.READ_FAILED)
    }

private fun IOException.isFullPhone(): Boolean =
    generateSequence<Throwable>(this) { it.cause }.any { it is ErrnoException && it.errno == OsConstants.ENOSPC }

private fun failure(
    cause: Exception,
    error: BackupError,
): BackupState {
    // Only the kind of failure: its message could contain the address of the file.
    Log.w(TAG, "$error: ${cause.javaClass.simpleName}")
    return BackupState.Failed(error)
}
