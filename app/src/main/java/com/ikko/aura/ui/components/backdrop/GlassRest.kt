package com.ikko.aura.ui.components.backdrop

import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow

/**
 * Where the glass of something a trip moves on its own (the search bar, which steps back to 96 % and comes forward again) will come to rest.
 *
 * Its glass is held for the trip, so the picture it takes on the way back is the one it wears until the end. Taken from where the bar was then, shrunk,
 * it had the page behind it some twenty pixels off, and jumped to the right place once the page was still. With this it is taken as if the bar were
 * already at rest. ([GlassSettle] does the same for a whole screen that travels; here the page behind does not move, only the bar.)
 *
 * [travelling]: whether a trip is under way. Off one, a surface is read where it stands, as any other.
 */
@Stable
class GlassRest(private val travelling: () -> Boolean) {
    /** Around the movement, and inside it: at rest, the two are at the same place. */
    internal var outside: LayoutCoordinates? = null
    internal var inside: LayoutCoordinates? = null

    /**
     * How far [surface] is from where it will rest; null off a trip, or when that cannot be told. Read from one to the other, never from the
     * window: on the first frame of the way back, the one the picture is taken on, the surface's place in the window is still the one it had
     * before (40 when the bar is already drawn at 60), and the shift came out as nothing.
     */
    internal fun shift(surface: LayoutCoordinates?): Offset? =
        read(surface) { out, into, s -> out.localPositionOf(s, Offset.Zero) - into.localPositionOf(s, Offset.Zero) }

    /** Where [surface] will rest, in the window; null when [shift] is. */
    internal fun place(surface: LayoutCoordinates?): Offset? =
        read(surface) { out, into, s -> out.positionInWindow() + into.localPositionOf(s, Offset.Zero) }

    private inline fun read(
        surface: LayoutCoordinates?,
        of: (LayoutCoordinates, LayoutCoordinates, LayoutCoordinates) -> Offset,
    ): Offset? {
        if (!travelling()) return null
        val out = outside?.takeIf { it.isAttached } ?: return null
        val into = inside?.takeIf { it.isAttached } ?: return null
        if (surface == null || !surface.isAttached) return null
        return runCatching { of(out, into, surface) }.getOrNull()
    }
}

val LocalGlassRest = staticCompositionLocalOf<GlassRest?> { null }

/**
 * Whether the glass here is out of sight (a bar put away by the scroll, or under a page that has its own). It is then neither recorded nor put
 * through its effects: kept in place and only transparent, it was, at every frame of every scroll. It takes its picture again as it comes back.
 */
val LocalGlassHidden = staticCompositionLocalOf<(() -> Boolean)?> { null }

/**
 * False while the page the glass is on is still being made, part by part, before its window shows any of it. A layer is drawn as soon as it is placed, even
 * under a page that draws nothing yet: the first buttons took their picture there, of a page that was not whole, were held with it for the whole trip,
 * and changed it in full view as the page landed. The glass takes its one picture on the first frame that is seen.
 */
val LocalGlassMade = staticCompositionLocalOf<androidx.compose.runtime.State<Boolean>?> { null }

/** [movement] (the layers a trip moves this with), and what [rest] needs to know of it. The glass inside finds [rest] through [LocalGlassRest]. */
fun Modifier.glassRestAround(rest: GlassRest, movement: Modifier): Modifier = this
    .onGloballyPositioned { rest.outside = it }
    .then(movement)
    .onGloballyPositioned { rest.inside = it }
