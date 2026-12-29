package com.ikko.aura.ui.components

import android.annotation.SuppressLint
import android.os.SystemClock
import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.positionChangedIgnoreConsumed
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.IntSize
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.abs

/** Which way a finger put on a page takes it off, as on Apple Music. */
internal enum class PageWay { Down, Right }

/** The rules of the finger that takes a page off from anywhere on it. */
internal object PageDragMath {
    /** The page is at its top, and has been still for this long: the last of a few flicks up a list does not take it off. */
    const val STILL_MS = 250L
    /** A finger that goes to the side goes there plainly: a list scrolled a little askew stays a list. */
    private const val PLAINLY = 1.3f
    /**
     * The page is left when the finger would have gone this far, in widths, [AHEAD_S] seconds after it was lifted: as measured on an iPhone, where it is
     * three quarters of an inch down, a little more to the side.
     */
    private const val FAR_DOWN = 0.28f
    private const val FAR_RIGHT = 0.31f
    private const val AHEAD_S = 0.12f
    /** In widths a second: lifted while it was coming back, the page stays. */
    private const val COMES_BACK = -0.25f

    /**
     * The side of the page that is the page's own, in units of the design: up to where the texts of the lists begin. A finger that goes to the right
     * from there takes the page off; only one put down on the text of a row, or after it, moves the row (see SwipeToQueueRow).
     */
    const val SIDE_U = ImageRowSize.MARGIN + ImageRowSize.WORDS

    /** Whether a finger put down at [x] in a row [rowWidth] wide, in the middle of the page, is on that side of it. [unit]: one unit of the design, in px. */
    fun onSide(x: Float, rowWidth: Float, unit: Float): Boolean = x + (1080f * unit - rowWidth) / 2f < SIDE_U * unit

    /** What the finger does, [dx] and [dy] from where it was put down; null as long as it is not known. [head]: it was put above the list. */
    fun way(dx: Float, dy: Float, slop: Float, head: Boolean): PageWay? = when {
        head && dy > slop && dy >= abs(dx) -> PageWay.Down
        dx > slop && dx > abs(dy) * PLAINLY -> PageWay.Right
        else -> null
    }

    /** It is a scroll, or nothing of the page's: whatever it does next, it does not take the page off. */
    fun elsewhere(dx: Float, dy: Float, slop: Float, head: Boolean): Boolean = -dy > slop || -dx > slop || (!head && dy > slop)

    /** Lifted [far] px from where it took the page, going at [speed] px a second the same way. */
    fun leaves(way: PageWay, far: Float, speed: Float, width: Float): Boolean =
        width > 0f && speed / width > COMES_BACK && (far + speed * AHEAD_S) / width > if (way == PageWay.Down) FAR_DOWN else FAR_RIGHT
}

/** The head of a page, over its list: only there does a finger that goes down take the page. On the list it pulls on the list. */
internal class PageHead(private val state: ScrollableState, private val foot: () -> Float) {
    /** Since when the list has been at its top, and still. */
    var stillSince = if (resting()) 0L else Long.MAX_VALUE

    fun resting() = !state.isScrollInProgress && !state.canScrollBackward

    fun has(y: Float, now: Long): Boolean = resting() && stillSince <= now - PageDragMath.STILL_MS && y < foot()
}

/** Tells the window the page opens in where its list begins: under its [heads] first elements. */
@Composable
fun TellsWindowHead(state: LazyListState, heads: Int = 1) = TellsHead(state) {
    val info = state.layoutInfo
    val last = info.visibleItemsInfo.lastOrNull { it.index < heads }
    (if (last == null) 0 else last.offset + last.size) - info.viewportStartOffset.toFloat()
}

/** As above; with no [heads], all that is over the list is in the room it leaves at its top. */
@Composable
fun TellsWindowHead(state: LazyGridState, heads: Int = 0) = TellsHead(state) {
    val info = state.layoutInfo
    val last = info.visibleItemsInfo.lastOrNull { it.index < heads }
    (if (last == null) 0 else last.offset.y + last.size.height) - info.viewportStartOffset.toFloat()
}

/** As above, for a page that is a column: [head] is the height of what stands over the rest of it, in px. */
@Composable
fun TellsWindowHead(state: androidx.compose.foundation.ScrollState, head: () -> Int) = TellsHead(state) { (head() - state.value).toFloat() }

@Composable
private fun TellsHead(state: ScrollableState, foot: () -> Float) {
    val end = LocalWindowPageEnd.current ?: return
    val head = remember(state) { PageHead(state, foot) }
    DisposableEffect(end, head) {
        end.head = head
        onDispose { if (end.head === head) end.head = null }
    }
    LaunchedEffect(head) {
        var first = true
        snapshotFlow { head.resting() }.collect { rests ->
            if (!rests) head.stillSince = Long.MAX_VALUE else if (!first) head.stillSince = SystemClock.uptimeMillis()
            first = false
        }
    }
}

/**
 * A page that opened out of a picture is taken off by a finger put on it: down from its head, or to the right from anywhere. It is the back swiped from
 * the edge, begun elsewhere: the same calls are made, and it is up to whatever answers Back at that moment.
 */
@Composable
internal fun Modifier.takenOffByFinger(hero: HeroState, end: WindowPageEnd): Modifier {
    val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher ?: return this
    return this then PageDragElement(hero, end, dispatcher)
}

