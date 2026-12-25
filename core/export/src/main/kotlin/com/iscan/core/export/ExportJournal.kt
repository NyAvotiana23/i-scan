package com.iscan.core.export

import android.util.Log
import com.iscan.core.model.ExportResult
import com.iscan.core.model.ExportState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.OffsetDateTime

private const val TAG = "ExportJournal"

/** Remembers the export in [file], so that it goes on after the application was closed. */
internal class ExportJournal(
    private val file: File,
    private val folder: ExportFolder,
) {
    private data class Entry(
        val export: StoredExport,
        val state: ExportState,
    )

    private val entry = MutableStateFlow<Entry?>(null)
    private val writing = Mutex()
    private var isLoaded = false

    val state: Flow<ExportState> = entry.map { it?.state ?: ExportState.Idle }

    /** Returns the current export, read from the phone the first time. */
    suspend fun current(): StoredExport? =
        writing.withLock {
            if (!isLoaded) {
                entry.value = withContext(Dispatchers.IO) { read() }?.let(::entryOf)
                isLoaded = true
            }
            entry.value?.export
        }

    /** Starts to follow [export], or nothing when it is null. */
    suspend fun replace(
        export: StoredExport?,
        state: ExportState = ExportState.Idle,
    ) = writing.withLock {
        isLoaded = true
        entry.value = export?.let { Entry(it, state) }
        withContext(Dispatchers.IO) { write(export) }
    }

    /** Changes the export [id]. Does nothing if it was cancelled in the meantime. */
    suspend fun change(
        id: String,
        change: (StoredExport) -> StoredExport,
    ) = writing.withLock {
        val current = entry.value?.export?.takeIf { it.id == id } ?: return@withLock
        val changed = change(current)
        entry.value = entryOf(changed)
        withContext(Dispatchers.IO) { write(changed) }
    }

    /** Shows the progress of the export [id], which is not worth saving. */
    fun show(
        id: String,
        state: ExportState,
    ) = entry.update { if (it?.export?.id == id) it.copy(state = state) else it }

    /** Back to the choices when Android emptied the cache: there is no file left to give. */
    private fun entryOf(export: StoredExport): Entry {
        val result = export.result
        val state =
            when {
                export.error != null -> ExportState.Failed(export.error)
                result != null -> export.toDone(result)
                else -> ExportState.Running(imagesDone = 0, imageCount = 0)
            }
        val isMissing = state is ExportState.Done && state.result.files.any { !it.exists() }
        return Entry(export, if (isMissing) ExportState.Idle else state)
    }

    private fun StoredExport.toDone(result: StoredResult) =
        ExportState.Done(
            result =
                ExportResult(
                    files = result.files.map { File(folder.of(id), it) },
                    content = content,
                    documentCount = result.documentCount,
                    totalBytes = result.totalBytes,
                    prompt = result.prompt,
                    exportedAt = OffsetDateTime.parse(exportedAt),
                ),
            isDelivered = isSaved || isShared,
            isSaveInterrupted = isSaveInterrupted,
        )

    private fun read(): StoredExport? =
        try {
            if (file.exists()) Json.decodeFromString<StoredExport>(file.readText()) else null
        } catch (e: IOException) {
            unreadable(e)
        } catch (e: SerializationException) {
            unreadable(e)
        }

    private fun unreadable(cause: Exception): StoredExport? {
        Log.w(TAG, "Export forgotten: ${cause.javaClass.simpleName}")
        return null
    }

    private fun write(export: StoredExport?) {
        try {
            if (export == null) {
                Files.deleteIfExists(file.toPath())
            } else {
                val copy = File(file.path + ".new")
                copy.writeText(Json.encodeToString(export))
                Files.move(copy.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (e: IOException) {
            // The export goes on. It is only lost if the application is closed before its end.
            Log.w(TAG, "Export not saved: ${e.javaClass.simpleName}")
        }
    }
}
