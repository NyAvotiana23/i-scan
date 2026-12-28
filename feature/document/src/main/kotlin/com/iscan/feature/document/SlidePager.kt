package com.iscan.feature.document

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.iscan.core.model.Document
import com.iscan.core.model.Part
import com.iscan.core.ui.ActionIcon
import kotlinx.coroutines.launch
import com.iscan.core.ui.R as UiR

/** The button stays in sight when the tabs scroll: a document can always have one more face. */
@Composable
internal fun FaceBar(
    document: Document,
    slides: List<Slide>,
    current: Part,
    pagerState: PagerState,
    /** Null while faces are being added. */
    onAdd: (() -> Unit)?,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { FaceTabs(document, slides, current, pagerState) }
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            if (onAdd == null) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            } else {
                ActionIcon(UiR.drawable.ui_add, stringResource(UiR.string.ui_add_face), onAdd)
            }
        }
    }
}

/** Shows the first face just added, even when the scanner covered this screen in the meantime. */
@Composable
internal fun ShowNewFace(
    document: Document,
    slides: List<Slide>,
    pagerState: PagerState,
) {
    var knownCount by rememberSaveable { mutableIntStateOf(document.parts.size) }
    LaunchedEffect(document.parts.size) {
        val added = document.parts.getOrNull(knownCount)
        knownCount = document.parts.size
        if (added != null) pagerState.scrollToPage(slides.indexOfFirst { it.part.id == added.id }.coerceAtLeast(0))
    }
}

@Composable
private fun FaceTabs(
    document: Document,
    slides: List<Slide>,
    current: Part,
    pagerState: PagerState,
) {
    val scope = rememberCoroutineScope()
    PrimaryScrollableTabRow(
        selectedTabIndex = document.parts.indexOfFirst { it.id == current.id }.coerceAtLeast(0),
        edgePadding = 8.dp,
    ) {
        document.parts.forEach { part ->
            Tab(
                selected = part.id == current.id,
                onClick = {
                    scope.launch { pagerState.animateScrollToPage(slides.indexOfFirst { it.part.id == part.id }) }
                },
                text = { Text(document.partName(part)) },
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** @param lines lines of the image on screen; null while typing, when the image must stay the same. */
@Composable
internal fun SlidePager(
    document: Document,
    slides: List<Slide>,
    pagerState: PagerState,
    lines: LineLayer?,
    modifier: Modifier = Modifier,
) {
    HorizontalPager(
        state = pagerState,
        modifier = modifier,
        key = { slides.getOrNull(it)?.image?.id ?: -it },
        userScrollEnabled = lines != null,
    ) { index ->
        slides.getOrNull(index)?.let { slide ->
            SlideContent(document, slide, lines.takeIf { index == pagerState.currentPage })
        }
    }
}

@Composable
private fun SlideContent(
    document: Document,
    slide: Slide,
    lines: LineLayer?,
) {
    Column(Modifier.fillMaxSize()) {
        ZoomableImage(
            file = slide.image.file,
            description =
                stringResource(
                    R.string.document_image_description,
                    document.partName(slide.part),
                    slide.image.position,
                ),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            lines = lines,
        )
        if (slide.part.images.size > 1) {
            Text(
                text = stringResource(R.string.document_image_of, slide.image.position, slide.part.images.size),
                modifier = Modifier.fillMaxWidth().padding(8.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
