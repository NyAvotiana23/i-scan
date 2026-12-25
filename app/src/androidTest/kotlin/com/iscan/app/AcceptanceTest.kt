package com.iscan.app

import android.content.Context
import android.os.Debug
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.core.net.toUri
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.iscan.core.importer.Grouping
import com.iscan.core.importer.ImportFileReader
import com.iscan.core.importer.ImportService
import com.iscan.core.importer.groupFiles
import com.iscan.core.importer.toPlan
import com.iscan.core.model.Category
import com.iscan.core.model.CategoryRepository
import com.iscan.core.model.CategorySettings
import com.iscan.core.model.ContentRepository
import com.iscan.core.model.CustomFieldDefinition
import com.iscan.core.model.DocumentRepository
import com.iscan.core.model.ExportContent
import com.iscan.core.model.ExportOptions
import com.iscan.core.model.ExportScope
import com.iscan.core.model.ExportService
import com.iscan.core.model.ExportState
import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldRepository
import com.iscan.core.model.ImageUri
import com.iscan.core.model.ImportState
import com.iscan.core.model.Organization
import com.iscan.core.model.Outcome
import com.iscan.core.model.PromptRepository
import com.iscan.core.model.ScanResult
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.zip.ZipFile
import javax.inject.Inject
import kotlin.time.Duration.Companion.minutes

private const val SESSIONS = 4
private const val PAGES_PER_SESSION = 50
private const val PAGES = SESSIONS * PAGES_PER_SESSION
private const val MEASURE_MS = 20L
private const val MAX_MEMORY_GROWTH_BYTES = 200L * 1024 * 1024

/** Criteria of the specification that cross several modules, with the real database, files, OCR and exports. */
@HiltAndroidTest
class AcceptanceTest {
    @get:Rule(order = 0)
    val emptyDatabase = EmptyDatabaseRule()

