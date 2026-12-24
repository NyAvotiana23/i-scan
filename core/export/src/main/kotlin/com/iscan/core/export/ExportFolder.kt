package com.iscan.core.export

import java.io.File

/** Finished exports, until they are saved or shared. The only folder that the application ever shares. */
internal class ExportFolder(
    val directory: File,
) {
    fun clear() {
        directory.listFiles().orEmpty().forEach { it.deleteRecursively() }
    }
}
