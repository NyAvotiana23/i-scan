package com.iscan.core.ui

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

private val DRAG_ELEVATION = 6.dp

// Share of the overflow scrolled on each frame: the further the finger, the faster the list.
private const val SCROLL_RATIO = 0.15f

/**
 * List whose rows are moved with a handle. The handle drags, and opens the same moves as a menu when tapped,
 * so that nobody needs to drag. TalkBack also gets them as actions of the row.
 */
@Composable
fun <T> ReorderableList(
    items: List<T>,
    key: (T) -> Long,
    name: @Composable (T) -> String,
    onReorder: (List<Long>) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    /** A new value shows [items] in their own order again, after a refused move. */
    resetKey: Any? = null,
    row: @Composable (item: T, rowModifier: Modifier, handle: @Composable () -> Unit) -> Unit,
) {
    val listState = rememberLazyListState()
    val state = remember(items, resetKey) { ReorderState(items, listState, key) }
    val commit = { onReorder(state.items.map(key)) }

    AutoScroll(state, onScroll = { listState.scrollBy(it) })
    LazyColumn(modifier.fillMaxSize(), state = listState, contentPadding = contentPadding) {
        itemsIndexed(state.items, key = { _, item -> key(item) }) { index, item ->
            val moves =
                moves(index, state.items.lastIndex) { target ->
                    state.move(index, target)
                    commit()
                }
            row(item, Modifier.movable(state, key(item), moves, settling = Modifier.animateItem())) {
                DragHandle(name(item), moves, Modifier.draggableHandle(state, key(item), commit))
            }
        }
    }
}

/** A move offered in the menu of the handle and to TalkBack. */
private class Move(
    val label: String,
    val apply: () -> Unit,
)

@Composable
private fun moves(
    index: Int,
    lastIndex: Int,
    moveTo: (Int) -> Unit,
): List<Move> {
    val first = Move(stringResource(R.string.ui_move_first)) { moveTo(0) }
    val up = Move(stringResource(R.string.ui_move_up)) { moveTo(index - 1) }
    val down = Move(stringResource(R.string.ui_move_down)) { moveTo(index + 1) }
    val last = Move(stringResource(R.string.ui_move_last)) { moveTo(lastIndex) }
    return buildList {
        if (index > 0) addAll(listOf(up, first))
        if (index < lastIndex) addAll(listOf(down, last))
    }
}

private fun <T> Modifier.movable(
    state: ReorderState<T>,
    itemKey: Long,
    moves: List<Move>,
    /** Animates a row that takes the place left by another. */
    settling: Modifier,
): Modifier {
    val actions =
        moves.map { move ->
            CustomAccessibilityAction(move.label) {
                move.apply()
                true
            }
        }
    val isDragged = state.draggedKey == itemKey
    val placement =
        if (isDragged) {
            Modifier.zIndex(1f).graphicsLayer { translationY = state.offset }.shadow(DRAG_ELEVATION)
        } else {
            settling
        }
    return then(placement).semantics { customActions = actions }
}

@Composable
private fun <T> Modifier.draggableHandle(
    state: ReorderState<T>,
    itemKey: Long,
    onDrop: () -> Unit,
): Modifier {
    val drop by rememberUpdatedState(onDrop)
    return pointerInput(state, itemKey) {
        val finish = {
            state.stop()
            drop()
        }
        detectDragGestures(
            onDragStart = { state.start(itemKey) },
            onDragEnd = finish,
            onDragCancel = finish,
        ) { change, amount ->
            change.consume()
            state.dragBy(amount.y)
        }
    }
}

@Composable
private fun DragHandle(
    name: String,
    moves: List<Move>,
    modifier: Modifier,
) {
    var isMenuOpen by remember { mutableStateOf(false) }
    Box {
        ActionIcon(
            icon = R.drawable.ui_drag_indicator,
            description = stringResource(R.string.ui_move_handle, name),
            onClick = { isMenuOpen = true },
            modifier = modifier,
            enabled = moves.isNotEmpty(),
        )
        DropdownMenu(expanded = isMenuOpen, onDismissRequest = { isMenuOpen = false }) {
            moves.forEach { move ->
                DropdownMenuItem(
                    text = { Text(move.label) },
                    onClick = {
                        isMenuOpen = false
                        move.apply()
                    },
                )
            }
        }
    }
}

/** Scrolls the list while an item is held past one of its ends. */
@Composable
private fun <T> AutoScroll(
    state: ReorderState<T>,
    onScroll: suspend (Float) -> Float,
) {
    LaunchedEffect(state, state.draggedKey) {
        while (state.draggedKey != null) {
            withFrameNanos { }
            val overflow = state.overflow()
            if (overflow != 0f) state.dragBy(onScroll(overflow * SCROLL_RATIO))
        }
    }
}
