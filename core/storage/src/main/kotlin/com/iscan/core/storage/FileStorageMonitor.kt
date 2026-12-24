package com.iscan.core.storage

import com.iscan.core.model.StorageMonitor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

internal class FileStorageMonitor
    @Inject
    constructor(
        private val folders: ImageFolders,
    ) : StorageMonitor {
        override suspend fun hasSpaceForScan(): Boolean = freeBytes() >= ImageConfig.MIN_FREE_BYTES_FOR_SCAN

        override suspend fun usedBytes(): Long =
            withContext(Dispatchers.IO) {
                folders.all.sumOf { folder -> folder.listFiles().orEmpty().sumOf(File::length) }
            }

        override suspend fun freeBytes(): Long = withContext(Dispatchers.IO) { folders.freeBytes() }
    }
