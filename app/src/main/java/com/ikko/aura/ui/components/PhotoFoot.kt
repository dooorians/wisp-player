package com.ikko.aura.ui.components

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor

/**
 * How an artist's photo passes into their page. It does not just thin out over it, its lines showing to the last: going down it loses its detail,
 * takes the page's own colour while it keeps its light, and only then goes, so that nothing tells where one ends and the other begins.
 *
 * The lower part is made once from the photo ([picture]: what is left of it there, with how much it covers the sharp one), and costs one image to draw.
 */
internal class PhotoFoot private constructor(private val picture: ImageBitmap, pageColour: Color, nameLight: Float, veiled: Float = VEIL) {
    private val veilTint = pageColour.darker()
    private val nameVeilMax = nameVeilOf(nameLight)

    /** Behind the name, a veil of the page's colour rather than a black one, which left a dirty band where the two met. */
    private val veil by lazy(LazyThreadSafetyMode.NONE) { fade(VEIL_FROM, 0.80f) { veilTint.copy(alpha = veiled * it) } }

    /** Where the photo itself is light behind the name, a little more of it, up to there; a dark photo is left as it is. */
    private val nameVeil by lazy(LazyThreadSafetyMode.NONE) {
        nameVeilMax.takeIf { it > 0f }?.let { most -> fade(NAME_FROM, 0.56f) { veilTint.copy(alpha = most * it) } }
    }

    private val shader: android.graphics.RuntimeShader? =
        if (android.os.Build.VERSION.SDK_INT >= 33) runCatching {
            android.graphics.RuntimeShader(FOOT_SHADER).apply {
                val foot = android.graphics.BitmapShader(picture.asAndroidBitmap(), android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
                foot.filterMode = android.graphics.BitmapShader.FILTER_MODE_LINEAR
                setInputShader("FOOT", foot)
                setFloatUniform("VEIL_RGB", veilTint.red, veilTint.green, veilTint.blue)
                setFloatUniform("VEIL_MAX", veiled)
                setFloatUniform("NAME_MAX", nameVeilMax)
            }
        }.getOrNull() else null
    private val brush = shader?.let(::ShaderBrush)
    private var laidFor = Size.Unspecified

    /** Over the sharp photo, which fills the same box: foot + veil + nameVeil fused into 1 single AGSL pass on API 33+. */
    fun draw(scope: DrawScope) = with(scope) {
        if (shader != null && brush != null && android.os.Build.VERSION.SDK_INT >= 33) {
            if (laidFor != size) {
                shader.setFloatUniform("SCALE", picture.width / size.width, picture.height / size.height)
                shader.setFloatUniform("INV_H", 1f / size.height.coerceAtLeast(1f))
                laidFor = size
            }
            val startY = floor(size.height * (if (nameVeilMax > 0f) NAME_FROM else VEIL_FROM))
            drawRect(brush, topLeft = Offset(0f, startY), size = Size(size.width, (size.height - startY).coerceAtLeast(0f)))
        } else {
            drawImage(picture, dstOffset = IntOffset.Zero, dstSize = IntSize(size.width.toInt(), size.height.toInt()))
            within(VEIL_FROM, 1f) { drawRect(veil) }
            nameVeil?.let { within(NAME_FROM, 1f) { drawRect(it) } }
        }
    }

    /**
     * [image] with its foot and its end in it, for a picture that is always the same (a mix's): one image to draw, and no layer of its own to fade it in.
     */
    private fun bakedInto(image: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888)
        val size = Size(image.width.toFloat(), image.height.toFloat())
        androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(
            androidx.compose.ui.unit.Density(1f), androidx.compose.ui.unit.LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(out.asImageBitmap()), size,
        ) {
            drawImage(image.asImageBitmap())
            drawImage(picture, dstSize = IntSize(image.width, image.height))
            drawRect(veil)
            drawRect(mask, blendMode = BlendMode.DstIn)
        }
        return out
    }

