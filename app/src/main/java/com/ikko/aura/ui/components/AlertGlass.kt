package com.ikko.aura.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import kotlin.math.ceil
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.ikko.aura.ui.wispmenu.render.FrostStill
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

/**
 * The windows of iOS 27 (24 December 2026: its alert on a screenshot of its Music app, its sheet on one of its Maps app; the points are those of a
 * 402 pt screen, 2.7 of our units each). The page is seen through them, very blurred and in stronger colours, a little lighter than the darkened page
 * around. A line of light along the top and the bottom, none on the sides, where a dark hair lies outside instead: the edge of [PageGlass]. A button is
 * lighter than the window (+26) with that same edge, never outlined; the one that says yes is a full disc of colour.
 */
internal object Alert {
    const val WIDTH_U = 860f
    const val CORNER_U = Sheet.CORNER_U
    const val INSET_U = 42f
    /** What the words are set in further than the buttons. */
    const val WORDS_U = 32f
    const val BUTTON_U = 130f
    const val GAP_U = 22f
    /** The page behind, darkened. */
    const val DIM = 0.42f
    /** iOS's red on a dark window. */
    val Red = Color(0xFFFF6E71)
}

@Composable
internal fun alertShape(): RoundedCornerShape {
    val u = designUnit()
    return remember(u) { RoundedCornerShape(u * Alert.CORNER_U) }
}

/** Whether we are in one of these windows: its buttons are plain capsules there, with no edge of their own. */
internal val LocalInAlert = staticCompositionLocalOf { false }

/** The page as it was when the window opened, frosted (see [FrostStill]): taken once, never again while the window is there. */
@Stable
internal class PageStill {
    var image by mutableStateOf<ImageBitmap?>(null)
    /** How light the page is, 0 to 1. */
    var light = 0f
        private set
    private val taken = CompletableDeferred<Unit>()

    fun set(bitmap: ImageBitmap?) {
        light = bitmap?.asAndroidBitmap()?.let(::lightOf) ?: 0f
        image = bitmap
        taken.complete(Unit)
    }

    fun ask(context: Context) {
        val window = context.activity()?.window
        if (window == null) set(null)
        else FrostStill.capture(window, context.resources.displayMetrics.density, blurDp = 32f) { set(it?.asImageBitmap()) }
    }

    suspend fun take(context: Context) { ask(context); await() }

    /** The window waits for it before it shows, so its glass never changes under the eye; past a tenth of a second it does without. */
    suspend fun await() { withTimeoutOrNull(100) { taken.await() } }
}

@Composable
internal fun rememberPageStill(): PageStill {
    val still = remember { PageStill() }
    val context = LocalContext.current
    LaunchedEffect(still) { still.ask(context) }
    return still
}

private fun lightOf(bitmap: android.graphics.Bitmap): Float {
    var sum = 0f
    for (y in 0 until 12) for (x in 0 until 12) {
        val c = bitmap.getPixel((x * 2 + 1) * bitmap.width / 24, (y * 2 + 1) * bitmap.height / 24)
        sum += (.213f * android.graphics.Color.red(c) + .715f * android.graphics.Color.green(c) + .072f * android.graphics.Color.blue(c)) / 255f
    }
    return sum / 144f
}

/** What a window takes from the colour of the page it opens on. */
internal class WindowTint(page: Color) {
    private val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(page.toArgb(), it) }
    /** How much of a colour the page has: a black one, however faintly tinted, keeps black windows. */
    private val colour = ((maxOf(page.red, page.green, page.blue) - minOf(page.red, page.green, page.blue) - 0.05f) / 0.05f).coerceIn(0f, 1f)
    /** Laid thinly over the page seen through, so that the window stays of the page's colour whatever lies there. */
    val wash = lerp(Color(0xFF121212), Color.hsv(hsv[0], hsv[1].coerceIn(0.45f, 0.82f), 0.30f), colour)
    /** What the glass adds: the page's colour again, never a grey veil. */
    val lift = lerp(Color(0xFF141414), Color.hsv(hsv[0], 0.68f, 0.13f), colour)
    /** The button that says yes, and what is drawn on it. */
    val yes = if (colour > 0.5f) Color.hsv(hsv[0], hsv[1].coerceIn(0.55f, 0.70f), 0.90f) else Color.White
    val onYes = if (yes.luminance() > 0.45f) Color(0xFF141418) else Color.White
}

