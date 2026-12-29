package com.ikko.aura.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import kotlinx.coroutines.flow.collectLatest

/**
 * The colours of the validated Home and Library, all from the cover playing: the mesh's base, its six pools, the veil
 * over them, the ink of the text and the accent. See the brief's §2 (its five palettes are test sets this reproduces).
 */
@Immutable
data class EctoPalette(
    val base: Color,
    val cols: List<Color>,
    val scrimColor: Color,
    val scrim: Float,
    val deep: Color,
    val ink: Color,
    val accent: Color,
    /** The animated background's darkest colour, under everything (see [EctoMesh]). */
    val ground: Color = NeutralGround,
    /** Its five drifting colours: one colour in five lights (see [meshColoursOf]). */
    val mesh: List<Color> = NeutralMesh,
)

/** A cover with no colour, or not read yet: black, with a breath of light. It was a slate, which read as grey. */
private val NeutralGround = Color(0xFF020202)
private val NeutralMesh = listOf(Color(0xFF030303), Color(0xFF080808), Color(0xFF0B0B0B), Color(0xFF030303), Color(0xFF090909))

/** The background's ground and its five colours: the cover's own colour, black when it has none or has not been read yet (see [CoverPools]). */
fun meshColoursOf(theme: AlbumTheme): Pair<Color, List<Color>> = theme.mesh

internal fun meshOf(theme: AlbumTheme): Pair<Color, List<Color>> = theme.pools?.let(::poolMeshOf) ?: (NeutralGround to NeutralMesh)

/**
 * A palette from a cover's [hue] and [saturation], in the proportions of the brief's "Hold The Girl" (a vivid cover): a
 * mid base, light and deep pools of its own hue and one warm counterpoint, a light ink and a pale accent. A cover with
 * little colour gets a heavier veil (as the brief's pale covers do), so the white type keeps its contrast.
 */
fun ectoPaletteFromCover(hue: Float?, saturation: Float): EctoPalette {
    val h = hue ?: 235f
    val vivid = if (hue == null) 0f else ((saturation - 0.2f) / 0.6f).coerceIn(0f, 1f)
    val s = if (hue == null) 0.10f else saturation.coerceIn(0.25f, 0.9f)
    fun col(dh: Float, sat: Float, l: Float) =
        Color(ColorUtils.HSLToColor(floatArrayOf((h + dh + 360f) % 360f, (s * sat).coerceIn(0f, 1f), l)))
    return EctoPalette(
        base = col(0f, 1.0f, 0.37f),
        cols = listOf(
            col(0f, 1.45f, 0.77f),
            col(-1f, 1.0f, 0.52f),
            col(-1f, 1.1f, 0.23f),
            col(0f, 1.45f, 0.68f),
            col(0f, 1.1f, 0.15f),
            col(139f, 0.8f, 0.50f),
        ),
        scrimColor = col(0f, 1.1f, 0.15f),
        scrim = 0.06f + (1f - vivid) * 0.5f,
        deep = col(0f, 1.1f, 0.26f),
        ink = col(-4f, 1.45f, 0.975f),
        accent = col(-3f, 1.45f, 0.89f),
    )
}

/** The palette of Home and Library, for the pages' own text and accents. */
val LocalEctoPalette = androidx.compose.runtime.compositionLocalOf { ectoPaletteFromCover(null, 0f) }

/**
 * How long the background takes to change its colours, and when a page's colours are no longer the background's.
 *
 * A change of cover goes over in [TRACK] ms. The way back from an album, an artist or a playlist to Home or the Library goes over in
 * [RETURN] ms, and starts as the way back does: it was the same slow fade, begun only once the page had left, so the Library waited for its
 * own colours while the page of an album had them at once (its fade is hidden by the cover's trip).
 */
internal object MeshFade {
    const val TRACK = 450
    const val RETURN = 150

    fun of(returning: Boolean): Int = if (returning) RETURN else TRACK

