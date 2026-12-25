package com.iscan.app

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iscan.core.model.CategoryRepository
import com.iscan.core.model.ContentRepository
import com.iscan.core.model.DetectedCode
import com.iscan.core.model.DocumentContent
import com.iscan.core.model.DocumentRepository
import com.iscan.core.model.ExportContent
import com.iscan.core.model.ExportDestination
import com.iscan.core.model.ExportError
import com.iscan.core.model.ExportOptions
import com.iscan.core.model.ExportResult
import com.iscan.core.model.ExportScope
import com.iscan.core.model.ExportService
import com.iscan.core.model.ExportState
import com.iscan.core.model.FieldRef
import com.iscan.core.model.OcrStatus
import com.iscan.core.model.OcrTaskStore
import com.iscan.core.model.Outcome
import com.iscan.core.model.PromptRepository
import com.iscan.core.model.RecognizedText
import com.iscan.core.model.RelativeBox
import com.iscan.core.model.ScanResult
import com.iscan.core.model.TextLine
import com.iscan.core.model.ValueRepository
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.ZipFile
import javax.inject.Inject
import kotlin.time.Duration.Companion.minutes

private const val BAKERY_TEXT = "Boulangerie Martln\n+33 1 23 45 67 89\ncontact@exemple.fr"

/** The export with WorkManager, the real files and the real database, without the screens. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class BackgroundExportTest {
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
    lateinit var values: ValueRepository

    @Inject
    lateinit var tasks: OcrTaskStore

    @Inject
    lateinit var prompts: PromptRepository

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val exports = File(context.cacheDir, "exports")

    @Before
    fun inject() {
        hilt.inject()
        exports.deleteRecursively()
    }

    @Test
    fun aFullZipHoldsTheImagesTheReportsAndTheCorrections() =
        runBlocking {
            val flyer = correctedFlyer()
            val book = create("livre", "Exposants\nÉbénisterie Dupré;fils", "=1+1")

            val result = export(ExportContent.FULL_ZIP)

            assertEquals(2, result.documentCount)
            val prompt = providedPrompt()
            assertEquals(prompt, result.prompt)
            ZipFile(result.files.single()).use { zip ->
                val folder = "flyers/${flyerName(flyer)}"
                val image = "$folder/face-1/image-1/${flyerName(flyer)}_face-1_image-1.jpg"
                val names =
                    zip
                        .entries()
                        .asSequence()
                        .map { it.name }
                        .toList()
                val reports = setOf("prompt-recherche.txt", "resultats.csv", "resultats.txt", "index.json")
                assertTrue("$names", names.containsAll(reports + image))
                assertEquals(3, names.count { it.endsWith(".jpg") })
                assertEquals(3, names.count { it.endsWith("meta-data-ocr.json") })
                val exported = zip.getInputStream(zip.getEntry(image)).use { it.readBytes() }
                assertTrue(imageOf(flyer).readBytes().contentEquals(exported))
                assertEquals(prompt, zip.text("prompt-recherche.txt"))
                assertTrue("Les valeurs corrigées manuellement sont plus fiables" in prompt)
                checkCsv(zip.text("resultats.csv"))
                checkTxt(zip.text("resultats.txt"))
                checkJson(JSONObject(zip.text("$folder/face-1/image-1/meta-data-ocr.json")))
                assertEquals(2, JSONObject(zip.text("index.json")).getJSONArray("documents").length())
            }
            assertEquals(2, checkNotNull(contents.observe(book).first()).parts.size)
        }

    private fun checkCsv(csv: String) {
        assertTrue(csv.startsWith("\uFEFFdocument_id;"))
        assertTrue(csv, "flyer-001;Flyer;1;" in csv)
        assertTrue(csv, ";boulangerie-martin;Boulangerie Martin;face-1;contact@exemple.fr;01 23 45 67 89;" in csv)
        assertTrue(csv, "Hall=4 bis" in csv)
        assertTrue(csv, "\"Exposants\nÉbénisterie Dupré;fils\"" in csv)
        assertTrue(csv, ";'=1+1;non;TERMINE;" in csv)
        assertFalse(csv, "Martln" in csv)
    }

    private fun checkTxt(txt: String) {
        assertTrue(txt, "| boulangerie-martin ===" in txt)
        assertTrue(txt, "Entreprise : Boulangerie Martin\n" in txt)
        assertTrue(txt, "Hall : 4 bis" in txt)
        assertTrue(txt, "[PAGE 2]\n=1+1" in txt)
        assertFalse(txt, "Martln" in txt)
    }

    private fun checkJson(json: JSONObject) {
        val ocr = json.getJSONObject("ocr")
        assertEquals(BAKERY_TEXT, ocr.getString("texte"))
        assertEquals("Boulangerie Martln", ocr.getString("premiere_ligne"))
        assertEquals("test", ocr.getString("moteur"))
        assertEquals("+33 1 23 45 67 89", json.getJSONObject("champs").getJSONArray("telephones").getString(0))
        assertEquals("boulangerie-martin", json.getString("libelle"))
        assertEquals("MANUEL", json.getJSONArray("entreprise").getJSONObject(0).getString("origine"))
        val corrections = json.getJSONObject("corrections")
        assertEquals(BAKERY_TEXT.replace("Martln", "Martin"), corrections.getString("texte"))
        val free = corrections.getJSONArray("champs_libres").getJSONObject(0)
        assertEquals("Hall=4 bis", "${free.getString("nom")}=${free.getString("valeur")}")
        assertTrue(corrections.getString("modifie_le").isNotEmpty())
    }

    @Test
    fun aSavedExportLeavesTheCache() =
        runBlocking {
            create("flyer", "Un")
            val result = export(ExportContent.CSV)
            val chosen = File(context.cacheDir, "chosen.csv").apply { writeText("x".repeat(100_000)) }

            val saved = service.save(ExportDestination.Document(Uri.fromFile(chosen).toString()))

            assertEquals(Outcome.Success(Unit), saved)
            assertTrue(chosen.readBytes().contentEquals(result.files.single().readBytes()))
            service.dismiss()
            assertEquals(ExportState.Idle, service.state.first { it !is ExportState.Done })
            assertEquals(emptyList<File>(), exports.listFiles().orEmpty().toList())
        }

    @Test
    fun aRefusedDestinationIsNotASuccess() =
        runBlocking {
            create("flyer", "Un")
            export(ExportContent.CSV)

            val saved = service.save(ExportDestination.Document("content://com.iscan.nowhere/1"))

            assertEquals(Outcome.Failure(ExportError.WRITE_FAILED), saved)
            assertTrue(service.state.value is ExportState.Done)
        }

    @Test
    fun aSharedExportStaysForTheOtherApplicationDuringTheNextOne() =
        runBlocking {
            create("flyer", "Un")
            val shared = export(ExportContent.TXT).files.single()
            service.markShared()

            service.dismiss()

            assertTrue(shared.exists())
            service.state.first { it == ExportState.Idle }
            export(ExportContent.CSV)
            assertTrue(shared.exists())
        }

    @Test
    fun aResultErasedByAndroidSaysSo() =
        runBlocking {
            create("flyer", "Un")
            assertTrue(export(ExportContent.CSV).files.single().delete())

            val saved = service.save(ExportDestination.Document("content://com.iscan.nowhere/1"))

            assertEquals(Outcome.Failure(ExportError.FILES_LOST), saved)
        }

    private suspend fun export(content: ExportContent): ExportResult {
        val prompt = prompts.defaults.first().generalId
        service.start(ExportOptions(ExportScope.All, content, null, documentsPerLot = 25, prompt), waitForOcr = true)
        val end =
            withTimeout(3.minutes) { service.state.first { it is ExportState.Done || it is ExportState.Failed } }
        assertTrue("$end", end is ExportState.Done)
        return (end as ExportState.Done).result
    }

    private suspend fun correctedFlyer(): Long {
        val id = create("flyer", BAKERY_TEXT)
        val content = checkNotNull(contents.observe(id).first())
        val image =
            content.parts
                .single()
                .images
                .single()
        assertTrue(contents.correctText(image.imageId, BAKERY_TEXT.replace("Martln", "Martin")) is Outcome.Success)
        val company =
            checkNotNull(contents.observe(id).first())
                .sheets
                .single()
                .companies
                .single()
        assertTrue(values.confirmValue(id, company.id) is Outcome.Success)
        assertTrue(values.addValue(id, null, FieldRef.Free("Hall"), "4 bis") is Outcome.Success)
        return id
    }

    private suspend fun providedPrompt(): String {
        val prompt = prompts.prompts.first().single()
        return prompt.text
    }

    private suspend fun imageOf(id: Long): File {
        val part = checkNotNull(documents.observe(id).first()).parts.single()
        return part.images.single().file
    }

    private suspend fun flyerName(id: Long): String {
        val date =
            checkNotNull(documents.observe(id).first())
                .addedAt
                .toLocalDate()
                .toString()
                .replace("-", "")
        return "${date}_flyer-001_boulangerie-martin"
    }

    /** Waits for the real reading of blank images, then puts a known one in its place. */
    private suspend fun create(
        prefix: String,
        vararg texts: String,
    ): Long {
        val category = categories.observeAll().first().first { it.settings.prefix == prefix }
        val scan = context.scanOf(*Array(texts.size) { SamplePage("") }, width = 400, height = 300)
        val saved = documents.create(category.id, (scan as ScanResult.Scanned).images)
        val id = (saved as Outcome.Success).value.documentId
        val read = withTimeout(3.minutes) { contents.observe(id).mapNotNull { it }.first { it.isRead() } }
        read.parts.zip(texts) { part, text ->
            tasks.saveReading(part.images.single().imageId, recognized(text), emptyList<DetectedCode>())
        }
        return id
    }

    private fun DocumentContent.isRead(): Boolean {
        val statuses = parts.flatMap { it.images }.map { it.status }
        return statuses.none { it == OcrStatus.PENDING || it == OcrStatus.RUNNING }
    }

    private fun recognized(text: String) =
        RecognizedText(
            text.lines().mapIndexed { index, line ->
                TextLine(0, index, line, 0.9f, RelativeBox(0f, index / 100f, 1f, 0.01f))
            },
            engine = "test",
        )

    private fun ZipFile.text(name: String) = getInputStream(getEntry(name)).use { it.readBytes().decodeToString() }
}
