package com.ikko.aura.ui.components

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.lerp
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import com.ikko.aura.data.coverKey
import com.ikko.aura.data.model.Track
import com.ikko.aura.ui.theme.Hct
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * The colours an album page is built from, read off the cover: nothing here is the picture itself,
 * only what it is made of.
 *
 * [accent] is the record's colour at a strength that works on a button and behind white text;
 * [solid] is the deep, flat colour the page rests on; [glows] are the two or three hues the top of
 * the page is lit with.
 */
@Immutable
class AlbumTheme(
    val accent: Color,
    val accentSoft: Color,
    val onAccent: Color,
    val solid: Color,
    val glows: List<Color>,
    /** Per-album jitter for where the pools of light sit, so similar palettes are lit differently. */
    val seed: Int = 0,
    /** The cover itself, for the backgrounds that are made from it. Null for the neutral theme. */
    val art: Bitmap? = null,
    /** The hue, in degrees, the cover has as a whole — what the library's accent is made from; null for a grey cover. */
    val hue: Float? = null,
    /** Raw un-dimmed palette swatches from the cover, in population order, so text ink & controls read true cover hues and chromas. */
    val sourceSwatches: List<Color> = emptyList(),
    /** True when the cover as a whole is pure grey, black or white without even a subtle tint. */
    val isAchromatic: Boolean = false,
    /** The cover's own colour for the background, of Home and the Library as of its own page (see [CoverPools]); null when no cover has been read. */
    val pools: CoverPools? = null,
) {
    /** The background's ground and its five colours, worked out once (see [meshColoursOf]). */
    internal val mesh: Pair<Color, List<Color>> by lazy { meshOf(this) }

    /** What an album's page goes down to: the background's own colour. */
    val deep: Color by lazy { pools?.let(::poolFoot) ?: solid }

    /** On an artist's page, the foot of their photo, melting into the page (see [PhotoFoot]). Made once, away from the screen's thread. */
    internal val photoFoot: PhotoFoot? by lazy { art?.let { PhotoFoot.of(it, this) } }

    fun withArt(seed: Int, art: Bitmap) = AlbumTheme(accent, accentSoft, onAccent, solid, glows, seed, art, hue, sourceSwatches, isAchromatic, pools)

    /**
     * Whether this theme lights the background exactly as [other] does. Every track change builds a new theme object,
     * and the aurora is made from the cover and the seed alone: the same cover (the cache hands back the one bitmap
     * for an album) and seed mean the same picture, whatever the object.
     */
    fun sameLook(other: AlbumTheme?): Boolean =
        this === other || (other != null && sameLook(art, seed, other.art, other.seed))

    companion object {
        /** Before the cover has been read, and for a cover with no colour to speak of. */
        /**
         * The look of the app when nothing has been played (a fresh install, a profile that was reset): the app's own indigo, lit as a cover
         * is. The neutral theme is for a cover that has no colour; no cover at all is not the same thing, and left the background grey.
         */
        val Default = AlbumTheme(
            accent = Color(0xFF8F9BFF),
            accentSoft = Color(0xFFC4CBFF),
            onAccent = Color(0xFF0B0C1F),
            solid = Color(0xFF12143A),
            glows = listOf(Color(0xFF3A40B0), Color(0xFF6B3FB0)),
            hue = 234f,
            pools = CoverPools(Color(0xFF3A40B0)),
        )

        val Neutral = AlbumTheme(
            accent = Color(0xFFE6E6E6),
            accentSoft = Color(0xFFF3F3F3),
            onAccent = Color(0xFF0E0E0E),
            solid = Color(0xFF0E0E0E),
            glows = listOf(Color(0xFF363636), Color(0xFF242424)),
            isAchromatic = true,
        )
    }
}

/**
 * A colour taken to another light with its hue kept, worked out without rounding (in Oklab). [Hct]'s search goes through 8 bit colours, whose steps
 * are wider than its tolerance in the dark: it missed colours that exist there and gave a grey in their place.
 */
internal object DeepColour {
    /** [colour]'s hue at [tone] with this [chroma] (of Oklab), or as much of it as the screen can show there. A colour with no hue stays grey. */
    fun withChroma(colour: Color, chroma: Double, tone: Double): Color {
        val (a, e) = opponents(colour)
        val own = Math.hypot(a, e)
        return if (own < 1e-3) solve(0.0, 0.0, tone) else solve(a / own * chroma, e / own * chroma, tone)
    }

