package com.ikko.aura.ui.components

import androidx.compose.ui.graphics.Color
import com.ikko.aura.ui.theme.Hct
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The background of Home and the Library: the cover's colour, never a grey (see [CoverPools]). */
class CoverPoolsTest {
    private fun swatch(argb: Long, count: Int) = Color(argb).let { Triple(it, Hct.of(it), count) }
    private fun pools(vararg s: Triple<Color, Hct, Int>) = coverPoolsOf(s.toList(), s.sumOf { it.third })
    private fun all(p: CoverPools) = poolMeshOf(p).let { it.second + it.first }

    @Test fun `a black and white cover is black, not grey`() {
        val p = pools(swatch(0xFF101010, 600), swatch(0xFFE8E8E8, 300), swatch(0xFF808080, 100))
        assertNull(p.colour)
        all(p).forEach { assertTrue("$it", it.red <= 0.05f && it.red == it.green && it.green == it.blue) }
    }

    @Test fun `every hue shows in the dark`() {
        for (hue in 0 until 360 step 10) for (sat in listOf(0.2f, 0.5f, 0.9f)) {
            val c = Color.hsl(hue.toFloat(), sat, 0.5f)
            poolMeshOf(coverPoolsOf(listOf(Triple(c, Hct.of(c), 100)), 100)).second.forEach {
                val seen = Hct.of(it)
                assertTrue("$hue $sat : ${seen.chroma}", seen.chroma >= 8.0)
                assertTrue("$hue $sat : ${seen.tone}", seen.tone in 6.0..18.5)
            }
        }
    }

    @Test fun `a red detail on a black cover is red on black`() {
        val p = pools(swatch(0xFF050505, 850), swatch(0xFFC81018, 60), swatch(0xFFDDDDDD, 90))
        assertTrue(p.onBlack)
        assertTrue(all(p).any { it.red > 0.10f && it.green < 0.04f })
        all(p).forEach { assertTrue("$it", Hct.of(it).tone < 11.5) }
    }

    @Test fun `one colour over the whole screen, even from a cover of two, and not a flat one`() {
        val covers = (0 until 360 step 20).map { Color.hsl(it.toFloat(), 0.7f, 0.5f) }.map { listOf(Triple(it, Hct.of(it), 500)) } +
            listOf(listOf(swatch(0xFF2040C0, 500), swatch(0xFFD06020, 400)))
        for (cover in covers) {
            val mesh = poolMeshOf(coverPoolsOf(cover, cover.sumOf { it.third })).second
            val hues = mesh.map { Hct.of(it).hue }
            val widest = hues.maxOf { a -> hues.maxOf { b -> kotlin.math.abs((a - b + 540) % 360 - 180) } }
            assertTrue("${cover.first().first} : $widest", widest < 32)
            assertEquals(5, mesh.toSet().size)
        }
    }

    @Test fun `the light stays where it was, whatever the cover`() {
        fun tones(argb: Long) = poolMeshOf(pools(swatch(argb, 500))).second.map { Hct.of(it).tone }
        val expected = listOf(8.5, 13.0, 15.0, 9.5, 17.0)
        for (c in listOf(0xFF2040C0, 0xFFC02030, 0xFF30A050, 0xFFE0C080)) tones(c).zip(expected).forEach { (a, b) -> assertEquals(b, a, 0.8) }
    }

    @Test fun `a beige goes to a brown, not to a khaki`() =
        all(pools(swatch(0xFFD8C8A0, 500))).forEach { assertTrue("$it", it.red > it.green * 1.15f) }

    @Test fun `no hue changes or turns grey in the dark`() {
        for (hue in 0 until 360 step 5) for (tone in listOf(4.0, 8.0, 12.0, 17.0)) {
            val from = Color.hsl(hue.toFloat(), 0.6f, 0.5f)
            val at = Hct.of(DeepColour.withChroma(from, 0.05, tone))
            val turned = kotlin.math.abs((at.hue - Hct.of(from).hue + 540) % 360 - 180)
            assertTrue("$hue $tone : ${at.chroma}", at.chroma > 6.0)
            assertTrue("$hue $tone : $turned", turned < 26)
            assertEquals("$hue $tone", tone, at.tone, 0.6)
        }
    }

    @Test fun `the page of an album is of the background's colour down to its foot`() {
        val p = pools(swatch(0xFFC02030, 500))
        assertEquals(Hct.of(poolMeshOf(p).first).hue, Hct.of(poolFoot(p)).hue, 6.0)
        assertTrue(poolFoot(pools(swatch(0xFF101010, 500))).red < 0.02f)
    }

    @Test fun `skin counts little on a photo, clothes and walls all they are`() {
        assertTrue(photoWeight(Hct.of(Color(0xFFD9A07E))) < 0.3)
        assertTrue(photoWeight(Hct.of(Color(0xFF8A5A3E))) < 0.3)
        assertEquals(1.0, photoWeight(Hct.of(Color(0xFF1F7A3A))), 0.001)
        assertEquals(1.0, photoWeight(Hct.of(Color(0xFFC82014))), 0.001)
        assertEquals(1.0, photoWeight(Hct.of(Color(0xFF1558B0))), 0.001)
    }

    @Test fun `a red stays a burgundy, even beside a face`() {
        val p = pools(swatch(0xFFE0B8A0, 500), swatch(0xFFB02028, 220), swatch(0xFF202020, 200))
        // Past 40 degrees a dark red is a brown.
        all(p).forEach { val hue = Hct.of(it).hue; assertTrue("$it : $hue", hue < 34 || hue > 345) }
    }
}
