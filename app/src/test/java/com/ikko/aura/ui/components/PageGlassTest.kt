package com.ikko.aura.ui.components

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The face of the glass, held to what was measured on iOS 27's Music app. */
class PageGlassTest {
    private fun levels(c: Color) = listOf(c.red, c.green, c.blue).map { it * 255f }

    @Test
    fun `the blue album page of iOS 27 gives iOS 27's glass`() {
        levels(PageGlass.face(Color(53, 94, 125))).zip(listOf(60f, 113f, 153f)).forEach { (got, want) -> assertEquals(want, got, 2f) }
    }

    @Test
    fun `black is lifted to 31 and stays grey`() = levels(PageGlass.face(Color.Black)).forEach { assertEquals(31f, it, 1f) }

    @Test
    fun `a deep page gives a livelier glass, not a white veil`() {
        val page = levels(Color(70, 22, 21))
        val glass = levels(PageGlass.face(Color(70, 22, 21)))
        assertTrue(glass[0] - glass[2] > page[0] - page[2])
        assertTrue(glass.zip(page).all { (g, p) -> g > p })
    }
}
