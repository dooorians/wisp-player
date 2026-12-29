package com.ikko.aura.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ObserverModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.observeReads
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.node.requireView
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.graphics.CompositingStrategy as ModifierStrategy
import androidx.compose.ui.graphics.layer.CompositingStrategy as LayerStrategy

/**
 * [layer] is drawn for the last time, with nothing in it. One that is simply no longer drawn has all it holds thrown away by the system, what is in
 * it as well, and this while the same content has just been put back in its place: it was all made again on the next frame, and a page called back
 * at that very moment was seen empty.
 */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.letGoOf(layer: GraphicsLayer) {
    if (layer.isReleased) return
    layer.record(androidx.compose.ui.unit.IntSize(1, 1)) { }
    drawLayer(layer)
}

/**
 * Something that fades, slides or shrinks for the length of a trip, by its picture alone.
 *
 * With `graphicsLayer`, a layer that moves is a part of the page that moves: at every frame, and for every one of them, Compose works out anew where
 * everything inside is (each text, each icon), for touches and positions nobody asks for during a trip. That was 40 % of the main thread while an
 * artist's page went back to the library. Here the content stays where it is laid out, and only what is drawn of it moves: its layer's own
 * properties are written, nothing is measured, placed, recorded or worked out again.
 */
internal abstract class MotionNode : Modifier.Node(), LayoutModifierNode, DrawModifierNode, ObserverModifierNode {
    private var layer: GraphicsLayer? = null

    /** Whether there is a motion to draw. Read while drawing: it must not read a clock, only what starts and ends a motion. */
    protected abstract fun moving(): Boolean

    /** Whether the content is kept in a layer of its own, so that a change in it is not one of the page's. */
    protected open fun layered(): Boolean = moving()

    /** Whether the content may be left out while its motion has made it invisible: neither drawn nor, for its glass, looked through. */
    protected open fun leftOutWhenGone(): Boolean = false

    private var leftOut = false
    private var filled = false

    /** The layer's properties now. Read again when a clock it reads has moved. */
    protected abstract fun GraphicsLayer.motion()

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            if (layered()) placeable.placeWithLayer(0, 0) else placeable.place(0, 0)
        }
    }

    override fun ContentDrawScope.draw() {
        if (!moving()) {
            drawContent()
            layer?.takeIf { filled }?.let { letGoOf(it) }
            filled = false
            return
        }
        val mine = layer ?: requireGraphicsContext().createGraphicsLayer().also { layer = it }
        observeReads { mine.motion() }
        leftOut = mine.alpha <= 0f && leftOutWhenGone()
        if (leftOut) return
        mine.record { this@draw.drawContent() }
        filled = true
        drawLayer(mine)
    }

    override fun onObservedReadsChanged() {
        val mine = layer ?: return
        if (!isAttached) return
        observeReads { mine.motion() }
        if (leftOut != (mine.alpha <= 0f && leftOutWhenGone())) {
            invalidateDraw()
            return
        }
        // The layer's properties alone changed: a frame is asked for, with nothing to draw again.
        val view = requireView()
        view.parent?.onDescendantInvalidated(view, view)
    }

    override fun onDetach() {
        layer?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        layer = null
    }

    protected fun GraphicsLayer.scale(s: Float) {
        scaleX = s
        scaleY = s
    }

    protected fun GraphicsLayer.composited(strategy: ModifierStrategy) {
        val wanted = when (strategy) {
            ModifierStrategy.Offscreen -> LayerStrategy.Offscreen
            ModifierStrategy.ModulateAlpha -> LayerStrategy.ModulateAlpha
            else -> LayerStrategy.Auto
        }
        if (compositingStrategy != wanted) compositingStrategy = wanted
    }
}
