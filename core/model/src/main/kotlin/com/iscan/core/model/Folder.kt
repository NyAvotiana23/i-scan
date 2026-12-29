package com.iscan.core.model

import kotlinx.coroutines.flow.Flow

/** Where the user files documents. A folder can hold other folders. */
data class Folder(
    val id: Long,
    val name: String,
    /** Null at the top. */
    val parentId: Long?,
)

sealed interface FolderError {
    data object NotFound : FolderError

    data object NameBlank : FolderError

    /** The phone could not save the change. */
    data class Storage(
        val cause: StorageError,
    ) : FolderError
}

/** Folders, and the folder of each document. A document is in one folder at most. */
interface FolderRepository {
    /** Emits every folder, by name. */
    fun observeAll(): Flow<List<Folder>>

    /** Emits the folder of each document. A document that is in none is missing. */
    fun observePlaces(): Flow<Map<Long, Long>>

    suspend fun create(
        name: String,
        parentId: Long?,
    ): Outcome<Long, FolderError>

    suspend fun rename(
        id: Long,
        name: String,
    ): Outcome<Unit, FolderError>

    /** Deletes a folder and the folders inside it. Their documents stay, out of any folder. */
    suspend fun delete(id: Long): Outcome<Unit, FolderError>

    /** Puts documents in a folder, or takes them out of theirs when [folderId] is null. */
    suspend fun move(
        documentIds: Set<Long>,
        folderId: Long?,
    ): Outcome<Unit, FolderError>
}

/** Remembered on the phone. */
interface FolderPreferences {
    /** Folder open in the library: new scans go there. Null outside any folder. */
    var current: Long?

    /** The user was offered to file the scans made before the folders existed. */
    var wasFilingOffered: Boolean
}
