package com.iscan.feature.importer

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject

private const val TAG = "DraftStore"

/** Keeps the draft of an import in a private file: a large batch does not fit in the saved state of Android. */
internal class DraftStore(
    private val folder: File,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(File(context.filesDir, "import-drafts"))

    /** Returns null when there is none, or when another version wrote it. */
    suspend fun load(id: String): ImportDraft? =
        withContext(dispatcher) {
            try {
                fileOf(id).takeIf { it.exists() }?.let { ImportDraft.fromJson(it.readText()) }
            } catch (e: IOException) {
                logged(e)
            } catch (e: IllegalArgumentException) {
                logged(e)
            }
        }

    /** After a failure, the draft is only lost if Android closes the application. */
    suspend fun save(
        id: String,
        draft: ImportDraft,
    ) = withContext(dispatcher) {
        try {
            folder.mkdirs()
            // In two steps: an interruption leaves the previous version whole.
            val temporary = File(folder, "$id.tmp")
            temporary.writeText(draft.toJson())
            if (!temporary.renameTo(fileOf(id))) throw IOException("Could not move the draft")
        } catch (e: IOException) {
            logged(e)
        }
    }

    fun delete(id: String) {
        fileOf(id).delete()
    }

    /** Deletes what a screen closed with the application left behind. */
    suspend fun deleteOthers(id: String) {
        withContext(dispatcher) {
            folder
                .listFiles()
                .orEmpty()
                .filter { it != fileOf(id) }
                .forEach { it.delete() }
        }
    }

    private fun fileOf(id: String) = File(folder, "$id.json")

    private fun logged(cause: Exception): Nothing? {
        // Only the kind of failure: its message could contain the name of a file.
        Log.w(TAG, "Draft not kept: ${cause.javaClass.simpleName}")
        return null
    }
}
