package com.ikko.aura.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.ceil
import kotlin.math.min

/**
 * The glass of iOS 27 over a page of one even colour (an album's): there is nothing behind it to bend, so what makes it glass is its face and its
 * edge. Measured on screenshots of iOS 27's Music app (24 December 2026), in points of a 44 pt button:
 *  - the face is the page's own colour, lifted and more vivid, never a white veil: (53,94,125) comes out (60,113,153), and black 31;
 *  - a light line 1.5 pt deep along the top and the bottom, +27 at its brightest, gone on the sides;
 *  - on the sides instead, a dark line just outside the glass, two thirds of a point wide.
 */
internal object PageGlass {
    /** The height of the button all of this was measured on, in points. */
    const val MEASURED_ON = 44f

    private const val LIFT = 0.1216f
    private const val LIGHT_KEPT = 0.84f
    private const val VIVID = 1.29f

    /** The glass's face over [page]. */
    fun face(page: Color): Color {
        val l = page.red * .2126f + page.green * .7152f + page.blue * .0722f
        fun one(c: Float) = (LIFT + LIGHT_KEPT * l + (c - l) * VIVID).coerceIn(0f, 1f)
        return Color(one(page.red), one(page.green), one(page.blue))
    }

    /**
     * The edge alone, for any glass: at [c] from the centre of a shape of half size [h], x is how far outside it is (px), y the light it adds,
     * z how dark the line of its sides is.
     */
    const val EDGE = """
float3 pageGlassEdge(float2 c, float2 h, float radius, float pt) {
    float2 q = abs(c) - (h - radius);
    float2 o = max(q, float2(0.0));
    float l = length(o);
    float d = l + min(max(q.x, q.y), 0.0) - radius;
    float2 n = l > 0.001 ? o / l : float2(0.0);
    float up = clamp((n.y - 0.34) / 0.56, 0.0, 1.0);
    float line = clamp(1.0 + (d + 0.5) / (1.35 * pt), 0.0, 1.0);
    float soft = clamp(1.0 + d / (5.0 * pt), 0.0, 1.0);
    float dark = clamp(0.67 * pt + 0.5 - d, 0.0, 1.0) * clamp((n.x - 0.5) / 0.4, 0.0, 1.0) * 0.42;
    return float3(d, up * (0.108 * line + 0.022 * soft), dark);
}
"""

    /** A flat fill, or none, under the same edge: for the windows and their buttons ([windowEdge], [windowButton]). */
    const val FILLED = """
uniform float2 size;
uniform float radius;
uniform float pt;
uniform float4 fill;
""" + EDGE + """
half4 main(float2 p) {
    float3 e = pageGlassEdge(p - size * 0.5, size * 0.5, radius, pt);
    float cover = clamp(0.5 - e.x, 0.0, 1.0);
    float3 lit = fill.rgb * fill.a * (1.0 - e.y) + e.y;
    float solid = fill.a * (1.0 - e.y) + e.y;
    return half4(half3(lit * cover), half(solid * cover + (1.0 - cover) * e.z));
}
"""

    /** [body] 0: the dark line of the sides only, to lie under a glass that draws its own face. */
    const val SHADER = """
uniform float2 size;
uniform float radius;
uniform float pt;
uniform float3 face;
uniform float body;
""" + EDGE + """
half4 main(float2 p) {
    float3 e = pageGlassEdge(p - size * 0.5, size * 0.5, radius, pt);
    float cover = clamp(0.5 - e.x, 0.0, 1.0);
    float3 lit = min(face + e.y, float3(1.0));
    return half4(half3(lit * cover * body), half(cover * body + (1.0 - cover) * e.z));
}
"""
}

/** Draws [PageGlass] over [page], with the pool of light of a press ([jelly]). One plain pass: nothing behind it is read, nothing is recorded. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
internal fun Modifier.pageGlass(shape: CornerBasedShape, page: Color, jelly: WispJelly?, light: PressLight): Modifier {
    val shader = remember { RuntimeShader(PageGlass.SHADER) }
    return this.drawWithCache {
        val short = min(size.width, size.height)
        val pt = short / PageGlass.MEASURED_ON
        val face = PageGlass.face(page)
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("radius", min(shape.topStart.toPx(size, this), short / 2f))
        shader.setFloatUniform("pt", pt)
        shader.setFloatUniform("face", face.red, face.green, face.blue)
        shader.setFloatUniform("body", 1f)
        val brush = ShaderBrush(shader)
        // The dark line of the sides lies outside the glass.
        val out = ceil(0.67f * pt + 1f)
        val inside = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
        val poolRadius = (light.radiusDp * density).coerceAtLeast(1f)
        val pool = Brush.radialGradient(listOf(Color.White, Color.Transparent), center = Offset.Zero, radius = poolRadius)
        onDrawBehind {
            drawRect(brush, topLeft = Offset(-out, -out), size = Size(size.width + 2 * out, size.height + 2 * out))
            val glow = jelly?.glow?.value?.coerceIn(0f, 1f) ?: 0f
            if (jelly != null && glow > 0.001f) clipPath(inside) {
                drawRect(Color.White.copy(alpha = light.lift * glow))
                translate(jelly.lightX.value, jelly.lightY.value) {
                    drawCircle(pool, radius = poolRadius, center = Offset.Zero, alpha = light.pool * glow)
                }
            }
        }
    }
}

/** The dark line of [PageGlass] along the sides, under a glass that looks through to a photo ([HeroPhotoBackdrop]) and has the rest of its edge itself. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
internal fun Modifier.pageGlassSides(shape: CornerBasedShape, maxPt: Float = Float.MAX_VALUE): Modifier {
    val shader = remember { RuntimeShader(PageGlass.SHADER) }
    return this.drawWithCache {
        val short = min(size.width, size.height)
        val pt = min(short / PageGlass.MEASURED_ON, maxPt)
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("radius", min(shape.topStart.toPx(size, this), short / 2f))
        shader.setFloatUniform("pt", pt)
        shader.setFloatUniform("face", 0f, 0f, 0f)
        shader.setFloatUniform("body", 0f)
        val brush = ShaderBrush(shader)
        val out = ceil(0.67f * pt + 1f)
        onDrawBehind { drawRect(brush, topLeft = Offset(-out, -out), size = Size(size.width + 2 * out, size.height + 2 * out)) }
    }
}

/** How a press lights the glass: everywhere by [lift], and by [pool] in a pool of [radiusDp] under the finger. */
internal class PressLight(val radiusDp: Float, val lift: Float, val pool: Float)
