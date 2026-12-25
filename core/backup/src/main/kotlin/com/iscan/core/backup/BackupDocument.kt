package com.iscan.core.backup

import android.content.Context
import android.content.Intent
import android.content.UriPermission
import android.net.Uri
import android.provider.DocumentsContract
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.Log
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject

private const val TAG = "BackupDocument"
private const val GRANTS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

/** The file chosen by the user, on the phone or in another application. */
internal class BackupDocument
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        private val resolver = context.contentResolver

        /** The permission given by the picker otherwise ends with the application. */
        fun keepAccess(uri: String) = change { resolver.takePersistableUriPermission(uri.toUri(), GRANTS) }

        /**
         * Gives the file to [block], then waits until the disk has it: the user may remove a memory card at once.
         *
         * Truncated: a file with the same name may have been longer.
         */
        suspend fun <T> write(
            uri: String,
            block: suspend (OutputStream) -> T,
        ): T {
            val file = resolver.openAssetFileDescriptor(uri.toUri(), "wt")
            return (file ?: throw IOException("Cannot open the destination")).createOutputStream().use { output ->
                block(output).also { output.sync() }
            }
        }

        fun read(uri: String): InputStream =
            resolver.openInputStream(uri.toUri()) ?: throw IOException("Cannot open the backup")

        /** Null when the other application does not tell. */
        fun size(uri: String): Long? =
            resolver.openAssetFileDescriptor(uri.toUri(), "r")?.use { file -> file.length.takeIf { it >= 0 } }

        /**
         * Free space where the file is. Null when it is not on a disk of the phone.
         *
         * Opened to be read: opening it to be written would empty it.
         */
        fun freeBytes(uri: String): Long? =
            try {
                resolver.openFileDescriptor(uri.toUri(), "r")?.use { file ->
                    val disk = Os.fstatvfs(file.fileDescriptor)
                    (disk.f_bavail * disk.f_frsize).takeIf { disk.f_blocks > 0 }
                }
            } catch (e: ErrnoException) {
                Log.i(TAG, "Unknown free space: ${e.errno}")
                null
            } catch (e: FileNotFoundException) {
                // Not created yet, or an application that does not let the file be read.
                Log.i(TAG, "Unknown free space: ${e.javaClass.simpleName}")
                null
            }

        /**
         * Deletes the file of a request that failed: incomplete, it would look like a backup.
         *
         * If nothing was written, the user may have chosen to replace an older backup, which must stay. Only the
         * empty file that the picker has just created is then deleted.
         */
        fun discard(request: BackupRequest) {
            if (request.isWriting || isEmpty(request.uri)) delete(request.uri)
        }

        /** The size that the other application announces cannot be trusted. */
        private fun isEmpty(uri: String): Boolean =
            try {
                read(uri).use { it.read() } < 0
            } catch (e: IOException) {
                notDeleted(e)
                false
            } catch (expected: RuntimeException) {
                notDeleted(expected)
                false
            }

        private fun delete(uri: String) {
            val target = uri.toUri()
            try {
                if (DocumentsContract.isDocumentUri(context, target)) DocumentsContract.deleteDocument(resolver, target)
            } catch (e: FileNotFoundException) {
                notDeleted(e)
            } catch (expected: RuntimeException) {
                // The permission or the file is gone, or the application that keeps it failed.
                notDeleted(expected)
            }
        }

        /** Gives back the right to read every file kept by [keepAccess] or by an import. */
        fun forgetAll() =
            resolver.persistedUriPermissions.forEach { permission ->
                change { resolver.releasePersistableUriPermission(permission.uri, permission.flags()) }
            }

        fun forget(uri: String) = change { resolver.releasePersistableUriPermission(uri.toUri(), GRANTS) }
    }

private fun UriPermission.flags(): Int =
    (if (isReadPermission) Intent.FLAG_GRANT_READ_URI_PERMISSION else 0) or
        (if (isWritePermission) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)

private fun notDeleted(cause: Exception) {
    Log.w(TAG, "Incomplete file not deleted: ${cause.javaClass.simpleName}")
}

/** A pipe leads to another application: it cannot be synchronized, and that is not a failure. */
private fun FileOutputStream.sync() {
    try {
        Os.fsync(fd)
    } catch (e: ErrnoException) {
        if (e.errno == OsConstants.EINVAL || e.errno == OsConstants.EROFS) return
        throw IOException("Could not synchronize the backup", e)
    }
}

private inline fun change(block: () -> Unit) =
    try {
        block()
    } catch (e: SecurityException) {
        // Some applications do not offer it: the file stays accessible while this application is open.
        Log.i(TAG, "No lasting permission: ${e.javaClass.simpleName}")
    }
