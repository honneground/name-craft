package com.namecraft.ui.components

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.input.pointer.PointerInputScope

/** Moves the dragged row to wherever the pointer is, and scrolls when it gets close to an end. */
internal class RowDrag(private val list: LazyListState, private val onMove: (id: String, targetId: String) -> Unit) {
    var id by mutableStateOf<String?>(null)
        private set
    private var pointerY = 0f

    suspend fun follow(scope: PointerInputScope, rowId: String) = scope.detectDragGestures(
        onDragStart = { at ->
            val row = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == rowId }
            pointerY = (row?.offset ?: 0) + (row?.size ?: 0) / 2f - scope.size.height / 2f + at.y
            id = rowId
        },
        onDragEnd = { id = null },
        onDragCancel = { id = null },
    ) { change, amount ->
        change.consume()
        pointerY += amount.y
        swap()
    }

    private fun swap() {
        val dragged = id ?: return
        val target = list.layoutInfo.visibleItemsInfo.firstOrNull { pointerY >= it.offset && pointerY < it.offset + it.size } ?: return
        if (target.key == dragged) return
        // The list holds on to its first row, and would run after it when that one moves.
        list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        onMove(dragged, target.key as String)
    }

    suspend fun scrollAtEnds() {
        while (id != null) {
            withFrameNanos { }
            val view = list.layoutInfo.run { viewportEndOffset - viewportStartOffset }
            val edge = view / 8f
            val beyond = when {
                pointerY < edge -> pointerY - edge
                pointerY > view - edge -> pointerY - (view - edge)
                else -> continue
            }
            if (list.scrollBy((beyond / 4f).coerceIn(-24f, 24f)) != 0f) swap()
        }
    }
}

@Composable
internal fun rememberRowDrag(list: LazyListState, onMove: (id: String, targetId: String) -> Unit): RowDrag {
    val move by rememberUpdatedState(onMove)
    val drag = remember(list) { RowDrag(list) { id, target -> move(id, target) } }
    LaunchedEffect(drag.id != null) { drag.scrollAtEnds() }
    return drag
}
