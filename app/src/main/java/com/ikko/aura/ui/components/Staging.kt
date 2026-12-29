package com.ikko.aura.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first

/**
 * Building a page takes 30 to 90 ms of one frame, the very frame its trip starts on, when everything of it is built at once. These two put off what
 * is not seen yet; what is seen, and when, does not change.
 */
internal object Staging {
    /** Rows built by each frame of an opening (1/frame fits inside the 11.1ms 90Hz budget while still finishing every row 50-70ms before it rises). */
    const val ROWS_PER_FRAME = 1
    /** About a screen of them: from there the list builds its own as it always does. */
    const val ROWS_MAX = 8

    /** The rows built after [built] of them, a frame later. */
    fun next(built: Int): Int = if (built + ROWS_PER_FRAME >= ROWS_MAX) Int.MAX_VALUE else built + ROWS_PER_FRAME
}

/**
 * How many rows of a page are built: none on the first frame of the trip that opens it, then one more each frame. They are transparent until 170 ms
 * into the trip (see [heroRise]), long after the last is there. All of them at once on a page that is not being opened by a trip: one come back to
 * must find its list, scrolled where it was. And on a page that opens in a window: it is seen from the start, so its first screen is made before the
 * window moves (see [PageWindow.open]); a row more at each frame had the whole page laid out and drawn again eight times on the way.
 */
@Composable
fun rememberRowsBuilt(
    hero: HeroState = LocalHero.current,
    rowsPerFrame: Int = Staging.ROWS_PER_FRAME,
    rowsMax: Int = Staging.ROWS_MAX,
): State<Int> {
    // Stage rows for ALL hero openings (including from the full-screen player) so Frame 1
    // never composes/measures 15+ rows at once (which caused a 43ms Draw spike on Player -> Album).
    val built = rememberAsItCame { mutableIntStateOf(if (hero.phase == HeroPhase.Opening && !hero.windowed) 0 else Int.MAX_VALUE) }
    LaunchedEffect(Unit) {
        while (built.intValue != Int.MAX_VALUE) {
            withFrameNanos { }
            val next = built.intValue + rowsPerFrame
            built.intValue = if (next >= rowsMax) Int.MAX_VALUE else next
        }
    }
    return built
}

/**
 * How many of the parts under the first screen of a page are built, for a page that is a column: none while it opens, then one more each time, once it is in
 * its place, each in a frame of its own while nothing moves. All of them at once as soon as the page is scrolled, and on a page that is come back to.
 */
@Composable
internal fun rememberPartsBuilt(count: Int, scroll: androidx.compose.foundation.ScrollState, hero: HeroState = LocalHero.current): State<Int> {
    val built = rememberAsItCame { mutableIntStateOf(if (hero.phase == HeroPhase.Opening) 0 else count) }
    LaunchedEffect(count) {
        if (built.intValue >= count) return@LaunchedEffect
        snapshotFlow { hero.window.opens }.first { !it }
        while (built.intValue < count) {
            built.intValue = if (scroll.isScrollInProgress) count else built.intValue + 1
            kotlinx.coroutines.withTimeoutOrNull(PART_EVERY_MS) { snapshotFlow { scroll.isScrollInProgress }.first { it } }
        }
    }
    return built
}

private const val PART_EVERY_MS = 50L

/**
 * Whether what is under or beside the page shown may be built: not while a trip comes back to it. [afterMs] past the trip's end, so that two of
 * them are not built by the same frame.
 */
@Composable
fun rememberBuiltAfterReturn(afterMs: Long, hero: HeroState = LocalHero.current): State<Boolean> {
    val ready = rememberAsItCame { mutableStateOf(hero.phase != HeroPhase.Closing) }
    LaunchedEffect(Unit) {
        if (ready.value) return@LaunchedEffect
        snapshotFlow { hero.phase }.first { it == HeroPhase.Idle || it == HeroPhase.Settled }
        delay(afterMs)
        ready.value = true
    }
    return ready
}

/**
 * What a page is drawn from, held as it is while the page is on its way: anything that comes in the middle of it (the rest of a discography, a read of
 * the device) had the whole page made again as it moved. It is taken once the page has arrived. [whole]: whether what is shown can wait; a page
 * with nothing on it yet does not, unless it [showsPlaceholders]: these wait until the page is all but in its place, the songs of an album that came in the
 * middle of its opening stopped it for 40 ms, and were there all at once.
 */
@Composable
internal fun <T> StateFlow<T>.collectOnceArrived(showsPlaceholders: Boolean = false, whole: (T) -> Boolean = { true }): State<T> {
    val hero = LocalHero.current
    val sheet = com.ikko.aura.LocalSheetCard.current
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val shown = remember(this) { mutableStateOf(value) }
    LaunchedEffect(this, lifecycle, sheet, hero) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            collectLatest { next ->
                if (next == shown.value) return@collectLatest
                if (whole(shown.value)) snapshotFlow { sheet.frozen || hero.window.opens }.first { !it }
                else if (showsPlaceholders) snapshotFlow { hero.window.arriving }.first { !it }
                shown.value = next
            }
        }
    }
    return shown
}
