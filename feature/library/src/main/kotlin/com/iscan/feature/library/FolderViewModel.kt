package com.iscan.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.DocumentRepository
import com.iscan.core.model.FolderPreferences
import com.iscan.core.model.FolderRepository
import com.iscan.core.model.Outcome
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Changes made to the folders from the library. The library says which folder is open. */
@HiltViewModel
internal class FolderViewModel
    @Inject
    constructor(
        private val folders: FolderRepository,
        private val documents: DocumentRepository,
        private val preferences: FolderPreferences,
    ) : ViewModel() {
        /** Asked once, after the update that brought the folders. */
        val offersFiling: Boolean
            get() = !preferences.wasFilingOffered

        /** New scans go in the folder open in the library. */
        fun follow(current: Long?) {
            preferences.current = current?.takeIf { it != UNFILED }
        }

        fun create(
            name: String,
            parentId: Long?,
        ) {
            viewModelScope.launch { folders.create(name, parentId?.takeIf { it != UNFILED }) }
        }

        fun rename(
            id: Long,
            name: String,
        ) {
            viewModelScope.launch { folders.rename(id, name) }
        }

        fun delete(id: Long) {
            viewModelScope.launch { folders.delete(id) }
        }

        /** Puts documents in a folder, or in none, then [onDone]. */
        fun file(
            documentIds: Set<Long>,
            folderId: Long?,
            onDone: () -> Unit,
        ) {
            viewModelScope.launch { if (folders.move(documentIds, folderId) is Outcome.Success) onDone() }
        }

        /** Puts every document in no folder into a new one, then opens it; or leaves them when [name] is null. */
        fun answerFiling(
            name: String?,
            onOpen: (Long) -> Unit,
        ) {
            preferences.wasFilingOffered = true
            if (name.isNullOrBlank()) return
            viewModelScope.launch {
                val places = folders.observePlaces().first()
                val unfiled =
                    documents
                        .observeSummaries()
                        .first()
                        .map { it.id }
                        .filterNot { it in places }
                val created = folders.create(name, null)
                if (created is Outcome.Success) {
                    folders.move(unfiled.toSet(), created.value)
                    onOpen(created.value)
                }
            }
        }
    }