    /** The two colour coordinates of [colour] in Oklab. */
    private fun opponents(colour: Color): Pair<Double, Double> {
        val r = linear(colour.red); val g = linear(colour.green); val b = linear(colour.blue)
        val l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
        val m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
        val s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
        return (1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s) to (0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s)
    }

    private fun solve(a: Double, e: Double, tone: Double): Color {
        val y = if (tone > 8.0) ((tone + 16.0) / 116.0).pow(3) else tone / 903.3
        var low = 0.0
        var high = 1.0
        var found = at(a, e, y)
        if (!shown(found)) {
            found = at(0.0, 0.0, y)
            repeat(16) {
                val mid = (low + high) / 2
                val tried = at(a * mid, e * mid, y)
                if (shown(tried)) { low = mid; found = tried } else high = mid
            }
        }
        return Color(encoded(found[0]), encoded(found[1]), encoded(found[2]))
    }

    /** The linear red, green and blue of the colour ([a], [b]) in Oklab whose luminance is [y]. */
    private fun at(a: Double, b: Double, y: Double): DoubleArray {
        var low = 0.0
        var high = 1.0
        var rgb = DoubleArray(3)
        repeat(24) {
            val light = (low + high) / 2
            val l = (light + 0.3963377774 * a + 0.2158037573 * b).pow(3)
            val m = (light - 0.1055613458 * a - 0.0638541728 * b).pow(3)
            val s = (light - 0.0894841775 * a - 1.2914855480 * b).pow(3)
            rgb = doubleArrayOf(
                4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
                -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
                -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s,
            )
            if (0.2126 * rgb[0] + 0.7152 * rgb[1] + 0.0722 * rgb[2] < y) low = light else high = light
        }
        return rgb
    }

