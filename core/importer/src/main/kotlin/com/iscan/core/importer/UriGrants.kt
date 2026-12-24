package com.iscan.core.importer

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

private const val TAG = "UriGrants"

/**
 * Right to read the chosen files after the screen that chose them, and after a restart of the phone.
 *
 * ponytail: Android keeps a limited number of them per application (128 before Android 11, then 512) and drops the
 * oldest. Beyond that, the first files are only readable until the application is closed. Copy them first if needed.
 */
internal class UriGrants
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) {
        private val resolver = context.contentResolver

        fun take(files: List<ImportFile>) =
            files.forEach { change { resolver.takePersistableUriPermission(it.uri.value.toUri(), READ) } }

        fun release(files: List<ImportFile>) =
            files.forEach { change { resolver.releasePersistableUriPermission(it.uri.value.toUri(), READ) } }

        private inline fun change(block: () -> Unit) =
            try {
                block()
            } catch (e: SecurityException) {
                // Some applications do not offer it: the file stays readable while the application is open.
                Log.w(TAG, "No lasting permission for a file: ${e.javaClass.simpleName}")
            }

        private companion object {
            const val READ = Intent.FLAG_GRANT_READ_URI_PERMISSION
        }
    }