    /**
     * On the tabs, the colours that are still those of the page that was left ([lastOffTabs] is what a page held while it was on show): the page
     * lets them go a moment after the way back began, and the background must not wait for it. Colours a tab asked for itself are others.
     */
    fun isStale(onTabs: Boolean, current: Any?, lastOffTabs: Any?): Boolean =
        onTabs && current != null && current === lastOffTabs
}

/**
 * The time the background moves by, shared by every drawing of it (a page's own ground is the same picture as the one
 * under it), advanced only by the one that is [drifting]. It never starts again from nought: a pause holds it, and it
 * wraps at 70 s, where every movement in the shader is back where it was (every period in it divides 70 s).
 */
private object MeshClock {
    val seconds = androidx.compose.runtime.mutableFloatStateOf(0f)
}

private const val MESH_PERIOD_S = 70f

// 1/8 linear scale (1/64 pixel count: 135x155 on 1080x1240) is visually identical for ~350px soft Gaussian aurora blobs
// upscaled bilinearly, cutting AGSL fragment count by 1.78x over 1/6 scale.
internal const val MESH_DOWN = 8

/**
 * The animated background (reconstructed from the reference recordings): a dark mesh of five colours drawn from the
 * cover, each centred on a point that orbits the screen (about 3.5 s a turn, each at its own pace), the whole field gently
 * warped so the edges between colours ripple and stream instead of ringing round discs. It changes about half its look
 * in a second, never quite repeats within a minute, and keeps within a narrow band of light, so the type over it reads.
 * A change of cover goes over in 0.45 s, the way back to Home or the Library in [MeshFade.RETURN] ms ([fadeMs]). Drawn as one shader on its own layer:
 * only it is redrawn as it moves.
 */
