package com.iscan.core.backup

import com.iscan.core.model.BackupError
import com.iscan.core.model.BackupState
import com.iscan.core.model.ImageStore
import com.iscan.core.model.LibraryContents
import com.iscan.core.model.LibraryDatabase
import com.iscan.core.model.Outcome
import com.iscan.core.model.SettingsFile
import com.iscan.core.model.StorageMonitor
import com.iscan.core.storage.createFolder
import com.iscan.core.storage.deleteOrLog
import java.io.File
import java.io.IOException
import javax.inject.Inject

/** Writes the whole library in a file. */
internal class LibrarySaver
    @Inject
    constructor(
        private val library: LibraryDatabase,
        private val images: ImageStore,
        private val settings: SettingsFile,
        private val storage: StorageMonitor,
        private val document: BackupDocument,
        private val workspace: BackupWorkspace,
    ) {
        suspend fun save(task: BackupTask): BackupState {
            val copy = File(workspace.folder.apply { createFolder() }, DATABASE_ENTRY)
            copy.deleteOrLog()
            if (storage.freeBytes() < workspace.databaseBytes() + RESERVED_BYTES) refuse(BackupError.NOT_ENOUGH_SPACE)
            try {
                // An image deleted after the copy of the database is still mentioned in it.
                return BackupState.Saved(images.withoutDeletions { write(task, copy) }.toSummary())
            } finally {
                copy.deleteOrLog()
            }
        }

        private suspend fun write(
            task: BackupTask,
            copy: File,
        ): BackupManifest {
            val contents =
                when (val copied = library.copyTo(copy)) {
                    is Outcome.Success -> copied.value
                    is Outcome.Failure -> refuse(copied.error)
                }
            val source = sourceOf(contents, copy)
            val available = document.freeBytes(task.uri)
            if (available != null && available < source.totalBytes + RESERVED_BYTES) {
                refuse(BackupError.NOT_ENOUGH_SPACE)
            }
            val progress = ProgressFilter { task.show(BackupState.Saving(it)) }
            // Opening the file empties it.
            task.ensureWanted()
            var written = 0L
            val manifest =
                document.write(task.uri) { file ->
                    // From here on, what the file held before is lost.
                    task.noteWriting()
                    val counted = CountingOutput(file)
                    val buffered = counted.buffered()
                    BackupWriter(buffered, progress::report).write(source).also {
                        buffered.flush()
                        written = counted.count
                    }
                }
            // An online storage may not know the size yet, and says zero.
            val size = document.size(task.uri) ?: 0
            if (size in 1 until written) throw IOException("Incomplete file")
            return manifest
        }

        private fun sourceOf(
            contents: LibraryContents,
            copy: File,
        ) = BackupSource(
            database = copy,
            settings = settings.file,
            images = contents.imageNames.map(images::imageFile),
            thumbnails = contents.imageNames.map(images::thumbnailFile),
            manifest =
                BackupManifest(
                    format = FORMAT_VERSION,
                    schema = library.schemaVersion,
                    appVersion = workspace.appVersion,
                    createdAtMillis = System.currentTimeMillis(),
                    documentCount = contents.documentCount,
                    files = emptyList(),
                ),
        )
    }
