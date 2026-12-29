package com.ikko.aura.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import kotlin.math.abs
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ikko.aura.i18n.t
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The windows that hold something (what is known of a song, a choice, things to type), all built alike: a close button, the name in the middle, what
 * it does on the right, and one card of lines. The sizes are those of the layout drawn for them on 24 December 2026, where a song's seven lines are seen
 * at once. A plain question keeps [Alert]'s form.
 */
internal object Sheet {
    const val WIDTH_U = 1000f
    const val SIDE_U = 38f
    /** That of the menus: a window and the menu it was opened from are the same glass. */
    const val CORNER_U = com.ikko.aura.ui.wispmenu.content.MenuMetrics.Corner
    const val EDGE_U = 38f
    const val BUTTON_U = 98f
    const val GAP_U = 28f
    /** Less than the window's own, as it is inside of it. Round the very same centre, 38 in, nothing would be left of it: it was a square in a round window. */
    const val CARD_CORNER_U = 28f
    /**
     * What a line's words are set in from its card. One margin for all that has no box of its own, a cover and a few words outside a card included: only the
     * cards and the buttons reach the window's own margin ([SIDE_U]).
     */
    const val LINE_U = 40f
    const val LABEL_U = 256f
    /** The words of a line. */
    const val TEXT_U = 38f
    const val TEXT_LINE_U = 50f
    val Fill = Color.White.copy(alpha = 0.14f)
    val Card = Color.White.copy(alpha = 0.07f)
}

@Composable
internal fun sheetStyle(size: Float = Sheet.TEXT_U, line: Float = size * 1.31f, color: Color = Color.White) = TextStyle(
    fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(size), lineHeight = designSp(line), color = color,
)

/**
 * How a window comes and goes: it settles onto the page from a little larger than itself, and leaves the way it came, drawing back into the page as it
 * fades. It used to fade alone, in half a blink: nothing was seen of it.
 */
@Stable
internal class WindowMotion(private val scope: CoroutineScope, private val from: Float) {
    private val there = Animatable(0f)
    private val dragY = Animatable(0f)
    private var closing by mutableStateOf(false)
    private var leftAt = 1f
    private var leftScale = 1f

    /** How much of it is there, 0 to 1: its opacity, and the page's darkening. */
    val shown: Float get() = there.value.coerceIn(0f, 1f)
    val offsetY: Float get() = dragY.value
    val scale: Float get() =
        if (closing) leftScale * (GONE_SCALE + (1f - GONE_SCALE) * (there.value / leftAt).coerceIn(0f, 1f)) else from - (from - 1f) * there.value

    suspend fun open() { there.animateTo(1f, spring(dampingRatio = 1f, stiffness = 420f)) }

    fun dragBy(deltaY: Float, maxUpPx: Float) {
        if (closing) return
        val raw = dragY.value + deltaY
        val clamped = if (raw < 0f) {
            // Apple rubber-band resistance (0.55) when pulling upward past rest.
            val over = -raw
            -((over * maxUpPx * 0.55f) / (maxUpPx + 0.55f * over))
        } else {
            raw
        }
        scope.launch { dragY.snapTo(clamped) }
    }

    fun settleDrag(velocityY: Float, dismissDistPx: Float, dismissVelPx: Float, screenHeightPx: Float, onDismiss: () -> Unit) {
        if (closing) return
        val y = dragY.value
        val projected = y + velocityY.coerceAtLeast(0f) * 0.22f
        val shouldDismiss = y >= dismissDistPx || (velocityY >= dismissVelPx && y > 12f) || projected >= dismissDistPx * 1.4f
        if (shouldDismiss) {
            leftScale = scale
            leftAt = there.value.coerceAtLeast(0.01f)
            closing = true
            scope.launch {
                val targetDrop = (y + screenHeightPx * 0.35f).coerceAtLeast(dismissDistPx * 2.4f)
                launch {
                    dragY.animateTo(
                        targetValue = targetDrop,
                        initialVelocity = velocityY.coerceAtLeast(0f),
                        animationSpec = spring(dampingRatio = 1f, stiffness = 420f),
                    )
                }
                there.animateTo(0f, spring(dampingRatio = 1f, stiffness = 480f, visibilityThreshold = 0.008f))
                onDismiss()
            }
        } else {
            scope.launch {
                dragY.animateTo(0f, spring(dampingRatio = 0.82f, stiffness = 460f, visibilityThreshold = 0.5f), initialVelocity = velocityY)
            }
        }
    }

