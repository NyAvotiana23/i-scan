package com.iscan.core.ui

import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Moves the item at [from] to [to], shifting the others. */
internal fun <T> List<T>.moved(
    from: Int,
    to: Int,
): List<T> = toMutableList().apply { add(to, removeAt(from)) }

/** Order shown while an item is dragged. It is only handed over when the item is dropped. */
internal class ReorderState<T>(
    initial: List<T>,
    private val listState: LazyListState,
    private val key: (T) -> Long,
) {
    var items by mutableStateOf(initial)
        private set

    var draggedKey by mutableStateOf<Long?>(null)
        private set

    /** Distance between the dragged item and its place in the list, in pixels. */
    var offset by mutableFloatStateOf(0f)
        private set

    fun start(itemKey: Long) {
        draggedKey = itemKey
        offset = 0f
    }

    fun stop() {
        draggedKey = null
        offset = 0f
    }

    fun move(
        from: Int,
        to: Int,
    ) {
        items = items.moved(from, to)
    }

    fun dragBy(delta: Float) {
        offset += delta
        val dragged = draggedItem() ?: return
        val center = dragged.offset + offset + dragged.size / 2
        val target =
            listState.layoutInfo.visibleItemsInfo.firstOrNull {
                it.key != dragged.key && center > it.offset && center < it.offset + it.size
            } ?: return
        // Without this, the list would follow the first visible item to its new place.
        if (listState.firstVisibleItemIndex in setOf(dragged.index, target.index)) {
            listState.requestScrollToItem(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
        }
        move(dragged.index, target.index)
        offset += dragged.offset - target.offset
    }

    /** How far the dragged item goes past the top (negative) or the bottom of the list, in pixels. */
    fun overflow(): Float {
        val dragged = draggedItem() ?: return 0f
        val top = dragged.offset + offset - listState.layoutInfo.viewportStartOffset
        val bottom = dragged.offset + offset + dragged.size - listState.layoutInfo.viewportEndOffset
        return if (top < 0) top else bottom.coerceAtLeast(0f)
    }

    private fun draggedItem(): LazyListItemInfo? =
        listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == draggedKey && key(items[it.index]) == draggedKey }
}
