package com.ikko.aura.ui.components

import android.os.SystemClock
import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * The back of a page. Swiped from an edge, the page in its window is held by the finger until it is let go (see [PageWindow.hold]): then it goes
 * back to what it was opened from, or to its place if the finger came back. [follows]: whether this page is the one that is in the window.
 */
@Composable
internal fun PullBackHandler(enabled: Boolean, hero: HeroState, follows: () -> Boolean, onBack: () -> Unit) {
    val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher ?: return
    val owner = LocalLifecycleOwner.current
    val callback = remember(hero) { PullBack(hero) }
    SideEffect {
        callback.isEnabled = enabled
        callback.follows = follows
        callback.onBack = onBack
    }
    DisposableEffect(dispatcher, owner, callback) {
        dispatcher.addCallback(owner, callback)
        onDispose { callback.remove() }
    }
}

private class PullBack(private val hero: HeroState) : OnBackPressedCallback(false) {
    var follows: () -> Boolean = { false }
    var onBack: () -> Unit = {}
    private var holds = false
    private var grabbed = false
    private var grabX = 0f
    private val pace = PullPace()
    private var finger = false
    private var fromRight = false
    private var told = 0

    private fun towards(vx: Float) = if (fromRight) -vx else vx

    override fun handleOnBackStarted(backEvent: BackEventCompat) {
        grabbed = false
        pace.reset()
        told = 0
        fromRight = backEvent.swipeEdge == BackEventCompat.EDGE_RIGHT
        // A key has no finger: it says 0, 0, or nothing.
        finger = backEvent.touchX.isFinite() && backEvent.touchY.isFinite() && (backEvent.touchX != 0f || backEvent.touchY != 0f)
        // One that slides does not follow it: it sets off at once, and glides out by itself.
        holds = finger && follows() && hero.hold()
        if (holds) hero.window.hold(backEvent.touchX, backEvent.touchY)
    }

    override fun handleOnBackProgressed(backEvent: BackEventCompat) {
        if (!holds) {
            pace.add(SystemClock.uptimeMillis(), backEvent.touchX, backEvent.touchY)
            return
        }
        // The system tells of the finger once it has gone a little way: it is from there that the page follows, without a jump.
        if (!grabbed) {
            grabbed = true
            grabX = backEvent.touchX
            hero.window.hold(backEvent.touchX, backEvent.touchY)
        }
        val x = if (hero.window.downwards) backEvent.touchX
        else pulledFrom(grabX, backEvent.touchX, backEvent.swipeEdge == BackEventCompat.EDGE_RIGHT)
        pace.add(SystemClock.uptimeMillis(), x, backEvent.touchY)
        if (hero.window.slides) {
            // Told of twice in a few ms, it would seem thrown.
            if (++told > 2) hero.window.hurry(towards(pace.x(SystemClock.uptimeMillis())))
            return
        }
        hero.window.pullTo(x, backEvent.touchY)
    }

    override fun handleOnBackCancelled() {
        if (holds) hero.window.letGo(leaves = false, pace.x(SystemClock.uptimeMillis()), pace.y(SystemClock.uptimeMillis()))
        holds = false
        finger = false
    }

    override fun handleOnBackPressed() {
        if (finger && hero.window.slides) hero.window.sent(towards(pace.x(SystemClock.uptimeMillis())))
        // Also when the page was on its way back to its place.
        if (hero.window.pulled) hero.window.letGo(leaves = true, pace.x(SystemClock.uptimeMillis()), pace.y(SystemClock.uptimeMillis()))
        // By a key: its return begins now. The navigation, left to begin it, had changed the page a frame before: both were seen, one through the other.
        if (!holds && hero.windowed && hero.window.slides && hero.canClose && follows()) {
            hero.startClosing()
        }
        holds = false
        finger = false
        onBack()
    }
}

/** Back at the edge it came from, the finger is a little before where it took hold of the page: that one is not pushed out of the other side. */
internal fun pulledFrom(grab: Float, x: Float, fromRight: Boolean): Float = if (fromRight) minOf(x, grab) else maxOf(x, grab)

/**
 * Where the finger is at each frame. The system tells of it unevenly, every one to three frames: drawn as told, the page moved at half the rate
 * of the screen, by jerks. It is followed a frame and a half behind, between the places it was told to be at.
 *
 * Lifted, it is not told of at all: the system ends an animation of its own first, for four or five frames, and the page stood still for as long, at
 * the very moment it is to go the fastest. Without news it goes on as it went, a little slower and slower, and only then comes back to the finger.
 */
internal class FingerTrail {
    private val t = LongArray(KEPT)
    private val xs = FloatArray(KEPT)
    private val ys = FloatArray(KEPT)
    private var n = 0
    var x = 0f
        private set
    var y = 0f
        private set

