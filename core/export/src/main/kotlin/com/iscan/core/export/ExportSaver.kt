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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject

private const val TAG = "ExportSaver"
private const val COPY_BUFFER_BYTES = 64 * 1024

/** Only the lots of a ZIP export go to a folder. */
private const val LOT_TYPE = "application/zip"

/** Copies an export where the user wants it: all of its files, or none. */
internal class ExportSaver
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        private val resolver: ContentResolver = context.contentResolver

        suspend fun save(
            files: List<File>,
            destination: ExportDestination,
        ): Outcome<Unit, ExportError> =
            withContext(Dispatchers.IO) {
                try {
                    saveAll(files, destination)
                    Outcome.Success(Unit)
                } catch (e: IOException) {
                    failure(e, e.toExportError())
                } catch (e: SecurityException) {
                    // The permission given by the picker is gone.
                    failure(e, ExportError.WRITE_FAILED)
                } catch (e: IllegalArgumentException) {
                    // The address no longer leads to a document.
                    failure(e, ExportError.WRITE_FAILED)
                }
            }

        private suspend fun saveAll(
            files: List<File>,
            destination: ExportDestination,
        ) {
            val created = mutableListOf<Uri>()
            var isComplete = false
            try {
                files.forEach { file ->
                    val target = destination.targetFor(file)
                    created += target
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
            } catch (e: SecurityException) {
                notDeleted(e)
            } catch (e: UnsupportedOperationException) {
                notDeleted(e)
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