    private fun shown(rgb: DoubleArray) = rgb.all { it > -0.0003 && it < 1.0003 }
    private fun linear(v: Float): Double = v.toDouble().let { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
    private fun encoded(v: Double): Float =
        v.coerceIn(0.0, 1.0).let { if (it <= 0.0031308) it * 12.92 else 1.055 * it.pow(1 / 2.4) - 0.055 }.toFloat().coerceIn(0f, 1f)
}

private const val THEME_SIZE_PX = 192

/**
 * How bright the resting colour is, by perceived brightness rather than HSL lightness. At equal HSL
 * lightness a green-yellow is far brighter than a blue, and the page's floor came out visibly lifted
 * on some records and sunk on others; holding the luma fixed makes them one depth.
 */
private const val SOLID_LUMA = 0.118f

/**
 * Loaded at the size the player already decodes covers at, under the same key, so opening an album
 * whose track is playing costs a cache hit rather than a decode.
 */
suspend fun buildAlbumTheme(context: Context, track: Track): AlbumTheme =
    withContext(Dispatchers.Default) {
        val bitmap = AlbumArtCache.load(context, track.artworkUri, THEME_SIZE_PX, track.coverKey())
        bitmap?.let { TrackThemes.of(it, track.albumId.hashCode()) } ?: AlbumTheme.Neutral
    }

/** [buildAlbumTheme]'s answer when it has been worked out already: a page opened again has its colours on its first frame. */
internal fun peekAlbumTheme(track: Track): AlbumTheme? = TrackThemes.peek(AlbumArtCache.peek(track.coverKey(), THEME_SIZE_PX))

/** The theme of an already-decoded cover; the player view model reads it off the bitmap it has. */
fun albumThemeFromBitmap(bitmap: Bitmap, seed: Int): AlbumTheme = themeOf(bitmap, bitmap, seed, photo = false)

/**
 * The theme of an artist's photo. A photo is read otherwise than a sleeve: what the page shows of it, its lower half most (that is what the page's
 * colours meet), and the skin of whoever is on it counts little beside their clothes and what is behind them: a face made every page rust.
 */
fun artistThemeFromPhoto(photo: Bitmap, seed: Int): AlbumTheme {
    val seen = runCatching { asMetByThePage(photo) }.getOrNull() ?: return themeOf(photo, photo, seed, photo = true)
    return themeOf(seen, photo, seed, photo = true).also { seen.recycle() }
}

/** The part of a photo that is on show, with its lower half twice more. */
private fun asMetByThePage(photo: Bitmap): Bitmap {
    val w = photo.width
    val h = photo.height
    val rows = listOf(0.10f to 0.90f, 0.55f to 0.90f, 0.55f to 0.90f).map { (a, b) -> (h * a).toInt() to (h * b).toInt() }
    val out = Bitmap.createBitmap(w, rows.sumOf { it.second - it.first }, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(out)
    val source = if (photo.config == Bitmap.Config.HARDWARE) photo.copy(Bitmap.Config.ARGB_8888, false) else photo
    var y = 0
    for ((a, b) in rows) {
        canvas.drawBitmap(source, android.graphics.Rect(0, a, w, b), android.graphics.Rect(0, y, w, y + b - a), null)
        y += b - a
    }
    if (source !== photo) source.recycle()
    return out
}

/** How much a colour of a photo counts, 1 unless it is that of a skin (0.15): a warm hue, neither strong nor very dark. */
internal fun photoWeight(c: Hct): Double {
    val hue = 1.0 - ((hctHueGap(c.hue, 50.0) - 17.0) / 10.0).coerceIn(0.0, 1.0)
    val soft = 1.0 - ((c.chroma - 44.0) / 10.0).coerceIn(0.0, 1.0)
    val light = ((c.tone - 22.0) / 10.0).coerceIn(0.0, 1.0)
    return 1.0 - 0.85 * hue * soft * light
}

/** The second colour of a photo, away from its [primaryHue], when it is a real part of it; else a neighbour of the first. */
private fun photoGlows(accent: Color, primaryHue: Double, vivid: List<Triple<Color, Hct, Int>>): List<Color> {
    fun weight(s: Triple<Color, Hct, Int>) = s.third * s.second.chroma
    val away = vivid.filter { hctHueGap(it.second.hue, primaryHue) > 38.0 }
    val group = away.map { s -> away.filter { hctHueGap(it.second.hue, s.second.hue) <= 25.0 } }.maxByOrNull { g -> g.sumOf(::weight) }
    val second = group?.takeIf { g -> g.sumOf(::weight) >= 0.28 * vivid.sumOf(::weight) }?.maxByOrNull(::weight)?.first
    return listOf(accent, second ?: Hct.color(primaryHue + 12.0, 50.0, 62.0), Hct.color(primaryHue - 12.0, 40.0, 62.0))
}

/**
 * This picture where its pixels can be read: itself, or a copy when it is in graphics memory (what ImageDecoder gives unless told otherwise), which
 * Palette and getPixels refuse by throwing.
 */
internal fun Bitmap.readable(): Bitmap =
    if (config == Bitmap.Config.HARDWARE) copy(Bitmap.Config.ARGB_8888, false) ?: this else this

private fun themeOf(picture: Bitmap, drawn: Bitmap, seed: Int, photo: Boolean): AlbumTheme {
    val bitmap = picture.readable()
    val art = if (drawn === picture) bitmap else drawn.readable()
    val palette = Palette.from(bitmap).maximumColorCount(16).resizeBitmapArea(96 * 96).generate()
    val swatchHcts = palette.swatches.map { sw ->
        val c = Color(sw.rgb)
        val hct = Hct.of(c)
        Triple(c, hct, if (photo) (sw.population * photoWeight(hct)).toInt().coerceAtLeast(1) else sw.population)
    }

    val totalPop = palette.swatches.sumOf { it.population }.coerceAtLeast(1)
    // Meaningful chromatic swatches: ignores tiny 1-2 RGB step JPEG noise on pure black/white sleeves.
    val vividSwatches = swatchHcts.filter { (_, hct, _) -> hct.chroma >= 20.0 }
        .takeIf { !photo || it.sumOf { s -> s.third } >= 0.012 * totalPop }.orEmpty()
    val tintedSwatches = swatchHcts.filter { (_, hct, _) -> hct.chroma >= 7.0 }
    val stats = coverPixelStats(bitmap, computeTint = vividSwatches.isEmpty())
    val vividShare = vividSwatches.sumOf { it.third }.toFloat() / totalPop

    // 1. Pure grey / white / black covers without meaningful chromatic or tinted pixels.
    if (vividSwatches.isEmpty() && tintedSwatches.isEmpty() && stats.tintChroma < 6.0) {
        return neutralFor(palette, stats.meanLuma).withArt(seed, art)
    }
    val pools = coverPoolsOf(swatchHcts, totalPop)

    // 2. Subtle monochrome (cream white, cool slate/platinum grey, warm sepia/taupe) with no vivid accent.
    if (vividSwatches.isEmpty()) {
        val raw = tintedSwatches.sortedByDescending { it.third }.map { it.first }
            .ifEmpty { listOfNotNull(stats.tintSample) }
        val tintHue = stats.tintHue ?: tintedSwatches.maxByOrNull { it.third * it.second.chroma }?.second?.hue?.toFloat()
            ?: return neutralFor(palette, stats.meanLuma).withArt(seed, art)
        val tintChroma = maxOf(stats.tintChroma, tintedSwatches.maxOfOrNull { it.second.chroma } ?: 0.0)
            .coerceIn(6.0, 20.0)
        // Restraint: warm cream / cool silver keeps subtle charcoal ground & softly tinted controls, never loud neon.
        val accentHct = Hct.color(tintHue.toDouble(), (tintChroma * 1.4).coerceIn(10.0, 28.0), 82.0)
        val baseSolid = Hct.color(tintHue.toDouble(), (tintChroma * 0.45).coerceIn(3.0, 10.0), 10.0)
        val baseGlow = Hct.color(tintHue.toDouble(), (tintChroma * 0.65).coerceIn(4.0, 14.0), (24.0 + stats.meanLuma * 12.0).coerceIn(22.0, 36.0))
        val secondGlow = Hct.color(tintHue.toDouble(), (tintChroma * 0.45).coerceIn(3.0, 10.0), 17.0)
        return AlbumTheme(
            accent = accentHct,
            accentSoft = lerp(accentHct, Color.White, 0.55f),
            onAccent = if (accentHct.luminance() > 0.34f) Color(0xFF0E0E0E) else Color.White,
            solid = atLuma(baseSolid, SOLID_LUMA),
            glows = listOf(baseGlow, secondGlow),
            hue = tintHue,
            sourceSwatches = raw,
            isAchromatic = false,
            pools = pools,
        ).withArt(seed, art)
    }

    // 3. Colored cover (or black/white minimalist cover with a crisp vivid graphic accent).
    // Cluster chromatic swatches by HCT hue so opposite colors (e.g. blue + orange) don't average into mud.
    val primaryHue = dominantHctHue(vividSwatches)
    val primaryCluster = vividSwatches.filter { (_, hct, _) -> hctHueGap(hct.hue, primaryHue) <= 38.0 }
    val representative = primaryCluster.maxByOrNull { (_, hct, pop) -> pop * hct.chroma }
        ?: vividSwatches.maxBy { (_, hct, pop) -> pop * hct.chroma }
    val primaryColor = representative.first
    val primaryHct = representative.second

    // If color only lives on a small detail (< 18% of a mostly black/white sleeve), restrain ground saturation
    // so the page stays faithful to the dark/white cover while buttons and text ink carry the crisp accent.
    val groundChromaScale = if (vividShare < 0.18f) (0.28 + vividShare * 2.5).coerceIn(0.28, 0.72) else 1.0
    val accent = Hct.color(primaryHue, primaryHct.chroma.coerceIn(36.0, 68.0), 62.0)
    val solidTone = (11.0 + (stats.meanLuma * 3.0)).coerceIn(9.0, 14.0)
    val solid = Hct.color(primaryHue, (primaryHct.chroma * 0.38 * groundChromaScale).coerceIn(8.0, 28.0), solidTone)

    val rawGlowColors = if (photo) photoGlows(accent, primaryHue, vividSwatches) else distinctGlows(palette, primaryColor)
    val glows = rawGlowColors.map { c ->
        if (vividShare < 0.18f) lerp(Color(0xFF28282A), atmosphereTone(c), 0.55f) else atmosphereTone(c)
    }
    val rawSwatches = (listOf(primaryColor) + vividSwatches.sortedByDescending { it.third }.map { it.first } + rawGlowColors)
        .distinct()
        .take(6)

    return AlbumTheme(
        accent = accent,
        accentSoft = lerp(accent, Color.White, 0.68f),
        onAccent = if (accent.luminance() > 0.34f) Color(0xFF0E0E0E) else Color.White,
        solid = solid,
        glows = glows,
        hue = primaryHue.toFloat(),
        sourceSwatches = rawSwatches,
        isAchromatic = false,
        // A photo's colour has been chosen with care above (its clothes and its walls, not the skin): the page takes that one.
        pools = if (photo) CoverPools(primaryColor, pools.onBlack) else pools,
    ).withArt(seed, art)
}

private object AlbumThemeNative {
    val available: Boolean = runCatching { System.loadLibrary("aura_frost") }.isSuccess
    val scratch576: ThreadLocal<IntArray> = object : ThreadLocal<IntArray>() {
        override fun initialValue(): IntArray = IntArray(24 * 24)
    }

    @JvmStatic
    external fun nativeDownsample24(bitmap: Bitmap, out576: IntArray): Boolean
}

private class CoverStats(val meanLuma: Float, val tintHue: Float?, val tintChroma: Double, val tintSample: Color?)

private fun coverPixelStats(art: Bitmap, computeTint: Boolean = true): CoverStats {
    val pixels = AlbumThemeNative.scratch576.get()!!
    val usedNative = AlbumThemeNative.available && AlbumThemeNative.nativeDownsample24(art, pixels)
    if (!usedNative) {
        val small = if (art.width == 24 && art.height == 24) art else Bitmap.createScaledBitmap(art, 24, 24, true)
        small.getPixels(pixels, 0, 24, 0, 0, 24, 24)
        if (small !== art) small.recycle()
    }
    var lumaSum = 0.0
    if (!computeTint) {
        for (px in pixels) {
            val cr = (px ushr 16) and 0xFF
            val cg = (px ushr 8) and 0xFF
            val cb = px and 0xFF
            lumaSum += (0.2126 * cr + 0.7152 * cg + 0.0722 * cb) / 255.0
        }
        return CoverStats((lumaSum / pixels.size).toFloat().coerceIn(0f, 1f), null, 0.0, null)
    }
    var x = 0.0; var y = 0.0; var tintWeight = 0.0
    var rSum = 0.0; var gSum = 0.0; var bSum = 0.0
    for (px in pixels) {
        val cr = (px ushr 16) and 0xFF
        val cg = (px ushr 8) and 0xFF
        val cb = px and 0xFF
        lumaSum += (0.2126 * cr + 0.7152 * cg + 0.0722 * cb) / 255.0
        val maxC = maxOf(cr, cg, cb)
        val minC = minOf(cr, cg, cb)
        val diff = maxC - minC
        // Ignore ultra-dark near-black pixels (where 2-bit JPEG noise creates fake high HSL saturation).
        if (maxC >= 26 && diff >= 4) {
            val c = Color(px)
            val h = Hct.of(c)
            if (h.chroma >= 3.5) {
                val rad = h.hue * (PI / 180.0)
                val w = h.chroma
                x += cos(rad) * w
                y += sin(rad) * w
                rSum += cr * w; gSum += cg * w; bSum += cb * w
                tintWeight += w
            }
        }
    }
    val meanLuma = (lumaSum / pixels.size).toFloat().coerceIn(0f, 1f)
    if (tintWeight <= 0.0) return CoverStats(meanLuma, null, 0.0, null)
    val sample = Color((rSum / tintWeight).toInt(), (gSum / tintWeight).toInt(), (bSum / tintWeight).toInt())
    val sampleHct = Hct.of(sample)
    val hue = ((atan2(y, x) * 180.0 / PI) + 360.0) % 360.0
    return CoverStats(meanLuma, hue.toFloat(), sampleHct.chroma, sample)
}

private fun dominantHctHue(swatches: List<Triple<Color, Hct, Int>>): Double {
    // 18 hue bins (20° each) weighted by population * chroma^1.3 so clean major color clusters win without muddying opposites.
    val bins = DoubleArray(18)
    for ((_, hct, pop) in swatches) {
        val idx = (((hct.hue % 360.0) + 360.0) % 360.0 / 20.0).toInt().coerceIn(0, 17)
        bins[idx] += pop.toDouble() * hct.chroma.coerceAtLeast(1.0).pow(1.3)
    }
    var bestBin = 0
    var bestScore = -1.0
    for (i in bins.indices) {
        val prev = bins[(i + 17) % 18]
        val next = bins[(i + 1) % 18]
        val smoothed = bins[i] + 0.45 * (prev + next)
        if (smoothed > bestScore) {
            bestScore = smoothed
            bestBin = i
        }
    }
    val centerHue = bestBin * 20.0 + 10.0
    var x = 0.0; var y = 0.0; var wSum = 0.0
    for ((_, hct, pop) in swatches) {
        if (hctHueGap(hct.hue, centerHue) <= 32.0) {
            val rad = hct.hue * (PI / 180.0)
            val w = pop.toDouble() * hct.chroma
            x += cos(rad) * w; y += sin(rad) * w; wSum += w
        }
    }
    if (wSum <= 0.0) return centerHue
    return ((atan2(y, x) * 180.0 / PI) + 360.0) % 360.0
}

private fun hctHueGap(a: Double, b: Double): Double =
    abs(a - b).let { if (it > 180.0) 360.0 - it else it }

/**
 * The hues the background is lit with: the accent first, then up to four more — whichever other
 * swatches sit furthest from what has been picked already around the colour wheel. Three shades of one blue would
 * light the page as one flat wash; a blue, the warm skin tone beside it and a deep violet light it
 * as a place.
 */
private fun distinctGlows(palette: Palette, accent: Color): List<Color> {
    val candidates = listOfNotNull(
        palette.lightVibrantSwatch, palette.darkVibrantSwatch, palette.lightMutedSwatch,
        palette.mutedSwatch, palette.darkMutedSwatch, palette.dominantSwatch,
    ).map { Color(it.rgb) }
    val hues = { c: Color ->
        FloatArray(3).also { ColorUtils.colorToHSL(c.toArgb(), it) }
    }
    val picked = mutableListOf(accent)
    val remaining = candidates.filter { hues(it)[1] > 0.18f }.toMutableList()
    while (picked.size < 5 && remaining.isNotEmpty()) {
        val next = remaining.maxBy { c ->
            picked.minOf { p ->
                val d = kotlin.math.abs(hues(c)[0] - hues(p)[0])
                minOf(d, 360f - d)
            }
        }
        picked += next
        remaining -= next
    }
    return picked
}

private fun atLuma(colour: Color, target: Float): Color {
    val luma = 0.2126f * colour.red + 0.7152f * colour.green + 0.0722f * colour.blue
    if (luma <= 0f) return colour
    val k = target / luma
    return Color((colour.red * k).coerceIn(0f, 1f), (colour.green * k).coerceIn(0f, 1f), (colour.blue * k).coerceIn(0f, 1f))
}

/**
 * A hue as the page's light wants it: the colour of the record, but greyed and taken to a mid-tone.
 * The saturated accent is for buttons; spread across the whole top of the page it is garish, and the
 * page carries white type, so nothing that lights it may be brighter than a mid-tone either.
 */
private fun atmosphereTone(colour: Color): Color {
    val hsl = FloatArray(3).also { ColorUtils.colorToHSL(colour.toArgb(), it) }
    hsl[1] = (hsl[1] * 0.50f).coerceIn(0.18f, 0.46f)
    hsl[2] = hsl[2].coerceIn(0.34f, 0.44f)
    return Color(ColorUtils.HSLToColor(hsl))
}

/** A black-and-white / grey / white cover gets a pure neutral page, scaled gently to its brightness without fake hue tint. */
private fun neutralFor(palette: Palette, meanLuma: Float = 0.35f): AlbumTheme {
    // Every one of them rests on black, a hair lighter for a white paper sleeve: a charcoal read as grey
    // and brighter top neutral glows (#3E3E40) so white covers look bright/airy rather than flat black, while keeping crisp contrast.
    val solidShade = when {
        meanLuma > 0.62f -> Color(0xFF0A0A0A)
        meanLuma < 0.22f -> Color(0xFF050505)
        else -> Color(0xFF070707)
    }
    val highGlow = when {
        meanLuma > 0.62f -> Color(0xFF424242)
        meanLuma < 0.22f -> Color(0xFF282828)
        else -> Color(0xFF363636)
    }
    val lowGlow = when {
        meanLuma > 0.62f -> Color(0xFF2C2C2C)
        meanLuma < 0.22f -> Color(0xFF1A1A1A)
        else -> Color(0xFF242424)
    }
    return AlbumTheme(
        accent = AlbumTheme.Neutral.accent,
        accentSoft = AlbumTheme.Neutral.accentSoft,
        onAccent = AlbumTheme.Neutral.onAccent,
        solid = solidShade,
        glows = listOf(highGlow, lowGlow),
        isAchromatic = true,
        pools = CoverPools(null, onBlack = true),
    )
}

/** The comparison behind [AlbumTheme.sameLook]: one cover instance and one seed. Separate so it can be tested on any objects. */
internal fun sameLook(artA: Any?, seedA: Int, artB: Any?, seedB: Int): Boolean =
    artA != null && artA === artB && seedA == seedB