@Composable
fun EctoMesh(
    palette: EctoPalette,
    modifier: Modifier = Modifier,
    drifting: Boolean = true,
    fadeMs: Int = MeshFade.TRACK,
    /** Where the glass's picture of the background is taken (see [MeshSnapshot]). */
    snapshot: MeshSnapshot? = null,
    /** When true, holds the slow background drift still so gesture frames (e.g. pager swipes) get 100% of GPU budget. */
    pauseDrift: () -> Boolean = { false },
    /** When true, the glass's picture is taken only every [MeshSnapshot.COLOURS_MS] of a change of colours: what travels then needs the frames. */
    glassWaits: () -> Boolean = pauseDrift,
) {
    val fade = tween<Color>(fadeMs)
    val fadeMsNow by androidx.compose.runtime.rememberUpdatedState(fadeMs)
    // Held as State<Color> and read only in drawBehind / takePicture / snapshotFlow so the 450ms open and 150ms close
    // colour fades never recompose EctoMesh on every animation frame.
    val groundState = animateColorAsState(palette.ground, fade, label = "mesh-ground")
    val m0State = animateColorAsState(palette.mesh[0], fade, label = "mesh-0")
    val m1State = animateColorAsState(palette.mesh[1], fade, label = "mesh-1")
    val m2State = animateColorAsState(palette.mesh[2], fade, label = "mesh-2")
    val m3State = animateColorAsState(palette.mesh[3], fade, label = "mesh-3")
    val m4State = animateColorAsState(palette.mesh[4], fade, label = "mesh-4")
    val density = androidx.compose.ui.platform.LocalDensity.current
    val screen = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    // Its own shader: the one that draws the live background is set again at every frame.
    val pictureShader = androidx.compose.runtime.remember(snapshot) {
        if (snapshot != null && android.os.Build.VERSION.SDK_INT >= 33) runCatching { MeshShader() }.getOrNull() else null
    }
    // Takes the glass's picture of the background (see MeshSnapshot). [coloursMove]: the colours are changing, and the picture then keeps the place the
    // drift was at, so that only its colours go: taken at the drift's live place at every step of a change, the glass of the bar and of the mini
    // player had the background start moving again behind them, and stop again when the colours had settled.
    // [announce]: the glass over it is told, and records itself again. Not needed for it to change: what it recorded holds this very layer, and is made
    // again with it on the same frame.
    val takePictureWith = { colours: List<Color>, coloursMove: Boolean, announce: Boolean ->
        val px = screen.value
        if (snapshot != null && pictureShader != null && px.width > 0 && px.height > 0) {
            val t = if (coloursMove && snapshot.lastMs != 0L) snapshot.phase else MeshClock.seconds.floatValue
            snapshot.phase = t
            snapshot.graphicsLayer.record(
                density, androidx.compose.ui.unit.LayoutDirection.Ltr,
                androidx.compose.ui.unit.IntSize(MeshSnapshot.sizeOf(px.width), MeshSnapshot.sizeOf(px.height)),
            ) {
                pictureShader.update(size.width, size.height, t, colours[0], colours[1], colours[2], colours[3], colours[4], colours[5])
                drawRect(pictureShader.brush)
            }
            snapshot.shownColours = colours
            snapshot.lastMs = android.os.SystemClock.uptimeMillis()
            if (announce) {
                snapshot.announcedColours = colours
                snapshot.lastAnnounceMs = snapshot.lastMs
                snapshot.recorded()
            }
        }
    }
    val takePicture = { coloursMove: Boolean ->
        takePictureWith(
            listOf(groundState.value, m0State.value, m1State.value, m2State.value, m3State.value, m4State.value),
            coloursMove,
            true,
        )
    }
    if (fadeMs == 0 && snapshot != null && pictureShader != null) {
        androidx.compose.runtime.SideEffect {
            val targetColours = listOf(palette.ground, palette.mesh[0], palette.mesh[1], palette.mesh[2], palette.mesh[3], palette.mesh[4])
            if (targetColours != snapshot.shownColours && screen.value.width > 0 && screen.value.height > 0) {
                takePictureWith(targetColours, snapshot.shownColours != null, true)
            }
        }
    }
    val takePictureNow by androidx.compose.runtime.rememberUpdatedState(takePicture)
    val pauseDriftNow by androidx.compose.runtime.rememberUpdatedState(pauseDrift)
    val glassWaitsNow by androidx.compose.runtime.rememberUpdatedState(glassWaits)
    if (drifting) {
        androidx.compose.runtime.LaunchedEffect(Unit) {
            var last = 0L
            try {
                while (true) {
                    val touchAgeMs = android.os.SystemClock.uptimeMillis() - AuroraPace.lastTouchAt
                    if (pauseDriftNow() || touchAgeMs < 600L) {
                        // Pause the 70s slow drift during active gestures/swipes/taps so RenderThread stays 100% free for 96Hz UI animations.
                        // Sleep with delay() instead of spinning withFrameNanos at 96 Hz!
                        last = 0L
                        kotlinx.coroutines.delay(50L)
                        continue
                    }
                    // Sleep ~33ms (or ~45ms right after touch) before synchronizing to the next VSYNC so Choreographer
                    // wakes up exactly once per frame (~30 Hz instead of 60–96 Hz) while keeping exact 30 fps drift.
                    val targetIntervalMs = if (touchAgeMs < 1500L) 45L else 33L
                    if (last != 0L) {
                        val elapsedMs = (System.nanoTime() - last) / 1_000_000L
                        val sleepMs = targetIntervalMs - elapsedMs
                        if (sleepMs > 0L) kotlinx.coroutines.delay(sleepMs)
                    }
                    androidx.compose.runtime.withFrameNanos { now ->
                        if (last == 0L) {
                            last = now
                        } else {
                            val elapsed = (now - last) / 1e9f
                            if (elapsed >= 0.016f) {
                                MeshClock.seconds.floatValue = (MeshClock.seconds.floatValue + elapsed.coerceAtMost(0.1f)) % MESH_PERIOD_S
                                last = now
                            }
                        }
                    }
                }
            } finally {
                // Nothing to clean up; drift coroutine cancelled cleanly.
            }
        }
    }
    val shader = androidx.compose.runtime.remember {
        if (android.os.Build.VERSION.SDK_INT >= 33) runCatching { MeshShader() }.getOrNull() else null
    }
    if (snapshot != null && android.os.Build.VERSION.SDK_INT >= 33) {
        androidx.compose.runtime.LaunchedEffect(snapshot) {
            androidx.compose.runtime.snapshotFlow {
                screen.value to listOf(groundState.value, m0State.value, m1State.value, m2State.value, m3State.value, m4State.value)
            }.collectLatest { (px, seen) ->
                if (px.width <= 0 || px.height <= 0 || seen == snapshot.announcedColours) return@collectLatest
                // The colours were changed at once in the middle of a fade, which goes on by itself, out of sight: the glass went back to it.
                if (fadeMsNow == 0) return@collectLatest
                // While the colours change, the drawing of the background takes the picture itself, at each of its frames (below). Here, once they
                // have settled: the picture if the background was not being drawn, and the glass told of it.
                if (fadeMsNow > 0 && snapshot.lastMs != 0L) kotlinx.coroutines.delay(MeshSnapshot.COLOURS_MS)
                if (seen == snapshot.shownColours) {
                    snapshot.announcedColours = seen
                    snapshot.recorded()
                } else {
                    takePictureNow(fadeMsNow > 0 && snapshot.shownColours != null)
                }
            }
        }
    }
    // Drawn a quarter of the screen's size into a layer of its own, then enlarged: the field has no detail to lose, and the
    // shader runs for one pixel in sixteen (at full size it took the GPU 14 ms a frame on this device).
    Box(
        modifier
            .fillMaxSize()
            .clipToBounds()
            .then(
                if (shader == null) {
                    Modifier.drawBehind { drawRect(if (fadeMsNow == 0) palette.ground else groundState.value) }
                } else {
                    Modifier
                },
            )
            .then(
            if (snapshot != null) {
                Modifier
                    .onSizeChanged { screen.value = it }
                    .onGloballyPositioned { snapshot.layerCoordinates = it }
            } else Modifier,
        ),
    ) {
    Box(
        Modifier
            .layout { measurable, constraints ->
                val p = measurable.measure(
                    androidx.compose.ui.unit.Constraints.fixed(
                        ((constraints.maxWidth + MESH_DOWN - 1) / MESH_DOWN).coerceAtLeast(1),
                        ((constraints.maxHeight + MESH_DOWN - 1) / MESH_DOWN).coerceAtLeast(1),
                    ),
                )
                layout(constraints.maxWidth, constraints.maxHeight) { p.place(0, 0) }
            }
            .graphicsLayer {
                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                scaleX = MESH_DOWN.toFloat()
                scaleY = MESH_DOWN.toFloat()
            }
            .drawBehind {
                val snapNow = fadeMsNow == 0
                val g = if (snapNow) palette.ground else groundState.value
                val c0 = if (snapNow) palette.mesh[0] else m0State.value
                val c1 = if (snapNow) palette.mesh[1] else m1State.value
                val c2 = if (snapNow) palette.mesh[2] else m2State.value
                val c3 = if (snapNow) palette.mesh[3] else m3State.value
                val c4 = if (snapNow) palette.mesh[4] else m4State.value
                if (shader != null && android.os.Build.VERSION.SDK_INT >= 33) {
                    // Redrawn on every frame of the drift: the colours go in one by one (unboxed), so a frame allocates nothing.
                    shader.update(size.width, size.height, MeshClock.seconds.floatValue, g, c0, c1, c2, c3, c4)
                    drawRect(shader.brush)
                    // The glass goes through the very same colours on the very same frame: taken apart, every 85 ms, its picture made a change of
                    // song go by in five or six steps on the four recents and the search bar, behind a background that flowed.
                    // While a page opens, or the player or the search travels, every tenth of a second only: each frame then belongs to the trip.
                    // Not on the way back from a page: the mini player kept the page's colour for eight frames after all the rest had left it.
                    val nowMs = android.os.SystemClock.uptimeMillis()
                    if (!snapNow && snapshot != null && snapshot.shownColours != null && !snapshot.shows(g, c0, c1, c2, c3, c4) &&
                        MeshSnapshot.due(
                            nowMs, snapshot.lastMs,
                            travelling = androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { glassWaitsNow() },
                        )
                    ) {
                        val announceNow = (nowMs - snapshot.lastAnnounceMs) >= MeshSnapshot.COLOURS_MS
                        takePictureWith(listOf(g, c0, c1, c2, c3, c4), true, announceNow)
                    }
                } else {
                    // Before Android 13: the five colours as soft pools on the ground, still.
                    val cols = arrayOf(c0, c1, c2, c3, c4)
                    drawRect(g)
                    val w = size.width
                    MeshPoints.forEachIndexed { i, p ->
                        val c = Offset(p[0] * w, p[1] * w)
                        drawCircle(Brush.radialGradient(listOf(cols[i], cols[i].copy(alpha = 0f)), c, p[2] * w * 1.6f), p[2] * w * 1.6f, c)
                    }
                }
            },
    )
    }
}

