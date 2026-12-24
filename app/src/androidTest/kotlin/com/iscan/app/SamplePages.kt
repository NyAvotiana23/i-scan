package com.iscan.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.core.graphics.createBitmap
import com.iscan.core.model.ImageUri
import com.iscan.core.model.ScanResult
import java.io.File

private const val MARGIN = 0.08f
private const val TITLE_SIZE = 0.075f
private const val LINE_SIZE = 0.045f
private const val LINE_HEIGHT = 1.5f

/** Draws [pages] as JPEG files, as the scanner would give them back. */
fun Context.scanOf(
    vararg pages: SamplePage,
    width: Int = 1_700,
    height: Int = 1_100,
): ScanResult =
    ScanResult.Scanned(
        pages.map { page ->
            val file = File.createTempFile("scan", ".jpg", cacheDir)
            file.outputStream().use { draw(page, width, height).compress(Bitmap.CompressFormat.JPEG, 90, it) }
            ImageUri(Uri.fromFile(file).toString())
        },
    )

private fun draw(
    page: SamplePage,
    width: Int,
    height: Int,
): Bitmap {
    val bitmap = createBitmap(width, height)
    val canvas = Canvas(bitmap)
    canvas.drawColor(page.paper)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = page.ink }
    val left = width * MARGIN
    canvas.drawRect(left, height * MARGIN, left * 3, height * MARGIN + width * MARGIN / 4, paint)

    paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    paint.textSize = width * TITLE_SIZE
    var baseline = height * MARGIN + paint.textSize * 2
    canvas.drawText(page.title, left, baseline, paint)

    paint.typeface = Typeface.SANS_SERIF
    paint.textSize = width * LINE_SIZE
    baseline += paint.textSize
    page.lines.forEach { line ->
        baseline += paint.textSize * LINE_HEIGHT
        canvas.drawText(line, left, baseline, paint)
    }
    return bitmap
}

/** What a drawn page looks like. The companies are invented. */
class SamplePage(
    val title: String,
    val lines: List<String> = emptyList(),
    val paper: Int = Color.WHITE,
    val ink: Int = Color.rgb(0x17, 0x38, 0x4A),
)

val CARD_FRONT =
    SamplePage(
        "Menuiserie Dupont",
        listOf("Portes, fenêtres, escaliers", "01 23 45 67 89", "contact@exemple.fr"),
    )
val CARD_BACK =
    SamplePage("Devis gratuit", listOf("12 rue des Lilas", "69000 Lyon"), Color.rgb(23, 56, 74), Color.WHITE)
val FLYER =
    SamplePage("Boulangerie Martin", listOf("Pain au levain", "Ouvert le dimanche"), Color.rgb(255, 222, 168))
val EXHIBITORS =
    listOf("A12  Atelier du Bois", "A14  Cuisines Leroy", "B02  Toitures Bernard", "B07  Jardins Clairs")
