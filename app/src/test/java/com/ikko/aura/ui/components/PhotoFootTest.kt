package com.ikko.aura.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.exp

/** The foot of an artist's photo, melting into the page (see [PhotoFoot]). */
class PhotoFootTest {
    private val w = PhotoFoot.WIDTH
    private fun photo(at: (x: Int, y: Int) -> Int) = IntArray(w * w) { at(it % w, it / w) or (0xFF shl 24) }
    private fun FloatArray.at(x: Int, y: Int) = FloatArray(4) { this[(y * w + x) * 4 + it] }

    @Test fun `the upper half of the photo is left alone`() {
        val made = PhotoFoot.pixels(photo { _, _ -> 0xFFFFFF }, .2, .05, .08)
        for (y in 0 until PhotoFoot.HEIGHT / 2) assertEquals(0f, made.at(w / 2, y)[3], 0f)
        assertEquals(1f, made.at(w / 2, PhotoFoot.HEIGHT - 1)[3], 0f)
    }

    @Test fun `a hard edge has melted at the foot`() {
        val made = PhotoFoot.pixels(photo { x, _ -> if (x < w / 2) 0x000000 else 0xFFFFFF }, .1, .1, .1)
        val foot = PhotoFoot.HEIGHT - 1
        val step = (1 until w).maxOf { abs(made.at(it, foot)[1] - made.at(it - 1, foot)[1]) }
        assertTrue("$step", step < 0.15f)
    }

    @Test fun `it takes the page's hue`() {
        val foot = PhotoFoot.pixels(photo { _, _ -> 0x808080 }, .24, .06, .08).at(w / 2, PhotoFoot.HEIGHT - 1)
        assertTrue(foot[0] > 1.8f * foot[1])
    }

    @Test fun `only a photo that is light behind the name is veiled more`() {
        assertEquals(0f, PhotoFoot.nameVeilOf(PhotoFoot.nameLight(photo { _, _ -> 0x303030 })), 0f)
        assertTrue(PhotoFoot.nameVeilOf(PhotoFoot.nameLight(photo { _, _ -> 0xE0E0E0 })) > 0.4f)
        // Light above the name only: the sky of a photo is none of its business.
        assertEquals(0f, PhotoFoot.nameVeilOf(PhotoFoot.nameLight(photo { _, y -> if (y < w / 3) 0xFFFFFF else 0x202020 })), 0f)
    }

    @Test fun `the easing starts and ends flat`() {
        assertEquals(0f, PhotoFoot.ease(.5f, 1f, .5f), 0f)
        assertEquals(.5f, PhotoFoot.ease(.5f, 1f, .75f), .001f)
        assertEquals(1f, PhotoFoot.ease(.5f, 1f, 1f), 0f)
        assertTrue(PhotoFoot.ease(.5f, 1f, .52f) < .001f)
    }

    // ---- the blur worked out once per distance gives what it gave place by place ----

    @Test fun `the same picture as when each place worked out its own blur`() {
        val dice = java.util.Random(7)
        for (rows in listOf(w, 54, 97)) {
            val px = IntArray(w * rows) { dice.nextInt(0x1000000) or (0xFF shl 24) }
            for (shown in listOf(PhotoFoot.SHOWN, 1f)) {
                val was = asItWas(px, .24, .06, .08, PhotoFoot.HEIGHT, shown)
                val now = PhotoFoot.pixels(px, .24, .06, .08, PhotoFoot.HEIGHT, shown)
                for (i in was.indices) assertEquals("$rows $shown $i", was[i].toRawBits(), now[i].toRawBits())
            }
        }
    }

    private fun luma(r: Double, g: Double, b: Double) = 0.2126 * r + 0.7152 * g + 0.0722 * b

    private fun blurAt(at: Double, sigma: Double, length: Int = w) = DoubleArray(length).also { row ->
        var sum = 0.0
        for (i in -length / 2 until length + length / 2) {
            val k = exp(-(at - i) * (at - i) / (2 * sigma * sigma))
            row[i.coerceIn(0, length - 1)] += k
            sum += k
        }
        for (i in row.indices) row[i] /= sum
    }

    private fun asItWas(px: IntArray, pageRed: Double, pageGreen: Double, pageBlue: Double, height: Int = PhotoFoot.HEIGHT, shown: Float = PhotoFoot.SHOWN): FloatArray {
        val rows = px.size / w
        val page = doubleArrayOf(pageRed, pageGreen, pageBlue)
        val pageLight = maxOf(luma(pageRed, pageGreen, pageBlue), 0.004)
        val out = FloatArray(w * height * 4)
        val row = Array(3) { DoubleArray(w) }
        for (y in 0 until height) {
            val at = (y + 0.5f) / height
            val cover = PhotoFoot.ease(0.62f, 0.88f, at)
            if (cover <= 0f) continue
            // The lower, the softer. Down first, then across, each line with its own blur.
            val sigma = w * (0.012 + 0.043 * PhotoFoot.ease(0.68f, 0.98f, at))
            val down = blurAt(rows * ((1 - shown) / 2 + shown * at) - 0.5, sigma, rows)
            for (x in 0 until w) {
                var r = 0.0
                var g = 0.0
                var b = 0.0
                for (i in 0 until rows) {
                    val k = down[i]
                    if (k < 1e-6) continue
                    val p = px[i * w + x]
                    r += k * (p shr 16 and 255)
                    g += k * (p shr 8 and 255)
                    b += k * (p and 255)
                }
                row[0][x] = r / 255
                row[1][x] = g / 255
                row[2][x] = b / 255
            }
            val tint = 0.75 * PhotoFoot.ease(0.62f, 0.95f, at)
            for (x in 0 until w) {
                val across = blurAt(x.toDouble(), sigma)
                val c = DoubleArray(3) { k -> var v = 0.0; for (i in 0 until w) v += across[i] * row[k][i]; v }
                val light = luma(c[0], c[1], c[2]) / pageLight
                val o = (y * w + x) * 4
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
