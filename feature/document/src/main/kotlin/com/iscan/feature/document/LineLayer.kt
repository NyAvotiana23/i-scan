package com.iscan.feature.document

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.iscan.core.model.ScanImage
import com.iscan.core.model.TextLine

private val OUTLINE_WIDTH = 1.dp
private val SELECTED_WIDTH = 2.5.dp
private val CORNER = 3.dp
private val MARGIN = 3.dp
private const val SIDE_RATIO = 0.5f
private const val OUTLINE_ALPHA = 0.7f
private val LINE_COLOR = Color(0xFF2B7BA6)
private const val HALO_RATIO = 3
private const val SELECTED_ALPHA = 0.25f

/** Lines read on an image, drawn over it and chosen with a tap. */
internal class LineLayer(
    private val image: ScanImage,
    private val content: ImageLines,
    private val onToggle: (TextLine) -> Unit,
) {
    /** Lines with their place in a [viewport] that shows the whole image. */
    fun boxes(viewport: Size): List<Pair<TextLine, Rect>> {
        if (image.widthPx <= 0 || image.heightPx <= 0) return emptyList()
        val scale = minOf(viewport.width / image.widthPx, viewport.height / image.heightPx)
        val size = Size(image.widthPx * scale, image.heightPx * scale)
        val origin = Offset((viewport.width - size.width) / 2, (viewport.height - size.height) / 2)
        return content.lines.map { line ->
            val topLeft = origin + Offset(line.box.x * size.width, line.box.y * size.height)
            line to Rect(topLeft, Size(line.box.width * size.width, line.box.height * size.height))
        }
    }

    fun isSelected(line: TextLine): Boolean = content.isSelected(line)

    fun tap(
        position: Offset,
        viewport: Size,
        minSize: Float,
    ) {
        nearestLine(boxes(viewport), position, minSize)?.let(onToggle)
    }
}

/**
 * Line under [position]. Each one reacts on at least [minSize] in both directions; between close lines,
 * the nearest wins. The sides follow the outline, wider than the box.
 */
internal fun nearestLine(
    boxes: List<Pair<TextLine, Rect>>,
    position: Offset,
    minSize: Float,
): TextLine? =
    boxes
        .filter { (_, box) ->
            val extraX = maxOf((minSize - box.width) / 2, box.height * SIDE_RATIO)
            val extraY = ((minSize - box.height) / 2).coerceAtLeast(0f)
            position.x in (box.left - extraX)..(box.right + extraX) &&
                position.y in (box.top - extraY)..(box.bottom + extraY)
        }.minByOrNull { (_, box) -> (position - position.coerceIn(box)).getDistanceSquared() }
        ?.first

private fun Offset.coerceIn(box: Rect) = Offset(x.coerceIn(box.left, box.right), y.coerceIn(box.top, box.bottom))

/**
 * Outlines every line, so that they look touchable, and fills the chosen ones.
 *
 * The colors do not follow the theme: they must stand out on the paper, light or dark, not on the screen.
 */
internal fun Modifier.drawLines(
    layer: LineLayer?,
    zoom: ZoomState,
): Modifier =
    drawWithContent {
        drawContent()
        layer?.boxes(size)?.forEach { (line, textBox) ->
            // Around the text, not over the first and last letters.
            val margin = MARGIN.toPx() / zoom.scale
            // ML Kit often starts a box in the middle of the first letter, the more so as the text is tall.
            val side = maxOf(margin, textBox.height * SIDE_RATIO)
            val box = Rect(textBox.left - side, textBox.top - margin, textBox.right + side, textBox.bottom + margin)
            val isSelected = layer.isSelected(line)
            val corner = CornerRadius(CORNER.toPx())
            val width = (if (isSelected) SELECTED_WIDTH else OUTLINE_WIDTH).toPx() / zoom.scale
            if (isSelected) drawRoundRect(LINE_COLOR, box.topLeft, box.size, corner, alpha = SELECTED_ALPHA)
            drawRoundRect(Color.White, box.topLeft, box.size, corner, Stroke(width * HALO_RATIO), alpha = OUTLINE_ALPHA)
            drawRoundRect(LINE_COLOR, box.topLeft, box.size, corner, Stroke(width))
        }
    }
