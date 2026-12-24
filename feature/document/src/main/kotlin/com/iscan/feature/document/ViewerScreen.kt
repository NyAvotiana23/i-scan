package com.iscan.feature.document

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iscan.core.model.Document
import com.iscan.core.ui.ActionIcon
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.BottomActions
import com.iscan.core.ui.LoadingState
import com.iscan.core.ui.PrimaryAction
import com.iscan.core.ui.R as UiR

/** What the viewer asks for, and what surrounds it. */
internal class ViewerActions(
    val onBack: () -> Unit,
    val onCorrect: () -> Unit,
    val menu: @Composable (currentPartId: Long) -> Unit,
    val messages: @Composable () -> Unit,
)

/** Faces of a document, or one page of a book: the image, and under it what was read, to consult or to correct. */
@Composable
internal fun ViewerScreen(
    document: Document,
    /** Where to start; null starts with the first face. */
    firstPartId: Long?,
    isCorrecting: Boolean,
    models: ContentModels,
    actions: ViewerActions,
) {
    val slides = remember(document) { document.slides() }
    val firstSlide = slides.indexOfFirst { it.part.id == firstPartId }.coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = firstSlide) { slides.size }
    val current = slides.getOrNull(pagerState.currentPage) ?: slides.lastOrNull() ?: return
    val state by models.content.state.collectAsStateWithLifecycle()
    val editor by models.editor.state.collectAsStateWithLifecycle()
    val typing = editor?.takeIf { it.target != EditTarget.Label }

    LaunchedEffect(current.image.id) { models.content.showImage(current.image.id) }
    ShowEditedImage(typing?.target, state, slides, pagerState)
    ViewerBackHandlers(typing != null, state.lines.selection.isNotEmpty(), models)
    Scaffold(
        topBar = { ViewerTopBar(document, current, isCorrecting, models, actions) },
        bottomBar = {
            if (typing == null) ViewerBottomBar(state, current, isCorrecting, models, actions)
        },
        snackbarHost = actions.messages,
    ) { padding ->
        val modifier =
            Modifier
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .fillMaxSize()
        val layer = LineLayer(current.image, state.lines) { state.lines.refOf(it)?.let(models.content::toggle) }
        ViewerLayout(
            modifier = modifier,
            tabs = {
                // The keyboard leaves little room, and another face would not be the one being typed.
                if (!document.isBook && typing == null) FaceTabs(document, slides, current.part, pagerState)
            },
            image = { SlidePager(document, slides, pagerState, layer.takeIf { typing == null }, it) },
            panel = { ViewerPanel(document, current, isCorrecting, models, it) },
        )
    }
}

/** Image above the panel, or beside it on a wide screen. */
@Composable
private fun ViewerLayout(
    modifier: Modifier,
    tabs: @Composable () -> Unit,
    image: @Composable (Modifier) -> Unit,
    panel: @Composable (Modifier) -> Unit,
) {
    // The window, not the space left: the keyboard must not change the layout.
    val isWide = LocalWindowInfo.current.containerSize.run { width > height }
    Column(modifier) {
        tabs()
        if (isWide) {
            Row {
                image(Modifier.weight(1f))
                panel(Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            image(Modifier.weight(1f))
            panel(Modifier.weight(1f))
        }
    }
}

@Composable
private fun ViewerPanel(
    document: Document,
    slide: Slide,
    isCorrecting: Boolean,
    models: ContentModels,
    modifier: Modifier = Modifier,
) {
    val state by models.content.state.collectAsStateWithLifecycle()
    val editor by models.editor.state.collectAsStateWithLifecycle()
    val unfinished by models.editor.unfinished.collectAsStateWithLifecycle()
    val content = state.content
    val image = content?.images?.firstOrNull { it.imageId == slide.image.id }
    val typing = editor?.takeIf { it.target != EditTarget.Label }
    val actions =
        remember(models) {
            ContentActions(models.content::correct, { models.editor.open(it) }, models.content::toggle)
        }
    when {
        typing != null -> {
            EditorPanel(typing, content?.sheetOf(slide.part.id), models.editor, modifier)
        }

        content == null || image == null -> {
            LoadingState(modifier)
        }

        else -> {
            val lines = state.lines.takeIf { it.imageId == image.imageId } ?: ImageLines()
            ContentPanel(
                state =
                    PanelState(content, slide.part.id, image, lines, isCorrecting, document.isBook, unfinished),
                actions = actions,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun ViewerTopBar(
    document: Document,
    slide: Slide,
    isCorrecting: Boolean,
    models: ContentModels,
    actions: ViewerActions,
) {
    val state by models.content.state.collectAsStateWithLifecycle()
    BackTopBar(
        title = if (document.isBook) document.partName(slide.part) else document.title(),
        subtitle = if (document.isBook) document.code else document.subtitle(),
        onBack = actions.onBack,
        actions = {
            if (isCorrecting) {
                ActionIcon(
                    icon = UiR.drawable.ui_undo,
                    description = stringResource(R.string.document_undo_last),
                    onClick = { models.content.correct(Correction.Undo()) },
                    enabled = state.content?.canUndo == true,
                )
            } else {
                actions.menu(slide.part.id)
            }
        },
    )
}

@Composable
private fun ViewerBottomBar(
    state: ContentState,
    slide: Slide,
    isCorrecting: Boolean,
    models: ContentModels,
    actions: ViewerActions,
) {
    when {
        state.lines.selection.isNotEmpty() -> {
            SelectionBar(
                lines = state.lines,
                sheet = state.content?.sheetOf(slide.part.id),
                onUse = models.content::useSelection,
                onNewField = { text ->
                    models.content.clearSelection()
                    models.editor.open(EditTarget.NewFreeField(slide.part.id), proposed = text)
                },
                onClear = models.content::clearSelection,
            )
        }

        isCorrecting -> {
            // Every change is already saved.
            BottomActions { PrimaryAction(stringResource(R.string.document_reorder_done), actions.onBack) }
        }

        else -> {
            BottomActions {
                PrimaryAction(
                    text = stringResource(R.string.document_correct),
                    onClick = actions.onCorrect,
                    icon = UiR.drawable.ui_edit,
                )
            }
        }
    }
}

@Composable
private fun ViewerBackHandlers(
    isTyping: Boolean,
    isSelecting: Boolean,
    models: ContentModels,
) {
    BackHandler(enabled = isSelecting, onBack = models.content::clearSelection)
    BackHandler(enabled = isTyping, onBack = models.editor::close)
}

/** An interrupted edit can be about another face than the one on screen. */
@Composable
private fun ShowEditedImage(
    target: EditTarget?,
    state: ContentState,
    slides: List<Slide>,
    pagerState: PagerState,
) {
    LaunchedEffect(target) {
        val current = slides.getOrNull(pagerState.currentPage)
        val index =
            if (target is EditTarget.Text) {
                slides.indexOfFirst { it.image.id == target.imageId }
            } else {
                val partId = target?.let { state.content?.partIdOf(it) }
                if (partId == current?.part?.id) -1 else slides.indexOfFirst { it.part.id == partId }
            }
        if (index >= 0) pagerState.scrollToPage(index)
    }
}
