package com.iscan.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.iscan.core.model.CategoryRepository
import com.iscan.core.model.ContentRepository
import com.iscan.core.model.DocumentRepository
import com.iscan.core.model.ExportContent
import com.iscan.core.model.ExportOptions
import com.iscan.core.model.ExportScope
import com.iscan.core.model.ExportService
import com.iscan.core.model.ExportState
import com.iscan.core.model.OcrStatus
import com.iscan.core.model.Outcome
import com.iscan.core.model.PromptRepository
import com.iscan.core.model.ScanResult
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import javax.inject.Inject
import kotlin.random.Random
import kotlin.time.Duration.Companion.minutes
import kotlin.time.measureTime

private const val PAGES = 60
private const val IMAGE_BYTES = 5_000_000

/** Temporary: measures how fast a full export is written. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class ExportThroughputTest {
    @get:Rule(order = 0)
    val emptyDatabase = EmptyDatabaseRule()

    @get:Rule(order = 1)
    val hilt = HiltAndroidRule(this)

    @Inject
    lateinit var service: ExportService

    @Inject
    lateinit var categories: CategoryRepository

    @Inject
    lateinit var documents: DocumentRepository

    @Inject
    lateinit var contents: ContentRepository

    @Inject
    lateinit var prompts: PromptRepository

    @Test
    fun measure() =
        runBlocking {
            hilt.inject()
            val context = ApplicationProvider.getApplicationContext<Context>()
            val book = categories.observeAll().first().first { it.settings.prefix == "livre" }
            val scan = context.scanOf(*Array(PAGES) { SamplePage("") }, width = 200, height = 200)
            val created = documents.create(book.id, (scan as ScanResult.Scanned).images)
            val id = (created as Outcome.Success).value.documentId
            withTimeout(8.minutes) {
                contents.observe(id).first { content ->
                    content != null &&
                        content.parts.flatMap { it.images }.none {
                            it.status == OcrStatus.PENDING || it.status == OcrStatus.RUNNING
                        }
                }
            }
            // As incompressible as a real JPEG.
            checkNotNull(documents.observe(id).first()).parts.flatMap { it.images }.forEach {
                it.file.writeBytes(Random.nextBytes(IMAGE_BYTES))
            }
            val folder = checkNotNull(InstrumentationRegistry.getArguments().getString("additionalTestOutputDir"))
            val report = File(folder, "throughput.txt")
            val prompt = prompts.defaults.first().generalId
            repeat(3) {
                var end: ExportState = ExportState.Idle
                val time =
                    measureTime {
                        val options = ExportOptions(ExportScope.All, ExportContent.FULL_ZIP, null, null, prompt)
                        service.start(options, waitForOcr = false)
                        end =
                            withTimeout(20.minutes) {
                                service.state.first { it is ExportState.Done || it is ExportState.Failed }
                            }
                    }
                report.appendText("$time ${(end as? ExportState.Done)?.result?.totalBytes ?: end}\n")
                assertTrue("$end", end is ExportState.Done)
                service.dismiss()
                service.state.first { it == ExportState.Idle }
            }
        }
}