    @get:Rule(order = 1)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 2)
    val compose = createEmptyComposeRule()

    @Inject
    lateinit var categories: CategoryRepository

    @Inject
    lateinit var documents: DocumentRepository

    @Inject
    lateinit var contents: ContentRepository

    @Inject
    lateinit var fields: FieldRepository

    @Inject
    lateinit var prompts: PromptRepository

    @Inject
    lateinit var reader: ImportFileReader

    @Inject
    lateinit var imports: ImportService

    @Inject
    lateinit var exports: ExportService

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun inject() = hilt.inject()

    /** Scanned, imported, filtered and exported; an export of one category holds nothing of the others. */
    @Test
    fun aPersonalCategoryWorksLikeAProvidedOne() =
        runBlocking {
            val brochure = CategorySettings("Brochure", Organization.FACES, prefix = "brochure", folder = "brochures")
            assertTrue(categories.create(brochure) is Outcome.Success)
            create("brochure", SamplePage("Menuiserie Dupont"))
            // No text at all: the document is kept all the same.
            import("brochure", SamplePage(""))
            create("carte", SamplePage("Boulangerie Martin"))

            val shown = documents.observeSummaries(category("brochure").id).first().map { it.code }
            assertEquals(setOf("brochure-001", "brochure-002"), shown.toSet())

            val brochures = imagesOf(export("brochure"))
            assertEquals(2, brochures.size)
            assertTrue("$brochures", brochures.all { it.startsWith("brochures/") })
            assertTrue("$brochures", brochures.any { "_brochure-001_menuiserie-dupont/" in it })
            assertTrue("$brochures", brochures.any { "_brochure-002_sans-texte/" in it })
            val cards = imagesOf(export("carte"))
            assertTrue("$cards", cards.single().startsWith("cartes-de-visite/"))
        }

    @Test
    fun aNewFieldReachesTheExportsOfTheOldDocuments() =
        runBlocking {
            val old = create("carte", SamplePage("Menuiserie Dupont", listOf("Stand B12")))
            val stand = fields.create("Stand", CustomFieldDefinition.Keywords(listOf("Stand"))) as Outcome.Success

            assertTrue(fields.reapplyToDocuments() is Outcome.Success)
            withTimeout(3.minutes) {
                contents.observe(old).first { content ->
                    val values = content?.sheets.orEmpty().flatMap { it.fields }
                    values.any {
                        it.field == FieldRef.Custom(stand.value) &&
                            it.values.any { value -> value.value == "B12" }
                    }
                }
            }

            ZipFile(export("carte")).use { zip ->
                val rows = zip.text("resultats.csv").lines()
                val column = rows.first().split(';').indexOf("stand")
                assertEquals("B12", rows[1].split(';')[column])
                val metadata = zip.entries().asSequence().first { it.name.endsWith("meta-data-ocr.json") }
                val personal = JSONObject(zip.text(metadata.name)).getJSONObject("champs_personnalises")
                assertTrue("\"B12\"" in personal.toString())
            }
        }

    @Test
    fun aBookOfTwoHundredPagesIsScannedInSessionsReopenedAndExported() =
        runBlocking {
            val session = Array(PAGES_PER_SESSION) { SamplePage("") }
            val book = create("livre", *session)
            repeat(SESSIONS - 1) {
                assertTrue(documents.addParts(book, images(*session)) is Outcome.Success)
            }

            ActivityScenario.launch(MainActivity::class.java).use {
                compose.awaitText("livre-001", substring = true).performClick()
                compose.awaitText("Page 1")
                compose.scrollTo(hasText("Page $PAGES"))
                compose.awaitText("Page $PAGES")
            }

            val before = Debug.getNativeHeapAllocatedSize()
            var peak = before
            val watch =
                launch(Dispatchers.Default) {
                    while (isActive) {
                        peak = maxOf(peak, Debug.getNativeHeapAllocatedSize())
                        delay(MEASURE_MS)
                    }
                }
            assertEquals(PAGES, imagesOf(export("livre", waitForOcr = false)).size)
            watch.cancelAndJoin()
            assertTrue("Memory grew by ${peak - before} bytes", peak - before < MAX_MEMORY_GROWTH_BYTES)
            // Ends the reading of two hundred pages, which takes minutes on an emulator.
            documents.delete(setOf(book))
            Unit
        }

    private suspend fun category(prefix: String): Category =
        categories.observeAll().first().first { it.settings.prefix == prefix }

    private fun images(vararg pages: SamplePage): List<ImageUri> =
        (context.scanOf(*pages, width = 1_000, height = 650) as ScanResult.Scanned).images

    private suspend fun create(
        prefix: String,
        vararg pages: SamplePage,
    ): Long {
        val saved = documents.create(category(prefix).id, images(*pages))
        return (saved as Outcome.Success).value.documentId
    }

    private suspend fun import(
        prefix: String,
        page: SamplePage,
    ) {
        val uris = context.filesOf(page).map { ImageUri(it.toUri().toString()) }
        val files = reader.read(uris).toList().map { (it as Outcome.Success).value }
        val category = category(prefix)
        val preview = groupFiles(files, category.settings, Grouping.OneFilePerDocument) as Outcome.Success
        assertTrue(imports.start(preview.value.toPlan("acceptance", category.id)) is Outcome.Success)
        withTimeout(3.minutes) { imports.current.first { it?.state == ImportState.DONE } }
        imports.dismiss()
    }

    private suspend fun export(
        prefix: String,
        waitForOcr: Boolean = true,
    ): File {
        val scope = ExportScope.Categories(setOf(category(prefix).id))
        val prompt = prompts.defaults.first().generalId
        exports.start(
            ExportOptions(scope, ExportContent.FULL_ZIP, null, documentsPerLot = 25, prompt),
            waitForOcr,
        )
        val end =
            withTimeout(9.minutes) { exports.state.first { it is ExportState.Done || it is ExportState.Failed } }
        assertTrue("$end", end is ExportState.Done)
        // The next export deletes this one.
        val copy = File(context.cacheDir, "$prefix.zip")
        (end as ExportState.Done)
            .result.files
            .single()
            .copyTo(copy, overwrite = true)
        exports.dismiss()
        exports.state.first { it == ExportState.Idle }
        return copy
    }

    private fun imagesOf(zip: File): List<String> =
        ZipFile(zip).use { file ->
            file
                .entries()
                .asSequence()
                .map { it.name }
                .filter { it.endsWith(".jpg") }
                .toList()
        }

    private fun ZipFile.text(name: String) = getInputStream(getEntry(name)).use { it.readBytes().decodeToString() }
}
