package com.iscan.app

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.util.Log
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import com.iscan.core.importer.Grouping
import com.iscan.core.importer.ImportFileReader
import com.iscan.core.importer.ImportService
import com.iscan.core.importer.groupFiles
import com.iscan.core.importer.toPlan
import com.iscan.core.model.CategoryRepository
import com.iscan.core.model.ContentRepository
import com.iscan.core.model.CustomFieldDefinition
import com.iscan.core.model.DocumentContent
import com.iscan.core.model.DocumentRepository
import com.iscan.core.model.ExportContent
import com.iscan.core.model.ExportOptions
import com.iscan.core.model.ExportScope
import com.iscan.core.model.ExportService
import com.iscan.core.model.ExportState
import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldRepository
import com.iscan.core.model.FieldType
import com.iscan.core.model.ImageUri
import com.iscan.core.model.ImportState
import com.iscan.core.model.OcrStatus
import com.iscan.core.model.Outcome
import com.iscan.core.model.PromptRepository
import com.iscan.core.model.ScanPreparation
import com.iscan.core.model.ScannerProblem
import com.iscan.core.model.SearchRepository
import com.iscan.core.scanner.DocumentScanner
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.zip.ZipFile
import kotlin.time.Duration.Companion.minutes

private const val TAG = "SelfCheck"
private val PROVIDED_CATEGORIES = setOf("carte", "flyer", "livre")
private const val PHONE = "01 23 45 67 89"
private const val REDUCED_WIDTH = 3_000
internal const val QR_CONTENT = "https://exemple.fr/salon"

/**
 * Checks the application as R8 leaves it: start, database, recognition, codes, values, search and scanner.
 *
 * It is part of the application, not of a separate test package: a test package would need rules that keep code
 * R8 removes from the published version.
 */
class SelfCheck : Instrumentation() {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun categories(): CategoryRepository

        fun documents(): DocumentRepository

        fun contents(): ContentRepository

        fun fields(): FieldRepository

        fun search(): SearchRepository

        fun scanner(): DocumentScanner

        fun importReader(): ImportFileReader

        fun importService(): ImportService

        fun exportService(): ExportService

