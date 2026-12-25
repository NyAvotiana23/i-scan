package com.iscan.core.database

import android.content.Context
import android.database.SQLException
import android.util.Log
import androidx.room3.executeSQL
import androidx.room3.useWriterConnection
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.iscan.core.model.BackupError
import com.iscan.core.model.CategoryRules
import com.iscan.core.model.ImageStore
import com.iscan.core.model.LibraryContents
import com.iscan.core.model.LibraryDatabase
import com.iscan.core.model.Outcome
import com.iscan.core.model.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.time.DateTimeException
import javax.inject.Inject

private const val TAG = "LibraryDatabase"

/** Columns, indexes, foreign keys, triggers and views, whatever way they were created. */
private const val STRUCTURE =
    """
    SELECT m.name || '.' || c.name || ' ' || c.type || ' ' || c."notnull" || ' ' || c.pk
    FROM sqlite_master AS m JOIN pragma_table_xinfo(m.name) AS c WHERE m.type = 'table'
    UNION ALL
    SELECT 'index ' || m.name || '.' || i.name || ' ' || i."unique" || ' ' || i.partial || ' ' || c.seqno || ' ' ||
        COALESCE(c.name, '')
    FROM sqlite_master AS m JOIN pragma_index_list(m.name) AS i JOIN pragma_index_info(i.name) AS c
    WHERE m.type = 'table'
    UNION ALL
    SELECT 'key ' || m.name || '.' || k."from" || ' ' || k."table" || '.' || COALESCE(k."to", '') || ' ' || k.seq ||
        ' ' || k.on_update || ' ' || k.on_delete
    FROM sqlite_master AS m JOIN pragma_foreign_key_list(m.name) AS k WHERE m.type = 'table'
    UNION ALL
    SELECT m.type || ' ' || m.name || ' ' || m.sql FROM sqlite_master AS m WHERE m.type IN ('trigger', 'view')
    ORDER BY 1
    """

internal class RoomLibraryDatabase
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val database: IScanDatabase,
        private val settings: SettingsRepository,
        private val images: ImageStore,
    ) : LibraryDatabase {
        override val schemaVersion = IScanDatabase.VERSION

        override suspend fun copyTo(target: File): Outcome<LibraryContents, BackupError> =
            try {
                // SQLite makes this copy in one transaction, and leaves out what was deleted.
                database.useWriterConnection { connection ->
                    connection.usePrepared("VACUUM INTO ?") {
                        it.bindText(1, target.path)
                        it.step()
                    }
                }
                withContext(Dispatchers.IO) {
                    Outcome.Success(BundledSQLiteDriver().open(target.path).use { it.contents() })
                }
            } catch (e: SQLException) {
                Log.w(TAG, "Database not copied: ${e.javaClass.simpleName}")
                Outcome.Failure(if (e.isFullPhone()) BackupError.NOT_ENOUGH_SPACE else BackupError.WRITE_FAILED)
            }

        override suspend fun adopt(
            file: File,
            version: Int,
        ): Outcome<LibraryContents, BackupError> =
            withContext(Dispatchers.IO) {
                try {
                    val problem = BundledSQLiteDriver().open(file.path).use { it.problem(version) }
                    if (problem == null) migrate(file) else Outcome.Failure(problem)
                } catch (e: SQLException) {
                    damaged(e, if (e.isFullPhone()) BackupError.NOT_ENOUGH_SPACE else BackupError.DAMAGED)
                } catch (e: IllegalStateException) {
                    // Room does not recognize its tables.
                    damaged(e)
                } catch (e: IllegalArgumentException) {
                    // A value that this application never writes.
                    damaged(e)
                } catch (e: DateTimeException) {
                    // Such as an unknown time zone.
                    damaged(e)
                }
            }

        override suspend fun checkOpening() {
            database.readAll(documentIds = emptyList())
        }

        private fun SQLiteConnection.problem(version: Int): BackupError? {
            val actual = texts("PRAGMA user_version").single().toInt()
            return when {
                actual > schemaVersion -> BackupError.TOO_RECENT
                actual < 1 || actual != version -> BackupError.DAMAGED
                texts("PRAGMA integrity_check") != listOf("ok") -> BackupError.DAMAGED
                texts("PRAGMA foreign_key_check").isNotEmpty() -> BackupError.DAMAGED
                else -> null
            }
        }

        private suspend fun migrate(file: File): Outcome<LibraryContents, BackupError> {
            val restored = openDatabase(context, file.path)
            try {
                if (restored.structure() != database.structure()) return Outcome.Failure(BackupError.DAMAGED)
                restored.useWriterConnection { connection ->
                    // This import read files with a permission that the phone, or another one, has forgotten.
                    connection.executeSQL("DELETE FROM ImportBatch")
                }
                // Their identifiers start the path of every exported file.
                val categories = restored.categories().observeAll().first()
                check(categories.all { CategoryRules.validate(it.toModel().settings) == null }) { "Invalid category" }
                val ids =
                    restored
                        .exports()
                        .observeAll()
                        .first()
                        .map { it.id }
                restored.readAll(ids)
            } finally {
                restored.close()
            }
            return Outcome.Success(BundledSQLiteDriver().open(file.path).use { it.contents() })
        }

        /** Fails on a value that the screens could not show. */
        private suspend fun IScanDatabase.readAll(documentIds: List<Long>) {
            categories().observeAll().first()
            documents().observeSummaries(categoryId = null).first()
            fields().all().forEach { it.toModel() }
            RoomExportPresetRepository(this).presets.first()
            RoomExportStore(this, RulesProvider(this, settings), images).documents(documentIds).collect()
        }

        private suspend fun IScanDatabase.structure(): List<String> =
            useWriterConnection { connection -> connection.usePrepared(STRUCTURE) { it.texts() } }

        private fun damaged(
            cause: Exception,
            error: BackupError = BackupError.DAMAGED,
        ): Outcome.Failure<BackupError> {
            // Only the kind of failure: its message could contain the content of a document.
            Log.w(TAG, "Database refused: ${cause.javaClass.simpleName}")
            return Outcome.Failure(error)
        }
    }

private fun SQLiteConnection.contents() =
    LibraryContents(
        documentCount = texts("SELECT COUNT(*) FROM Document").single().toInt(),
        imageNames = texts("SELECT fileName FROM ScanImage").toSet(),
    )

private fun SQLiteConnection.texts(sql: String): List<String> = prepare(sql).use { it.texts() }

private fun SQLiteStatement.texts(): List<String> =
    buildList {
        while (step()) add(getText(0))
    }
