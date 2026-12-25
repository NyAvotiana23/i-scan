package com.iscan.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import org.junit.rules.ExternalResource
import java.io.File

/**
 * Each test starts like a new installation: the numbering would otherwise go on from one test to the next, and
 * the pending scans would come back.
 */
class EmptyDatabaseRule : ExternalResource() {
    override fun before() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // A reading still running from the previous test would write next to the new database, and break it.
        WorkManager
            .getInstance(context)
            .cancelAllWork()
            .result
            .get()
        Thread.sleep(END_OF_WORK_MS)
        context.databaseList().forEach { context.deleteDatabase(it) }
        File(context.filesDir, "staging").deleteRecursively()
        File(context.filesDir, "export.json").delete()
        File(context.cacheDir, "exports").deleteRecursively()
    }

    private companion object {
        const val END_OF_WORK_MS = 1_000L
    }
}
