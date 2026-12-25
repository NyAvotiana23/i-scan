package com.iscan.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import androidx.work.await
import kotlinx.coroutines.runBlocking
import org.junit.rules.ExternalResource
import java.io.File

/**
 * Each test starts like a new installation: the numbering would otherwise go on from one test to the next, and
 * the pending scans would come back.
 *
 * WorkManager outlives a test: a text recognition left by the previous one would fail on its deleted database, then
 * make the next one wait behind it.
 */
class EmptyDatabaseRule : ExternalResource() {
    override fun before() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        runBlocking { WorkManager.getInstance(context).cancelAllWork().await() }
        // The cancelled work still has to stop: it would write next to the new database, and break it.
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
