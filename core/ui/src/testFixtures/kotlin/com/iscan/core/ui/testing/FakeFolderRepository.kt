package com.iscan.core.ui.testing

import com.iscan.core.model.Folder
import com.iscan.core.model.FolderError
import com.iscan.core.model.FolderPreferences
import com.iscan.core.model.FolderRepository
import com.iscan.core.model.Outcome
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** Keeps folders in memory and accepts everything. */
class FakeFolderRepository(
    vararg folders: Folder,
    places: Map<Long, Long> = emptyMap(),
) : FolderRepository {
    val all = MutableStateFlow(folders.toList())
    val placed = MutableStateFlow(places)

    override fun observeAll(): Flow<List<Folder>> = all

    override fun observePlaces(): Flow<Map<Long, Long>> = placed

    override suspend fun create(
        name: String,
        parentId: Long?,
    ): Outcome<Long, FolderError> {
        val id = (all.value.maxOfOrNull { it.id } ?: 0) + 1
        all.update { it + Folder(id, name, parentId) }
        return Outcome.Success(id)
    }

    override suspend fun rename(
        id: Long,
        name: String,
    ): Outcome<Unit, FolderError> {
        all.update { folders -> folders.map { if (it.id == id) it.copy(name = name) else it } }
        return Outcome.Success(Unit)
    }

    override suspend fun delete(id: Long): Outcome<Unit, FolderError> {
        all.update { folders -> folders.filterNot { it.id == id } }
        placed.update { places -> places.filterValues { it != id } }
        return Outcome.Success(Unit)
    }

    override suspend fun move(
        documentIds: Set<Long>,
        folderId: Long?,
    ): Outcome<Unit, FolderError> {
        placed.update { places ->
            if (folderId == null) places - documentIds else places + documentIds.associateWith { folderId }
        }
        return Outcome.Success(Unit)
    }
}

class FakeFolderPreferences(
    override var current: Long? = null,
    override var wasFilingOffered: Boolean = true,
) : FolderPreferences