    fun start(at: Long, x: Float, y: Float) {
        n = 0
        this.x = x; this.y = y
        offX = 0f; offY = 0f; shownAt = 0L
        add(at, x, y)
    }

    private var rawX = 0f
    private var rawY = 0f
    /** What it was shown at that it turned out not to be: it clears, it does not jump. */
    private var offX = 0f
    private var offY = 0f
    private var offAt = 0L
    private var shownAt = 0L

    fun add(at: Long, x: Float, y: Float) {
        if (n > 0 && at <= t[n - 1]) {
            xs[n - 1] = x; ys[n - 1] = y
            return
        }
        // Told of again where it was: that is no news of it.
        if (n > 0 && x == xs[n - 1] && y == ys[n - 1]) return
        // It was still until now, and did not go there little by little.
        if (n > 0 && at - t[n - 1] > STILL) put(at - STEP, xs[n - 1], ys[n - 1])
        put(at, x, y)
        if (shownAt == 0L) return
        place(shownAt - BEHIND)
        offX = this.x - rawX; offY = this.y - rawY; offAt = shownAt
    }

    private fun put(at: Long, x: Float, y: Float) {
        if (n == KEPT) {
            t.copyInto(t, 0, 1); xs.copyInto(xs, 0, 1); ys.copyInto(ys, 0, 1)
            n--
        }
        t[n] = at; xs[n] = x; ys[n] = y
        n++
    }

    /** Puts [x] and [y] where the finger is at the frame [now], in nanoseconds. */
    fun follow(now: Long) {
        if (n == 0) return
        place(now - BEHIND)
        val left = kotlin.math.exp(-(now - offAt).coerceAtLeast(0L) / CLEARS)
        x = rawX + offX * left
        y = rawY + offY * left
        shownAt = now
    }

    private fun place(at: Long) {
        val last = n - 1
        if (at >= t[last]) {
            var first = last
            while (first > 0 && last - first < 3 && t[last] - t[first - 1] <= STILL) first--
            val step = t[last] - t[first]
            val over = at - t[last]
            val ahead = if (step <= 0L) 0f else {
                val gone = SLOWS * (1f - kotlin.math.exp(-minOf(over, GOES_ON) / SLOWS))
                val back = ((over - GOES_ON).toFloat() / COMES_BACK).coerceIn(0f, 1f)
                gone * (1f - back * back * (3f - 2f * back)) / step
            }
            rawX = xs[last] + (xs[last] - xs[first]) * ahead
            rawY = ys[last] + (ys[last] - ys[first]) * ahead
            return
        }
        var i = last
        while (i > 0 && t[i - 1] > at) i--
        if (i == 0) { rawX = xs[0]; rawY = ys[0]; return }
        val k = (at - t[i - 1]).toFloat() / (t[i] - t[i - 1])
        rawX = xs[i - 1] + (xs[i] - xs[i - 1]) * k
        rawY = ys[i - 1] + (ys[i] - ys[i - 1]) * k
    }

    private companion object {
        const val KEPT = 16
        const val BEHIND = 15_000_000L
        const val STILL = 60_000_000L
        const val STEP = 17_000_000L
        /** How long it goes on without news of the finger, how fast it slows down, and how long it takes to come back to it. */
        const val GOES_ON = 90_000_000L
        const val SLOWS = 120_000_000f
        const val COMES_BACK = 180_000_000L
        const val CLEARS = 30_000_000f
    }
}

/** How fast the finger goes, in px a second, over its last moments. */
internal class PullPace {
    private val t = LongArray(KEPT)
    private val xs = FloatArray(KEPT)
    private val ys = FloatArray(KEPT)
    private var n = 0

    fun reset() { n = 0 }

    fun add(at: Long, x: Float, y: Float) {
        if (n == KEPT) {
            t.copyInto(t, 0, 1); xs.copyInto(xs, 0, 1); ys.copyInto(ys, 0, 1)
            n--
        }
        t[n] = at; xs[n] = x; ys[n] = y
        n++
    }

    fun x(now: Long) = speed(xs, now)
    fun y(now: Long) = speed(ys, now)

    private fun speed(v: FloatArray, now: Long): Float {
        // Held still before it was let go: it is not thrown.
        if (n < 2 || now - t[n - 1] > STILL_MS) return 0f
        var first = n - 1
        while (first > 0 && t[n - 1] - t[first - 1] <= WINDOW_MS) first--
        val ms = t[n - 1] - t[first]
        if (ms <= 0) return 0f
        return ((v[n - 1] - v[first]) * 1000f / ms).coerceIn(-MOST, MOST)
    }

    private companion object {
        const val KEPT = 24
        const val WINDOW_MS = 80L
        const val STILL_MS = 60L
        const val MOST = 5000f
    }
}