    /** Goes on a critically-damped iOS spring, then does [after]. Asked for again on the way, nothing more. */
    fun close(after: () -> Unit) {
        if (closing) return
        leftScale = scale
        leftAt = there.value.coerceAtLeast(0.01f)
        closing = true
        scope.launch {
            there.animateTo(0f, spring(dampingRatio = 1f, stiffness = 480f, visibilityThreshold = 0.008f))
            after()
        }
    }

    private companion object {
        const val GONE_SCALE = 0.86f
    }
}

@Composable
internal fun rememberWindowMotion(still: PageStill, from: Float): WindowMotion {
    val scope = rememberCoroutineScope()
    val motion = remember { WindowMotion(scope, from) }
    LaunchedEffect(Unit) {
        still.await()
        motion.open()
    }
    return motion
}

/** Closes the window we are in, with its motion, then does what it is given. */
internal val LocalWindowClose = staticCompositionLocalOf<((() -> Unit) -> Unit)?> { null }

/** A window of lines (see [Sheet]). [content] is given how to close it. */
@Composable
internal fun GlassSheet(
    title: String,
    onDismiss: () -> Unit,
    /** What stands on the right of the name. */
    action: (@Composable (close: (() -> Unit) -> Unit) -> Unit)? = null,
    /** What stands in the middle, in the place of the name. */
    middle: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.(close: (() -> Unit) -> Unit) -> Unit,
) {
    val u = designUnit()
    val still = rememberPageStill()
    val motion = rememberWindowMotion(still, from = 1.10f)
    fun close(after: () -> Unit) = motion.close(after)
    Dialog(
        onDismissRequest = { close(onDismiss) },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // Over the keyboard a third of the screen is left: the margins give way so that a whole line stays in sight.
        val typing by typing()
        val gap = if (typing) 18f else Sheet.GAP_U
        val shape = remember(u) { RoundedCornerShape(u * Sheet.CORNER_U) }
        val innerScroll = rememberScrollState()
        val density = LocalDensity.current
        val dismissDistPx = with(density) { 110.dp.toPx() }
        val dismissVelPx = with(density) { 750.dp.toPx() }
        val maxUpPx = with(density) { 96.dp.toPx() }
        val sheetHaptics = rememberHaptics()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val dragDim = (1f - (motion.offsetY / (size.height * 0.45f).coerceAtLeast(1f))).coerceIn(0.25f, 1f)
                    drawRect(Color.Black, alpha = Alert.DIM * motion.shown * dragDim)
                }
                .clickable(remember { MutableInteractionSource() }, null) { close(onDismiss) }
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(vertical = u * 16f),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .width(u * Sheet.WIDTH_U)
                    .graphicsLayer {
                        alpha = motion.shown
                        scaleX = motion.scale
                        scaleY = motion.scale
                        translationY = motion.offsetY
                    }
                    .windowEdge(shape)
                    .clip(shape)
                    .pointerInput(Unit) {
                        val slop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var dx = 0f
                            var dy = 0f
                            var draggingSheet = false
                            val tracker = VelocityTracker()
                            val lifted = drag(down.id) { change ->
                                val d = change.positionChange()
                                dx += d.x
                                dy += d.y
                                tracker.addPointerInputChange(change)
                                if (!draggingSheet && abs(dy) > slop && abs(dy) > abs(dx)) {
                                    // Take over vertical drag when pulling down at scroll top (or on non-scrollable sheets).
                                    if (dy > 0f && innerScroll.value == 0) {
                                        draggingSheet = true
                                    }
                                }
                                if (draggingSheet) {
                                    change.consume()
                                    motion.dragBy(d.y, maxUpPx)
                                }
                            }
                            if (draggingSheet) {
                                val vy = if (lifted) tracker.calculateVelocity().y else 0f
                                val willDismiss = motion.offsetY >= dismissDistPx ||
                                    (vy >= dismissVelPx && motion.offsetY > 12f) ||
                                    (motion.offsetY + vy.coerceAtLeast(0f) * 0.22f) >= dismissDistPx * 1.4f
                                if (willDismiss) sheetHaptics.perform(Haptic.Threshold)
                                motion.settleDrag(vy, dismissDistPx, dismissVelPx, size.height.toFloat(), onDismiss)
                            }
                        }
                    }
                    .clickable(remember { MutableInteractionSource() }, null) {},
            ) {
                AlertFace(still)
                CompositionLocalProvider(LocalWindowClose provides ::close) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = u * Sheet.SIDE_U, vertical = u * (if (typing) 24f else Sheet.EDGE_U)),
                    verticalArrangement = Arrangement.spacedBy(u * gap),
                ) {
                    SheetBar(title, onClose = { close(onDismiss) }, middle = middle) { action?.invoke(::close) }
                    Column(
                        Modifier.weight(1f, fill = false).verticalScroll(innerScroll, flingBehavior = rememberGlideFling()),
                        verticalArrangement = Arrangement.spacedBy(u * gap),
                    ) { content(::close) }
                }
                }
            }
            NoticeHost(Modifier.align(Alignment.BottomCenter).padding(bottom = u * 40f, start = u * 60f, end = u * 60f))
        }
    }
}

