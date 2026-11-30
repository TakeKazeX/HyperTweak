package com.takekazex.hypertweak.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Pixels scrolled per frame while the dragged row is held near a viewport edge. */
private const val AUTO_SCROLL_STEP_PX = 16f
private const val AUTO_SCROLL_FRAME_MS = 16L

/** Fraction of the visible height, at each end, that triggers auto-scrolling. */
private const val AUTO_SCROLL_EDGE_FRACTION = 0.2f

/**
 * Bounds of the scroll viewport that hosts a [DragReorderColumn]. Measure them outside the scroll
 * modifier: coordinates reported from inside a scrolling container move with the content.
 */
class DragReorderViewport {
    var top by mutableFloatStateOf(0f)
    var bottom by mutableFloatStateOf(0f)
}

/**
 * Long-press-then-drag reorder list with uniform [rowHeight] rows. The drag consumes the pointer
 * stream, so the page's own scroll container does not fight it; the dragged row follows the finger
 * through `graphicsLayer`, and the page scrolls by itself while the row is held near a viewport edge.
 */
@Composable
fun <T> DragReorderColumn(
    items: List<T>,
    key: (T) -> Any,
    scrollState: ScrollState,
    viewport: DragReorderViewport,
    onReorder: (List<T>) -> Unit,
    rowHeight: Dp = 56.dp,
    row: @Composable (T) -> Unit,
) {
    val rowHeightPx = with(LocalDensity.current) { rowHeight.toPx() }
    // Gesture coroutines outlive recompositions; read the latest list and callback through state.
    val currentItems by rememberUpdatedState(items)
    val currentOnReorder by rememberUpdatedState(onReorder)
    var dragIndex by remember { mutableIntStateOf(-1) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var listTopInRoot by remember { mutableFloatStateOf(0f) }

    val viewportHeight = viewport.bottom - viewport.top
    val edge = viewportHeight * AUTO_SCROLL_EDGE_FRACTION
    val pointerInRoot = listTopInRoot + dragIndex * rowHeightPx + dragOffsetY + rowHeightPx / 2f
    val autoScroll = when {
        dragIndex < 0 || viewportHeight <= 0f -> 0
        pointerInRoot < viewport.top + edge -> -1
        pointerInRoot > viewport.bottom - edge -> 1
        else -> 0
    }

    LaunchedEffect(dragIndex, autoScroll) {
        if (dragIndex < 0 || autoScroll == 0) return@LaunchedEffect
        while (isActive) {
            val consumed = scrollState.scrollBy(autoScroll * AUTO_SCROLL_STEP_PX)
            if (consumed == 0f) break
            // The scroll moves the row's slot too; adding the same delta back keeps the row under
            // the finger and keeps the committed index consistent with the visible order.
            dragOffsetY += consumed
            delay(AUTO_SCROLL_FRAME_MS)
        }
    }

    val virtualIndex = if (dragIndex >= 0) {
        (dragIndex + (dragOffsetY / rowHeightPx).roundToInt()).coerceIn(0, items.lastIndex)
    } else {
        -1
    }

    Column(
        Modifier.fillMaxWidth().onGloballyPositioned {
            listTopInRoot = it.boundsInRoot().top
        }
    ) {
        items.forEachIndexed { index, item ->
            val dragging = index == dragIndex
            val shift = when {
                dragging || dragIndex !in items.indices -> 0f
                index in (dragIndex + 1)..virtualIndex -> -rowHeightPx
                index in virtualIndex until dragIndex -> rowHeightPx
                else -> 0f
            }
            key(key(item)) {
                Box(
                    Modifier.fillMaxWidth()
                        .height(rowHeight)
                        .zIndex(if (dragging) 10f else 0f)
                        .graphicsLayer {
                            translationY = if (dragging) dragOffsetY else shift
                            alpha = if (dragging) 0.92f else 1f
                            shadowElevation = if (dragging) 8f else 0f
                        }
                        .background(
                            if (dragging) MiuixTheme.colorScheme.surfaceContainerHigh
                            else MiuixTheme.colorScheme.surfaceContainer
                        )
                        .pointerInput(index) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val longPress = awaitLongPressOrCancellation(down.id)
                                    ?: return@awaitEachGesture
                                longPress.consume()
                                dragIndex = index
                                dragOffsetY = 0f
                                var completed = false
                                try {
                                    completed = drag(longPress.id) { change ->
                                        change.consume()
                                        dragOffsetY += change.position.y - change.previousPosition.y
                                    }
                                } finally {
                                    val latest = currentItems
                                    val target = (dragIndex + (dragOffsetY / rowHeightPx).roundToInt())
                                        .coerceIn(0, latest.lastIndex)
                                    if (completed && dragIndex in latest.indices && target != dragIndex) {
                                        currentOnReorder(latest.toMutableList().apply { add(target, removeAt(dragIndex)) })
                                    }
                                    dragIndex = -1
                                    dragOffsetY = 0f
                                }
                            }
                        }
                ) {
                    row(item)
                }
            }
        }
    }
}
