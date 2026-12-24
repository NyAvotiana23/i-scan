package com.iscan.core.storage

import android.content.Context
import android.os.StatFs
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject

/** Private folders of the images. All are on the same volume, so that moving a file is atomic. */
internal class ImageFolders
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) {
        private val root = context.filesDir

        val images = File(root, "images")
        val thumbnails = File(root, "thumbnails")
        val stagedImages = File(root, "staging/images")
        val stagedThumbnails = File(root, "staging/thumbnails")

        val all = listOf(images, thumbnails, stagedImages, stagedThumbnails)

        /** False only when the volume is full or damaged. */
        fun create(): Boolean = all.all { it.isDirectory || it.mkdirs() }

        fun freeBytes(): Long = StatFs(root.path).availableBytes
    }
