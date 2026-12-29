package com.ikko.aura.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageDragTest {
    private val slop = 45f
    private val width = 1080f

    @Test
    fun `tiree vers le bas par le haut de la page, elle vient`() {
        assertNull(PageDragMath.way(0f, 40f, slop, head = true))
        assertEquals(PageWay.Down, PageDragMath.way(10f, 50f, slop, head = true))
    }

    @Test
    fun `tirer sur la liste ne prend jamais la page`() {
        assertNull(PageDragMath.way(0f, 400f, slop, head = false))
        assertTrue(PageDragMath.elsewhere(0f, 50f, slop, head = false))
    }

    @Test
    fun `defiler vers la suite ou aller a gauche ne prend pas la page`() {
        for (head in listOf(true, false)) {
            assertNull(PageDragMath.way(0f, -300f, slop, head))
            assertTrue(PageDragMath.elsewhere(0f, -50f, slop, head))
            assertNull(PageDragMath.way(-300f, 0f, slop, head))
            assertTrue(PageDragMath.elsewhere(-50f, 0f, slop, head))
        }
    }

    @Test
    fun `vers la droite elle vient de partout, mais pas de travers`() {
        for (head in listOf(true, false)) assertEquals(PageWay.Right, PageDragMath.way(50f, 5f, slop, head))
        assertNull(PageDragMath.way(50f, 44f, slop, head = false))
    }

    @Test
    fun `lachee loin ou lancee elle s'en va, sinon elle reste`() {
        for (way in PageWay.entries) {
            assertTrue(PageDragMath.leaves(way, 400f, 0f, width))
            assertTrue(PageDragMath.leaves(way, 100f, 2000f, width))
            assertFalse(PageDragMath.leaves(way, 200f, 0f, width))
            assertFalse(PageDragMath.leaves(way, 20f, 600f, width))
            // Ramenée : elle reste, même de loin.
            assertFalse(PageDragMath.leaves(way, 600f, -900f, width))
        }
    }

    @Test
    fun `du bord a la fin de la pochette, le doigt est a la page et non a la ligne`() {
        // Une ligne aussi large que la page.
        assertTrue(PageDragMath.onSide(60f, 1080f, 1f))
        assertTrue(PageDragMath.onSide(197f, 1080f, 1f))
        assertFalse(PageDragMath.onSide(199f, 1080f, 1f))
        // Rentrée dans les marges, c'est le même endroit de l'écran ; et de même sur un écran deux fois plus dense.
        assertTrue(PageDragMath.onSide(157f, 1000f, 1f))
        assertFalse(PageDragMath.onSide(159f, 1000f, 1f))
        assertTrue(PageDragMath.onSide(394f, 2160f, 2f))
        assertFalse(PageDragMath.onSide(398f, 2160f, 2f))
    }
}
