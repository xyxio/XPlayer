package io.github.xyxio.xplayer.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

/**
 * 列表行尾的拖拽手柄（≡ 图标）：长按后上下拖动触发重排。
 *
 * @param onDragStart 长按开始
 * @param onDrag 拖动中，dy 为本次移动的像素增量
 * @param onDragEnd 松手（或取消），结束重排并提交
 */
@Composable
fun DragHandle(
    enabled: Boolean = true,
    onDragStart: () -> Unit,
    onDrag: (dy: Float) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var dragging by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .size(40.dp)
            .then(
                if (!enabled) Modifier else Modifier.pointerInput(Unit) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = {
                            dragging = true
                            onDragStart()
                        },
                        onDragEnd = {
                            dragging = false
                            onDragEnd()
                        },
                        onDragCancel = {
                            dragging = false
                            onDragEnd()
                        },
                    ) { change, dragAmount ->
                        change.consume()
                        onDrag(dragAmount.y)
                    }
                }
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Default.DragHandle,
            contentDescription = "长按拖动排序",
            tint = if (dragging) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        )
    }
}

/**
 * 列表拖拽排序的状态管理。
 *
 * - [displayIds] 当前展示顺序（拖动过程中实时变化，跨过一个槽位高度即交换）
 * - [draggingIndex] 正在拖动的项在 displayIds 中的索引（-1 = 无）
 * - [dragOffset] 拖动项相对其槽位的像素偏移
 * - [onDragStart]/[onDrag]/[onDragEnd] 由 [DragHandle] 的回调驱动
 * - 松手时若顺序有变化，调用 [onReorder] 提交
 *
 * 列表数据刷新（如 Room Flow 重新发出）时：非拖动中则用最新顺序重置 displayIds。
 */
@Composable
fun rememberReorderState(
    ids: List<Long>,
    rowHeightPx: Float,
    onReorder: (List<Long>) -> Unit,
): ReorderState {
    val state = remember { ReorderState() }
    state.ids = ids
    state.rowHeightPx = rowHeightPx
    state.onReorder = onReorder
    LaunchedEffect(ids) {
        if (state.draggingIndex < 0) state.resetTo(ids)
    }
    if (state.displayIds.isEmpty() && ids.isNotEmpty()) state.resetTo(ids)
    return state
}

class ReorderState {
    var ids: List<Long> = emptyList()
    var rowHeightPx: Float = 1f
    var onReorder: (List<Long>) -> Unit = {}

    private val _displayIds = mutableStateListOf<Long>()
    val displayIds: List<Long> get() = _displayIds

    var draggingIndex by mutableStateOf(-1)
        private set

    var dragOffset by mutableStateOf(0f)
        private set

    private var dirty = false

    fun resetTo(ids: List<Long>) {
        _displayIds.clear()
        _displayIds.addAll(ids)
        draggingIndex = -1
        dragOffset = 0f
        dirty = false
    }

    fun onDragStart(index: Int) {
        if (ids.isEmpty()) return
        // 用数据源初始化，避免旧顺序残留
        resetTo(ids)
        draggingIndex = index.coerceIn(0, _displayIds.lastIndex)
        dirty = false
    }

    fun onDrag(dy: Float) {
        val from = draggingIndex
        if (from < 0 || _displayIds.size <= 1) return
        dragOffset += dy
        val h = rowHeightPx.coerceAtLeast(1f)
        var moved = false
        while (dragOffset > h && draggingIndex < _displayIds.lastIndex) {
            swap(draggingIndex, draggingIndex + 1)
            dragOffset -= h
            moved = true
        }
        while (dragOffset < -h && draggingIndex > 0) {
            swap(draggingIndex, draggingIndex - 1)
            dragOffset += h
            moved = true
        }
        if (moved) dirty = true
    }

    fun onDragEnd() {
        val wasDragging = draggingIndex >= 0
        draggingIndex = -1
        dragOffset = 0f
        if (wasDragging && dirty) {
            dirty = false
            onReorder(_displayIds.toList())
        } else if (wasDragging) {
            resetTo(ids)
        }
    }

    private fun swap(a: Int, b: Int) {
        val t = _displayIds[a]
        _displayIds[a] = _displayIds[b]
        _displayIds[b] = t
        draggingIndex = b
    }
}
