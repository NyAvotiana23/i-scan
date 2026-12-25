package com.iscan.core.backup

import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsProvider
import java.io.File

/** Stands for the files application of the phone. Unlike a plain file, its documents can be deleted by address. */
class TestDocuments : DocumentsProvider() {
    override fun onCreate() = true

    override fun queryRoots(projection: Array<out String>?): Cursor = MatrixCursor(emptyArray())

    override fun queryDocument(
        documentId: String,
        projection: Array<out String>?,
    ): Cursor = MatrixCursor(emptyArray())

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?,
    ): Cursor = MatrixCursor(emptyArray())

    override fun deleteDocument(documentId: String) {
        check(!isBroken) { "Broken" }
        File(folder(), documentId).delete()
    }

    override fun openDocument(
        documentId: String,
        mode: String,
        signal: CancellationSignal?,
    ): ParcelFileDescriptor {
        check(!isBroken) { "Broken" }
        return ParcelFileDescriptor.open(File(folder(), documentId), ParcelFileDescriptor.parseMode(mode))
    }

    private fun folder() = File(checkNotNull(context).filesDir, FOLDER)

    companion object {
        const val FOLDER = "documents"
        private const val AUTHORITY = "com.iscan.core.backup.test.documents"

        /** An application that fails with an exception nobody expects. */
        @Volatile
        var isBroken = false

        fun document(name: String): Uri = DocumentsContract.buildDocumentUri(AUTHORITY, name)
    }
}
