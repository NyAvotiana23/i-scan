package com.iscan.core.database

import androidx.room3.migration.AutoMigrationSpec
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/** Version 5: tags, and a search index divided by [com.iscan.core.model.SearchScope]. */
internal class AddTags : AutoMigrationSpec {
    override suspend fun onPostMigrate(connection: SQLiteConnection) {
        // The search still finds everything at once. The queue then divides the index, one image after the other.
        connection.execSQL("UPDATE ScanImage SET isOutdated = 1 WHERE ocrStatus NOT IN ('PENDING', 'RUNNING')")
    }
}
