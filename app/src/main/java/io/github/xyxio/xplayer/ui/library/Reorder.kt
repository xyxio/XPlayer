package io.github.xyxio.xplayer.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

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
    // LazyColumn 用 key 复用组合项：条目换位后 index 变了，但 pointerInput(Unit) 不会重启，
    // 必须用 rememberUpdatedState 取到最新的回调（否则会拿旧的 index 去启动/提交拖拽）。
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    Box(
        modifier = modifier
            .size(40.dp)
            .then(
                if (!enabled) Modifier else Modifier.pointerInput(Unit) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = {
                            dragging = true
                            currentOnDragStart()
                        },
                        onDragEnd = {
                            dragging = false
                            currentOnDragEnd()
                        },
                        onDragCancel = {
                            dragging = false
                            currentOnDragEnd()
                        },
                    ) { change, dragAmount ->
                        change.consume()
                        currentOnDrag(dragAmount.y)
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
 * 列表拖拽排序的状态管理（M39 改为「松手才落位」的轻量模式）：
 *
 * - 拖动过程中**列表本身完全不动**（不再经过一格就实时交换），只累计手指位移；
 * - [draggingIndex] 被拖动项在原列表中的索引；
 * - [dragOffset] 被拖动项相对原位置的像素偏移（用于虚化跟随手指）；
 * - [targetIndex] 若此时松手，该项将被放到的新位置；
 * - [indicatorBoundary] 插入提示线应画在哪一行的上方（0..size；size 表示最后一行下方；null = 不显示）；
 * - 松手时才把「移除原位置 → 插入新位置」后的顺序通过 [onReorder] 一次性提交。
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

    /** 正在拖动的项在原列表中的索引（-1 = 未拖动） */
    var draggingIndex by mutableStateOf(-1)
        private set

    /** 被拖动项相对原位置的像素偏移（向下为正，限制在首尾范围内） */
    var dragOffset by mutableStateOf(0f)
        private set

    /** 若此刻松手，被拖动项将落到的新索引（-1 = 未拖动） */
    var targetIndex by mutableStateOf(-1)
        private set

    /**
     * 插入提示线应画在哪一行的上方：
     * 向上拖 → 目标行上方（targetIndex）；向下拖 → 目标行下方，即下一行上方（targetIndex + 1）。
     * 没移动（目标 == 原位）或未拖动时为 null（不显示提示线）。
     */
    val indicatorBoundary: Int?
        get() {
            val from = draggingIndex
            val to = targetIndex
            if (from < 0 || to < 0 || to == from) return null
            return if (to > from) to + 1 else to
        }

    private var dirty = false

    fun resetTo(ids: List<Long>) {
        _displayIds.clear()
        _displayIds.addAll(ids)
        draggingIndex = -1
        dragOffset = 0f
        targetIndex = -1
        dirty = false
    }

    fun onDragStart(index: Int) {
        if (ids.isEmpty()) return
        // 用数据源初始化，避免旧顺序残留
        resetTo(ids)
        val i = index.coerceIn(0, _displayIds.lastIndex)
        draggingIndex = i
        targetIndex = i
    }

    /** 只记录位移 / 目标位置，不修改 displayIds（列表在拖动中保持稳定） */
    fun onDrag(dy: Float) {
        val from = draggingIndex
        if (from < 0 || _displayIds.size <= 1) return
        val h = rowHeightPx.coerceAtLeast(1f)
        val minOffset = -from * h
        val maxOffset = (_displayIds.lastIndex - from) * h
        dragOffset = (dragOffset + dy).coerceIn(minOffset, maxOffset)
        val to = (from + (dragOffset / h).roundToInt()).coerceIn(0, _displayIds.lastIndex)
        if (to != targetIndex) {
            targetIndex = to
            dirty = to != from
        }
    }

    /** 松手：有变化才一次性生成新顺序并提交；否则恢复原状 */
    fun onDragEnd() {
        val from = draggingIndex
        val to = targetIndex
        val wasDragging = from >= 0
        draggingIndex = -1
        dragOffset = 0f
        targetIndex = -1
        if (wasDragging && dirty && to >= 0 && to != from && _displayIds.size > 1) {
            dirty = false
            val newOrder = _displayIds.toMutableList()
            val moved = newOrder.removeAt(from)
            newOrder.add(to, moved)
            _displayIds.clear()
            _displayIds.addAll(newOrder)
            onReorder(newOrder.toList())
        } else if (wasDragging) {
            resetTo(ids)
        }
    }
}

/**
 * 拖拽排序的列表项包装：
 * - 正在被拖动的项：按手指位移上下移动（`translationY`）并**虚化**（alpha 0.4），且绘制在其它项之上；
 * - 其它项保持原位不动（列表不再被实时挤来挤去）；
 * - 当 [ReorderState.indicatorBoundary] 指向本行（或最后一行下方）时，在对应边缘画一条浅蓝提示线
 *   （3dp 圆角，样式类似系统文件管理器拖动时的插入位置线），提示松手后会落到哪里。
 */
@Composable
fun ReorderItem(
    state: ReorderState,
    index: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val dragging = state.draggingIndex == index
    val boundary = state.indicatorBoundary
    val count = state.displayIds.size
    Box(
        modifier = modifier
            .fillMaxWidth()
            .zIndex(if (dragging) 1f else 0f)
            .graphicsLayer {
                if (dragging) {
                    translationY = state.dragOffset
                    alpha = 0.4f
                }
            },
    ) {
        content()
        if (boundary != null && count > 0) {
            val atTop = boundary == index
            val atBottom = boundary == count && index == count - 1
            if (atTop || atBottom) {
                Box(
                    Modifier
                        .align(if (atTop) Alignment.TopCenter else Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(50)),
                )
            }
        }
    }
}