/** The five points: rest x, rest y (in widths), reach, orbit x, orbit y (in widths), turns in x and y per 70 s (about 3.5 s a turn, each its own), phase. */
private val MeshPoints = listOf(
    floatArrayOf(0.20f, 0.18f, 0.32f, 0.30f, 0.24f, 24f, 28f, 0.0f),
    floatArrayOf(0.84f, 0.36f, 0.30f, 0.26f, 0.30f, 29f, 25f, 1.7f),
    floatArrayOf(0.28f, 0.82f, 0.33f, 0.30f, 0.22f, 26f, 31f, 3.1f),
    floatArrayOf(0.78f, 1.02f, 0.34f, 0.24f, 0.26f, 31f, 26f, 4.4f),
    floatArrayOf(0.52f, 0.58f, 0.28f, 0.34f, 0.28f, 27f, 30f, 5.6f),
)

/** The background of a page as a still picture, for a page that is not in its place (see [PageWindow]): the very one it will be on once it is. */
internal class MeshPicture(private val layer: androidx.compose.ui.graphics.layer.GraphicsLayer) {
    private val shader = if (android.os.Build.VERSION.SDK_INT >= 33) runCatching { MeshShader() }.getOrNull() else null
    private var ground = Color.Black
    /** What the page is on, taken as one colour. */
    val colour: Color get() = ground
    var alpha = 1f
    /** Whose colours it has. */
    var of: AlbumTheme? = null
        private set

