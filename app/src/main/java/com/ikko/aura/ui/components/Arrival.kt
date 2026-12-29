package com.ikko.aura.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.flow.first

/**
 * To 1, over [spec]; at once while a page is on its way ([HeroState.window]): it is one picture then, faded in as a whole, and each thing that came in
 * by itself on it had it made again, whole, at every frame of its fade.
 */
internal suspend fun Animatable<Float, *>.comesIn(hero: HeroState, spec: androidx.compose.animation.core.AnimationSpec<Float>) {
    if (hero.window.moving && (!hero.window.opens || hero.window.arriving)) snapTo(1f) else animateTo(1f, spec)
}

/** This, held where it is while a page is on its way (see [comesIn]). To be read while drawing. */
@Composable
internal fun androidx.compose.runtime.State<Float>.heldOnTheWay(): () -> Float {
    val hero = LocalHero.current
    val last = remember(this) { floatArrayOf(Float.NaN) }
    return {
        if (!hero.window.moving) {
            last[0] = value
        } else if (last[0].isNaN()) {
            // Read without subscribing the draw scope to the 96 Hz InfiniteTransition while the window is moving.
            last[0] = androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { value }
        }
        last[0]
    }
}

/** How long what takes the place of a page's placeholders takes to be there. */
internal const val ARRIVAL_MS = 220

/**
 * What takes the place of a page's placeholders: all of it at once, in one short fade counted from [loadedAt]. It used to come row after row, each
 * rising into its place: a page scrolled as it opened played that for every row it came to.
 *
 * [loadedAt] holds the instant the page loaded (set by the page, 0 until then); [beganLoading] is whether it opened as placeholders.
 */
@Composable
fun Modifier.arrivesAfterLoading(loadedAt: LongArray, beganLoading: Boolean): Modifier {
    val from = remember {
        if (!beganLoading || loadedAt[0] == 0L) 1f else ((System.nanoTime() - loadedAt[0]) / (ARRIVAL_MS * 1_000_000f)).coerceIn(0f, 1f)
    }
    return if (from >= 1f) this else this.fadesIn(from)
}

/** A part of a page that comes in on its own, after the page (what a source answers late): one short fade, in its place. */
@Composable
fun Modifier.softArrival(): Modifier = this.fadesIn(0f)

/**
 * How the rows of a page take the place of its placeholders ([TakesThePlace]): made unseen first, [ROWS_AT_ONCE] by frame, then shown all together. They
 * were all made by the one frame their album was read in, 25 to 36 ms of it: a stop at the same instant of every album opened from Home.
 */
@androidx.compose.runtime.Stable
class RowsArrival(began: Boolean, private val clock: () -> Long = System::nanoTime) {
    /** The rows made so far. */
    var made by androidx.compose.runtime.mutableIntStateOf(if (began) 0 else Int.MAX_VALUE)
        private set
    /** When they were shown, 0 until then. */
    var shownAt by androidx.compose.runtime.mutableLongStateOf(if (began) 0L else NOT_AWAITED)
        private set

    /** A frame more; whether there is another to come, for a page that shows [rows] of them. */
    fun next(rows: Int): Boolean {
        if (shownAt != 0L) return false
        if (made < rows) { made += ROWS_AT_ONCE; return true }
        made = Int.MAX_VALUE
        shownAt = clock()
        return false
    }

    /** How far a row made now is from being there: 1 when the others all are. */
    internal fun progress(): Float = when (shownAt) {
        0L -> 0f
        NOT_AWAITED -> 1f
        else -> ((clock() - shownAt) / (ARRIVAL_MS * 1_000_000f)).coerceIn(0f, 1f)
    }

    companion object {
        const val ROWS_AT_ONCE = 2
        private const val NOT_AWAITED = Long.MIN_VALUE
    }
}

/** [rows] placeholders give way to as many rows once the page is no longer [loading]. */
@Composable
fun rememberRowsArrival(loading: Boolean, rows: Int): RowsArrival {
    val arrival = remember { RowsArrival(loading) }
    LaunchedEffect(loading) {
        if (!loading) while (arrival.shownAt == 0L) { androidx.compose.runtime.withFrameNanos { }; arrival.next(rows) }
    }
    return arrival
}

/**
 * A row that takes the place of its [placeholder]: one gives way to the other, in the same place and the same time (see [RowsArrival]). The grey
 * shapes went in one frame, and the row came in over an empty page.
 */
@Composable
fun TakesThePlace(arrival: RowsArrival, index: Int, placeholder: @Composable () -> Unit, content: @Composable () -> Unit) {
    val from = remember { arrival.progress() }
    if (from >= 1f) { content(); return }
    val p = remember { Animatable(from) }
    val hero = LocalHero.current
    LaunchedEffect(Unit) {
        androidx.compose.runtime.snapshotFlow { arrival.shownAt }.first { it != 0L }
        p.comesIn(hero, tween((ARRIVAL_MS * (1f - from)).toInt(), easing = LinearEasing))
    }
    val done by remember { androidx.compose.runtime.derivedStateOf { p.value >= 1f } }
    val made by remember(index) { androidx.compose.runtime.derivedStateOf { index < arrival.made } }
    androidx.compose.foundation.layout.Box {
        if (!done) androidx.compose.foundation.layout.Box(Modifier.graphicsLayer { alpha = 1f - p.value; compositingStrategy = fadingStrategy(alpha) }) { placeholder() }
        if (made) androidx.compose.foundation.layout.Box(Modifier.graphicsLayer { alpha = p.value; compositingStrategy = fadingStrategy(alpha) }) { content() }
    }
}

@Composable
private fun Modifier.fadesIn(from: Float): Modifier {
    val p = remember { Animatable(from) }
    val hero = LocalHero.current
    LaunchedEffect(Unit) { p.comesIn(hero, tween((ARRIVAL_MS * (1f - from)).toInt(), easing = LinearEasing)) }
    return this.graphicsLayer {
        alpha = p.value
        compositingStrategy = fadingStrategy(alpha)
    }
}
