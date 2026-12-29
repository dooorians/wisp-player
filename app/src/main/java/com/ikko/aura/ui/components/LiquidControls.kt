/*
 * The switch and the slider of Kyant0/AndroidLiquidGlass (LiquidToggle, LiquidSlider, DampedDragAnimation)
 * https://github.com/Kyant0/AndroidLiquidGlass — Copyright 2025 Kyant0, Apache License 2.0
 *
 * Written again for this app: the page scrolls when the finger goes up or down first, the thumb is drawn at the size it has grown to (scaled by a
 * layer, its edge went soft), and at rest it is a plain capsule, so that a page of switches costs nothing.
 */
package com.ikko.aura.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp as mix
import com.ikko.aura.ui.components.backdrop.Backdrop
import com.ikko.aura.ui.components.backdrop.backdrops.layerBackdrop
import com.ikko.aura.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.ikko.aura.ui.components.backdrop.drawBackdrop
import com.ikko.aura.ui.components.backdrop.effects.blur
import com.ikko.aura.ui.components.backdrop.effects.lens
import com.ikko.aura.ui.components.backdrop.highlight.Highlight
import com.ikko.aura.ui.components.backdrop.shadow.InnerShadow
import com.ikko.aura.ui.components.backdrop.shadow.Shadow
import com.ikko.aura.ui.theme.LocalAuraBatterySaver
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Where a thumb is (0 to 1) and how far it is lifted into a lens under the finger. */
@Stable
internal class LiquidMotion(private val scope: CoroutineScope, initial: Float) {
    private val at = Animatable(initial, 0.0005f)
    private val lift = Animatable(0f, 0.001f)
    private val wide = Animatable(1f, 0.001f)
    private val tall = Animatable(1f, 0.001f)
    private var landing: Job? = null

    val value: Float get() = at.value
    val target: Float get() = at.targetValue
    val lifted: Float get() = lift.value

    /** Its size, times its own at rest: stretched along its way by its speed. */
    fun scaleX(stretchBy: Float) = wide.value / (1f - (at.velocity * stretchBy * 0.75f).coerceIn(-0.2f, 0.2f))
    fun scaleY(stretchBy: Float) = tall.value * (1f - (at.velocity * stretchBy * 0.25f).coerceIn(-0.2f, 0.2f))

    fun press() {
        landing?.cancel()
        scope.launch { lift.animateTo(1f, spring(1f, 1000f)) }
        scope.launch { wide.animateTo(LIFTED, spring(0.6f, 250f)) }
        scope.launch { tall.animateTo(LIFTED, spring(0.7f, 250f)) }
    }

    /** Lets it down, once it has nearly arrived. */
    fun release() {
        landing?.cancel()
        landing = scope.launch {
            var frames = 0
            while (abs(at.value - at.targetValue) > 0.025f && frames++ < 60) androidx.compose.runtime.withFrameNanos { }
            launch { lift.animateTo(0f, spring(1f, 1000f)) }
            launch { wide.animateTo(1f, spring(0.6f, 250f)) }
            launch { tall.animateTo(1f, spring(0.7f, 250f)) }
        }
    }

    /** Is there, with nothing to see of how it came. */
    fun put(to: Float) { landing?.cancel(); scope.launch { at.snapTo(to.coerceIn(0f, 1f)) } }

    fun follow(to: Float) { scope.launch { at.animateTo(to.coerceIn(0f, 1f), spring(1f, 1000f)) } }

    /** Goes there by itself: lifted on the way. */
    fun goTo(to: Float) { press(); follow(to); release() }

    private companion object { const val LIFTED = 1.5f }
}

/** [track] as the lens shows it: smaller than it is, about the middle of the lens. */
private class SeenThrough(val track: Backdrop, val motion: LiquidMotion, val seen: Float) : Backdrop {
    override val isCoordinatesDependent: Boolean get() = track.isCoordinatesDependent

