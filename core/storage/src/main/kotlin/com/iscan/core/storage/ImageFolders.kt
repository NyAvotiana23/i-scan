package com.iscan.core.storage

import android.content.Context
import android.os.StatFs
import java.io.File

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

    fun freeBytes(): Long = StatFs(root.path).availableBytes
}