    fun take(theme: AlbumTheme, full: androidx.compose.ui.unit.IntSize, scope: androidx.compose.ui.graphics.drawscope.DrawScope) {
        of = theme
        val (g, mesh) = meshColoursOf(theme)
        ground = g
        val shader = shader ?: return
        val size = androidx.compose.ui.unit.IntSize((full.width + MESH_DOWN - 1) / MESH_DOWN, (full.height + MESH_DOWN - 1) / MESH_DOWN)
        layer.compositingStrategy = androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
        layer.record(scope, scope.layoutDirection, size) {
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                shader.update(this.size.width, this.size.height, MeshClock.seconds.floatValue, g, mesh[0], mesh[1], mesh[2], mesh[3], mesh[4])
                drawRect(shader.brush)
            }
        }
    }

    /** Whole again, also where it is already drawn: its layer keeps the last alpha it was given. */
    fun solid() {
        alpha = 1f
        layer.alpha = 1f
    }

    /** Over the whole of a screen, from where the drawing is. */
    fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFull() {
        if (shader == null) {
            drawRect(ground, alpha = alpha)
            return
        }
        layer.alpha = alpha
        withTransform({ scale(MESH_DOWN.toFloat(), MESH_DOWN.toFloat(), Offset.Zero) }) { drawLayer(layer) }
    }
}

