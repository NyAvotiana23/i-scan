package com.iscan.app

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTouchInput
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.iscan.core.export.provisional.FakeExportService
import com.iscan.core.model.ExportContent
import com.iscan.core.model.ExportDestination
import com.iscan.core.model.ExportOverview
import com.iscan.core.model.ExportResult
import com.iscan.core.model.ExportScope
import com.iscan.core.model.ExportState
import com.iscan.core.scanner.FakeDocumentScanner
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import javax.inject.Inject

/** From the selection to the file handed over. The export itself is replaced. */
@HiltAndroidTest
class ExportJourneyTest {
    @get:Rule(order = 0)
    val emptyDatabase = EmptyDatabaseRule()

    @get:Rule(order = 1)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 2)
    val compose = createEmptyComposeRule()

    @Inject
    lateinit var scanner: FakeDocumentScanner

    @Inject
    lateinit var exports: FakeExportService

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val chosen = Uri.parse("content://chosen/export.csv")
    private val opened = mutableListOf<Intent>()

    /** Answers for the screens of Android, which a test cannot drive. */
    private val monitor =
        object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action !in setOf(Intent.ACTION_CREATE_DOCUMENT, Intent.ACTION_CHOOSER)) return null
                opened += intent
                return Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(chosen))
            }
        }

    @Before
    fun setUp() {
        hilt.inject()
        instrumentation.addMonitor(monitor)
    }

    @After
    fun tearDown() = instrumentation.removeMonitor(monitor)

    @Test
    fun exportsTheSelectionThenSavesAndSharesIt() {
        exports.overview.value = ExportOverview(1, 2_000, 0, setOf(1))
        ActivityScenario.launch(MainActivity::class.java).use {
            scanner.result = context.scanOf(SamplePage("Menuiserie Dupont"))
            compose.tap("Scanner")
            compose.tap("Carte de visite")
            compose.tap("Terminer")
            compose.awaitText("carte-001", substring = true).performTouchInput { longClick() }
            compose.tapIcon("Exporter")
            compose.awaitText("1 document", substring = true)
            compose.tap("Exporter")
            compose.awaitText("Export en cours")
            assertEquals(1, (exports.started.single().scope as ExportScope.Selection).documentIds.size)

            val file = exportFile("resultats.csv")
            exports.state.value = ExportState.Done(ExportResult(listOf(file), ExportContent.CSV, 1, 4, "Le prompt"))
            compose.tap("Enregistrer")
            compose.awaitText("Export enregistré.")
            assertEquals(listOf(ExportDestination.Document(chosen.toString())), exports.destinations)
            assertEquals("resultats.csv", opened.single().getStringExtra(Intent.EXTRA_TITLE))

            compose.tap("Partager")
            compose.waitUntil { opened.size == 2 }
            checkShared(opened.last())
            // Saved and shared: nothing to confirm.
            compose.tap("Terminer")
            compose.awaitText("carte-001", substring = true)
        }
    }

    private fun checkShared(chooser: Intent) {
        val send = checkNotNull(IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java))
        val uri = checkNotNull(IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java))
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, send.flags and GRANTS)
        assertEquals("text", context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() })
        // Nothing outside of the exports can ever be shared.
        val scan = File(context.filesDir, "scan.jpg")
        assertThrows(IllegalArgumentException::class.java) {
            FileProvider.getUriForFile(context, "${context.packageName}.exports", scan)
        }
    }

    private fun exportFile(name: String): File {
        val folder = File(context.cacheDir, "exports").apply { mkdirs() }
        return File(folder, name).apply { writeText("text") }
    }

    private companion object {
        const val GRANTS =
            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
    }
}
