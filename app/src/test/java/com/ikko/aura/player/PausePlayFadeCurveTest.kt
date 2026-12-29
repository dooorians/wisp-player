package com.ikko.aura.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PausePlayFadeCurveTest {

    @Test
    fun `fade out from full volume uses pause duration and scales smoothly`() {
        assertEquals(PausePlayFadeCurve.PAUSE_FADE_MS, PausePlayFadeCurve.fadeOutMs(1f))
        assertEquals(0L, PausePlayFadeCurve.fadeOutMs(0f))
        assertEquals(PausePlayFadeCurve.PAUSE_FADE_MS / 2, PausePlayFadeCurve.fadeOutMs(0.25f))
    }

    @Test
    fun `fade in from silence uses snappy play duration and scales smoothly`() {
        assertEquals(PausePlayFadeCurve.PLAY_FADE_MS, PausePlayFadeCurve.fadeInMs(0f))
        assertEquals(0L, PausePlayFadeCurve.fadeInMs(1f))
        assertEquals(PausePlayFadeCurve.PLAY_FADE_MS / 2, PausePlayFadeCurve.fadeInMs(0.5f))
    }

    @Test
    fun `out-of-range volumes are clamped cleanly`() {
        assertEquals(PausePlayFadeCurve.PAUSE_FADE_MS, PausePlayFadeCurve.fadeOutMs(1.8f))
        assertEquals(0L, PausePlayFadeCurve.fadeOutMs(-0.2f))
        assertEquals(0L, PausePlayFadeCurve.fadeInMs(1.8f))
        assertEquals(PausePlayFadeCurve.PLAY_FADE_MS, PausePlayFadeCurve.fadeInMs(-0.2f))
    }

    @Test
    fun `perceptual, cider pause decay and play rise curves hit endpoints cleanly`() {
        assertEquals(1f, PausePlayFadeCurve.perceptual(1f, 0f, 0f), 1e-5f)
        assertEquals(0.25f, PausePlayFadeCurve.perceptual(1f, 0f, 0.5f), 1e-5f)
        assertEquals(0f, PausePlayFadeCurve.perceptual(1f, 0f, 1f), 1e-5f)

        assertEquals(1f, PausePlayFadeCurve.exponentialPause(1f, 0f), 1e-5f)
        assertTrue(PausePlayFadeCurve.exponentialPause(1f, 0.2f) in 0.34f..0.44f)
        assertEquals(0f, PausePlayFadeCurve.exponentialPause(1f, 1f), 1e-5f)

        assertEquals(0f, PausePlayFadeCurve.playRise(0f, 0f), 1e-5f)
        assertEquals(0.5f, PausePlayFadeCurve.playRise(0f, 0.5f), 1e-5f)
        assertEquals(1f, PausePlayFadeCurve.playRise(0f, 1f), 1e-5f)

        assertEquals(1f, PausePlayFadeCurve.exponentialTail(1f, 0f), 1e-5f)
        assertTrue(PausePlayFadeCurve.exponentialTail(1f, 0.25f) in 0.20f..0.40f)
        assertEquals(0f, PausePlayFadeCurve.exponentialTail(1f, 1f), 1e-5f)
    }
}
