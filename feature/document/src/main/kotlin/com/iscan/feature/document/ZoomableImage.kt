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
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import java.io.File

private const val MAX_SCALE = 6f
private const val DOUBLE_TAP_SCALE = 2.5f

// Enough to read small print once zoomed, without decoding a whole photo of the sensor.
private const val MAX_DECODED_SIDE_PX = 3_000

/** Scale and position of an image that fills [viewport] when it is not zoomed. */
internal class ZoomState {
    var scale by mutableFloatStateOf(1f)
        private set

    var offset by mutableStateOf(Offset.Zero)
        private set

    var viewport by mutableStateOf(IntSize.Zero)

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

    /** Goes back to the whole image, or zooms in on [centroid]. */
    fun toggle(centroid: Offset = Offset.Zero) {
        transform(centroid, zoom = if (isZoomed) 1f / scale else DOUBLE_TAP_SCALE, pan = Offset.Zero)
    }
}

/** Image zoomed with a pinch or a double tap. When it is whole, a swipe goes through to the pager. */
@Composable
internal fun ZoomableImage(
    file: File,
    description: String,
    modifier: Modifier = Modifier,
) {
    val zoom = remember(file) { ZoomState() }
    var hasFailed by remember(file) { mutableStateOf(false) }
    val gestures =
        rememberTransformableState { centroid, zoomChange, pan, _ ->
            zoom.transform(centroid - zoom.viewport.center.toOffset(), zoomChange, pan)
        }
    val zoomLabel = stringResource(if (zoom.isZoomed) R.string.document_zoom_out else R.string.document_zoom_in)
    Box(
        modifier =
            modifier
                .clipToBounds()
                .onSizeChanged { zoom.viewport = it }
                .pointerInput(zoom) {
                    detectTapGestures(onDoubleTap = { zoom.toggle(it - size.center.toOffset()) })
                }.transformable(gestures, canPan = { zoom.isZoomed })
                .semantics {
                    customActions =
                        listOf(
                            CustomAccessibilityAction(zoomLabel) {
                                zoom.toggle()
                                true
                            },
                        )
                },
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model =
                ImageRequest
                    .Builder(LocalContext.current)
                    .data(file)
                    .size(MAX_DECODED_SIDE_PX)
                    .build(),
            contentDescription = description,
            onError = { hasFailed = true },
            modifier =
                Modifier.fillMaxSize().graphicsLayer {
                    scaleX = zoom.scale
                    scaleY = zoom.scale
                    translationX = zoom.offset.x
                    translationY = zoom.offset.y
                },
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
