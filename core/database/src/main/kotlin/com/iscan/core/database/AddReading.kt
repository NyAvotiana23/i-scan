package com.iscan.core.database

import androidx.room3.migration.AutoMigrationSpec
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/** Version 2: text recognition, corrections and search. Room creates the new tables and columns by itself. */
internal class AddReading : AutoMigrationSpec {
    override suspend fun onPostMigrate(connection: SQLiteConnection) {
        // Nothing was read before this version: every image enters the queue.
        connection.execSQL("UPDATE ScanImage SET ocrStatus = 'PENDING'")
        // Until then, a document can already be found by its number.
        connection.execSQL(
            """
            INSERT INTO SearchEntry (documentId, partId, content)
            SELECT Document.id, NULL, Counter.prefix || '-' || printf('%03d', Document.number)
            FROM Document JOIN Counter ON Counter.categoryId = Document.categoryId
            """.trimIndent(),
        )
        // The triggers that feed the index are only created after this step.
        connection.execSQL("INSERT INTO SearchIndex(SearchIndex) VALUES('rebuild')")
    }
}