/** An album's page, an artist's, the player: each has its own colours, and its windows take them. */
@Composable
internal fun windowTint(): WindowTint {
    val theme = com.ikko.aura.ui.theme.LocalPageTheme.current.value
    val page = if (theme != null) remember(theme) { meshColoursOf(theme).second[2] } else LocalEctoPalette.current.mesh[2]
    return remember(page) { WindowTint(page) }
}

/** The edge of a window, over all it holds and, on its sides, a hair outside it: before its clip. */
@Composable
internal fun Modifier.windowEdge(shape: CornerBasedShape): Modifier {
    val pt = designUnit() * 2.4f
    return this.then(glassEdge(shape, Color.Transparent, over = true) { pt.toPx() })
}

/** A button of a window: [fill], and iOS's edge. */
@Composable
internal fun Modifier.windowButton(fill: Color, shape: CornerBasedShape = CircleShape): Modifier =
    this.then(glassEdge(shape, fill, over = false) { minOf(size.width, size.height) / PageGlass.MEASURED_ON })

@Composable
private fun glassEdge(shape: CornerBasedShape, fill: Color, over: Boolean, pt: CacheDrawScope.() -> Float): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        return if (over) Modifier.border(0.7.dp, Color.White.copy(alpha = 0.12f), shape) else Modifier.background(fill, shape)
    }
    val shader = remember { RuntimeShader(PageGlass.FILLED) }
    return Modifier.drawWithCache {
        val p = pt()
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("radius", minOf(shape.topStart.toPx(size, this), size.minDimension / 2f))
        shader.setFloatUniform("pt", p)
        shader.setFloatUniform("fill", fill.red, fill.green, fill.blue, fill.alpha)
        val brush = ShaderBrush(shader)
        val out = ceil(0.67f * p + 1f)
        val edge: DrawScope.() -> Unit = { drawRect(brush, topLeft = Offset(-out, -out), size = Size(size.width + 2 * out, size.height + 2 * out)) }
        onDrawWithContent {
            if (!over) edge()
            drawContent()
            if (over) edge()
        }
    }
}

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

/** The face of a window, behind its content and as large: the page where the window stands ([still]), seen through the glass. */
@Composable
internal fun BoxScope.AlertFace(still: PageStill, /** Where it will stand, for a window that slides there from elsewhere. */ place: Offset? = null) {
    // Android darkens the page behind a dialog by itself, on top of [Alert.DIM].
    val view = LocalView.current
    SideEffect { (view.parent as? DialogWindowProvider)?.window?.setDimAmount(0f) }
    val tint = windowTint()
    var at by remember { mutableStateOf(Offset.Zero) }
    Spacer(
        Modifier
            .matchParentSize()
            .onGloballyPositioned { at = it.positionOnScreen() }
            .drawWithCache {
                val image = still.image
                val spot = place ?: at
                // The lighter the page, the less of it comes through: white words are read over all of them.
                val gain = (0.140f / still.light.coerceAtLeast(0.01f)).coerceAtMost(0.58f)
                val through = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
                    gain, 0f, 0f, 0f, tint.lift.red * 255f,
                    0f, gain, 0f, 0f, tint.lift.green * 255f,
                    0f, 0f, gain, 0f, tint.lift.blue * 255f,
                    0f, 0f, 0f, 1f, 0f,
                )))
                onDrawBehind {
                    if (image == null) drawRect(tint.wash)
                    else {
                        // A still is a quarter of the window: what lies under the glass, drawn at its size.
                        val scale = 1f / FrostStill.REDUCTION
                        val from = IntOffset((spot.x * scale).roundToInt().coerceIn(0, image.width - 1), (spot.y * scale).roundToInt().coerceIn(0, image.height - 1))
                        val part = IntSize(
                            (size.width * scale).roundToInt().coerceIn(1, image.width - from.x),
                            (size.height * scale).roundToInt().coerceIn(1, image.height - from.y),
                        )
                        drawImage(image, srcOffset = from, srcSize = part, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), colorFilter = through)
                        drawRect(tint.wash.copy(alpha = 0.40f))
                    }
                }
            },
    )
}