    companion object {
        /** A mix's picture melting into its [page]: drawn whole, and dark enough by itself to need little of a veil. */
        fun bake(image: Bitmap, page: AlbumTheme): Bitmap? = runCatching {
            val rows = (WIDTH * image.height / image.width.toFloat()).toInt().coerceAtLeast(1)
            val colour = pageColour(page)
            PhotoFoot(footOf(small(image, rows), rows, 1f, colour), colour, 0f, veiled = 0.22f).bakedInto(image)
        }.getOrNull()

        /** The height of the photo's box on the page for a width of 1: the part of the photo it shows, from its middle. */
        const val SHOWN = 0.844f

        const val WIDTH = 72
        const val HEIGHT = 61
        private const val VEIL = 0.46f

        // Where each of the things laid over the photo starts, or ends, in parts of its height.
        private const val COVER_FROM = 0.62f
        private const val VEIL_FROM = 0.36f
        private const val NAME_FROM = 0.30f
        private const val SHADE_TO = 0.22f
        private const val END_FROM = 0.70f

        /** The first row of [picture] with something in it is reached from the middle of the one before: a row higher than [COVER_FROM], all told. */
        private const val FOOT_FROM = COVER_FROM - 1.5f / HEIGHT

        /** How much of the page's hue the photo takes at its foot. */
        private const val TINT = 0.75

        private val top = Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.22f), SHADE_TO to Color.Transparent)
        private val mask = fade(END_FROM, 1f) { Color.Black.copy(alpha = 1f - it) }

        /** The photo's end, the same whether its colours are in or not: a little shade under the clock, then the photo goes. */
        fun finish(scope: DrawScope) = with(scope) {
            within(0f, SHADE_TO) { drawRect(top) }
            within(END_FROM, 1f) { drawRect(mask, blendMode = BlendMode.DstIn) }
        }

        /**
         * [draw] kept to the rows where it changes something, [from] to [to] of the height; the gradients stay those of the whole box. Each of these is
         * nothing at all elsewhere, but laid over the whole photo they were half of the 28 ms its first frame took the GPU, as the page set off.
         */
        private inline fun DrawScope.within(from: Float, to: Float, draw: DrawScope.() -> Unit) =
            clipRect(top = floor(size.height * from), bottom = ceil(size.height * to)) { draw() }

        /** From 0 at [from] to 1 at [to] without a corner at either end: a straight gradient shows a line where it starts. */
        fun ease(from: Float, to: Float, at: Float): Float {
            val t = ((at - from) / (to - from)).coerceIn(0f, 1f)
            return t * t * t * (t * (6f * t - 15f) + 10f)
        }

        private fun fade(from: Float, to: Float, colour: (Float) -> Color): Brush = Brush.verticalGradient(
            colorStops = Array(17) { i -> val at = from + (to - from) * i / 16f; at to colour(ease(from, to, at)) },
        )

        private fun Color.darker() = Color(red * 0.8f, green * 0.8f, blue * 0.8f)

        /** The page's colour about where the photo ends. */
        fun pageColour(page: AlbumTheme): Color {
            val (_, mesh) = meshColoursOf(page)
            val n = mesh.size
            val mean = Color(mesh.sumOf { it.red.toDouble() }.toFloat() / n, mesh.sumOf { it.green.toDouble() }.toFloat() / n, mesh.sumOf { it.blue.toDouble() }.toFloat() / n)
            return lerp(mean, page.deep, 0.4f)
        }

        /** How light (0 to 1) the photo is behind the artist's name. */
        fun nameLight(px: IntArray): Float {
            var sum = 0.0
            var n = 0
            for (y in rowOf(0.48f)..rowOf(0.66f)) for (x in WIDTH / 5 until WIDTH - WIDTH / 5) {
                val p = px[y * WIDTH + x]
                sum += luma((p shr 16 and 255) / 255.0, (p shr 8 and 255) / 255.0, (p and 255) / 255.0)
                n++
            }
            return (sum / n).toFloat()
        }

        fun nameVeilOf(light: Float): Float = 0.42f * ((light - 0.32f) / 0.28f).coerceIn(0f, 1f)

        /** The row of the square photo that is [at] of its height on the page. */
        private fun rowOf(at: Float) = (WIDTH * ((1 - SHOWN) / 2 + SHOWN * at)).toInt()

        fun of(photo: Bitmap, page: AlbumTheme): PhotoFoot? = runCatching {
            val colour = pageColour(page)
            val px = small(photo, WIDTH)
            PhotoFoot(footOf(px, HEIGHT, SHOWN, colour), colour, nameLight(px))
        }.getOrNull()

        /** [photo], [WIDTH] by [rows] pixels. */
        private fun small(photo: Bitmap, rows: Int): IntArray {
            val small = Bitmap.createScaledBitmap(photo, WIDTH, rows, true)
            val px = IntArray(WIDTH * rows)
            small.getPixels(px, 0, WIDTH, 0, 0, WIDTH, rows)
            if (small !== photo) small.recycle()
            return px
        }

        private fun footOf(px: IntArray, height: Int, shown: Float, colour: Color): ImageBitmap {
            val made = pixels(px, colour.red.toDouble(), colour.green.toDouble(), colour.blue.toDouble(), height, shown)
            // Sixteen bits a channel: in eight, dark shades this close to each other are a few flat steps, which the enlarging turned into blotches.
            val halves = java.nio.ShortBuffer.allocate(made.size)
            for (v in made) halves.put(android.util.Half.toHalf(v))
            halves.rewind()
            return Bitmap.createBitmap(WIDTH, height, Bitmap.Config.RGBA_F16).apply {
                copyPixelsFromBuffer(halves)
                prepareToDraw()
            }.asImageBitmap()
        }

        private fun luma(r: Double, g: Double, b: Double) = 0.2126 * r + 0.7152 * g + 0.0722 * b

        /** What a place [at] (in pixels) takes from each of [WIDTH] pixels when it is blurred by [sigma]; the edges go on past the photo. */
        private fun blurAt(at: Double, sigma: Double, length: Int = WIDTH) = DoubleArray(length).also { row ->
            var sum = 0.0
            for (i in -length / 2 until length + length / 2) {
                val k = exp(-(at - i) * (at - i) / (2 * sigma * sigma))
                row[i.coerceIn(0, length - 1)] += k
                sum += k
            }
            for (i in row.indices) row[i] /= sum
        }

        /**
         * [blurAt] of every place of a line, 0 to [WIDTH] - 1, one row each. What a pixel gives only depends on how far it is: worked out once per
         * distance, and not again for each of the line's places (seventy times as many exponentials, a third of a second for a photo on the iKKO,
         * while the artist's page was opening). The same numbers in the same order: the same picture, to the bit.
         */
        private fun blursAcross(sigma: Double): Array<DoubleArray> {
            val half = WIDTH / 2
            val far = WIDTH + half
            val given = DoubleArray(far + half + 1)
            for (d in given.indices) given[d] = exp(-d.toDouble() * d.toDouble() / (2 * sigma * sigma))
            return Array(WIDTH) { at ->
                val row = DoubleArray(WIDTH)
                var sum = 0.0
                for (i in -half until far) {
                    val k = given[if (at > i) at - i else i - at]
                    row[i.coerceIn(0, WIDTH - 1)] += k
                    sum += k
                }
                for (i in row.indices) row[i] /= sum
                row
            }
        }

        /** The foot ([WIDTH] by [HEIGHT]; red, green, blue already multiplied by their cover, then the cover) of a photo [WIDTH] pixels wide, of whose height [shown] is on the page. */
        fun pixels(px: IntArray, pageRed: Double, pageGreen: Double, pageBlue: Double, height: Int = HEIGHT, shown: Float = SHOWN): FloatArray {
            val rows = px.size / WIDTH
            val page = doubleArrayOf(pageRed, pageGreen, pageBlue)
            val pageLight = maxOf(luma(pageRed, pageGreen, pageBlue), 0.004)
            val out = FloatArray(WIDTH * height * 4)
            val row = Array(3) { DoubleArray(WIDTH) }
            for (y in 0 until height) {
                val at = (y + 0.5f) / height
                val cover = ease(COVER_FROM, 0.88f, at)
                if (cover <= 0f) continue
                // The lower, the softer. Down first, then across, each line with its own blur.
                val sigma = WIDTH * (0.012 + 0.043 * ease(0.68f, 0.98f, at))
                val down = blurAt(rows * ((1 - shown) / 2 + shown * at) - 0.5, sigma, rows)
                for (x in 0 until WIDTH) {
                    var r = 0.0
                    var g = 0.0
                    var b = 0.0
                    for (i in 0 until rows) {
                        val k = down[i]
                        if (k < 1e-6) continue
                        val p = px[i * WIDTH + x]
                        r += k * (p shr 16 and 255)
                        g += k * (p shr 8 and 255)
                        b += k * (p and 255)
                    }
                    row[0][x] = r / 255
                    row[1][x] = g / 255
                    row[2][x] = b / 255
                }
                val tint = TINT * ease(0.62f, 0.95f, at)
                val blurs = blursAcross(sigma)
                for (x in 0 until WIDTH) {
                    val across = blurs[x]
                    val c = DoubleArray(3) { k -> var v = 0.0; for (i in 0 until WIDTH) v += across[i] * row[k][i]; v }
                    val light = luma(c[0], c[1], c[2]) / pageLight
                    val o = (y * WIDTH + x) * 4
                    for (k in 0..2) {
                        val tinted = (page[k] * light).coerceAtMost(1.0)
                        out[o + k] = ((c[k] + (tinted - c[k]) * tint) * cover).toFloat()
                    }
                    out[o + 3] = cover
                }
            }
            return out
        }
    }
}

