package com.ikko.aura.ui.components

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.ikko.aura.ui.theme.Hct
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow

/**
 * What the background is lit with, on Home, in the Library and on the page of an album, an artist or a playlist, read off the cover: its own [colour] (null for a cover in black and white), and whether the
 * cover is mostly black ([onBlack]).
 *
 * The background was made of one hue brought down to the dark, where little is left of a colour: on 187 covers of the library 128 came out grey, and a
 * black cover was a slate. Asked for on 24 December 2026: no grey anywhere, a black cover is black, the background staying the one it was, which looks
 * like one plain colour without being quite one: never two colours side by side.
 */
@Immutable
class CoverPools(
    val colour: Color?,
    val onBlack: Boolean = false,
)

/** A cover's colour, from its swatches: colour, the same in HCT, and how many of the [total] pixels it has. */
internal fun coverPoolsOf(swatches: List<Triple<Color, Hct, Int>>, total: Int): CoverPools {
    val dark = swatches.filter { it.second.tone < 20.0 && it.second.chroma < 14.0 }.sumOf { it.third }
    val onBlack = dark > 0.42 * total
    val coloured = swatches.filter { it.second.chroma >= 9.0 && it.second.tone > 8.0 }
    if (coloured.sumOf { it.third } < 0.02 * total) return CoverPools(null, onBlack = true)
    // A skin counts little beside the clothes and what is behind them, as on a photo.
    // A frank colour counts more than a dull one: a red beside a face is a red, not the brown between the two.
    fun weight(s: Triple<Color, Hct, Int>) = s.third * s.second.chroma.pow(1.5) * photoWeight(s.second)
    val group = coloured.map { s -> coloured.filter { hueApart(it.second.hue, s.second.hue) <= 22.0 } }.maxBy { g -> g.sumOf(::weight) }
    return CoverPools(group.maxBy(::weight).first, onBlack)
}

private fun hueApart(a: Double, b: Double): Double = abs(a - b).let { if (it > 180.0) 360.0 - it else it }

private fun black(level: Int) = Color(level, level, level)

/**
 * The ground and the five colours of the background for [pools]: the same five places as ever with the same light in each, all of the cover's one colour,
 * a hair to one side or the other of it, so that it is not flat. A colour keeps enough of itself to show in the dark, and a black cover has a black ground.
 */
internal fun poolMeshOf(pools: CoverPools): Pair<Color, List<Color>> {
    val colour = pools.colour ?: return black(2) to listOf(black(3), black(8), black(11), black(3), black(9))
    val near = beside(colour, 7.0)
    // On a black cover the same picture, further down: its colour is a glow on black.
    val light = if (pools.onBlack) 0.62 else 1.0
    return poolColour(colour, 6.5 * light, 0.9) to listOf(
        poolColour(colour, 8.5 * light),
        poolColour(near, 13.0 * light, 0.9),
        poolColour(colour, 15.0 * light, 0.9),
        poolColour(beside(colour, -6.0), 9.5 * light),
        poolColour(near, 17.0 * light, 0.8),
    )
}

/** What the page of an album goes down to under its rows, in the same colour. */
internal fun poolFoot(pools: CoverPools): Color = pools.colour?.let { poolColour(it, if (pools.onBlack) 4.5 else 8.0) } ?: black(3)

/** The neighbour of [colour] on the wheel. A yellow's is always on the side of the orange and a red's on that of the wine: brought down, the
 * other side is a khaki, or a brown. */
private fun beside(colour: Color, turn: Double): Color = Hct.of(colour).let {
    val to = if (it.hue in 60.0..125.0 || it.hue in 8.0..42.0) -abs(turn) else turn
    Hct.color((it.hue + to + 360.0) % 360.0, it.chroma, it.tone.coerceIn(35.0, 75.0))
}

/**
 * [colour] taken down to [tone] with a colour that shows there: as strong as the cover's, between two bounds; a blue needs more of it than the others, a
 * red a little or it would be a brown, and a yellow goes a little towards the orange, or it would be a khaki. [part]: how much of that strength.
 */
internal fun poolColour(colour: Color, tone: Double, part: Double = 1.0): Color {
    val c = Hct.of(colour)
    val blue = 1.0 + 0.4 * exp(-((c.hue - 275.0) / 32.0).pow(2))
    val red = 1.0 + 0.14 * exp(-(hueApart(c.hue, 18.0) / 22.0).pow(2))
    val yellow = 20.0 * exp(-((c.hue - 95.0) / 18.0).pow(2))
    val from = if (yellow < 1.0) colour else Hct.color(c.hue - yellow, c.chroma, c.tone.coerceIn(35.0, 75.0))
    return DeepColour.withChroma(from, (0.030 + c.chroma / 1220.0).coerceIn(0.039, 0.070) * blue * red * part, tone)
}
