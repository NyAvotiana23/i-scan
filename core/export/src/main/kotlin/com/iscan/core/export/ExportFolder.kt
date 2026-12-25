package com.iscan.core.export

import java.io.File
import java.util.concurrent.TimeUnit

/** Time left to the application that received the files. */
internal const val SHARED_HOURS = 1L

private const val SHARED_SUFFIX = ".shared"

/**
 * Finished exports, each in a folder with its identifier. The only folder that the application ever shares.
 *
 * A mark next to the folder of an export says when it was shared. It lives and disappears with the files, even when
 * another export has replaced this one in the journal.
 */
internal class ExportFolder(
    val directory: File,
) {
    fun of(id: String) = File(directory, id)

    fun markShared(id: String) {
        val mark = File(directory, id + SHARED_SUFFIX)
        // Shared again: the hour starts again.
        if (!mark.createNewFile()) mark.setLastModified(System.currentTimeMillis())
    }

    /** Deletes every export except [currentId] and those another application may still be reading. */
    fun clean(currentId: String?) {
        val entries = directory.listFiles().orEmpty()
        val limit = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(SHARED_HOURS)
        val kept =
            entries
                .filter { it.name.endsWith(SHARED_SUFFIX) && it.lastModified() > limit }
                .map { it.name.removeSuffix(SHARED_SUFFIX) } + listOfNotNull(currentId)
        entries.filter { it.name.removeSuffix(SHARED_SUFFIX) !in kept }.forEach { it.deleteRecursively() }
    }
}
