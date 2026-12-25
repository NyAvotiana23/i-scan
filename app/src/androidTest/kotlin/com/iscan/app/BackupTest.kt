package com.iscan.app

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.net.toUri
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.iscan.core.model.BackupError
import com.iscan.core.model.BackupService
import com.iscan.core.model.BackupState
import com.iscan.core.model.CategoryRepository
import com.iscan.core.model.DocumentRepository
import com.iscan.core.model.Outcome
import com.iscan.core.model.ScanResult
import com.iscan.core.model.isActive
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import kotlin.time.Duration.Companion.minutes

/**
 * The backup with WorkManager, the real files and the real database, up to the confirmation.
 *
 * The replacement itself closes the application: `SelfCheck` does it in the minified version.
 */
@HiltAndroidTest
class BackupTest {
    @get:Rule(order = 0)
    val emptyDatabase = EmptyDatabaseRule()

    @get:Rule(order = 1)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 2)
    val compose = createEmptyComposeRule()

    @Inject
    lateinit var service: BackupService

    @Inject
    lateinit var categories: CategoryRepository

    @Inject
    lateinit var documents: DocumentRepository

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val backup = File(context.cacheDir, "backup.zip")
    private val prepared = File(context.filesDir, "restore/new")

    /** Answers for the file pickers of Android, which a test cannot drive. */
    private val monitor =
        object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action !in setOf(Intent.ACTION_CREATE_DOCUMENT, Intent.ACTION_OPEN_DOCUMENT)) return null
                return Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(backup)))
            }
        }

    @Before
    fun setUp() {
        hilt.inject()
        instrumentation.addMonitor(monitor)
        runBlocking {
            service.cancel()
            service.dismiss()
        }
        backup.delete()
    }

    @After
    fun tearDown() = instrumentation.removeMonitor(monitor)

    private suspend fun scan() {
        val category = categories.observeAll().first().first()
        val page = context.scanOf(SamplePage("Menuiserie Dupont")) as ScanResult.Scanned
        val result = documents.create(category.id, page.images)
        assertTrue("$result", result is Outcome.Success)
    }

    private suspend fun end(): BackupState =
        withTimeout(2.minutes) { service.state.first { !it.isActive && it != BackupState.Idle } }

    private suspend fun check(file: File): BackupState {
        service.check(file.toUri().toString())
        return end()
    }

    @Test
    fun savesThenOffersToRestoreFromTheSettings() {
        runBlocking { scan() }
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.awaitText("carte-001", substring = true)
            compose.tapIcon("Plus d’options")
            compose.tap("Réglages")
            compose.awaitText("Sauvegarde et restauration").performScrollTo()
            compose.tap("Sauvegarde et restauration")
            compose.awaitText("en clair", substring = true)
            // The title of the section has the same text.
            compose.await(hasText("Sauvegarder") and hasClickAction()).performClick()
            compose.awaitText("Sauvegarde enregistrée.")
            compose.tap("Terminer")
            compose.tap("Choisir une sauvegarde")
            compose.awaitText("Sauvegarde valide")
            compose.tap("Restaurer")
            compose.awaitText("Dans i-Scan : 1 document. Dans la sauvegarde : 1 document.", substring = true)
            assertTrue(prepared.isDirectory)
        }
        runBlocking { service.cancel() }
        assertFalse("The copy must not take space", prepared.exists())
        assertEquals(1, runBlocking { documents.observeSummaries().first() }.size)
    }

    /** After the restart, the user is on the home screen: the result must be there. */
    @Test
    fun theHomeScreenSaysHowARestorationEnded() {
        ActivityScenario.launch(MainActivity::class.java).use {
            restartAfter("OPENED")
            compose.awaitText("Vos documents ont été restaurés.")
            compose.tap("Compris")
            restartAfter("REVERTED")
            compose.awaitText("Vos documents d’avant sont de retour.", substring = true)
            compose.tap("Compris")
            compose.waitUntil { service.state.value == BackupState.Idle }
        }
    }

    /** What the replacement leaves on the phone for the start of the application. */
    private fun restartAfter(step: String) {
        val folder = File(context.filesDir, "restore").apply { mkdirs() }
        assertTrue(File(folder, "step-$step").createNewFile())
        runBlocking { service.resume() }
    }

    @Test
    fun aHostileFileLeavesTheLibraryIntact() =
        runBlocking {
            scan()
            service.save(backup.toUri().toString())
            assertTrue("${end()}", end() is BackupState.Saved)
            service.dismiss()
            val images = File(context.filesDir, "images")
            val before = images.listFiles().orEmpty().associate { it.name to it.readBytes().contentHashCode() }

            hostileFiles().forEach { (name, file) ->
                assertEquals(name, BackupState.Failed(BackupError.DAMAGED), check(file))
                assertFalse(name, prepared.exists())
                service.dismiss()
            }
            val other = File(context.cacheDir, "other.zip").apply { writeText("other") }
            assertEquals(BackupState.Failed(BackupError.NOT_A_BACKUP), check(other))
            service.dismiss()

            val after = images.listFiles().orEmpty().associate { it.name to it.readBytes().contentHashCode() }
            assertEquals(before, after)
            assertEquals(1, documents.observeSummaries().first().size)
            assertTrue("${check(backup)}", service.state.value is BackupState.Ready)
            service.cancel()
        }

    private fun hostileFiles(): Map<String, File> {
        val bytes = backup.readBytes()
        return mapOf(
            "cut" to written("cut.zip") { it.write(bytes, 0, bytes.size / 2) },
            "changed" to
                written("changed.zip") { output ->
                    output.write(bytes.also { it[bytes.size / 2] = (it[bytes.size / 2] + 1).toByte() })
                },
            "path" to rewritten("path.zip") { zip -> zip.add("../databases/i-scan.db", ByteArray(10)) },
            "bomb" to rewritten("bomb.zip") { zip -> zip.add("images/bomb.jpg", ByteArray(100_000_000)) },
        )
    }

    private fun written(
        name: String,
        write: (java.io.OutputStream) -> Unit,
    ) = File(context.cacheDir, name).also { file -> file.outputStream().use(write) }

    /** The same backup, with something more before the manifest. */
    private fun rewritten(
        name: String,
        addition: (ZipOutputStream) -> Unit,
    ) = written(name) { output ->
        ZipFile(backup).use { source ->
            ZipOutputStream(output).use { zip ->
                source.entries().asSequence().forEach { entry ->
                    if (entry.name == "manifest.json") addition(zip)
                    zip.add(entry.name, source.getInputStream(entry).use { it.readBytes() })
                }
            }
        }
    }

    private fun ZipOutputStream.add(
        name: String,
        content: ByteArray,
    ) {
        putNextEntry(ZipEntry(name))
        write(content)
        closeEntry()
    }
}
