package com.iscan.core.storage

import android.content.Context
import com.iscan.core.model.StorageMonitor
import com.iscan.core.model.StorageUsage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal class FileStorageMonitor(
    private val context: Context,
) : StorageMonitor {
    private val folders = ImageFolders(context)

    /** The last two are those of `:core:backup`: a whole library, checked or being replaced, can be in « restore ». */
    private val temporaryFolders =
        listOf(folders.staging, folders.quarantine, context.cacheDir) +
            listOf("backup", "restore").map { File(context.filesDir, it) }

    override suspend fun hasSpaceForScan(): Boolean =
        withContext(Dispatchers.IO) {
            folders.purgeQuarantine()
            folders.freeBytes() >= ImageConfig.MIN_FREE_BYTES_FOR_SCAN
        }

    override suspend fun usage(): StorageUsage =
        withContext(Dispatchers.IO) {
            StorageUsage(
                images = sizeOf(folders.images, folders.thumbnails),
                // The whole folder: SQLite writes other files next to the database.
                database = sizeOf(context.getDatabasePath("any").parentFile),
                temporary = temporaryFolders.sumOf { sizeOf(it) },
            )
        }

    override suspend fun freeBytes(): Long = withContext(Dispatchers.IO) { folders.freeBytes() }

    private fun sizeOf(vararg roots: File?): Long =
        roots.filterNotNull().sumOf { root -> root.walk().filter(File::isFile).sumOf(File::length) }
}
