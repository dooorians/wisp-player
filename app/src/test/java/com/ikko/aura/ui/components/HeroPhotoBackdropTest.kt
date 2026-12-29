package com.ikko.aura.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class HeroPhotoBackdropTest {
    @Test
    fun `at rest the photo is whole and at its size`() {
        assertEquals(1f, HeroPhotoBackdrop.zoomOf(0f, 900f), 0f)
        assertEquals(0f, HeroPhotoBackdrop.goneBy(0, 0, 830, 900f), 0f)
    }

    @Test
    fun `pulled down, the photo's foot follows the page`() {
        assertEquals(990f, 900f * HeroPhotoBackdrop.zoomOf(90f, 900f), 0.01f)
    }

    @Test
    fun `the photo goes up with the page, step for step`() {
        assertEquals(400f, HeroPhotoBackdrop.goneBy(0, 400, 830, 900f), 0f)
    }

    @Test
    fun `no jump from the first item to the second`() {
        assertEquals(829f, HeroPhotoBackdrop.goneBy(0, 829, 830, 900f), 0f)
        assertEquals(830f, HeroPhotoBackdrop.goneBy(1, 0, 830, 900f), 0f)
        assertEquals(850f, HeroPhotoBackdrop.goneBy(1, 20, 830, 900f), 0f)
    }

    @Test
    fun `scrolled away, the photo is gone and no further`() {
        assertEquals(900f, HeroPhotoBackdrop.goneBy(1, 400, 830, 900f), 0f)
        assertEquals(900f, HeroPhotoBackdrop.goneBy(6, 0, 830, 900f), 0f)
        // Back on a page left far down: its first item was never laid out.
        assertEquals(900f, HeroPhotoBackdrop.goneBy(1, 0, 0, 900f), 0f)
    }

    @Test
    fun `a photo not laid out yet is drawn as it is`() {
        assertEquals(1f, HeroPhotoBackdrop.zoomOf(50f, 0f), 0f)
    }

    @Test fun `past a short row the photo is followed into the next one`() {
        assertEquals(530f + 150f + 20f, HeroPhotoBackdrop.goneBy(2, 20, 530, 748f, second = 150), 0f)
        // Its height not known: gone, as before.
        assertEquals(748f, HeroPhotoBackdrop.goneBy(2, 20, 530, 748f), 0f)
    }
}
