package com.iscan.core.backup

import android.content.Context
import androidx.work.WorkManager
import androidx.work.await
import com.iscan.core.model.ExportService
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Closes the application, once nothing can be left half done outside of the library. */
internal class LibraryCloser
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val exports: ExportService,
        private val restarter: AppRestarter,
    ) {
        /**
         * What was waiting belongs to the library that leaves. If it comes back, the start of the application asks
         * for the reading, the import and the export again.
         */
        suspend fun stopWork() {
            // Its journal leaves with the library: nothing would delete an incomplete file any more.
            exports.awaitSaving()
            WorkManager.getInstance(context).cancelAllWork().await()
        }

        fun restart() = restarter.restart()
    }