        fun prompts(): PromptRepository
    }

    private var isAfterRestore = false

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        isAfterRestore = arguments?.containsKey("restored") == true
        start()
    }

    override fun onStart() {
        super.onStart()
        // Any failure, of any kind, must reach the output read by the CI.
        val result = runCatching { check() }
        result.exceptionOrNull()?.let { Log.e(TAG, "Failed", it) }
        finish(Activity.RESULT_OK, report(result.fold({ "SELF_CHECK_OK, $it" }, { "SELF_CHECK_FAILED: $it" })))
    }

    private fun report(message: String) = Bundle().apply { putString(REPORT_KEY_STREAMRESULT, "$message\n") }

    /** Returns what was checked. The first run does not return: it restores a backup, which closes the application. */
    private fun check(): String {
        val intent = Intent(targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = startActivitySync(intent)
        val dependencies = EntryPointAccessors.fromApplication<Dependencies>(targetContext.applicationContext)
        val restore = EntryPointAccessors.fromApplication<RestoreDependencies>(targetContext.applicationContext)
        return runBlocking {
            withTimeout(5.minutes) {
                if (isAfterRestore) {
                    restore.checkRestored(targetContext)
                    return@withTimeout "library restored"
                }
                checkLicenses()
                val card = drawCard(targetContext)
                dependencies.checkReading(card)
                dependencies.checkImport(card)
                dependencies.checkExport()
                val scanner = dependencies.checkScanner(activity)
                restore.requestRestore(targetContext, card) {
                    sendStatus(0, report("RESTORE_REQUESTED, scanner: $scanner"))
                }
                error("The application should have been closed")
            }
        }
    }

    /** Only an optimized build has the real list. */
    private fun checkLicenses() {
        val index = targetContext.resources.openRawResource(R.raw.third_party_license_metadata)
        val names = index.use { it.readBytes().decodeToString() }
        check("text-recognition" in names && "play-services-mlkit-document-scanner" in names) { "Licenses $names" }
        // The settings replace the texts of these two, by name.
        check("RE2/J" in names && "Preferences External Protobuf" in names) { "Renamed licenses $names" }
    }

    private suspend fun Dependencies.checkReading(card: File) {
        val prefixes =
            categories()
                .observeAll()
                .first()
                .map { it.settings.prefix }
        check(prefixes.toSet() == PROVIDED_CATEGORIES) { "Categories $prefixes" }
        // Before the scan, so that its rule is applied by the queue, with the engine of the personal expressions.
        val custom = fields().create("Gérant", CustomFieldDefinition.Expression("Boulangerie (\\p{Lu}\\p{L}+)"))
        check(custom is Outcome.Success) { "Field refused: $custom" }
        val content = readCard(card)
        val image =
            content.parts
                .single()
                .images
                .single()
        check(image.status == OcrStatus.DONE) { "Status ${image.status}" }
        check(image.codes.map { it.content } == listOf(QR_CONTENT)) { "Codes ${image.codes}" }
        val phones = content.valuesOf(FieldRef.BuiltIn(FieldType.PHONE))
        check(phones == listOf(PHONE)) { "Phones $phones in ${image.text}" }
        val sites = content.valuesOf(FieldRef.BuiltIn(FieldType.WEBSITE))
        check(sites == listOf(QR_CONTENT)) { "Sites $sites" }
        val names = content.valuesOf(FieldRef.Custom(custom.value))
        check(names == listOf("Martin")) { "Personal field $names" }
        // Fails by the time limit if the image is not reduced to the quality of the category.
        documents().observe(content.documentId).first { document ->
            document?.parts?.all { part -> part.images.all { it.widthPx == REDUCED_WIDTH } } == true
        }
        val found = search().search("0123456789").first()
        check(found.any { it.id == content.documentId }) { "Not found by its number" }
    }

    /** The plan is saved as text, then run by a class that WorkManager finds by its name. */
    private suspend fun Dependencies.checkImport(card: File) {
        val category = categories().observeAll().first().first()
        val read = importReader().read(listOf(ImageUri(card.toUri().toString()))).first()
        check(read is Outcome.Success) { "Import file refused: $read" }
        val preview = groupFiles(listOf(read.value), category.settings, Grouping.OneFilePerDocument)
        check(preview is Outcome.Success) { "Import refused: $preview" }
        importService().start(preview.value.toPlan("self-check", category.id))
        val run = importService().current.first { it != null && it.state != ImportState.RUNNING }
        check(run?.report?.importedDocuments == 1) { "Import: $run" }
        check(importService().knownFingerprints() == setOf(read.value.sha256)) { "Unknown fingerprint" }
    }

    /** Its request is saved as text too, and the prompt comes from the resources. */
    private suspend fun Dependencies.checkExport() {
        val prompt = prompts().defaults.first().generalId
        val options =
            ExportOptions(ExportScope.All, ExportContent.FULL_ZIP, columns = null, documentsPerLot = null, prompt)
        exportService().start(options, waitForOcr = true)
        val end = exportService().state.first { it is ExportState.Done || it is ExportState.Failed }
        check(end is ExportState.Done) { "Export: $end" }
        check(end.result.documentCount == 2 && end.result.prompt.isNotBlank()) { "Export of ${end.result}" }
        ZipFile(end.result.files.single()).use { zip ->
            val csv = zip.getInputStream(zip.getEntry("resultats.csv")).use { it.readBytes().decodeToString() }
            check(PHONE in csv) { "No phone in $csv" }
        }
        // Not dismissed: the restoration must forget it.
    }

    private suspend fun Dependencies.checkScanner(activity: Activity): String {
        val steps = scanner().prepare(activity, pageLimit = 2)
        val end = steps.onEach { Log.i(TAG, "Scanner: ${it.name()}") }.last()
        // The scanner turns any exception into UNKNOWN: that is how a class removed by R8 shows.
        check(end != ScanPreparation.Unavailable(ScannerProblem.UNKNOWN)) { "Scanner failed" }
        return end.name()
    }

    // R8 renames the classes.
    private fun ScanPreparation.name(): String =
        when (this) {
            is ScanPreparation.Downloading -> "downloading $percent"
            is ScanPreparation.Ready -> "ready"
            is ScanPreparation.Unavailable -> "unavailable, $problem"
        }

    private suspend fun Dependencies.readCard(card: File): DocumentContent {
        val category = categories().observeAll().first().first()
        val result = documents().create(category.id, listOf(ImageUri(card.toUri().toString())))
        check(result is Outcome.Success) { "Not saved: $result" }
        val ended = setOf(OcrStatus.DONE, OcrStatus.NO_TEXT, OcrStatus.ERROR)
        return contents()
            .observe(result.value.documentId)
            .mapNotNull { it }
            .first { content -> content.parts.all { part -> part.images.all { it.status in ended } } }
    }

    private fun DocumentContent.valuesOf(field: FieldRef): List<String> =
        sheets
            .single()
            .fields
            .first { it.field == field }
            .values
            .map { it.value }

    /** A card with readable text and a QR code, larger than the limit of the category to be reduced as well. */
    private fun drawCard(context: Context): File {
        val card = createBitmap(width = 3_400, height = 2_000)
        val code = loadCode(context)
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 160f }
        Canvas(card).apply {
            drawColor(Color.WHITE)
            drawText("Boulangerie Martin", 200f, 400f, text)
            drawText(PHONE, 200f, 700f, text)
            drawBitmap(code, 200f, 1_000f, null)
        }
        return File(context.cacheDir, "self-check.jpg").also { file ->
            file.outputStream().use { card.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        }
    }
}

/** A QR code that holds [QR_CONTENT]. */
internal fun loadCode(context: Context): Bitmap {
    val unscaled = BitmapFactory.Options().apply { inScaled = false }
    return checkNotNull(BitmapFactory.decodeResource(context.resources, R.raw.self_check_qr, unscaled))
}
