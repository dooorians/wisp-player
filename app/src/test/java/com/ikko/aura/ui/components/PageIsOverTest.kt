package com.ikko.aura.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.runBlocking
import androidx.compose.runtime.MonotonicFrameClock

/** A page that was left goes as soon as its window has closed, and no sooner. */
class PageIsOverTest {

    @Test
    fun `a page that has closed is let go of`() = assertTrue(pageIsOver(left = true, mine = false, moving = false, popped = true))

    @Test
    fun `a page on its way back, or one with a window moving over it, stays`() {
        assertFalse(pageIsOver(left = true, mine = true, moving = true, popped = true))
        assertFalse(pageIsOver(left = true, mine = false, moving = true, popped = true))
        assertFalse(pageIsOver(left = true, mine = true, moving = false, popped = true))
    }

    @Test
    fun `a page under another is never let go of`() {
        assertFalse(pageIsOver(left = false, mine = false, moving = false, popped = true))
        assertFalse(pageIsOver(left = true, mine = false, moving = false, popped = false))
    }

    @Test
    fun `an opening moves from its first picture, and ends where it should`() = runBlocking(object : MonotonicFrameClock {
        var at = 0L
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R { at += 11_000_000L; return onFrame(at) }
    }) {
        val seen = ArrayList<Float>()
        animateAtOnce(0f, 1f, 0f, androidx.compose.animation.core.spring(1f, 462f)) { v, _ -> seen += v }
        assertTrue(seen.first() > 0f)
        assertTrue(seen.zipWithNext().all { (a, b) -> b >= a })
        assertEquals(1f, seen.last(), 0f)
    }
}
