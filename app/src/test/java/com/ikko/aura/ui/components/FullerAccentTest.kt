package com.ikko.aura.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The filled check of a downloaded song: the title's accent, fuller, and still light enough for the dark mark in it. */
class FullerAccentTest {
    private fun spread(c: Color) = maxOf(c.red, c.green, c.blue) - minOf(c.red, c.green, c.blue)

    @Test
    fun `same colour, more of it, and less light`() {
        for (accent in listOf(Color(0xFFF2D0C8), Color(0xFFCFE3B8), Color(0xFFBFD8F4))) {
            val fuller = fullerAccent(accent)
            assertTrue("more colour than $accent", spread(fuller) > spread(accent))
            assertTrue("darker than $accent", fuller.luminance() < accent.luminance())
            assertTrue("a dark mark still reads on it", fuller.luminance() > 0.3f)
            assertEquals(listOf(accent.red, accent.green, accent.blue).let { it.indexOf(it.max()) }, listOf(fuller.red, fuller.green, fuller.blue).let { it.indexOf(it.max()) })
        }
    }

    @Test
    fun `an accent without a colour stays without one`() {
        assertTrue(spread(fullerAccent(Color(0xFFD9D9D9))) < 0.01f)
    }
}