    override fun DrawScope.drawBackdrop(density: Density, coordinates: LayoutCoordinates?, layerBlock: (GraphicsLayerScope.() -> Unit)?) {
        val p = motion.lifted
        scale(mix(2f / 3f, seen, p), mix(0f, seen, p)) { with(track) { drawBackdrop(density, coordinates, layerBlock) } }
    }
}

/**
 * The thumb, over [track] (recorded), its centre at [centre]: white at rest; under the finger, clear glass that bends the track. Put it in a box that
 * keeps room for it, or not: it may hang past.
 */
@Composable
internal fun LiquidThumb(
    motion: LiquidMotion,
    track: Backdrop,
    width: Dp,
    height: Dp,
    /** How much smaller the track is seen through the lifted lens. */
    seen: Float,
    modifier: Modifier = Modifier,
    stretchBy: Float = 0f,
    centre: (size: Size) -> Offset,
) {
    val density = LocalDensity.current
    val w = with(density) { width.toPx() }
    val h = with(density) { height.toPx() }
    val plain = LocalAuraBatterySaver.current
    val up by remember(motion) { derivedStateOf { motion.lifted > 0.002f } }
    val bent = remember(track, motion, seen) { SeenThrough(track, motion, seen) }
    val at = modifier.layout { measurable, constraints ->
        val pw = (w * motion.scaleX(stretchBy)).roundToInt().coerceAtLeast(1)
        val ph = (h * motion.scaleY(stretchBy)).roundToInt().coerceAtLeast(1)
        val placeable = measurable.measure(Constraints.fixed(pw, ph))
        layout(constraints.maxWidth, constraints.maxHeight) {
            val c = centre(Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat()))
            placeable.place((c.x - pw / 2f).roundToInt(), (c.y - ph / 2f).roundToInt())
        }
    }
    if (up && !plain) {
        Spacer(
            at.drawBackdrop(
                backdrop = bent,
                shape = { CircleShape },
                effects = {
                    val p = motion.lifted.coerceIn(0f, 1f)
                    blur(8.dp.toPx() * (1f - p))
                    lens(8.dp.toPx() * p, 13.dp.toPx() * p, chromaticAberration = true)
                },
                highlight = {
                    Highlight.Ambient.copy(
                        width = Highlight.Ambient.width / 1.5f,
                        blurRadius = Highlight.Ambient.blurRadius / 1.5f,
                        alpha = motion.lifted.coerceIn(0f, 1f),
                    )
                },
                shadow = { Shadow(radius = 4.dp, color = Color.Black.copy(alpha = 0.10f)) },
                innerShadow = { InnerShadow(radius = 4.dp * motion.lifted.coerceIn(0f, 1f), alpha = motion.lifted.coerceIn(0f, 1f)) },
                onDrawSurface = {
                    val p = motion.lifted.coerceIn(0f, 1f)
                    drawRect(Color.White.copy(alpha = 1f - 0.94f * p))
                },
            ),
        )
    } else {
        Spacer(
            at.drawBehind {
                val round = CornerRadius(size.height / 2f)
                drawRoundRect(Color.Black.copy(alpha = 0.10f), Offset(-1f, 1f), Size(size.width + 2f, size.height + 2f), CornerRadius(size.height / 2f + 1f))
                drawRoundRect(Color.White, cornerRadius = round)
            },
        )
    }
}

