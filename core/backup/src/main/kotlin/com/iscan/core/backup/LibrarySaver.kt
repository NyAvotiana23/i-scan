package com.iscan.core.backup

import com.iscan.core.model.BackupError
import com.iscan.core.model.BackupState
import com.iscan.core.model.ImageStore
import com.iscan.core.model.LibraryDatabase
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
        suspend fun save(
            uri: String,
            show: (BackupState) -> Unit,
        ): BackupState {
            val copy = File(workspace.folder.apply { createFolder() }, DATABASE_ENTRY)
            copy.deleteOrLog()
            if (storage.freeBytes() < workspace.databaseBytes() + RESERVED_BYTES) refuse(BackupError.NOT_ENOUGH_SPACE)
            try {
                // An image deleted after the copy of the database is still mentioned in it.
                return BackupState.Saved(images.withoutDeletions { write(uri, copy, show) }.toSummary())
            } finally {
                copy.deleteOrLog()
            }
        }

        private suspend fun write(
            uri: String,
            copy: File,
            show: (BackupState) -> Unit,
        ): BackupManifest {
            val contents = library.copyTo(copy)
            val source =
                BackupSource(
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
            val available = document.freeBytes(uri)
            if (available != null && available < source.totalBytes + RESERVED_BYTES) {
                refuse(BackupError.NOT_ENOUGH_SPACE)
            }
            val progress = ProgressFilter { show(BackupState.Saving(it)) }
            // A failure while closing means that the end was not written.
            val counted = CountingOutput(document.write(uri))
            val manifest = counted.buffered().use { BackupWriter(it, progress::report).write(source) }
            // An online storage may not know the size yet, and says zero.
            val size = document.size(uri) ?: 0
            if (size in 1 until counted.count) throw IOException("Incomplete file")
            return manifest
        }
    }
