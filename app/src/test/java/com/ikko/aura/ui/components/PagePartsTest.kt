package com.ikko.aura.ui.components

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The frames a page is made in before its window shows it: what is in each, and that nothing is left out at the end. */
class PagePartsTest {
    private val all = listOf(PageParts.Album, PageParts.Artist, PageParts.Folder)

    @Test
    fun `chaque image de la page a sa part de barre`() = all.forEach { assertEquals(it.height.size, it.bar.size) }

    @Test
    fun `rien ne se defait d'une image a l'autre, et chacune avance`() = all.forEach { p ->
        for (i in 1 until p.size) {
            assertTrue(p.height[i] >= p.height[i - 1])
            assertTrue(p.bar[i] >= p.bar[i - 1])
            assertTrue("l'image $i n'avance rien", p.height[i] > p.height[i - 1] || p.bar[i] > p.bar[i - 1])
        }
    }

    @Test
    fun `la barre n'ajoute qu'un morceau par image`() = listOf(PageParts.Album, PageParts.Artist).forEach { p ->
        for (i in 1 until p.size) assertTrue(p.bar[i] - p.bar[i - 1] <= 1)
    }

    @Test
    fun `la barre est entiere avant la page`() = all.forEach { p ->
        assertEquals(BAR_WHOLE, p.bar.last())
        assertTrue(p.height.last() < 1f)
    }

    @Test
    fun `un dossier et un artiste ne prennent pas les images d'un album`() {
        assertTrue(PageParts.of(WindowKind.Folder).size <= PageParts.of(WindowKind.Round).size)
        assertTrue(PageParts.of(WindowKind.Round).size <= PageParts.of(WindowKind.Cover).size)
        assertEquals(PageParts.of(WindowKind.Cover), PageParts.of(WindowKind.Card))
    }

    @Test
    fun `an artist's photo is not aimed at while its page is cut`() {
        val whole = Rect(0f, 0f, 1080f, 950f)
        val cut = Rect(0f, 0f, 1080f, 446f)
        assertEquals(null, WindowMath.landsAt(WindowKind.Round, cut, whole, whole = false))
        assertEquals(whole, WindowMath.landsAt(WindowKind.Round, whole, cut, whole = true))
        // With nothing known, what there is will do; a cover is never cut, and is followed all along.
        assertEquals(cut, WindowMath.landsAt(WindowKind.Round, cut, null, whole = false))
        assertEquals(cut, WindowMath.landsAt(WindowKind.Card, cut, whole, whole = false))
    }
}