/** A switch. A touch turns it, or the finger takes its thumb across; up or down first, the page scrolls and it stays as it was. */
@Composable
internal fun LiquidToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    accent: Color,
    modifier: Modifier = Modifier,
    widthU: Float = TOGGLE_W,
    heightU: Float = TOGGLE_H,
) {
    val u = designUnit()
    val insetU = heightU * (TOGGLE_INSET / TOGGLE_H)
    val thumbW = widthU * (TOGGLE_THUMB_W / TOGGLE_W)
    val thumbH = heightU - 2f * insetU
    val scope = rememberCoroutineScope()
    val motion = remember { LiquidMotion(scope, if (checked) 1f else 0f) }
    val now by rememberUpdatedState(checked)
    val change by rememberUpdatedState(onCheckedChange)
    val haptics = rememberHaptics()
    val held = remember { booleanArrayOf(false) }
    val bornAt = remember { android.os.SystemClock.uptimeMillis() }
    LaunchedEffect(checked) {
        val to = if (checked) 1f else 0f
        if (held[0] || motion.target == to) return@LaunchedEffect
        // Only what a finger has done since the page is there is seen to move. A value that was still being read as the page opened is no movement:
        // the switch went across and settled by itself, on a page nobody had touched.
        if (AuroraPace.lastTouchAt > bornAt) motion.goTo(to) else motion.put(to)
    }
    val off = Color.White.copy(alpha = 0.22f)
    val track = rememberLayerBackdrop()
    Box(
        modifier
            .size(u * widthU, u * heightU)
            .semantics {
                role = Role.Switch
                toggleableState = ToggleableState(checked)
                onClick { change(!now); true }
            }
            .pointerInput(widthU, heightU) {
                val travel = (u * (widthU - thumbW - 2f * insetU)).toPx()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    held[0] = true
                    motion.press()
                    val from = motion.target
                    var dragged = false
                    var to: Float? = null
                    while (true) {
                        val event = awaitPointerEvent()
                        val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (pointer.changedToUpIgnoreConsumed()) {
                            if (!pointer.isConsumed) to = if (dragged) motion.target.let { if (it >= 0.5f) 1f else 0f } else 1f - (if (now) 1f else 0f)
                            pointer.consume()
                            break
                        }
                        if (pointer.isConsumed) break
                        val dx = pointer.position.x - down.position.x
                        val dy = pointer.position.y - down.position.y
                        if (!dragged) {
                            if (abs(dx) > viewConfiguration.touchSlop && abs(dx) > abs(dy)) dragged = true
                            else if (abs(dy) > viewConfiguration.touchSlop) break
                        }
                        if (dragged) {
                            pointer.consume()
                            motion.follow(from + dx / travel)
                        }
                    }
                    held[0] = false
                    val end = to ?: (if (now) 1f else 0f)
                    motion.follow(end)
                    motion.release()
                    if ((end == 1f) != now) {
                        haptics.perform(if (end == 1f) Haptic.ToggleOn else Haptic.ToggleOff)
                        change(end == 1f)
                        // A change the page did not take: it goes back to what is so.
                        scope.launch {
                            delay(400)
                            val real = if (now) 1f else 0f
                            if (!held[0] && motion.target != real) motion.goTo(real)
                        }
                    }
                }
            },
    ) {
        Spacer(
            Modifier
                .matchParentSize()
                .layerBackdrop(track, enabledProvider = { motion.lifted > 0.002f })
                .drawBehind { drawRoundRect(lerp(off, accent, motion.value.coerceIn(0f, 1f)), cornerRadius = CornerRadius(size.height / 2f)) },
        )
        LiquidThumb(motion, track, u * thumbW, u * thumbH, seen = 0.75f, modifier = Modifier.matchParentSize(), stretchBy = 1f / 50f) { size ->
            val inset = (insetU + thumbW / 2f) / widthU * size.width
            Offset(mix(inset, size.width - inset, motion.value), size.height / 2f)
        }
    }
}

