package com.iscan.core.storage

import android.content.Context
import com.iscan.core.model.StorageMonitor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal class FileStorageMonitor(
    context: Context,
) : StorageMonitor {
    private val folders = ImageFolders(context)

    override suspend fun hasSpaceForScan(): Boolean =
        withContext(Dispatchers.IO) {
            folders.purgeQuarantine()
            folders.freeBytes() >= ImageConfig.MIN_FREE_BYTES_FOR_SCAN
        }

    override suspend fun usedBytes(): Long =
        withContext(Dispatchers.IO) {
            folders.all.sumOf { folder -> folder.walk().filter(File::isFile).sumOf(File::length) }
        }

    override suspend fun freeBytes(): Long = withContext(Dispatchers.IO) { folders.freeBytes() }
}
