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
import com.iscan.core.model.FieldRef
import com.iscan.core.model.LineRef
import com.iscan.core.model.ScanImage
import com.iscan.core.ui.ActionIcon
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.BottomActions
import com.iscan.core.ui.LoadingState
import com.iscan.core.ui.PrimaryAction
import com.iscan.core.ui.isShortWindow
import com.iscan.core.ui.R as UiR

/** Faces of a document, or one page of a book: the image, and under it what was read, to consult or to correct. */
@Composable
internal fun ViewerScreen(
    viewed: DocumentState.Content,
    /** Where to start; null starts with the first face. */
    firstPartId: Long?,
    isCorrecting: Boolean,
    models: ContentModels,
    actions: ViewerActions,
) {
    val document = viewed.document
    val slides = remember(document) { document.slides() }
    val firstSlide = slides.indexOfFirst { it.part.id == firstPartId }.coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = firstSlide) { slides.size }
    val current = slides.getOrNull(pagerState.currentPage) ?: slides.lastOrNull() ?: return
    val state by models.content.state.collectAsStateWithLifecycle()
    val editor by models.editor.state.collectAsStateWithLifecycle()
    val typing = editor?.takeIf { it.target != EditTarget.Label }

    LaunchedEffect(current.image.id) { models.content.showImage(current.image.id) }
    FollowChanges(document, typing?.target, state, slides, pagerState)
    val onBack = backAction(typing != null, state.lines.selection.isNotEmpty(), models, actions.onBack)
    Scaffold(
        topBar = {
            // In a short window, its room goes to the field: « Annuler » is there to go back.
            if (typing == null || !isShortWindow()) {
                ViewerTopBar(document, current, isCorrecting, models, actions.copy(onBack = onBack))
            }
        },
        bottomBar = {
            if (typing == null) ViewerBottomBar(state, current, isCorrecting, models, actions)
        },
        // Its « Annuler » would be confused with the one of the typing.
        snackbarHost = { if (typing == null) MessageHost(models) },
    ) { padding ->
        val layer = lineLayer(current.image, state.lines, models.content::toggle)
        ViewerLayout(
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
            tabs = {
                // The keyboard leaves little room, and another face would not be the one being typed.
                val add = actions.onAddFace.takeUnless { viewed.isAddingFaces }
                if (!document.isBook && typing == null) FaceBar(document, slides, current.part, pagerState, add)
            },
            image = { SlidePager(document, slides, pagerState, layer.takeIf { typing == null }, it) },
            panel = { ViewerPanel(document, current, isCorrecting, models, it) },
        )
    }
}

/** During a swipe, the lines are still those of the previous image: none is drawn. */
private fun lineLayer(
    image: ScanImage,
    lines: ImageLines,
    onToggle: (LineRef) -> Unit,
): LineLayer {
    val own = lines.takeIf { it.imageId == image.id } ?: ImageLines()
    return LineLayer(image, own) { own.refOf(it)?.let(onToggle) }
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
    Column(modifier.imePadding().fillMaxSize()) {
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
    val editor by models.editor.state.collectAsStateWithLifecycle()
    val isTyping = editor != null
    BackTopBar(
        title = if (document.isBook) document.partName(slide.part) else document.title(),
        subtitle = if (document.isBook) document.code else document.subtitle(),
        onBack = actions.onBack,
        actions = {
            if (isCorrecting) {
                if (document.isBook) {
                    ActionIcon(
                        icon = UiR.drawable.ui_label,
                        description = stringResource(R.string.document_label_title),
                        onClick = { models.editor.open(EditTarget.Label) },
                        enabled = !isTyping,
                    )
                }
                ActionIcon(
                    icon = UiR.drawable.ui_undo,
                    description = stringResource(R.string.document_undo_last),
                    onClick = { models.content.correct(Correction.Undo()) },
                    enabled = !isTyping && state.content?.canUndo == true,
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
                actions = selectionActions(state.lines, slide, models),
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

private fun selectionActions(
    lines: ImageLines,
    slide: Slide,
    models: ContentModels,
) = SelectionActions(
    onUse = models.content::useSelection,
    onNewField = { text ->
        models.content.clearSelection()
        models.editor.open(EditTarget.NewFreeField(slide.part.id), proposed = text)
    },
    onEdit = {
        val text = EditTarget.Text(slide.part.id, slide.part.images.indexOf(slide.image))
        models.editor.open(lines.editTarget(text))
        models.content.clearSelection()
    },
    onClear = models.content::clearSelection,
    onDelete = { models.content.correct(Correction.DeleteLines) }.takeIf { lines.isEditable },
    onQuick = { quick ->
        val value = quick.valueOf(lines.selectedText)
        models.content.correct(Correction.AddValue(slide.part.id, FieldRef.BuiltIn(quick.type), value))
        models.content.clearSelection()
    },
)

/** « Back », from the system or from the arrow: ends the typing, then the selection, then leaves. */
@Composable
private fun backAction(
    isTyping: Boolean,
    isSelecting: Boolean,
    models: ContentModels,
    onLeave: () -> Unit,
): () -> Unit {
    val onBack =
        when {
            isTyping -> models.editor::close
            isSelecting -> models.content::clearSelection
            else -> onLeave
        }
    BackHandler(enabled = isTyping || isSelecting, onBack = onBack)
    return onBack
}

@Composable
private fun FollowChanges(
    document: Document,
    target: EditTarget?,
    state: ContentState,
    slides: List<Slide>,
    pagerState: PagerState,
) {
    if (!document.isBook) ShowNewFace(document, slides, pagerState)
    ShowEditedImage(target, state, slides, pagerState)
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
            if (target?.text != null) {
                slides.indexOfFirst {
                    it.image.id ==
                        target.text
                            ?.let { text ->
                                state.content?.imageOf(text)
                            }?.imageId
                }
            } else {
                val partId = target?.let { state.content?.partIdOf(it) }
                if (partId == current?.part?.id) -1 else slides.indexOfFirst { it.part.id == partId }
            }
        if (index >= 0) pagerState.scrollToPage(index)
    }
}
