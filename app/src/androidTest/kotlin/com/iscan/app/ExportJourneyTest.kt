package com.iscan.app

import android.app.Activity
import android.app.Instrumentation
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.iscan.core.scanner.FakeDocumentScanner
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import javax.inject.Inject

/** From the selection to the file handed over, with the real export. */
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

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val saved = File(context.cacheDir, "chosen.csv")
    private val opened = mutableListOf<Intent>()

    /** Answers for the screens of Android, which a test cannot drive. */
    private val monitor =
        object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action !in setOf(Intent.ACTION_CREATE_DOCUMENT, Intent.ACTION_CHOOSER)) return null
                opened += intent
                return Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(saved)))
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
        ActivityScenario.launch(MainActivity::class.java).use {
            scanner.result = context.scanOf(SamplePage("Menuiserie Dupont"))
            compose.tap("Scanner")
            compose.tap("Carte de visite")
            compose.tap("Terminer")
            compose.awaitText("carte-001", substring = true).performTouchInput { longClick() }
            compose.tapIcon("Exporter")
            compose.awaitText("1 document", substring = true)
            compose.await(hasText("CSV seul") and !hasSetTextAction()).performScrollTo().performClick()
            compose.tap("Exporter")
            // The text may still be waiting to be read.
            compose.waitUntil(EXPORT_TIMEOUT_MS) { compose.isShown("Enregistrer") || compose.isShown("Attendre") }
            if (compose.isShown("Attendre")) compose.tap("Attendre")
            compose.waitUntil(EXPORT_TIMEOUT_MS) { compose.isShown("Enregistrer") }
            compose.tap("Enregistrer")
            compose.awaitText("Export enregistré.")
            val name = checkNotNull(opened.single().getStringExtra(Intent.EXTRA_TITLE))
            assertTrue(name, name.startsWith("export_") && name.endsWith("_selection.csv"))
            assertTrue("carte-001;Carte de visite;1;" in saved.readText())

            compose.tap("Copier le prompt")
            compose.awaitText("Prompt copié", substring = true)
            val copied = context.getSystemService(ClipboardManager::class.java).primaryClip
            assertTrue("$copied", "corrigées manuellement" in "${copied?.getItemAt(0)?.text}")

            compose.tap("Partager")
            compose.waitUntil { opened.size == 2 }
            checkShared(opened.last())
            // What Android does once the user has chosen an application.
            CHOSEN_SENDERS
                .firstNotNullOf { IntentCompat.getParcelableExtra(opened.last(), it, IntentSender::class.java) }
                .sendIntent(context, 0, null, null, null)
            compose.waitUntil(EXPORT_TIMEOUT_MS) {
                File(context.cacheDir, "exports").list().orEmpty().any { it.endsWith(".shared") }
            }
            // Saved and shared: nothing to confirm.
            compose.tap("Terminer")
            compose.awaitText("carte-001", substring = true)
        }
    }

    private fun checkShared(chooser: Intent) {
        val send = checkNotNull(IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java))
        val uri = checkNotNull(IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java))
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, send.flags and GRANTS)
        assertEquals(
            saved.readText(),
            context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() },
        )
        // Nothing outside of the exports can ever be shared.
        val scan = File(context.filesDir, "scan.jpg")
        assertThrows(IllegalArgumentException::class.java) {
            FileProvider.getUriForFile(context, "${context.packageName}.exports", scan)
        }
    }

    private fun ComposeTestRule.isShown(text: String) = onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private companion object {
        /** The name depends on the version of Android. */
        val CHOSEN_SENDERS =
            listOf(
                "android.intent.extra.CHOSEN_COMPONENT_INTENT_SENDER",
                "android.intent.extra.CHOOSER_RESULT_INTENT_SENDER",
            )
        const val EXPORT_TIMEOUT_MS = 60_000L
        const val GRANTS =
            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
    }
}
