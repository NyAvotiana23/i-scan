package com.iscan.core.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.system.ErrnoException
import android.system.Os
import android.util.Log
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.FileNotFoundException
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

        /** Truncated: a file with the same name may have been longer. */
        fun write(uri: String): OutputStream =
            resolver.openOutputStream(uri.toUri(), "wt") ?: throw IOException("Cannot open the destination")

        fun read(uri: String): InputStream =
            resolver.openInputStream(uri.toUri()) ?: throw IOException("Cannot open the backup")

        /** Null when the other application does not tell. */
        fun size(uri: String): Long? =
            resolver.openAssetFileDescriptor(uri.toUri(), "r")?.use { file -> file.length.takeIf { it >= 0 } }

        /** Free space where the file is. Null when it is not on a disk of the phone. */
        fun freeBytes(uri: String): Long? =
            try {
                resolver.openFileDescriptor(uri.toUri(), "w")?.use { file ->
                    val disk = Os.fstatvfs(file.fileDescriptor)
                    (disk.f_bavail * disk.f_frsize).takeIf { disk.f_blocks > 0 }
                }
            } catch (e: ErrnoException) {
                Log.i(TAG, "Unknown free space: ${e.errno}")
                null
            }

        /** An incomplete file would look like a backup. */
        fun delete(uri: String) {
            val target = uri.toUri()
            try {
                if (DocumentsContract.isDocumentUri(context, target)) DocumentsContract.deleteDocument(resolver, target)
            } catch (e: FileNotFoundException) {
                notDeleted(e)
            } catch (e: SecurityException) {
                notDeleted(e)
            } catch (e: UnsupportedOperationException) {
                notDeleted(e)
            } catch (e: IllegalArgumentException) {
                // The file no longer exists.
                notDeleted(e)
            }
        }

        /** Gives back the right to read every file kept by [keepAccess] or by an import. */
        fun forgetAll() =
            resolver.persistedUriPermissions.forEach { permission ->
                change { resolver.releasePersistableUriPermission(permission.uri, permission.flags()) }
            }

        fun forget(uri: String) = change { resolver.releasePersistableUriPermission(uri.toUri(), GRANTS) }

        private fun android.content.UriPermission.flags(): Int =
            (if (isReadPermission) Intent.FLAG_GRANT_READ_URI_PERMISSION else 0) or
                (if (isWritePermission) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)

        private inline fun change(block: () -> Unit) =
            try {
                block()
            } catch (e: SecurityException) {
                // Some applications do not offer it: the file stays accessible while this application is open.
                Log.i(TAG, "No lasting permission: ${e.javaClass.simpleName}")
            }

        private fun notDeleted(cause: Exception) {
            Log.w(TAG, "Incomplete file not deleted: ${cause.javaClass.simpleName}")
        }
    }