/** Whether the keyboard is up. */
@Composable
internal fun typing(): State<Boolean> {
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    return remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
}

/** The top of a window. The name stays in the middle of it, whatever stands on its right. */
@Composable
internal fun SheetBar(title: String, onClose: () -> Unit, middle: (@Composable () -> Unit)? = null, action: @Composable () -> Unit = {}) {
    val u = designUnit()
    Box(Modifier.fillMaxWidth().height(u * Sheet.BUTTON_U)) {
        SheetRound(CupertinoIcons.Close, t("Fermer", "Close"), onClose, Modifier.align(Alignment.CenterStart))
        if (middle != null) Box(Modifier.align(Alignment.Center).padding(horizontal = u * (Sheet.BUTTON_U + 20f))) { middle() }
        else Text(
            title,
            Modifier.align(Alignment.Center).padding(horizontal = u * 200f),
            style = sheetStyle(42f, 54f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Box(Modifier.align(Alignment.CenterEnd)) { action() }
    }
}

/** A round button of a window; [filled]: the one that says yes, in the page's colour. */
@Composable
internal fun SheetRound(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, filled: Boolean = false) {
    val u = designUnit()
    val haptics = rememberHaptics()
    val lit = filled && enabled
    val tint = windowTint()
    Box(
        modifier
            .size(u * Sheet.BUTTON_U)
            .pressScale(pressedScale = 0.90f, enabled = enabled, immediate = true)
            .windowButton(if (lit) tint.yes else if (enabled) Sheet.Fill else Sheet.Card)
            .clickable(remember { MutableInteractionSource() }, null, enabled = enabled) { haptics.perform(if (filled) Haptic.Confirm else Haptic.Tap); onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, Modifier.size(u * 44f), tint = if (lit) tint.onYes else Color.White.copy(alpha = if (enabled) 0.94f else 0.34f))
    }
}

/** A button of a window that says its name, as high as the round ones. */
@Composable
internal fun SheetPill(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, color: Color = Color.White, fill: Color = Sheet.Fill, sizeU: Float = 35f) {
    val u = designUnit()
    val haptics = rememberHaptics()
    Box(
        modifier
            .height(u * Sheet.BUTTON_U)
            .pressScale(pressedScale = 0.94f, enabled = enabled, immediate = true)
            .windowButton(fill)
            .clickable(remember { MutableInteractionSource() }, null, enabled = enabled) { haptics.perform(Haptic.Tap); onClick() }
            .padding(horizontal = u * 31f),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = sheetStyle(sizeU, color = if (enabled) color else color.copy(alpha = 0.38f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The card the lines of a window are in; [SheetRule] parts them. */
@Composable
internal fun SheetCard(content: @Composable ColumnScope.() -> Unit) {
    val u = designUnit()
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(u * Sheet.CARD_CORNER_U)).background(Sheet.Card).padding(vertical = u * 6f), content = content)
}

@Composable
internal fun SheetRule() {
    val u = designUnit()
    Spacer(Modifier.padding(horizontal = u * Sheet.LINE_U).fillMaxWidth().height(u * 1.5f).background(Color.White.copy(alpha = 0.12f)))
}

/** Something known, and its name before it. */
@Composable
internal fun SheetLine(label: String, value: String) {
    val u = designUnit()
    Row(Modifier.fillMaxWidth().padding(horizontal = u * Sheet.LINE_U, vertical = u * 17f)) {
        Text(label, Modifier.width(u * Sheet.LABEL_U), style = sheetStyle(line = Sheet.TEXT_LINE_U, color = Color.White.copy(alpha = 0.56f)), maxLines = 1)
        Text(value, Modifier.weight(1f), style = sheetStyle(line = Sheet.TEXT_LINE_U, color = Color.White.copy(alpha = 0.95f)), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** One of several: its name, what it means in two words at its right (or [under] it), and [icon] on the one that is chosen. */
@Composable
internal fun SheetChoice(title: String, detail: String? = null, icon: ImageVector? = null, under: Boolean = false, onClick: () -> Unit) {
    val u = designUnit()
    val haptics = rememberHaptics()
    Row(
        Modifier.fillMaxWidth().clickable { haptics.perform(Haptic.Segment); onClick() }.padding(horizontal = u * Sheet.LINE_U, vertical = u * 22f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(u * 20f),
    ) {
        val quiet = sheetStyle(33f, 42f, Color.White.copy(alpha = 0.56f))
        Column(Modifier.weight(1f)) {
            Text(title, style = sheetStyle(41f, 52f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (under && !detail.isNullOrBlank()) Text(detail, style = quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (!under && !detail.isNullOrBlank()) Text(detail, style = quiet, maxLines = 1)
        Box(Modifier.size(u * 38f)) { if (icon != null) Icon(icon, null, Modifier.fillMaxSize(), tint = Color.White) }
    }
}

/** How far something has got: [share] of it, or (null) under way, nobody knows how far. */
@Composable
internal fun SheetProgress(share: Float?, modifier: Modifier = Modifier) {
    val u = designUnit()
    val lit = windowTint().yes
    val at = animateFloatAsState(share ?: 0f, tween(320, easing = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)), label = "sheet-progress")
    val run = rememberInfiniteTransition(label = "sheet-wait").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1150, easing = CubicBezierEasing(0.45f, 0f, 0.55f, 1f))), label = "sheet-wait",
    )
    Spacer(
        modifier.fillMaxWidth().height(u * 14f).clip(CircleShape).drawBehind {
            drawRect(Color.White.copy(alpha = 0.14f))
            val round = CornerRadius(size.height / 2f)
            if (share != null) drawRoundRect(lit, size = Size(size.width * at.value.coerceIn(0f, 1f), size.height), cornerRadius = round)
            else {
                val w = size.width * 0.34f
                drawRoundRect(lit, topLeft = Offset(-w + (size.width + w) * run.value, 0f), size = Size(w, size.height), cornerRadius = round)
            }
        },
    )
}

/** A few words under a card: how it went, what is wrong. */
@Composable
internal fun SheetNote(text: String, color: Color = Color.White.copy(alpha = 0.72f)) =
    Text(text, Modifier.padding(start = designUnit() * Sheet.LINE_U, end = designUnit() * Sheet.LINE_U, bottom = designUnit() * 14f), style = sheetStyle(34f, 44f, color))

/** Something to type: a line like the others, its name on the left and what is typed beside it. No box around it: the whole line takes the touch. */
@Composable
internal fun SheetField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String? = null,
    placeholder: String = "",
    singleLine: Boolean = true,
    isPassword: Boolean = false,
    enabled: Boolean = true,
    insetU: Float = Sheet.LINE_U,
    sizeU: Float = Sheet.TEXT_U,
    padU: Float = 22f,
    focus: FocusRequester = remember { FocusRequester() },
    /** The keyboard then goes on to the line below. */
    next: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val u = designUnit()
    val keyboard = LocalSoftwareKeyboardController.current
    var focused by remember { mutableStateOf(false) }
    val style = sheetStyle(sizeU, sizeU * 1.31f, Color.White.copy(alpha = if (enabled) 0.95f else 0.45f))
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(remember { MutableInteractionSource() }, null, enabled = enabled) { focus.requestFocus(); keyboard?.show() }
            .padding(horizontal = u * insetU, vertical = u * padU),
        verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
    ) {
        if (label != null) Text(label, Modifier.width(u * Sheet.LABEL_U), style = style.copy(color = Color.White.copy(alpha = 0.56f)), maxLines = 1)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = singleLine,
            textStyle = style,
            cursorBrush = SolidColor(Color.White),
            keyboardOptions = if (next) keyboardOptions.copy(imeAction = ImeAction.Next) else keyboardOptions,
            keyboardActions = keyboardActions,
            visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
            modifier = Modifier
                .weight(1f)
                .then(if (singleLine) Modifier else Modifier.heightIn(min = u * 300f, max = u * 520f))
                .focusRequester(focus)
                .onFocusChanged { focused = it.isFocused },
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) Text(placeholder, style = style.copy(color = Color.White.copy(alpha = 0.30f)), maxLines = if (singleLine) 1 else 6, overflow = TextOverflow.Ellipsis)
                    inner()
                }
            },
        )
        if (singleLine && focused && enabled && value.isNotEmpty()) {
            Spacer(Modifier.width(u * 16f))
            Box(
                Modifier.size(u * 42f).clip(CircleShape).background(Color.White.copy(alpha = 0.16f)).clickable { onValueChange("") },
                contentAlignment = Alignment.Center,
            ) { Icon(CupertinoIcons.Close, t("Effacer", "Clear"), Modifier.size(u * 24f), tint = Color.White.copy(alpha = 0.85f)) }
        }
    }
}
