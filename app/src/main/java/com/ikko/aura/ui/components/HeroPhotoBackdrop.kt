package com.ikko.aura.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Density
import com.ikko.aura.ui.components.backdrop.Backdrop
import com.ikko.aura.ui.components.backdrop.GlassRest
import com.ikko.aura.ui.components.backdrop.backdrops.LayerBackdrop

/**
 * What the buttons of a page look through when they stand on its photo: the page's colours, then the photo itself ([photo], recorded without its
 * movement) where it is behind them. The photo is the top of the page: it goes up with the list, whole, and swells when it is pulled. That is
 * worked out here from [scroll] and [pull], the very values it is drawn with, so the glass and the photo never part.
 *
 * [rest]: where the buttons come to rest while the page arrives. Their picture is taken once, on the first frame of the trip, and held.
 */
internal class HeroPhotoBackdrop(
    private val ground: Backdrop,
    private val photo: LayerBackdrop,
    private val rest: GlassRest,
    private val shown: () -> Boolean,
    private val scroll: () -> Float,
    private val pull: () -> Float,
) : Backdrop {
    override val isCoordinatesDependent: Boolean = true

    /** Read where the glass is drawn: a step of the list or of the pull draws it again, and nothing does while the page is still. */
    override val version: Int
        get() {
            var v = ground.version
            v = v * 31 + photo.version + photo.invalidateTick
            v = v * 31 + (if (shown()) 1 else 0)
            v = v * 31 + scroll().toRawBits()
            v = v * 31 + pull().toRawBits()
            return v and Int.MAX_VALUE
        }

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?,
    ) {
        // The ground is each button's own (it does not move under it): the shift to where the button rests is taken back.
        val shift = rest.shift(coordinates) ?: Offset.Zero
        translate(-shift.x, -shift.y) { with(ground) { drawBackdrop(density, coordinates, layerBlock) } }
        val frame = place.frame?.takeIf { it.isAttached } ?: return
        if (!shown() || coordinates == null || !coordinates.isAttached || frame.size.width == 0) return
        val at = frame.localPositionOf(coordinates, Offset.Zero)
        val zoom = zoomOf(pull(), frame.size.height.toFloat())
        translate(-at.x, -at.y + if (zoom == 1f) -scroll() else 0f) {
            scale(zoom, zoom, pivot = Offset(frame.size.width / 2f, 0f)) { drawLayer(photo.graphicsLayer) }
        }
    }

    /** Where the photo's box is, outside its movements: said by the page as it lays it out. */
    val place = Place()

    class Place {
        // The coordinates are one object from call to call: only write when size or root position actually changes.
        var frame: LayoutCoordinates? by mutableStateOf(null, neverEqualPolicy())
        private var lastSize = androidx.compose.ui.unit.IntSize.Zero
        private var lastPos = Offset.Unspecified

        fun update(coords: LayoutCoordinates) {
            val size = coords.size
            val pos = if (coords.isAttached) coords.localToRoot(Offset.Zero) else Offset.Unspecified
            if (frame == null || size != lastSize || pos != lastPos) {
                lastSize = size
                lastPos = pos
                frame = coords
            }
        }
    }

    companion object {
        /** How much a photo [height] px tall is enlarged when the page is pulled down by [pull] px. */
        fun zoomOf(pull: Float, height: Float): Float = if (pull > 0f && height > 0f) (height + pull) / height else 1f

        /**
         * How far up a photo [height] px tall has gone with its list, which shows [offset] px into its item [index]. The photo's foot reaches below
         * the list's first item, [header] px tall: it is followed into the second one, or that foot would vanish at once; and into the third when the
         * second is only a row, [second] px tall.
         */
        fun goneBy(index: Int, offset: Int, header: Int, height: Float, second: Int = 0): Float = when {
            index == 0 -> offset.toFloat()
            index == 1 && header > 0 -> (header + offset).toFloat()
            index == 2 && header > 0 && second > 0 -> (header + second + offset).toFloat()
            else -> height
        }.coerceAtMost(height)
    }
}
