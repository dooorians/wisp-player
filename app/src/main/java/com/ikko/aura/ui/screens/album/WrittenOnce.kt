package com.ikko.aura.ui.screens.album

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.ikko.aura.ui.components.fadingStrategy

/**
 * A line of a page's header that keeps its place, unwritten, until all it says is known ([ready]), then comes in softly, once. Known in the
 * page's first frames, inside the trip that opens it, it is simply there.
 */
@Composable
internal fun Modifier.writtenOnce(ready: Boolean): Modifier {
    val born = remember { System.nanoTime() }
    val hero = com.ikko.aura.ui.components.LocalHero.current
    // On its way, the page is one picture (see comesIn): the line is there at once.
    val onTheWay = androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { hero.window.moving }
    val shown by animateFloatAsState(
        targetValue = if (ready) 1f else 0f,
        animationSpec = if (onTheWay || System.nanoTime() - born < 150_000_000L) snap() else tween(220),
        label = "writtenOnce",
    )
    return graphicsLayer {
        alpha = shown
        compositingStrategy = fadingStrategy(shown)
    }
}
