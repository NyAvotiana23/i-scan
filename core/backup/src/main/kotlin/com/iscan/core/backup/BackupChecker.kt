package com.iscan.core.backup

import com.iscan.core.model.BackupError
import com.iscan.core.model.BackupState
import com.iscan.core.model.LibraryDatabase
import com.iscan.core.model.Outcome
import com.iscan.core.model.SettingsFile
import com.iscan.core.model.StorageMonitor
import com.iscan.core.storage.createFolder
import com.iscan.core.storage.sync
import kotlinx.coroutines.runBlocking
import java.io.File
import javax.inject.Inject

/** Prepares the library of a backup next to the current one, which does not change. */
internal class BackupChecker
    @Inject
    constructor(
        private val library: LibraryDatabase,
        private val settings: SettingsFile,
        private val storage: StorageMonitor,
        private val document: BackupDocument,
        private val swap: LibrarySwap,
    ) {
        suspend fun check(
            uri: String,
            show: (BackupState) -> Unit,
        ): BackupState {
            swap.clear()
            swap.prepared.createFolder()
            val size = document.size(uri)
            if (storage.freeBytes() < (size ?: 0) + RESERVED_BYTES) refuse(BackupError.NOT_ENOUGH_SPACE)
            val progress = ProgressFilter { show(BackupState.Checking(it)) }
            val reader =
                BackupReader(
                    folder = swap.prepared,
                    // The reader asks from time to time, in the middle of a copy that cannot be suspended.
                    freeBytes = { runBlocking { storage.freeBytes() } },
                    onRead = { read -> if (size != null && size > 0) progress.report(read.toFloat() / size) },
                )
            val manifest = document.read(uri).buffered().use { reader.extract(it) }
            checkContents(manifest)
            return BackupState.Ready(manifest.toSummary())
        }

        private suspend fun checkContents(manifest: BackupManifest) {
            if (manifest.schema > library.schemaVersion) refuse(BackupError.TOO_RECENT)
            val file = File(swap.prepared, DATABASE_ENTRY)
            val contents =
                when (val adopted = library.adopt(file, manifest.schema)) {
                    is Outcome.Success -> adopted.value
                    is Outcome.Failure -> refuse(adopted.error)
                }
            // It may have been brought to the current version.
            file.sync()
            val present = manifest.files.map { it.path }.toSet()
            val lost = contents.imageNames.filter { "$IMAGES/$it" !in present } - manifest.missingImages.toSet()
            val saved = File(swap.prepared, SETTINGS_FILE)
            val isValid =
                lost.isEmpty() &&
                    contents.documentCount == manifest.documentCount &&
                    (!saved.exists() || settings.isValid(saved))
            if (!isValid) refuse(BackupError.DAMAGED)
            swap.prepared
                .walk()
                .filter { it.isDirectory }
                .forEach { it.sync() }
        }
    }
