package com.ikko.aura.ui.components

import com.ikko.aura.ui.wispmenu.content.MenuMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MenuLayoutTest {
    /** What the iKKO leaves a menu: 1240 px, less the status bar (100) and the margin (40). */
    private val room = 1100f

    @Test
    fun `the sorting menu holds on the screen, the player's scrolls`() {
        assertTrue(MenuMetrics.height(rows = 5, separators = 2, tiles = true) <= room)
        assertTrue(MenuMetrics.height(rows = 12, separators = 4, tiles = true) > room)
    }

    @Test
    fun `a line without a detail is all for its label`() {
        assertEquals(544f to 0f, MenuMetrics.share(544f, 400f, 0f))
    }

    @Test
    fun `a detail takes what its label leaves`() {
        val (title, detail) = MenuMetrics.share(544f, 240f, 400f)
        assertEquals(284f, detail, .01f)
        assertEquals(240f, title, .01f)
    }

    @Test
    fun `a number of songs stays whole beside a very long name`() {
        val (title, detail) = MenuMetrics.share(544f, 900f, 140f)
        assertEquals(140f, detail, .01f)
        assertEquals(384f, title, .01f)
    }
}
