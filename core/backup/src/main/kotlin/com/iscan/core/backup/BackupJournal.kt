package com.iscan.core.backup

import android.util.Log
import com.iscan.core.model.BackupState
import com.iscan.core.model.isActive
import com.iscan.core.storage.deleteOrLog
import com.iscan.core.storage.writeAtomically
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

private const val TAG = "BackupJournal"

@Serializable
internal data class BackupRequest(
    val id: String,
    /** The file to write or to read. */
    val uri: String,
    val state: BackupState,
    /** The file holds a part of this backup. Until then, it may hold another one that the user keeps. */
    val isWriting: Boolean = false,
)

/** Remembers the request in [file], so that it goes on after the application was closed. */
internal class BackupJournal(
    private val file: File,
) {
    private val request = MutableStateFlow<BackupRequest?>(null)
    private val writing = Mutex()
    private var isLoaded = false

    val state: Flow<BackupState> = request.map { it?.state ?: BackupState.Idle }

    suspend fun current(): BackupRequest? =
        writing.withLock {
            if (!isLoaded) {
                request.value = withContext(Dispatchers.IO) { read() }
                isLoaded = true
            }
            request.value
        }

    /** Returns the former request, if it was already read. */
    suspend fun replace(next: BackupRequest?): BackupRequest? =
        writing.withLock {
            isLoaded = true
            val former = request.value
            request.value = next
            withContext(Dispatchers.IO) { write(next) }
            former
        }

    /** Notes that the file of the request [id] is being written. Returns false if it was cancelled. */
    suspend fun markWriting(id: String): Boolean =
        writing.withLock {
            val marked = request.value?.takeIf { it.id == id }?.copy(isWriting = true) ?: return@withLock false
            request.value = marked
            withContext(Dispatchers.IO) { write(marked) }
            true
        }

    /** Ends the request [id]. Returns false if it was cancelled in the meantime. */
    suspend fun end(
        id: String,
        state: BackupState,
    ): Boolean =
        writing.withLock {
            val ended = request.value?.takeIf { it.id == id }?.copy(state = state) ?: return@withLock false
            request.value = ended
            withContext(Dispatchers.IO) { write(ended) }
            true
        }

    /** Shows a progress, which is not worth saving. */
    fun show(
        id: String,
        state: BackupState,
    ) = request.update { if (it?.id == id && it.state.isActive) it.copy(state = state) else it }

    private fun read(): BackupRequest? =
        try {
            if (file.exists()) Json.decodeFromString<BackupRequest>(file.readText()) else null
        } catch (e: IOException) {
            unreadable(e)
        } catch (e: SerializationException) {
            unreadable(e)
        }

    private fun unreadable(cause: Exception): BackupRequest? {
        Log.w(TAG, "Request forgotten: ${cause.javaClass.simpleName}")
        return null
    }

    private fun write(next: BackupRequest?) {
        try {
            if (next == null) {
                file.deleteOrLog()
            } else {
                file.writeAtomically { it.write(Json.encodeToString(next).toByteArray()) }
            }
        } catch (e: IOException) {
            // The request goes on. It is only lost if the application is closed before its end.
            Log.w(TAG, "Request not saved: ${e.javaClass.simpleName}")
        }
    }
}
