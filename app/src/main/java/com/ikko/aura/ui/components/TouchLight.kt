package com.ikko.aura.ui.components

import android.graphics.RenderNode
import android.graphics.drawable.RippleDrawable
import android.view.ViewGroup
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.requireView
import androidx.core.view.children
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The light under the finger ([light], the system's own), put out as a page sets off (see [PageWindow]). It went on for 0.8 s after the finger was
 * up, all of it under the page that opened, and by itself: the whole of Home was drawn again for it at every frame of the way, and the graphics chip
 * had no time left. Only what has been touched has one of these: the others are not made until they are.
 */
internal data class TouchLight(private val light: IndicationNodeFactory) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = TouchLightNode(light.create(interactionSource))
}

private class TouchLightNode(private val light: DelegatableNode) : DelegatingNode(), CompositionLocalConsumerModifierNode {
    override val shouldAutoInvalidate: Boolean get() = false
    private var lit = false

    override fun onAttach() {
        show(true, window = null)
        val window = currentValueOf(LocalHero).window
        val pages = currentValueOf(LocalPageMotion)
        coroutineScope.launch {
            while (true) {
                snapshotFlow { window.moving || pages?.inTransit == true }.first { it }
                show(false, window)
                snapshotFlow { !window.moving && pages?.inTransit != true }.first { it }
                show(true, window)
            }
        }
    }

    private fun show(on: Boolean, window: PageWindow?) {
        if (lit == on) return
        lit = on
        if (on) delegate(light) else {
            val token = (window?.round ?: -1) * 2 + if (window?.moving == true) 1 else 0
            if (token != lastEndedRound) {
                lastEndedRound = token
                (requireView() as? ViewGroup)?.let(::endLights)
            }
            undelegate(light)
        }
    }
}

private var lastEndedRound = -1
private val lightNode = RenderNode("light").apply { setPosition(0, 0, 1, 1) }

/**
 * Ends the lights the system has going, each a view of its own two levels under [view]. Put away before it has begun to go out, one of them went on for
 * seven seconds with nothing to show, on the thread that draws: the endless part of it is only stopped by the end of its way out, and that begins as
 * it is drawn. So it is let go of, drawn once where nobody looks, and brought to its end.
 */
private fun endLights(view: ViewGroup) {
    for (box in view.children) for (child in (box as? ViewGroup)?.children ?: continue) {
        val light = child.background as? RippleDrawable ?: continue
        light.state = intArrayOf(android.R.attr.state_enabled)
        light.draw(lightNode.beginRecording())
        lightNode.endRecording()
        lightNode.discardDisplayList()
        light.jumpToCurrentState()
    }
}
