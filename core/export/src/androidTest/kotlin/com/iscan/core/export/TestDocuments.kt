package com.iscan.core.export

import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsProvider
import java.io.File
import java.io.FileNotFoundException

/** Stands for the files application of the phone: a folder where documents are created, written and deleted. */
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

    override fun isChildDocument(
        parentDocumentId: String,
        documentId: String,
    ) = true

    override fun createDocument(
        parentDocumentId: String,
        mimeType: String,
        displayName: String,
    ): String {
        if (displayName == refusedName) throw FileNotFoundException("Refused")
        File(folder(), displayName).createNewFile()
        return displayName
    }

    override fun deleteDocument(documentId: String) {
        File(folder(), documentId).delete()
    }

    override fun openDocument(
        documentId: String,
        mode: String,
        signal: CancellationSignal?,
    ): ParcelFileDescriptor =
        ParcelFileDescriptor.open(File(folder(), documentId), ParcelFileDescriptor.parseMode(mode))

    private fun folder() = File(checkNotNull(context).filesDir, FOLDER)

    companion object {
        const val FOLDER = "documents"
        private const val AUTHORITY = "com.iscan.core.export.test.documents"
        var refusedName: String? = null

        val tree: Uri = DocumentsContract.buildTreeDocumentUri(AUTHORITY, "root")

        fun document(name: String): Uri = DocumentsContract.buildDocumentUri(AUTHORITY, name)
    }
}
