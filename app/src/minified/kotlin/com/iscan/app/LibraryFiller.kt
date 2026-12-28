package com.iscan.app

import android.content.Context
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.io.File

/** Far above the rows created by the application, whose identifiers start at 1. */
private const val FIRST_ID = 10_000

/** Copies a card many times, straight into the database: scanning a thousand cards would take the CI an hour. */
internal class LibraryFiller(
    private val context: Context,
) {
    fun fill(
        documentId: Long,
        copies: Int,
    ) {
        val connection = BundledSQLiteDriver().open(context.getDatabasePath("i-scan.db").path)
        try {
            // The application may still be writing: without this, the first conflict would end the measure.
            connection.execSQL("PRAGMA busy_timeout = 30000")
            copyFiles(connection.fileNameOf(documentId), copies)
            connection.execSQL("BEGIN IMMEDIATE")
            statements(documentId, copies).forEach(connection::execSQL)
            connection.execSQL("COMMIT")
        } finally {
            connection.close()
        }
    }

    private fun SQLiteConnection.fileNameOf(documentId: Long): String =
        prepare("SELECT fileName FROM ScanImage JOIN Part ON Part.id = partId WHERE documentId = $documentId")
            .use { row ->
                row.step()
                row.getText(0)
            }

    /** Each copy has its own thumbnail to decode. The image is never shown: the thumbnail is enough. */
    private fun copyFiles(
        fileName: String,
        copies: Int,
    ) {
        val thumbnail = File(context.filesDir, "thumbnails/$fileName")
        (1..copies).forEach { copy ->
            listOf("thumbnails", "images").forEach { folder ->
                thumbnail.copyTo(File(context.filesDir, "$folder/$copy-$fileName"))
            }
        }
    }

    /** Every copy has one part and one image, with the same identifier as its document. */
    private fun statements(
        documentId: Long,
        copies: Int,
    ): List<String> {
        val numbers =
            "(WITH RECURSIVE Numbers(n) AS (SELECT 1 UNION ALL SELECT n + 1 FROM Numbers WHERE n < $copies) " +
                "SELECT n FROM Numbers)"
        val part = "(SELECT id FROM Part WHERE documentId = $documentId)"
        val image = "(SELECT id FROM ScanImage WHERE partId = $part)"
        return listOf(
            "INSERT INTO Document(id, categoryId, number, label, addedAt, zoneId, source, autoLabel) " +
                "SELECT $FIRST_ID + n, categoryId, $FIRST_ID + n, label || ' ' || n, addedAt + n, zoneId, source, " +
                "autoLabel || ' ' || n FROM Document, $numbers WHERE id = $documentId",
            "INSERT INTO Part(id, documentId, position) " +
                "SELECT $FIRST_ID + n, $FIRST_ID + n, position FROM Part, $numbers WHERE id = $part",
            "INSERT INTO ScanImage(id, partId, position, fileName, widthPx, heightPx, source, ocrStatus, attempts, " +
                "isReduced, followUpAttempts, isOutdated) SELECT $FIRST_ID + n, $FIRST_ID + n, position, " +
                "n || '-' || fileName, widthPx, heightPx, source, ocrStatus, attempts, isReduced, followUpAttempts, " +
                "isOutdated FROM ScanImage, $numbers WHERE id = $image",
            "INSERT INTO OcrResult(imageId, text, engine, readAt) " +
                "SELECT $FIRST_ID + n, text, engine, readAt FROM OcrResult, $numbers WHERE imageId = $image",
            "INSERT INTO ExtractedField(imageId, field, raw, valueKey, isFromCorrection) " +
                "SELECT $FIRST_ID + n, field, raw, valueKey, isFromCorrection FROM ExtractedField, $numbers " +
                "WHERE imageId = $image",
            // Its trigger fills the index.
            "INSERT INTO SearchEntry(documentId, partId, content) SELECT $FIRST_ID + n, " +
                "CASE WHEN partId IS NULL THEN NULL ELSE $FIRST_ID + n END, content || ' ' || n " +
                "FROM SearchEntry, $numbers WHERE documentId = $documentId",
        )
    }
}
