package com.iscan.feature.document

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.iscan.core.model.RelativeBox
import com.iscan.core.ui.LoadingState
import com.iscan.core.ui.PrimaryAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

/** Enough to place the frame by finger; the crop itself is made on the full image. */
private const val PREVIEW_PX = 1600

private const val CROP_QUALITY = 95
private const val SHADE_ALPHA = 0.5f
private const val CORNERS = 4

/** Smallest side of the frame, as a share of the image. */
private const val MIN_SIDE = 0.05f

/**
 * Frame to drag over the image: by a corner to resize it, from inside to move it.
 *
 * Gives the kept part of the image, from 0 to 1.
 */
@Composable
internal fun CropDialog(
    file: File,
    onCrop: (RelativeBox) -> Unit,
    onDismiss: () -> Unit,
) {
    val preview by produceState<ImageBitmap?>(null, file) { value = withContext(Dispatchers.IO) { preview(file) } }
    var box by remember { mutableStateOf(RelativeBox(0f, 0f, 1f, 1f)) }
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.document_crop_help), style = MaterialTheme.typography.bodyLarge)
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    val image = preview
                    if (image == null) LoadingState() else CropFrame(image, box) { box = it }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(onDismiss, Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(com.iscan.core.ui.R.string.ui_cancel))
                    }
                    Box(Modifier.weight(1f)) {
                        PrimaryAction(stringResource(R.string.document_crop_done), { onCrop(box) })
                    }
                }
            }
        }
    }
}

@Composable
private fun CropFrame(
    image: ImageBitmap,
    box: RelativeBox,
    onChange: (RelativeBox) -> Unit,
) {
    BoxWithConstraints(contentAlignment = Alignment.Center) {
        // The image fills the room without being cut: the frame is drawn over exactly that area.
        val ratio = image.width.toFloat() / image.height
        val width = minOf(maxWidth.value, maxHeight.value * ratio)
        val height = width / ratio
        val density = LocalDensity.current
        val grab = with(density) { 32.dp.toPx() }
        Box(Modifier.size(width.dp, height.dp)) {
            Image(image, contentDescription = null, modifier = Modifier.fillMaxSize())
            var corner by remember { mutableStateOf<Int?>(null) }
            val current by rememberUpdatedState(box)
            Canvas(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { start ->
                            corner =
                                nearestCorner(current, start, Size(size.width.toFloat(), size.height.toFloat()), grab)
                        },
                        onDragEnd = { corner = null },
                    ) { change, drag ->
                        change.consume()
                        val dx = drag.x / size.width
                        val dy = drag.y / size.height
                        onChange(dragged(current, corner, dx, dy))
                    }
                },
            ) { drawFrame(box) }
        }
    }
}

/** Darkens what is cut away, and draws the frame with its corners. */
private fun DrawScope.drawFrame(box: RelativeBox) {
    val left = box.x * size.width
    val top = box.y * size.height
    val right = (box.x + box.width) * size.width
    val bottom = (box.y + box.height) * size.height
    val shade = Color.Black.copy(alpha = SHADE_ALPHA)
    drawRect(shade, Offset.Zero, Size(size.width, top))
    drawRect(shade, Offset(0f, bottom), Size(size.width, size.height - bottom))
    drawRect(shade, Offset(0f, top), Size(left, bottom - top))
    drawRect(shade, Offset(right, top), Size(size.width - right, bottom - top))
    drawRect(Color.White, Offset(left, top), Size(right - left, bottom - top), style = Stroke(3.dp.toPx()))
    listOf(Offset(left, top), Offset(right, top), Offset(left, bottom), Offset(right, bottom)).forEach {
        drawCircle(Color.White, 10.dp.toPx(), it)
    }
}

/** 0 top left, 1 top right, 2 bottom left, 3 bottom right; null to move the whole frame. */
private fun nearestCorner(
    box: RelativeBox,
    point: Offset,
    size: Size,
    grab: Float,
): Int? {
    val xs = listOf(box.x, box.x + box.width).map { it * size.width }
    val ys = listOf(box.y, box.y + box.height).map { it * size.height }
    return (0 until CORNERS).firstOrNull { abs(point.x - xs[it % 2]) < grab && abs(point.y - ys[it / 2]) < grab }
}

internal fun dragged(
    box: RelativeBox,
    corner: Int?,
    dx: Float,
    dy: Float,
): RelativeBox {
    if (corner == null) {
        return box.copy(
            x = (box.x + dx).coerceIn(0f, 1f - box.width),
            y = (box.y + dy).coerceIn(0f, 1f - box.height),
        )
    }
    var left = box.x
    var top = box.y
    var right = box.x + box.width
    var bottom = box.y + box.height
    if (corner % 2 ==
        0
    ) {
        left = (left + dx).coerceIn(0f, right - MIN_SIDE)
    } else {
        right = (right + dx).coerceIn(left + MIN_SIDE, 1f)
    }
    if (corner / 2 ==
        0
    ) {
        top = (top + dy).coerceIn(0f, bottom - MIN_SIDE)
    } else {
        bottom = (bottom + dy).coerceIn(top + MIN_SIDE, 1f)
    }
    return RelativeBox(left, top, right - left, bottom - top)
}

private fun preview(file: File): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= PREVIEW_PX) sample *= 2
    return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
}

/** Writes the kept part of [source] in [target], at full resolution. False when the image cannot be read. */
internal fun crop(
    source: File,
    box: RelativeBox,
    target: File,
): Boolean {
    val decoder = openDecoder(source) ?: return false
    val bitmap =
        try {
            val rect =
                Rect(
                    (box.x * decoder.width).toInt(),
                    (box.y * decoder.height).toInt(),
                    ((box.x + box.width) * decoder.width).toInt(),
                    ((box.y + box.height) * decoder.height).toInt(),
                )
            decoder.decodeRegion(rect, null)
        } finally {
            decoder.recycle()
        }
    bitmap?.let {
        target.parentFile?.mkdirs()
        target.outputStream().use { out -> it.compress(Bitmap.CompressFormat.JPEG, CROP_QUALITY, out) }
        it.recycle()
    }
    return bitmap != null
}

@Suppress("DEPRECATION") // The replacement needs Android 12.
private fun openDecoder(source: File): BitmapRegionDecoder? =
    runCatching { BitmapRegionDecoder.newInstance(source.path, false) }.getOrNull()
