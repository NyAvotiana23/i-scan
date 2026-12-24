package com.iscan.core.storage

import android.content.Context
import android.os.StatFs
import java.io.File
import java.util.concurrent.TimeUnit

/** Private folders of the images. All are on the same volume, so that moving a file is atomic. */
internal class ImageFolders(
    context: Context,
) {
    private val root = context.filesDir

    val images = File(root, "images")
    val thumbnails = File(root, "thumbnails")

    /** Work in progress: one folder per batch. */
    val staging = File(root, "staging")

    /** Images that no document mentions, kept for a few days in case the database is the one that is wrong. */
    val quarantine = File(root, "quarantine")

    val all = listOf(images, thumbnails, staging, quarantine)

    fun create() = all.forEach { it.createFolder() }

    /** Deletes what has been set aside for long enough, or everything when a scan needs the space. */
    fun purgeQuarantine() {
        val limit = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(ImageConfig.QUARANTINE_DAYS)
        val isShort = freeBytes() < ImageConfig.MIN_FREE_BYTES_FOR_SCAN
        quarantine.children().filter { isShort || it.lastModified() < limit }.forEach { it.deleteOrLog() }
    }

    fun isolate(file: File) {
        // The delay starts now, not when the image was scanned.
        file.setLastModified(System.currentTimeMillis())
        file.moveTo(File(quarantine, file.name))
    }

    fun freeBytes(): Long = StatFs(root.path).availableBytes
}
