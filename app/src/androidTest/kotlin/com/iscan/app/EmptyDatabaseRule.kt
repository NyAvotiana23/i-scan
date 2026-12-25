package com.iscan.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.rules.ExternalResource
import java.io.File

/**
 * Each test starts like a new installation: the numbering would otherwise go on from one test to the next, and
 * the pending scans would come back.
 */
class EmptyDatabaseRule : ExternalResource() {
    override fun before() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.databaseList().forEach { context.deleteDatabase(it) }
        File(context.filesDir, "staging").deleteRecursively()
        File(context.filesDir, "export.json").delete()
        File(context.cacheDir, "exports").deleteRecursively()
    }
}