private const val FOOT_SHADER = """
uniform shader FOOT;
uniform float2 SCALE;
uniform float INV_H;
uniform half3 VEIL_RGB;
uniform float VEIL_MAX;
uniform float NAME_MAX;

float smoother(float a, float b, float x) {
    float t = clamp((x - a) / (b - a), 0.0, 1.0);
    return t * t * t * (t * (6.0 * t - 15.0) + 10.0);
}

half4 main(float2 p) {
    float at = p.y * INV_H;
    half4 c = half4(0.0);
    if (at >= 0.595) {
        c = FOOT.eval(p * SCALE);
        // Half a step of grain at each pixel of the screen: between two dark shades it shows no edge, and is too fine to be seen itself.
        float n = fract(52.9829189 * fract(dot(floor(p), float2(0.06711056, 0.00583715))));
        c.rgb = clamp(c.rgb + half((n - 0.5) / 255.0) * c.a, half3(0.0), half3(c.a));
    }
    if (at >= 0.36) {
        half av = half(VEIL_MAX * smoother(0.36, 0.80, at));
        c = half4(VEIL_RGB * av, av) + c * (half(1.0) - av);
    }
    if (NAME_MAX > 0.0 && at >= 0.30) {
        half an = half(NAME_MAX * smoother(0.30, 0.56, at));
        c = half4(VEIL_RGB * an, an) + c * (half(1.0) - an);
    }
    return c;
}
"""