@Composable
internal fun rememberMeshPicture(): MeshPicture {
    val layer = androidx.compose.ui.graphics.rememberGraphicsLayer()
    return androidx.compose.runtime.remember(layer) { MeshPicture(layer) }
}

private const val MESH_SHADER = """
uniform float2 RES;
uniform float T;
uniform half4 GROUND;
uniform half4 C[5];
// Precomputed per frame on CPU: (centerX, centerY, invRadiusSquared, unused) — eliminates 15 sin/cos + 5 divisions per pixel.
uniform float4 ORBIT[5];

// Fast sin-free interleaved gradient noise for 8-bit banding dithering (identical grain, much cheaper on Mali-G57).
half hash(float2 p) { return half(fract(52.9829189 * fract(dot(p, float2(0.06711056, 0.00583715))))); }

half4 main(float2 fc) {
    float2 p = fc / RES.x;
    const float TAU = 6.2831853;
    float a = TAU * T / 10.0;
    float b = TAU * T / 7.0;
    // The field is warped twice: its edges ripple and stream rather than ring round discs.
    p += 0.11 * float2(sin(p.y * 2.6 + b), sin(p.x * 2.3 - b + 1.3));
    p += 0.05 * float2(sin(p.y * 4.6 - a * 3.0 + 0.7), cos(p.x * 4.2 + b + 2.1));
    half3 col = GROUND.rgb * half(0.2);
    half sum = half(0.2);
    for (int i = 0; i < 5; i++) {
        float4 o = ORBIT[i];
        float2 d = p - o.xy;
        half k = half(exp(-dot(d, d) * o.z));
        col += C[i].rgb * k;
        sum += k;
    }
    col /= sum;
    // A breath of grain: a dark gradient this smooth would show steps without it.
    col += (hash(fc) - half(0.5)) * half(1.0 / 255.0);
    return half4(col, half(1.0));
}
"""

@androidx.annotation.RequiresApi(33)
private class MeshShader {
    private val shader = android.graphics.RuntimeShader(MESH_SHADER)
    val brush = androidx.compose.ui.graphics.ShaderBrush(shader)
    private val cols = FloatArray(20)
    private val orbits = FloatArray(20)

    fun update(w: Float, h: Float, t: Float, ground: Color, c0: Color, c1: Color, c2: Color, c3: Color, c4: Color) {
        shader.setFloatUniform("RES", w, h)
        val tau = 6.283185307179586
        val u = tau * t / 70.0
        val b = tau * t / 7.0
        for (i in 0 until 5) {
            val p = MeshPoints[i]
            val cx = p[0] + p[3] * kotlin.math.sin(u * p[5] + p[7]).toFloat()
            val cy = p[1] + p[4] * kotlin.math.cos(u * p[6] + p[7] * 1.3).toFloat()
            val r = p[2] * (1.0f + 0.12f * kotlin.math.sin(b * 2.0 + p[7]).toFloat())
            val o = i * 4
            orbits[o] = cx
            orbits[o + 1] = cy
            orbits[o + 2] = 1.0f / (r * r)
            orbits[o + 3] = 0f
        }
        shader.setFloatUniform("ORBIT", orbits)
        shader.setFloatUniform("T", t)
        shader.setFloatUniform("GROUND", ground.red, ground.green, ground.blue, 1f)
        put(0, c0); put(1, c1); put(2, c2); put(3, c3); put(4, c4)
        shader.setFloatUniform("C", cols)
    }

    private fun put(i: Int, c: Color) {
        cols[i * 4] = c.red; cols[i * 4 + 1] = c.green; cols[i * 4 + 2] = c.blue; cols[i * 4 + 3] = 1f
    }
}
