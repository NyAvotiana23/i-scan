package com.iscan.core.storage

import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

private const val TAG = "ImageStore"
private const val TEMPORARY_SUFFIX = ".tmp"

// Without these precautions, a power cut can lose a file that was written several seconds before.

/** Writes the whole file or nothing. */
fun File.writeAtomically(write: (OutputStream) -> Unit) {
    val temporary = File(path + TEMPORARY_SUFFIX)
    try {
        FileOutputStream(temporary).use { output ->
            write(output)
            output.fd.sync()
        }
        temporary.moveTo(this)
    } finally {
        // After a failure, it would take the space that is missing.
        temporary.deleteOrLog()
    }
}

/** Both files are on the same volume: the move happens completely or not at all. */
fun File.moveTo(target: File) {
    Files.move(toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
}

/** Makes the content of a file, or the list of files of a folder, survive a power cut. */
fun File.sync() {
    try {
        val descriptor = Os.open(path, OsConstants.O_RDONLY, 0)
        try {
            Os.fsync(descriptor)
        } finally {
            Os.close(descriptor)
        }
    } catch (e: ErrnoException) {
        throw IOException("Could not synchronize a file", e)
    }
}

fun File.createFolder() {
    if (!isDirectory && !mkdirs()) throw IOException("Could not create a folder")
}

fun File.children(): List<File> = listFiles().orEmpty().toList()

fun File.deleteOrLog() {
    // What is left behind only takes space: the cleaning at startup tries again.
    if (exists() && !deleteRecursively()) Log.w(TAG, "Could not delete a file")
}
