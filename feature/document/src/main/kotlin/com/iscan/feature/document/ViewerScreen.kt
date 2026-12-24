package com.iscan.feature.document

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.iscan.core.model.Document
import com.iscan.core.model.Part
import com.iscan.core.model.ScanImage
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.BottomActions
import com.iscan.core.ui.PrimaryAction
import kotlinx.coroutines.launch
import com.iscan.core.ui.R as UiR

private const val MAX_SIDE_BY_SIDE_SCALE = 1.3f

/** One screen of the pager. A face or page has several when it did not fit in one photo. */
private data class Slide(
    val part: Part,
    val image: ScanImage,
)

/** Faces of a document, or one page of a book, with swipe to go from one to the next. */
@Composable
internal fun ViewerScreen(
    document: Document,
    /** Where to start; null starts with the first face. */
    firstPartId: Long?,
    onBack: () -> Unit,
    scans: DocumentScans,
    menu: @Composable (currentPartId: Long) -> Unit,
) {
    val slides = remember(document) { document.parts.flatMap { part -> part.images.map { Slide(part, it) } } }
    val firstSlide = slides.indexOfFirst { it.part.id == firstPartId }.coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = firstSlide) { slides.size }
    val current = slides.getOrNull(pagerState.currentPage) ?: slides.lastOrNull() ?: return

    Scaffold(
        topBar = {
            BackTopBar(
                title = if (document.isBook) document.partName(current.part) else document.title(),
                subtitle = if (document.isBook) document.code else document.subtitle(),
                onBack = onBack,
                actions = { menu(current.part.id) },
            )
        },
        bottomBar = { ViewerActions(document, current.part, scans) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (!document.isBook) FaceTabs(document, slides, current.part, pagerState)
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f),
                key = { slides.getOrNull(it)?.image?.id ?: -it },
            ) { index -> slides.getOrNull(index)?.let { SlideContent(document, it) } }
        }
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

@Composable
private fun SlideContent(
    document: Document,
    slide: Slide,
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

@Composable
private fun ViewerActions(
    document: Document,
    part: Part,
    scans: DocumentScans,
) {
    BottomActions {
        // One above the other with large fonts, which do not leave enough room for two labels.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            maxItemsInEachRow = if (LocalDensity.current.fontScale > MAX_SIDE_BY_SIDE_SCALE) 1 else 2,
        ) {
            PartAction(UiR.drawable.ui_refresh, R.string.document_redo, Modifier.weight(1f)) {
                scans.replacePart(part.id)
            }
            PartAction(
                icon = UiR.drawable.ui_add_photo_alternate,
                label = R.string.document_add_image,
                modifier = Modifier.weight(1f),
            ) { scans.addImage(part.id) }
        }
        if (!document.isBook && document.scanLimit > 0) {
            PrimaryAction(
                text = stringResource(R.string.document_add_face),
                onClick = { scans.addParts(document.id) },
                icon = UiR.drawable.ui_document_scanner,
            )
        }
    }
}

@Composable
private fun PartAction(
    icon: Int,
    label: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    OutlinedButton(onClick, modifier.heightIn(min = 48.dp)) {
        Icon(painterResource(icon), contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(label))
    }
}
