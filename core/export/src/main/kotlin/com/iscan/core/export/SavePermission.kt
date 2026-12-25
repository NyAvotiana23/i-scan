package com.iscan.core.export

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.iscan.core.model.ExportDestination

private const val TAG = "ExportSaver"
private const val PERMISSION = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

internal val ExportDestination.address: String
    get() =
        when (this) {
            is ExportDestination.Document -> uri
            is ExportDestination.Folder -> uri
        }

/**
 * The permission given with the choice ends with the application. A lasting one allows the next start to delete an
 * incomplete file. Null when it was refused, or already kept for something else.
 */
internal fun ContentResolver.keepPermission(address: Uri): Uri? =
    try {
        if (persistedUriPermissions.any { it.uri == address }) {
            null
        } else {
            takePersistableUriPermission(address, PERMISSION)
            address
        }
    } catch (e: SecurityException) {
        Log.i(TAG, "No lasting permission: ${e.javaClass.simpleName}")
        null
    }

internal fun ContentResolver.releasePermission(address: Uri) {
    try {
        releasePersistableUriPermission(address, PERMISSION)
    } catch (e: SecurityException) {
        Log.w(TAG, "Permission already gone: ${e.javaClass.simpleName}")
    }
}
