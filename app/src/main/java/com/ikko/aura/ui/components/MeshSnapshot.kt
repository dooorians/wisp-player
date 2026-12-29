package com.ikko.aura.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Density
import com.ikko.aura.ui.components.backdrop.Backdrop

/**
 * A picture of the background that the glass looks through: taken on its own, a quarter of the screen's size like the background itself, and not
 * again until the colours change; then at every frame of the change, in the same drawing as the background.
 *
 * The glass used to look through the background itself, recorded into a layer of its own at most once a second. But what the layer held was the
 * live background, not a copy of it: the background changes thirty times a second, and every layer that holds it, however indirectly, is made
 * again with it, which for a pane of glass is the blur and the lens, two or three passes of the GPU, thirty times a second. Taken apart from it, the
 * picture does not change between two pictures and nothing is made again.
 */
@Stable
class MeshSnapshot internal constructor(internal val graphicsLayer: GraphicsLayer) : Backdrop {
    override val isCoordinatesDependent: Boolean = true

    /** Where the background is, in the window: set by the background, which fills the screen. */
    internal var layerCoordinates: LayoutCoordinates? by mutableStateOf(null)

    /** Where the drift was when the picture was last taken, in seconds of the background's clock. */
    internal var phase = 0f

    /** The colours the picture was last taken with. */
    internal var shownColours: List<androidx.compose.ui.graphics.Color>? = null

    /** The colours the glass was last told of ([recorded]): those of the picture, once a change of colours has settled. */
    internal var announcedColours: List<androidx.compose.ui.graphics.Color>? = null

    /** Whether the picture has these colours already. Read at every frame of the background: it allocates nothing. */
    internal fun shows(
        ground: androidx.compose.ui.graphics.Color, c0: androidx.compose.ui.graphics.Color, c1: androidx.compose.ui.graphics.Color,
        c2: androidx.compose.ui.graphics.Color, c3: androidx.compose.ui.graphics.Color, c4: androidx.compose.ui.graphics.Color,
    ): Boolean {
        val s = shownColours ?: return false
        return s[0] == ground && s[1] == c0 && s[2] == c1 && s[3] == c2 && s[4] == c3 && s[5] == c4
    }

    private var tick by mutableIntStateOf(0)
    // Compose state so DrawBackdropNode.draw() ALWAYS stays subscribed to backdrop.version even on frames
    // where recordLayer() is skipped (e.g. while frozen during player open/close transitions).
    private var recordings by mutableIntStateOf(0)

    /** When the last picture was taken. */
    internal var lastMs = 0L

    /** When [recorded] was last announced to cached glass layers during a colour fade. */
    internal var lastAnnounceMs = 0L

    /**
     * Where a point of a page will rest across the window, from where it is now (set by the pager: itself while no swipe is under way). The glass of a
     * page sliding in took its colours from the screen's edge (where it was, clamped into the screen), held them the whole swipe, and took its own once
     * the page was at rest: the four recents changed colour at the end of every swipe from the library. Read from where it will rest, it keeps them.
     */
    @JvmField var restX: ((Float) -> Float)? = null

    override val version: Int get() = recordings

    /** The picture was taken again (or surfaces shifted back on-screen): glass sampling it redraws. */
    internal fun recorded() {
        recordings++
        tick++
    }

    override fun DrawScope.drawBackdrop(density: Density, coordinates: LayoutCoordinates?, layerBlock: (GraphicsLayerScope.() -> Unit)?) {
        @Suppress("UNUSED_VARIABLE")
        val observed = tick
        val coordinates = coordinates ?: return
        // No background drawn (the AMOLED black: the mesh has left the screen, its coordinates with it, and asking them where they are
        // throws): what the glass is over is black.
        val layerCoordinates = layerCoordinates?.takeIf { it.isAttached }
        if (layerCoordinates == null || !coordinates.isAttached) {
            drawRect(androidx.compose.ui.graphics.Color.Black)
            return
        }
        val rawOffset = try {
            layerCoordinates.localPositionOf(coordinates)
        } catch (_: Exception) {
            coordinates.positionInWindow() - layerCoordinates.positionInWindow()
        }
        // Clamp within the screen-sized mesh bounds so cards composed off-screen in PagedContainer (e.g. Home at
        // translationX = -width while returning to Library) never record empty transparent/black pixels.
        val layerSize = layerCoordinates.size
        val maxX = (layerSize.width.toFloat() - size.width).coerceAtLeast(0f)
        val maxY = (layerSize.height.toFloat() - size.height).coerceAtLeast(0f)
        // Off the screen's sides (a page still sliding in): where it will rest, rather than the screen's edge. What stays on the screen (the search
        // bar, the mini player) is never there, and is read where it is.
        val restAware = if (layerSize.width > 0 && (rawOffset.x < 0f || rawOffset.x > maxX)) {
            restX?.let { rest -> val x = coordinates.positionInWindow().x; rawOffset.x + (rest(x) - x) } ?: rawOffset.x
        } else rawOffset.x
        val offsetX = if (layerSize.width > 0) restAware.coerceIn(0f, maxX) else restAware
        val offsetY = if (layerSize.height > 0) rawOffset.y.coerceIn(0f, maxY) else rawOffset.y
        withTransform({
            translate(-offsetX, -offsetY)
            scale(MESH_DOWN.toFloat(), MESH_DOWN.toFloat(), pivot = Offset.Zero)
        }) {
            drawLayer(graphicsLayer)
        }
    }

    companion object {
        /**
         * How long between two pictures of colours that change while something travels over the page; and how long the colours are still before the
         * glass is told of them (or, the background not being drawn, before its picture is taken).
         */
        const val COLOURS_MS = 85L

        /** Whether the colours, which have changed, are to be taken now: at every frame, unless something is [travelling]. */
        fun due(nowMs: Long, lastMs: Long, travelling: Boolean): Boolean = !travelling || nowMs - lastMs >= COLOURS_MS

        /** The size of the picture along one side: the screen's, over the background's reduction. */
        fun sizeOf(screenPx: Int): Int = (screenPx / MESH_DOWN).coerceAtLeast(1)
    }
}

@Composable
fun rememberMeshSnapshot(): MeshSnapshot {
    val layer = rememberGraphicsLayer()
    return remember(layer) {
        layer.compositingStrategy = androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
        MeshSnapshot(layer)
    }
}
