package com.ikko.aura.ui.components

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * How many rows a row pulled [offset] px away from its place has passed. A little past the half, so that a finger resting on the line
 * between two rows does not swap them back and forth.
 */
internal fun rowsPassed(offset: Float, rowHeight: Int): Int =
    if (rowHeight <= 0 || abs(offset) < rowHeight * 0.6f) 0 else (offset / rowHeight).roundToInt()

/**
 * Rows of the same height moved by their handle in a lazy list: the row follows the finger, the others make room, and near an edge the list
 * scrolls under it. Rows are known by their key, so the list may be recomposed at any time.
 */
@Stable
class ListReorder internal constructor(
    private val list: LazyListState,
    private val scope: CoroutineScope,
    private val view: View,
    private val edgePx: Float,
    /** Moves the row of this key by so many places, and says how many it really moved (0 at an end). */
    private val move: (String, Int) -> Int,
    private val onDrop: () -> Unit,
) {
    /** The row under the finger. */
    var held by mutableStateOf<String?>(null)
        private set

    /** The row let go of, on its way to its place. */
    var landing by mutableStateOf<String?>(null)
        private set
    private var offset by mutableFloatStateOf(0f)
    private val settle = Animatable(0f)
    private var settling: Job? = null
    private var moved = false

    internal fun shiftOf(key: String): Float = when (key) {
        held -> offset
        landing -> settle.value
        else -> 0f
    }

    internal fun take(key: String) {
        settling?.cancel()
        landing = null
        offset = 0f
        moved = false
        held = key
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    internal fun pull(dy: Float) {
        offset += dy
        step()
    }

    private fun step() {
        val key = held ?: return
        val height = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }?.size ?: return
        val passed = rowsPassed(offset, height)
        if (passed == 0) return
        val done = move(key, passed)
        if (done == 0) return
        // The list stays where it is: left to itself it follows the row that was at its top to wherever that row went.
        list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        offset -= done * height
        moved = true
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    internal fun release() {
        val key = held ?: return
        val from = offset
        held = null
        offset = 0f
        landing = key
        settling = scope.launch {
            settle.snapTo(from)
            settle.animateTo(0f, spring(dampingRatio = 0.85f, stiffness = 550f, visibilityThreshold = 0.5f))
            if (landing == key) landing = null
        }
        if (moved) onDrop()
    }

    /** One frame of a held row near an edge: the list goes by, and the row stays under the finger. */
    internal fun scrollAtEdge(seconds: Float) {
        val info = list.layoutInfo
        val row = info.visibleItemsInfo.firstOrNull { it.key == held } ?: return
        val centre = row.offset + offset + row.size / 2f
        val foot = info.viewportEndOffset - info.afterContentPadding - edgePx
        val push = when {
            centre < edgePx -> (centre - edgePx) / edgePx
            centre > foot -> (centre - foot) / edgePx
            else -> return
        }.coerceIn(-1f, 1f)
        val gone = list.dispatchRawDelta(push * EDGE_SPEED * seconds)
        if (gone == 0f) return
        offset += gone
        step()
    }

    private companion object {
        /** px per second, at the very edge. */
        const val EDGE_SPEED = 1_100f
    }
}

@Composable
fun rememberListReorder(list: LazyListState, move: (String, Int) -> Int, onDrop: () -> Unit): ListReorder {
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val edge = with(LocalDensity.current) { 72.dp.toPx() }
    val moveNow by rememberUpdatedState(move)
    val dropNow by rememberUpdatedState(onDrop)
    val reorder = remember(list, view, edge) { ListReorder(list, scope, view, edge, { key, by -> moveNow(key, by) }, { dropNow() }) }
    LaunchedEffect(reorder, reorder.held != null) {
        if (reorder.held == null) return@LaunchedEffect
        var last = 0L
        while (true) withFrameNanos { now ->
            if (last != 0L) reorder.scrollAtEdge(((now - last) / 1e9f).coerceAtMost(0.05f))
            last = now
        }
    }
    return reorder
}

/** The row itself: it follows the finger, a touch larger while it is held. */
fun Modifier.reorderRow(reorder: ListReorder, key: String): Modifier = graphicsLayer {
    translationY = reorder.shiftOf(key)
    val s = if (reorder.held == key) 1.03f else 1f
    scaleX = s
    scaleY = s
}

/** The row's handle: it takes the finger at once, before the list's scroll can. */
fun Modifier.reorderHandle(reorder: ListReorder, key: String): Modifier = pointerInput(reorder, key) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        down.consume()
        reorder.take(key)
        try {
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                val dy = change.positionChange().y
                change.consume()
                if (!change.pressed) break
                if (dy != 0f) reorder.pull(dy)
            }
        } finally {
            reorder.release()
        }
    }
}
