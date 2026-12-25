package com.iscan.core.export

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.system.ErrnoException
import android.system.OsConstants
import android.util.Log
import androidx.core.net.toUri
import com.iscan.core.model.ExportDestination
import com.iscan.core.model.ExportError
import com.iscan.core.model.Outcome
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import javax.inject.Inject

private const val TAG = "ExportSaver"
private const val COPY_BUFFER_BYTES = 64 * 1024

/** This run of the application. */
private val PROCESS = UUID.randomUUID().toString()

/** Only the lots of a ZIP export go to a folder. */
private const val LOT_TYPE = "application/zip"

/**
 * Copies an export where the user wants it: all of its files, or none.
 *
 * What is being written is noted in the journal first. If the application is closed in the middle of a copy, the next
 * one finds the incomplete files there and deletes them.
 */
internal class ExportSaver
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val journal: ExportJournal,
    ) {
        private val resolver: ContentResolver = context.contentResolver

        suspend fun save(
            exportId: String,
            files: List<File>,
            destination: ExportDestination,
        ): Outcome<Unit, ExportError> =
            withContext(Dispatchers.IO) {
                val permission = resolver.keepPermission(destination.address.toUri())
                journal.change(exportId) {
                    it.copy(copy = StoredCopy(PROCESS, permission?.toString()), isSaveInterrupted = false)
                }
                var isComplete = false
                try {
                    saveAll(exportId, files, destination)
                    isComplete = true
                    Outcome.Success(Unit)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IOException) {
                    failure(e, e.toExportError())
                } catch (expected: RuntimeException) {
                    // The permission is gone, or the application that keeps the files failed.
                    failure(expected, ExportError.WRITE_FAILED)
                } finally {
                    withContext(NonCancellable) {
                        journal.change(exportId) { it.copy(copy = null, isSaved = it.isSaved || isComplete) }
                        permission?.let(resolver::releasePermission)
                    }
                }
            }

        /** Deletes what a closed application was writing. Does nothing for a copy still going on. */
        suspend fun cleanInterrupted(export: StoredExport) {
            val copy = export.copy?.takeIf { it.process != PROCESS } ?: return
            withContext(Dispatchers.IO) {
                copy.files.forEach { delete(it.toUri()) }
                copy.permission?.let { resolver.releasePermission(it.toUri()) }
            }
            journal.change(export.id) { it.copy(copy = null, isSaveInterrupted = true) }
        }

        private suspend fun saveAll(
            exportId: String,
            files: List<File>,
            destination: ExportDestination,
        ) {
            val created = mutableListOf<Uri>()
            var isComplete = false
            try {
                files.forEach { file ->
                    val target = destination.targetFor(file)
                    created += target
                    journal.change(exportId) { export ->
                        export.copy(copy = export.copy?.run { copy(files = this.files + target.toString()) })
                    }
                    copy(file, target)
                }
                isComplete = true
            } finally {
                if (!isComplete) created.forEach(::delete)
            }
        }

        private fun ExportDestination.targetFor(file: File): Uri =
            when (this) {
                is ExportDestination.Document -> uri.toUri()
                is ExportDestination.Folder -> createIn(uri.toUri(), file.name)
            }

        private fun createIn(
            tree: Uri,
            name: String,
        ): Uri {
            val folder = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            return DocumentsContract.createDocument(resolver, folder, LOT_TYPE, name)
                ?: throw IOException("The folder refused a file")
        }

        private suspend fun copy(
            file: File,
            target: Uri,
        ) {
            // Truncated: a file with the same name may have been longer.
            val output = resolver.openOutputStream(target, "wt") ?: throw IOException("Cannot open the destination")
            val copied = output.use { out -> file.inputStream().use { copy(it, out) } }
            if (copied != file.length()) throw IOException("Incomplete copy")
        }

        private suspend fun copy(
            input: InputStream,
            output: OutputStream,
        ): Long {
            val buffer = ByteArray(COPY_BUFFER_BYTES)
            var copied = 0L
            var read = input.read(buffer)
            while (read >= 0) {
                currentCoroutineContext().ensureActive()
                output.write(buffer, 0, read)
                copied += read
                read = input.read(buffer)
            }
            return copied
        }

        /** An incomplete file would look like an export. */
        private fun delete(target: Uri) {
            try {
                if (DocumentsContract.isDocumentUri(context, target)) DocumentsContract.deleteDocument(resolver, target)
            } catch (e: FileNotFoundException) {
                notDeleted(e)
            } catch (expected: RuntimeException) {
                // The permission is gone, or this place refuses deletions.
                notDeleted(expected)
            }
        }

        private fun notDeleted(cause: Exception) {
            Log.w(TAG, "Incomplete file not deleted: ${cause.javaClass.simpleName}")
        }

        private fun failure(
            cause: Exception,
            error: ExportError,
        ): Outcome.Failure<ExportError> {
            // Only the kind of failure: its message contains the address of the file.
            Log.w(TAG, "Export not saved: ${cause.javaClass.simpleName}")
            return Outcome.Failure(error)
        }
    }

internal fun IOException.toExportError(): ExportError {
    val isFull =
        generateSequence<Throwable>(this) { it.cause }.any {
            it is ErrnoException &&
                it.errno == OsConstants.ENOSPC
        }
    return if (isFull) ExportError.NOT_ENOUGH_SPACE else ExportError.WRITE_FAILED
}
