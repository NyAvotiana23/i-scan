package com.iscan.app

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import com.iscan.core.model.ImageUri
import com.iscan.core.model.OcrStatus
import com.iscan.core.model.Outcome
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import kotlin.time.Duration.Companion.minutes
import kotlin.time.measureTimedValue

private const val CARDS = 6
private const val DOCUMENTS = 1_000
private const val SEARCHES = 5

/**
 * Measures the optimized application, for `.github/scripts/measure.sh`. It only reports: nothing fails when slow.
 *
 * - `step=read` scans cards, then fills the library up to a thousand documents;
 * - `step=search`, in a new process, searches among them.
 */
class PerformanceCheck : Instrumentation() {
    private var step = ""

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        step = arguments?.getString("step").orEmpty()
        start()
    }

    override fun onStart() {
        super.onStart()
        startActivitySync(
            Intent(targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        val dependencies =
            EntryPointAccessors.fromApplication<SelfCheck.Dependencies>(targetContext.applicationContext)
        val report =
            runBlocking {
                withTimeout(5.minutes) {
                    if (step == "read") dependencies.readCards() else dependencies.searchCards()
                }
            }
        finish(Activity.RESULT_OK, Bundle().apply { putString(REPORT_KEY_STREAMRESULT, report) })
    }

    /** From the image given by the scanner to its text in the database. */
    private suspend fun SelfCheck.Dependencies.readCards(): String {
        val category = categories().observeAll().first().first { it.settings.prefix == "carte" }
        var last = 0L
        val times =
            (1..CARDS).map { number ->
                val card = drawCard(targetContext, number)
                val (saved, saving) =
                    measureTimedValue { documents().create(category.id, listOf(ImageUri(card.toUri().toString()))) }
                check(saved is Outcome.Success) { "Not saved: $saved" }
                last = saved.value.documentId
                val (content, reading) = measureTimedValue { awaitText(last) }
                val codes =
                    content
                        ?.parts
                        .orEmpty()
                        .flatMap { it.images }
                        .flatMap { it.codes }
                        .map { it.content }
                check(codes == listOf(QR_CONTENT)) { "Codes $codes" }
                "${saving.inWholeMilliseconds}+${reading.inWholeMilliseconds}"
            }
        // The reduction of the image comes after its text: its file must be the final one.
        documents().observe(last).first { document ->
            document?.parts?.all { part -> part.images.all { it.widthPx < CARD_WIDTH } } == true
        }
        LibraryFiller(targetContext).fill(last, DOCUMENTS - CARDS)
        return "OCR_CARD_MS save+read: ${times.joinToString()}\n"
    }

    private suspend fun SelfCheck.Dependencies.awaitText(documentId: Long) =
        contents().observe(documentId).first { content ->
            content?.parts?.all { part -> part.images.all { it.status == OcrStatus.DONE } } == true
        }

    private suspend fun SelfCheck.Dependencies.searchCards(): String =
        listOf("dupont 777", "dupont")
            .map { query ->
                val runs = List(SEARCHES) { measureTimedValue { search().search(query).first().size } }
                val times = runs.joinToString { it.duration.inWholeMilliseconds.toString() }
                "SEARCH_1000_MS \"$query\", ${runs.first().value} found: $times\n"
            }.joinToString("")

    private fun drawCard(
        context: Context,
        number: Int,
    ): File {
        val card = createBitmap(CARD_WIDTH, CARD_HEIGHT)
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = TEXT_SIZE }
        Canvas(card).apply {
            drawColor(Color.WHITE)
            listOf("Menuiserie Dupont", "Portes et escaliers $number", "01 23 45 67 89", "contact@exemple.fr")
                .forEachIndexed { index, line -> drawText(line, TEXT_SIZE, TEXT_SIZE * 2 * (index + 1), text) }
            drawBitmap(loadCode(context), CARD_WIDTH / 2f, CARD_HEIGHT / 2f, null)
        }
        return File(context.cacheDir, "card-$number.jpg").also { file ->
            file.outputStream().use { card.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        }
    }

    private companion object {
        // What a phone of 12 million pixels gives for a card.
        const val CARD_WIDTH = 3_400
        const val CARD_HEIGHT = 2_100
        const val TEXT_SIZE = 180f
    }
}
