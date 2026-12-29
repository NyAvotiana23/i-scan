package com.iscan.core.database

import com.iscan.core.model.Folder
import com.iscan.core.model.FolderError
import com.iscan.core.model.FolderRepository
import com.iscan.core.model.Outcome
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject

internal class RoomFolderRepository
    @Inject
    constructor(
        private val database: IScanDatabase,
    ) : FolderRepository {
        private val folders = database.folders()

        override fun observeAll(): Flow<List<Folder>> =
            folders.observeAll().map { rows -> rows.map { it.toModel() } }.distinctUntilChanged()

        override fun observePlaces(): Flow<Map<Long, Long>> =
            folders
                .observePlaces()
                .map { rows ->
                    rows.associate { it.documentId to it.folderId }
                }.distinctUntilChanged()

        override suspend fun create(
            name: String,
            parentId: Long?,
        ): Outcome<Long, FolderError> =
            database.writeSafely(FolderError::Storage) {
                when {
                    name.isBlank() -> Outcome.Failure(FolderError.NameBlank)
                    parentId != null && folders.count(parentId) == 0 -> Outcome.Failure(FolderError.NotFound)
                    else -> Outcome.Success(folders.insert(FolderEntity(name = name.trim(), parentId = parentId)))
                }
            }

        override suspend fun rename(
            id: Long,
            name: String,
        ): Outcome<Unit, FolderError> =
            database.writeSafely(FolderError::Storage) {
                when {
                    name.isBlank() -> Outcome.Failure(FolderError.NameBlank)
                    folders.rename(id, name.trim()) == 0 -> Outcome.Failure(FolderError.NotFound)
                    else -> Outcome.Success(Unit)
                }
            }

        override suspend fun delete(id: Long): Outcome<Unit, FolderError> =
            database.writeSafely(FolderError::Storage) {
                if (folders.delete(id) == 0) Outcome.Failure(FolderError.NotFound) else Outcome.Success(Unit)
            }

        override suspend fun move(
            documentIds: Set<Long>,
            folderId: Long?,
        ): Outcome<Unit, FolderError> =
            database.writeSafely(FolderError::Storage) {
                // A document deleted meanwhile is simply not moved.
                val present = database.documents().find(documentIds).map { it.id }
                when {
                    folderId == null -> {
                        folders.takeOut(present)
                        Outcome.Success(Unit)
                    }

                    folders.count(folderId) == 0 -> {
                        Outcome.Failure(FolderError.NotFound)
                    }

                    else -> {
                        folders.place(present.map { DocumentFolderEntity(it, folderId) })
                        Outcome.Success(Unit)
                    }
                }
            }
    }
