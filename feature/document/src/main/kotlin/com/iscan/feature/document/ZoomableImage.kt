package com.iscan.feature.document

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.center
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toOffset
import androidx.compose.ui.unit.toSize
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import java.io.File

private const val MAX_SCALE = 6f
private const val DOUBLE_TAP_SCALE = 2.5f

private val MIN_TOUCH_SIZE = 48.dp

// Enough to read small print once zoomed, without decoding a whole photo of the sensor.
private const val MAX_DECODED_SIDE_PX = 3_000

/** Scale and position of an image that fills [viewport] when it is not zoomed. */
internal class ZoomState {
    var scale by mutableFloatStateOf(1f)
        private set

    var offset by mutableStateOf(Offset.Zero)
        private set

    var viewport by mutableStateOf(IntSize.Zero)
        private set

    val isZoomed: Boolean
        get() = scale > 1f

    /** Zooms around [centroid], given from the center of the viewport, then follows [pan]. */
    fun transform(
        centroid: Offset,
        zoom: Float,
        pan: Offset,
    ) {
        val newScale = (scale * zoom).coerceIn(1f, MAX_SCALE)
        val moved = centroid - (centroid - offset) * (newScale / scale) + pan
        val limitX = viewport.width * (newScale - 1f) / 2
        val limitY = viewport.height * (newScale - 1f) / 2
        scale = newScale
        offset = Offset(moved.x.coerceIn(-limitX, limitX), moved.y.coerceIn(-limitY, limitY))
    }

    /** The keyboard shrinks the image while it may be zoomed: it must not stay out of sight. */
    fun resize(size: IntSize) {
        viewport = size
        transform(Offset.Zero, zoom = 1f, pan = Offset.Zero)
    }

    /** Point of the unzoomed image under [position], both from the top left corner of the viewport. */
    fun toImage(position: Offset): Offset {
        val center = viewport.center.toOffset()
        return center + (position - center - offset) / scale
    }

    /** Goes back to the whole image, or zooms in on [centroid]. */
    fun toggle(centroid: Offset = Offset.Zero) {
        transform(centroid, zoom = if (isZoomed) 1f / scale else DOUBLE_TAP_SCALE, pan = Offset.Zero)
    }
}

/**
 * Image zoomed with a pinch or a double tap. When it is whole, a swipe goes through to the pager.
 *
 * @param lines text lines drawn over the image, which can be chosen with a tap.
 */
@Composable
internal fun ZoomableImage(
    file: File,
    description: String,
    modifier: Modifier = Modifier,
    lines: LineLayer? = null,
) {
    val zoom = remember(file) { ZoomState() }
    var hasFailed by remember(file) { mutableStateOf(false) }
    val request =
        ImageRequest
            .Builder(LocalContext.current)
            .data(file)
            .size(MAX_DECODED_SIDE_PX)
            .build()
    Box(modifier.clipToBounds().zoomGestures(zoom, lines), contentAlignment = Alignment.Center) {
        AsyncImage(
            model = request,
            contentDescription = description,
            onError = { hasFailed = true },
            modifier =
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoom.scale
                        scaleY = zoom.scale
                        translationX = zoom.offset.x
                        translationY = zoom.offset.y
                    }.drawLines(lines, zoom),
        )
        if (hasFailed) {
            Text(
                text = stringResource(R.string.document_image_failed),
                modifier = Modifier.padding(32.dp),
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun Modifier.zoomGestures(
    zoom: ZoomState,
    lines: LineLayer?,
): Modifier {
    val pinch =
        rememberTransformableState { centroid, zoomChange, pan, _ ->
            zoom.transform(centroid - zoom.viewport.center.toOffset(), zoomChange, pan)
        }
    val label = stringResource(if (zoom.isZoomed) R.string.document_zoom_out else R.string.document_zoom_in)
    val action =
        CustomAccessibilityAction(label) {
            zoom.toggle()
            true
        }
    val currentLines by rememberUpdatedState(lines)
    return onSizeChanged(zoom::resize)
        .pointerInput(zoom) {
            // Same size on screen whatever the zoom: small lines stay easy to touch.
            val reach = MIN_TOUCH_SIZE.toPx()
            detectTapGestures(
                onDoubleTap = { zoom.toggle(it - size.center.toOffset()) },
                onTap = { position ->
                    currentLines?.tap(zoom.toImage(position), zoom.viewport.toSize(), reach / zoom.scale)
                },
            )
        }.transformable(pinch, canPan = { zoom.isZoomed })
        .semantics { customActions = listOf(action) }
}