/** A slider. The finger moves the thumb from where it is; a touch on the line sends it there; up or down first, the page scrolls. */
@Composable
internal fun LiquidSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    filled: Color,
    modifier: Modifier = Modifier,
    /** The stops between the two ends; 0: none. */
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val u = designUnit()
    val scope = rememberCoroutineScope()
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    fun shareOf(v: Float) = ((v - valueRange.start) / span).coerceIn(0f, 1f)
    fun stop(share: Float) = if (steps <= 0) share else (share * (steps + 1)).roundToInt() / (steps + 1f)
    val motion = remember { LiquidMotion(scope, shareOf(value)) }
    val now by rememberUpdatedState(value)
    val change by rememberUpdatedState(onValueChange)
    val finished by rememberUpdatedState(onValueChangeFinished)
    val held = remember { booleanArrayOf(false) }
    LaunchedEffect(value) { if (!held[0]) motion.follow(shareOf(value)) }
    val haptics = rememberHaptics()
    val track = rememberLayerBackdrop()
    val thumbHalf = with(LocalDensity.current) { (u * SLIDER_THUMB_W / 2f).toPx() }
    fun give(share: Float) {
        val v = valueRange.start + stop(share) * span
        if (abs(v - now) > span * 0.0001f) {
            // A tick at each stop; a slider that has none says its two ends.
            if (steps > 0) haptics.perform(Haptic.Segment)
            else if (v <= valueRange.start || v >= valueRange.endInclusive) haptics.perform(Haptic.Tick)
            change(v)
        }
    }
    Box(
        modifier
            .fillMaxWidth()
            .height(u * 100f)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(value, valueRange, steps)
                setProgress { v -> change(v.coerceIn(valueRange)); finished?.invoke(); true }
            }
            .pointerInput(valueRange, steps) {
                val half = (u * SLIDER_THUMB_W / 2f).toPx()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val usable = (size.width - 2 * half).coerceAtLeast(1f)
                    val from = motion.target
                    // Only under the finger does it lift at once: elsewhere the finger may be scrolling the page.
                    val onThumb = abs(down.position.x - (half + from * usable)) < half * 1.6f
                    if (onThumb) motion.press()
                    held[0] = true
                    var dragged = false
                    var tapped = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (pointer.changedToUpIgnoreConsumed()) { tapped = !dragged && !pointer.isConsumed; break }
                        if (pointer.isConsumed) break
                        val dx = pointer.position.x - down.position.x
                        val dy = pointer.position.y - down.position.y
                        if (!dragged) {
                            if (abs(dx) > viewConfiguration.touchSlop && abs(dx) > abs(dy)) { dragged = true; motion.press() }
                            else if (abs(dy) > viewConfiguration.touchSlop) break
                        }
                        if (dragged) {
                            pointer.consume()
                            val to = (from + dx / usable).coerceIn(0f, 1f)
                            motion.follow(to)
                            give(to)
                        }
                    }
                    held[0] = false
                    when {
                        dragged -> { motion.follow(stop(motion.target)); motion.release() }
                        tapped && !onThumb -> {
                            val to = stop(((down.position.x - half) / usable).coerceIn(0f, 1f))
                            motion.goTo(to)
                            give(to)
                        }
                        else -> motion.release()
                    }
                    if (dragged || tapped) finished?.invoke()
                }
            },
    ) {
        Spacer(
            Modifier
                .matchParentSize()
                .layerBackdrop(track, enabledProvider = { motion.lifted > 0.002f })
                .drawBehind {
                    val thick = (u * SLIDER_LINE).toPx()
                    val top = (size.height - thick) / 2f
                    val round = CornerRadius(thick / 2f)
                    drawRoundRect(Color.White.copy(alpha = 0.20f), Offset(0f, top), Size(size.width, thick), round)
                    val half = (u * SLIDER_THUMB_W / 2f).toPx()
                    val to = mix(half, size.width - half, motion.value) * motion.value.coerceIn(0f, 0.02f) / 0.02f
                    if (to > 1f) drawRoundRect(filled, Offset(0f, top), Size(to, thick), round)
                },
        )
        LiquidThumb(motion, track, u * SLIDER_THUMB_W, u * SLIDER_THUMB_H, seen = 1f, modifier = Modifier.matchParentSize(), stretchBy = 1f / 10f) { size ->
            val half = thumbHalf
            Offset(mix(half, size.width - half, motion.value), size.height / 2f)
        }
    }
}

// Kyant's measures, in points of 2.5 units: a line of 64 by 28 and a thumb of 40 by 24.
private const val TOGGLE_W = 160f
private const val TOGGLE_H = 70f
private const val TOGGLE_INSET = 5f
private const val TOGGLE_THUMB_W = 100f
private const val TOGGLE_THUMB_H = 60f
private const val SLIDER_LINE = 15f
private const val SLIDER_THUMB_W = 100f
private const val SLIDER_THUMB_H = 60f
