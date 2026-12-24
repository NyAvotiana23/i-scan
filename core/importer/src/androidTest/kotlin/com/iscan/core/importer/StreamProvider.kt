package com.iscan.core.importer

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** Gives files of the cache folder as a stream only, like a cloud application. */
class StreamProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor =
        MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, "last_modified")).apply {
            addRow(arrayOf<Any>("Name given by the provider", MODIFIED_MILLIS))
        }

    override fun openFile(
        uri: Uri,
        mode: String,
    ): ParcelFileDescriptor {
        val file = File(requireNotNull(context).cacheDir, requireNotNull(uri.lastPathSegment))
        return openPipeHelper(uri, "*/*", null, file) { output, _, _, _, source ->
            try {
                // Android closes the pipe itself.
                source?.inputStream()?.use { it.copyTo(FileOutputStream(output.fileDescriptor)) }
            } catch (expected: IOException) {
                // The reader may stop after the first bytes.
            }
        }
    }

    override fun getType(uri: Uri): String? = null

    override fun insert(
        uri: Uri,
        values: ContentValues?,
    ): Uri? = null

    override fun delete(
        uri: Uri,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    companion object {
        const val MODIFIED_MILLIS = 1_700_000_000_000L

        fun uriOf(file: File): String = "content://com.iscan.core.importer.test.stream/${file.name}"
    }
}
