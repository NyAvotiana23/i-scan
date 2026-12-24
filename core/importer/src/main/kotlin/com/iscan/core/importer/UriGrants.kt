package com.iscan.core.importer

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

private const val TAG = "UriGrants"
private const val KEPT_BEFORE_ANDROID_11 = 128
private const val KEPT_SINCE_ANDROID_11 = 512

/** Number of files that an application can still read after being closed: Android drops the oldest beyond. */
val maxKeptFiles: Int
    get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) KEPT_SINCE_ANDROID_11 else KEPT_BEFORE_ANDROID_11

/**
 * Right to read the chosen files after the screen that chose them, and after a restart of the phone.
 *
 * ponytail: beyond [maxKeptFiles], the first files are only readable until the application is closed, and the
 * preview says so. Copy them first if needed.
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