private data class PageDragElement(val hero: HeroState, val end: WindowPageEnd, val dispatcher: OnBackPressedDispatcher) :
    ModifierNodeElement<PageDragNode>() {
    override fun create() = PageDragNode(hero, end, dispatcher)
    override fun update(node: PageDragNode) {
        node.hero = hero
        node.end = end
        node.dispatcher = dispatcher
    }
    override fun InspectorInfo.inspectableProperties() { name = "takenOffByFinger" }
}

@SuppressLint("VisibleForTests")
private class PageDragNode(var hero: HeroState, var end: WindowPageEnd, var dispatcher: OnBackPressedDispatcher) :
    Modifier.Node(), PointerInputModifierNode, CompositionLocalConsumerModifierNode {
    private var finger: PointerId? = null
    private var from = Offset.Zero
    private var head = false
    /** From the edge of the screen, it is the system's own back. */
    private var edge = false
    private var way: PageWay? = null
    /** What answers Back now: the one that was told of the beginning is told of the end. */
    private var told: OnBackPressedDispatcher? = null
    private var grab = Offset.Zero
    private val pace = PullPace()

    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        if (pass == PointerEventPass.Final) return
        if (pass == PointerEventPass.Initial && finger == null && way == null) {
            val down = pointerEvent.changes.singleOrNull()?.takeIf { it.changedToDownIgnoreConsumed() } ?: return
            begins(down)
            return
        }
        val change = pointerEvent.changes.firstOrNull { it.id == finger } ?: return
        if (way != null) {
            if (pass != PointerEventPass.Initial) return
            // It is the page's from now on: nothing on it hears of it any more.
            pointerEvent.changes.forEach { it.consume() }
            if (change.pressed) goesOn(change) else lifted(change)
            return
        }
        if (!change.pressed || pointerEvent.changes.size > 1) { finger = null; return }
        val gone = change.position - from
        val slop = currentValueOf(LocalViewConfiguration).touchSlop
        if (pass == PointerEventPass.Initial) {
            // Before the list, which would take it at the same moment.
            if (PageDragMath.way(gone.x, gone.y, slop, head) == PageWay.Down) takes(PageWay.Down, change)
            return
        }
        // After all that is on the page: a row of covers keeps the finger that goes along it.
        if (change.positionChangedIgnoreConsumed() && change.isConsumed) { finger = null; return }
        if (PageDragMath.elsewhere(gone.x, gone.y, slop, head)) { finger = null; return }
        if (!edge && PageDragMath.way(gone.x, gone.y, slop, head) == PageWay.Right) takes(PageWay.Right, change)
    }

    private fun begins(down: PointerInputChange) {
        val window = hero.window
        // One that slides in from the right has its own way back.
        if (!hero.windowed || window.slides || window.end !== end) return
        finger = down.id
        from = down.position
        head = end.head?.has(down.position.y, down.uptimeMillis) == true
        val view = currentValueOf(LocalView)
        val edges = ViewCompat.getRootWindowInsets(view)?.getInsets(WindowInsetsCompat.Type.systemGestures())
        val x = onScreen(down.position).x
        edge = edges != null && (x < edges.left || x > view.rootView.width - edges.right)
    }

    private fun onScreen(at: Offset): Offset {
        val here = requireLayoutCoordinates()
        return if (here.isAttached) here.localToWindow(at) else at
    }

    private fun takes(to: PageWay, change: PointerInputChange) {
        val at = onScreen(change.position)
        hero.window.downwards = to == PageWay.Down
        val back = dispatcher
        val event = BackEventCompat(at.x, at.y, 0f, BackEventCompat.EDGE_LEFT)
        back.dispatchOnBackStarted(event)
        if (!hero.window.inHand) {
            // A search or a choice is open on the page, or it is not there yet: Back is not for the page.
            back.dispatchOnBackCancelled()
            hero.window.downwards = false
            finger = null
            return
        }
        way = to
        told = back
        grab = at
        pace.reset()
        pace.add(change.uptimeMillis, at.x, at.y)
        back.dispatchOnBackProgressed(event)
        change.consume()
    }

    private fun goesOn(change: PointerInputChange) {
        val at = onScreen(change.position)
        pace.add(change.uptimeMillis, at.x, at.y)
        told?.dispatchOnBackProgressed(BackEventCompat(at.x, at.y, 0f, BackEventCompat.EDGE_LEFT))
    }

    private fun lifted(change: PointerInputChange) {
        val at = onScreen(change.position)
        val width = currentValueOf(LocalView).rootView.width.toFloat()
        val way = way ?: return
        val down = way == PageWay.Down
        val far = if (down) at.y - grab.y else at.x - grab.x
        val speed = if (down) pace.y(change.uptimeMillis) else pace.x(change.uptimeMillis)
        ends(PageDragMath.leaves(way, far.coerceAtLeast(0f), speed, width))
    }

    private fun ends(leaves: Boolean) {
        val back = told
        finger = null
        way = null
        told = null
        if (leaves) back?.onBackPressed() else back?.dispatchOnBackCancelled()
        hero.window.downwards = false
    }

    override fun onCancelPointerInput() {
        if (way != null) ends(leaves = false)
        finger = null
    }

    override fun onDetach() = onCancelPointerInput()
}
